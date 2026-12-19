package com.oneqms.visitorportal;

import com.oneqms.routingpolicy.EtaPredictionService;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.visitorportal.internal.VisitorPortalPostgresRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Phase 4 Virtual Queue Signed Visitor Pass, Rate Limiter, and CSAT Feedback Service.
 * Allows visitors to track live queue position & submit 1-5 feedback without exposing PII or internal IDs.
 */
@Service
public class VisitorTokenPassService {

    private static final int MAX_REQUESTS_PER_WINDOW = 30;
    private static final long RATE_WINDOW_SECONDS = 60L;

    private final byte[] signingSecret;
    private final EtaPredictionService etaService;
    private final VisitorPortalPostgresRepository postgresRepository;
    private final TenantConfigService configService;

    private final Map<String, VisitorPassRecord> passRegistry = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> delayedOnce = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> leftQueue = new ConcurrentHashMap<>();
    private final List<FeedbackEntry> feedbackStore = new CopyOnWriteArrayList<>();
    private final Map<String, RateBucket> rateBuckets = new ConcurrentHashMap<>();

    public VisitorTokenPassService(EtaPredictionService etaService, String secret) {
        this(etaService, secret, null, null);
    }

    @Autowired
    public VisitorTokenPassService(
        EtaPredictionService etaService,
        @Value("${oneqms.visitor.pass-signing-secret:dev-only-visitor-pass-hmac-secret-change-in-prod}") String secret,
        @Autowired(required = false) VisitorPortalPostgresRepository postgresRepository,
        @Autowired(required = false) TenantConfigService configService
    ) {
        this.etaService = etaService;
        this.signingSecret = secret.getBytes(StandardCharsets.UTF_8);
        this.postgresRepository = postgresRepository;
        this.configService = configService;
    }

    public record VisitorPassRecord(
        long tenantId,
        UUID journeyPublicId,
        String tokenNumber,
        String serviceName,
        int queueAhead,
        int activeCounters,
        Instant expiresAtUtc
    ) {}

    public record IssuedVisitorPass(
        String signedPass,
        UUID journeyPublicId,
        String tokenNumber,
        Instant expiresAtUtc
    ) {}

    public record VisitorLiveStatus(
        UUID journeyPublicId,
        String tokenNumber,
        String serviceName,
        int queueAhead,
        int estimatedWaitMinutes,
        int confidenceBandMinutes,
        boolean feedbackSubmitted
    ) {}

    public record FeedbackEntry(
        long tenantId,
        UUID journeyPublicId,
        int rating,
        String comment,
        String locale,
        Instant submittedAtUtc
    ) {}

    private static final class RateBucket {
        final long windowEpochMinute;
        final AtomicInteger count = new AtomicInteger(0);

        RateBucket(long windowEpochMinute) {
            this.windowEpochMinute = windowEpochMinute;
        }
    }

    public IssuedVisitorPass issueSignedPass(
        long tenantId,
        UUID journeyPublicId,
        String tokenNumber,
        String serviceName,
        int queueAhead,
        int activeCounters,
        long ttlSeconds
    ) {
        Instant expiresAt = Instant.now().plusSeconds(Math.max(60, Math.min(86400, ttlSeconds)));
        String payload = tenantId + "|" + journeyPublicId + "|" + expiresAt.getEpochSecond();
        String encodedPayload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String sig = hmacSha256(encodedPayload);
        String signedPass = encodedPayload + "." + sig;

        passRegistry.put(
            journeyPublicId.toString(),
            new VisitorPassRecord(tenantId, journeyPublicId, tokenNumber, serviceName, queueAhead, activeCounters, expiresAt)
        );
        return new IssuedVisitorPass(signedPass, journeyPublicId, tokenNumber, expiresAt);
    }

    public VisitorLiveStatus getLiveStatusBySignedPass(String signedPass, String rateLimitKey) {
        enforceRateLimit(rateLimitKey);
        VisitorPassRecord record = verifyAndLoadPass(signedPass);
        EtaPredictionService.EtaEstimate eta = etaService.predictWaitTime(
            record.queueAhead(),
            record.activeCounters(),
            List.of(180, 210, 195, 240, 200),
            1.0
        );
        boolean alreadyRated = feedbackStore.stream()
            .anyMatch(f -> f.journeyPublicId().equals(record.journeyPublicId()));

        return new VisitorLiveStatus(
            record.journeyPublicId(),
            record.tokenNumber(),
            record.serviceName(),
            record.queueAhead(),
            eta.estimatedWaitMinutes(),
            eta.confidenceBandMinutes(),
            alreadyRated
        );
    }

