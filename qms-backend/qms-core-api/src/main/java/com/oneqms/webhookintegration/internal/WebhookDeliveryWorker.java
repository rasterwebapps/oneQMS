package com.oneqms.webhookintegration.internal;

import com.oneqms.webhookintegration.WebhookSecurityValidator;
import com.oneqms.webhookintegration.WebhookSubscriptionService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Signed Outbound Webhook HTTP Delivery Worker (INT-WH-001..004, AC-09).
 * Enforces SSRF validation + NEVER follows HTTP redirects + HMAC-SHA256 signing +
 * 24-hour exponential backoff retries -> DLQ state persistence.
 */
@Component
public class WebhookDeliveryWorker {

    public static final int MAX_ATTEMPTS = 8;
    private static final long BASE_BACKOFF_SECONDS = 30L;
    private static final long MAX_BACKOFF_SECONDS = 86_400L;

    @FunctionalInterface
    public interface HttpPoster {
        int post(String url, Map<String, String> headers, String bodyJson) throws Exception;
    }

    public record DeliveryOutcome(
        String status,
        int attemptCount,
        Integer httpStatus,
        Instant nextRetryAt
    ) {}

    private static final Logger log = LoggerFactory.getLogger(WebhookDeliveryWorker.class);

    private final WebhookSecurityValidator validator;
    private final WebhookPostgresRepository postgresRepository;
    private final HttpPoster httpPoster;
    private final WebhookSubscriptionService subscriptionService;
    private final Set<String> allowListedLanHosts;

    public WebhookDeliveryWorker(
        WebhookSecurityValidator validator,
        WebhookPostgresRepository postgresRepository
    ) {
        this(validator, postgresRepository, defaultHttpPoster(), null, Set.of());
    }

    public WebhookDeliveryWorker(
        WebhookSecurityValidator validator,
        WebhookPostgresRepository postgresRepository,
        HttpPoster httpPoster
    ) {
        this(validator, postgresRepository, httpPoster, null, Set.of());
    }

    @Autowired
    public WebhookDeliveryWorker(
        WebhookSecurityValidator validator,
        @Autowired(required = false) WebhookPostgresRepository postgresRepository,
        @Autowired(required = false) WebhookSubscriptionService subscriptionService,
        @Value("${qms.webhooks.allowed-lan-hosts:}") String allowedLanHostsCsv
    ) {
        this(validator, postgresRepository, defaultHttpPoster(), subscriptionService, parseCsvSet(allowedLanHostsCsv));
    }

    private WebhookDeliveryWorker(
        WebhookSecurityValidator validator,
        WebhookPostgresRepository postgresRepository,
        HttpPoster httpPoster,
        WebhookSubscriptionService subscriptionService,
        Set<String> allowListedLanHosts
    ) {
        this.validator = validator;
        this.postgresRepository = postgresRepository;
        this.httpPoster = httpPoster;
        this.subscriptionService = subscriptionService;
        this.allowListedLanHosts = allowListedLanHosts != null ? allowListedLanHosts : Set.of();
    }

