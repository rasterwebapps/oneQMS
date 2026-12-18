package com.oneqms.webhookintegration;

import com.oneqms.shared.QmsException;
import com.oneqms.webhookintegration.internal.WebhookPostgresRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Webhook Subscription Registry & Signed Delivery Builder (INT-WH-001..004, AC-09).
 */
@Service
public class WebhookSubscriptionService {

    public record SubscriptionView(
        long id,
        UUID publicId,
        long tenantId,
        String targetUrl,
        Set<String> eventTypes,
        boolean allowLanDmB,
        boolean active,
        Instant createdAt
    ) {}

    public record SignedDelivery(
        UUID eventId,
        String targetUrl,
        Instant timestamp,
        String signatureHeader,
        String payloadJson
    ) {}

    public record DlqDeliveryView(
        long deliveryId,
        long subscriptionId,
        UUID eventId,
        String eventType,
        String targetUrl,
        int attemptCount,
        Integer lastHttpStatus,
        Instant createdAt
    ) {}

    private final WebhookSecurityValidator validator;
    private final WebhookPostgresRepository postgresRepository;
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<UUID, SubscriptionView> subscriptions = new ConcurrentHashMap<>();
    private final Map<UUID, String> signingSecrets = new ConcurrentHashMap<>();
    private final Map<Long, String> signingSecretsById = new ConcurrentHashMap<>();

    public WebhookSubscriptionService(WebhookSecurityValidator validator) {
        this(validator, null);
    }

    @Autowired
    public WebhookSubscriptionService(
        WebhookSecurityValidator validator,
        @Autowired(required = false) WebhookPostgresRepository postgresRepository
    ) {
        this.validator = validator;
        this.postgresRepository = postgresRepository;
    }

    public SubscriptionView createSubscription(
        long tenantId, String targetUrl, Set<String> eventTypes,
        String signingSecret, boolean allowLanDmB, Set<String> allowListedLanHosts
    ) {
        validator.validateTargetUrl(targetUrl, allowLanDmB, allowListedLanHosts);
        UUID publicId = UUID.randomUUID();
        SubscriptionView view = new SubscriptionView(
            seq.getAndIncrement(), publicId, tenantId, targetUrl,
            Set.copyOf(eventTypes), allowLanDmB, true, Instant.now()
        );
        if (postgresRepository != null) {
            long dbId = postgresRepository.insertSubscription(
                tenantId, publicId, null, targetUrl, eventTypes, "vault://webhook/" + publicId, allowLanDmB
            );
            view = new SubscriptionView(dbId, publicId, tenantId, targetUrl, view.eventTypes(), allowLanDmB, true, view.createdAt());
        }
        subscriptions.put(publicId, view);
        signingSecrets.put(publicId, signingSecret);
        signingSecretsById.put(view.id(), signingSecret);
        return view;
    }

    public SignedDelivery buildSignedDelivery(long tenantId, UUID subscriptionPublicId, UUID eventId, String payloadJson, Instant nowUtc) {
        SubscriptionView sub = subscriptions.get(subscriptionPublicId);
        if (sub == null || sub.tenantId() != tenantId) {
            throw QmsException.notFound("WEBHOOK_NOT_FOUND", "Webhook subscription not found");
        }
        String secret = signingSecrets.get(subscriptionPublicId);
        String sig = validator.signPayload(secret, nowUtc, payloadJson);
        return new SignedDelivery(eventId, sub.targetUrl(), nowUtc, sig, payloadJson);
    }

    public String resolveSigningSecret(long subscriptionId) {
        return signingSecretsById.getOrDefault(subscriptionId, "vault://webhook/" + subscriptionId);
    }

    public List<SubscriptionView> listByTenant(long tenantId) {
        if (postgresRepository != null) {
            List<SubscriptionView> dbSubs = postgresRepository.findByTenant(tenantId).stream()
                .map(row -> new SubscriptionView(
                    row.id(), row.publicId(), row.tenantId(), row.targetUrl(),
                    parseJsonStringSet(row.eventTypesJson()), row.allowLanIpDmB(), row.active(), row.createdAt()
                ))
                .toList();
            dbSubs.forEach(s -> subscriptions.put(s.publicId(), s));
            if (!dbSubs.isEmpty()) {
                return dbSubs;
            }
        }
        return subscriptions.values().stream().filter(s -> s.tenantId() == tenantId).toList();
    }

    public List<DlqDeliveryView> listDlqDeliveries(long tenantId) {
        if (postgresRepository == null) {
            return List.of();
        }
        return postgresRepository.findDlqByTenant(tenantId).stream()
            .map(r -> new DlqDeliveryView(
                r.deliveryId(), r.subscriptionId(), r.eventId(), r.eventType(),
                r.targetUrl(), r.attemptCount(), r.lastHttpStatus(), r.createdAt()
            ))
            .toList();
    }

    public Map<String, Object> replayDlqDelivery(long tenantId, long deliveryId) {
        if (postgresRepository == null) {
            throw QmsException.notFound("DELIVERY_NOT_FOUND", "Webhook delivery not found");
        }
        boolean requeued = postgresRepository.requeueDeliveryForReplay(tenantId, deliveryId);
        if (!requeued) {
            throw QmsException.notFound("DELIVERY_NOT_FOUND", "Webhook DLQ delivery not found: " + deliveryId);
        }
        return Map.of("deliveryId", deliveryId, "status", "RETRYING");
    }

    private static Set<String> parseJsonStringSet(String json) {
        if (json == null || json.isBlank()) {
            return Set.of();
        }
        String trimmed = json.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            return Set.of();
        }
        return java.util.Arrays.stream(trimmed.split(","))
            .map(s -> s.trim().replaceAll("^\"|\"$", ""))
            .filter(s -> !s.isBlank())
            .collect(java.util.stream.Collectors.toSet());
    }
}