    public FeedbackEntry submitFeedbackBySignedPass(
        String signedPass,
        int rating,
        String comment,
        String locale,
        String rateLimitKey
    ) {
        enforceRateLimit(rateLimitKey);
        if (rating < 1 || rating > 5) {
            throw new QmsException(HttpStatus.BAD_REQUEST, "INVALID_RATING", "Rating must be between 1 and 5");
        }
        VisitorPassRecord record = verifyAndLoadPass(signedPass);
        boolean duplicate = feedbackStore.stream()
            .anyMatch(f -> f.journeyPublicId().equals(record.journeyPublicId()));
        if (duplicate) {
            throw new QmsException(HttpStatus.CONFLICT, "FEEDBACK_ALREADY_SUBMITTED", "Feedback already submitted for this token");
        }
        String safeComment = comment == null ? "" : comment.trim();
        if (safeComment.length() > 500) {
            safeComment = safeComment.substring(0, 500);
        }
        FeedbackEntry entry = new FeedbackEntry(
            record.tenantId(),
            record.journeyPublicId(),
            rating,
            safeComment,
            locale == null || locale.isBlank() ? "en" : locale.trim().toLowerCase(),
            Instant.now()
        );
        feedbackStore.add(entry);
        while (feedbackStore.size() > 2000) {
            feedbackStore.remove(0);
        }
        if (postgresRepository != null && configService != null) {
            var sites = configService.listSites(entry.tenantId());
            if (!sites.isEmpty()) {
                postgresRepository.insertFeedback(
                    entry.tenantId(), sites.getFirst().id(), entry.journeyPublicId(),
                    entry.rating(), entry.comment(), entry.locale()
                );
            }
        }
        return entry;
    }

    /**
     * FR-VQ-004: Allows a virtual-queue visitor to delay their turn strictly ONCE (e.g. +3 queue slots).
     */
    public VisitorLiveStatus delayTokenOnceBySignedPass(String signedPass, int extraSlots, String rateLimitKey) {
        enforceRateLimit(rateLimitKey);
        VisitorPassRecord record = verifyAndLoadPass(signedPass);
        if (Boolean.TRUE.equals(leftQueue.get(record.journeyPublicId()))) {
            throw new QmsException(HttpStatus.CONFLICT, "TOKEN_ALREADY_LEFT_QUEUE", "Token has already left the queue");
        }
        if (delayedOnce.putIfAbsent(record.journeyPublicId(), Boolean.TRUE) != null) {
            throw new QmsException(HttpStatus.CONFLICT, "DELAY_ALREADY_USED", "One-time delay has already been used for this token");
        }
        int added = Math.max(1, Math.min(10, extraSlots));
        VisitorPassRecord updated = new VisitorPassRecord(
            record.tenantId(), record.journeyPublicId(), record.tokenNumber(), record.serviceName(),
            record.queueAhead() + added, record.activeCounters(), record.expiresAtUtc()
        );
        passRegistry.put(record.journeyPublicId().toString(), updated);
        return getLiveStatusBySignedPass(signedPass, rateLimitKey);
    }

    /**
     * FR-VQ-004: Allows a visitor to cleanly exit the virtual queue, freeing capacity immediately.
     */
    public Map<String, Object> leaveQueueBySignedPass(String signedPass, String rateLimitKey) {
        enforceRateLimit(rateLimitKey);
        VisitorPassRecord record = verifyAndLoadPass(signedPass);
        leftQueue.put(record.journeyPublicId(), Boolean.TRUE);
        return Map.of(
            "journeyPublicId", record.journeyPublicId(),
            "tokenNumber", record.tokenNumber(),
            "status", "LEFT_QUEUE"
        );
    }

    private VisitorPassRecord verifyAndLoadPass(String signedPass) {
        if (signedPass == null || !signedPass.contains(".")) {
            throw new QmsException(HttpStatus.UNAUTHORIZED, "INVALID_VISITOR_PASS", "Malformed signed visitor pass");
        }
        String[] parts = signedPass.split("\\.", 2);
        String expectedSig = hmacSha256(parts[0]);
        if (!MessageDigest.isEqual(
            expectedSig.getBytes(StandardCharsets.UTF_8),
            parts[1].getBytes(StandardCharsets.UTF_8)
        )) {
            throw new QmsException(HttpStatus.UNAUTHORIZED, "INVALID_VISITOR_PASS_SIGNATURE", "Visitor pass signature mismatch");
        }

        String decoded = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String[] fields = decoded.split("\\|");
        if (fields.length != 3) {
            throw new QmsException(HttpStatus.UNAUTHORIZED, "INVALID_VISITOR_PASS", "Corrupt visitor pass payload");
        }
        long expEpoch = Long.parseLong(fields[2]);
        if (Instant.now().getEpochSecond() > expEpoch) {
            throw new QmsException(HttpStatus.UNAUTHORIZED, "VISITOR_PASS_EXPIRED", "Visitor pass has expired");
        }
        VisitorPassRecord record = passRegistry.get(fields[1]);
        if (record == null) {
            throw new QmsException(HttpStatus.NOT_FOUND, "VISITOR_PASS_NOT_FOUND", "Token journey not found");
        }
        return record;
    }

    private void enforceRateLimit(String key) {
        String safeKey = key == null || key.isBlank() ? "anonymous" : key;
        long currentWindow = Instant.now().getEpochSecond() / RATE_WINDOW_SECONDS;
        RateBucket bucket = rateBuckets.compute(safeKey, (k, existing) ->
            existing == null || existing.windowEpochMinute != currentWindow
                ? new RateBucket(currentWindow)
                : existing
        );
        if (bucket.count.incrementAndGet() > MAX_REQUESTS_PER_WINDOW) {
            throw new QmsException(
                HttpStatus.TOO_MANY_REQUESTS,
                "PUBLIC_VISITOR_RATE_LIMIT",
                "Too many visitor status requests; please retry shortly"
            );
        }
    }

    private String hmacSha256(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingSecret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