    /**
     * Scheduled retry worker polling PostgreSQL webhook_deliveries (status=RETRYING, next_retry_at <= now())
     * per active tenant under RLS and updating delivery status / exponential backoff / DLQ in place.
     */
    @Scheduled(fixedDelayString = "${qms.webhooks.poll-ms:5000}")
    public int processDueRetries() {
        if (postgresRepository == null) {
            return 0;
        }
        int processed = 0;
        List<Long> tenantIds;
        try {
            tenantIds = postgresRepository.findActiveTenantIds();
        } catch (Exception ex) {
            log.warn("Webhook retry poller failed to list active tenants: {}", ex.getMessage());
            return 0;
        }
        Instant nowUtc = Instant.now();
        for (Long tenantId : tenantIds) {
            List<WebhookPostgresRepository.PendingDeliveryRow> dueRows =
                postgresRepository.findDueRetriesForTenant(tenantId);
            for (WebhookPostgresRepository.PendingDeliveryRow row : dueRows) {
                int nextAttempt = row.attemptCount() + 1;
                String signingSecret = subscriptionService != null
                    ? subscriptionService.resolveSigningSecret(row.subscriptionId())
                    : "vault://webhook/" + row.subscriptionId();
                Integer statusCode = null;
                boolean delivered = false;
                try {
                    validator.validateTargetUrl(row.targetUrl(), row.allowLanIpDmB(), allowListedLanHosts);
                    String signature = validator.signPayload(signingSecret, nowUtc, row.payloadJson());
                    Map<String, String> headers = Map.of(
                        "Content-Type", "application/json",
                        "X-QMS-Event-Id", row.eventId().toString(),
                        "X-QMS-Event-Type", row.eventType(),
                        "X-QMS-Timestamp", String.valueOf(nowUtc.getEpochSecond()),
                        "X-QMS-Signature", signature
                    );
                    statusCode = httpPoster.post(row.targetUrl(), headers, row.payloadJson());
                    delivered = statusCode >= 200 && statusCode < 300;
                } catch (Exception ex) {
                    log.debug("Webhook retry failed for delivery {}: {}", row.deliveryId(), ex.getMessage());
                    delivered = false;
                }
                String nextStatus;
                Instant nextRetryAt;
                if (delivered) {
                    nextStatus = "DELIVERED";
                    nextRetryAt = null;
                } else if (nextAttempt >= MAX_ATTEMPTS) {
                    nextStatus = "DLQ";
                    nextRetryAt = null;
                } else {
                    nextStatus = "RETRYING";
                    nextRetryAt = nowUtc.plusSeconds(computeBackoffSeconds(nextAttempt));
                }
                postgresRepository.updateDeliveryStatus(
                    tenantId, row.deliveryId(), nextStatus, nextAttempt, statusCode, nextRetryAt
                );
                processed++;
            }
        }
        return processed;
    }

    private static Set<String> parseCsvSet(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(s -> !s.isBlank())
            .collect(Collectors.toSet());
    }

    public DeliveryOutcome deliverAttempt(
        long tenantId,
        long subscriptionId,
        UUID eventId,
        String eventType,
        String targetUrl,
        String signingSecret,
        boolean allowLanDmB,
        Set<String> allowListedLanHosts,
        String payloadJson,
        int currentAttempt,
        Instant nowUtc
    ) {
        // Re-validate SSRF right before network dispatch (defense against DNS rebinding / config drift)
        validator.validateTargetUrl(targetUrl, allowLanDmB, allowListedLanHosts);
        String signature = validator.signPayload(signingSecret, nowUtc, payloadJson);

        Map<String, String> headers = Map.of(
            "Content-Type", "application/json",
            "X-QMS-Event-Id", eventId.toString(),
            "X-QMS-Event-Type", eventType,
            "X-QMS-Timestamp", String.valueOf(nowUtc.getEpochSecond()),
            "X-QMS-Signature", signature
        );

        Integer statusCode = null;
        boolean delivered = false;
        try {
            statusCode = httpPoster.post(targetUrl, headers, payloadJson);
            delivered = statusCode >= 200 && statusCode < 300;
        } catch (Exception ignored) {
            delivered = false;
        }

        DeliveryOutcome outcome;
        if (delivered) {
            outcome = new DeliveryOutcome("DELIVERED", currentAttempt, statusCode, null);
        } else if (currentAttempt >= MAX_ATTEMPTS) {
            outcome = new DeliveryOutcome("DLQ", currentAttempt, statusCode, null);
        } else {
            long delaySec = computeBackoffSeconds(currentAttempt);
            outcome = new DeliveryOutcome("RETRYING", currentAttempt, statusCode, nowUtc.plusSeconds(delaySec));
        }

        if (postgresRepository != null) {
            postgresRepository.recordDeliveryAttempt(
                tenantId, subscriptionId, eventId, eventType, payloadJson,
                outcome.status(), outcome.attemptCount(), outcome.httpStatus(), outcome.nextRetryAt()
            );
        }
        return outcome;
    }

    public static long computeBackoffSeconds(int attempt) {
        int exp = Math.max(0, Math.min(14, attempt - 1));
        long delay = BASE_BACKOFF_SECONDS * (1L << exp);
        return Math.min(MAX_BACKOFF_SECONDS, delay);
    }

    private static HttpPoster defaultHttpPoster() {
        HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            // Never follow redirects to prevent SSRF bypass to internal IPs
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        return (url, headers, bodyJson) -> {
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .POST(HttpRequest.BodyPublishers.ofString(bodyJson));
            headers.forEach(req::header);
            HttpResponse<Void> resp = client.send(req.build(), HttpResponse.BodyHandlers.discarding());
            return resp.statusCode();
        };
    }
}
