package com.oneqms.securityregistry;

import com.oneqms.shared.QmsException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Per-client sliding-window API rate limiter (FR-SEC-009, FR-SEC-018).
 * Backed by Valkey atomic INCR+EXPIRE in distributed deployments, with thread-safe in-memory fallback.
 */
@Service
public class ClientRateLimiterService {

    public record RateLimitDecision(boolean allowed, int remaining, long retryAfterSeconds) {}

    private static final class LocalWindow {
        final long windowBucket;
        final AtomicInteger count = new AtomicInteger(0);

        LocalWindow(long windowBucket) {
            this.windowBucket = windowBucket;
        }
    }

    private final StringRedisTemplate valkeyTemplate;
    private final Map<String, LocalWindow> localBuckets = new ConcurrentHashMap<>();

    public ClientRateLimiterService() {
        this(null);
    }

    @Autowired
    public ClientRateLimiterService(@Autowired(required = false) StringRedisTemplate valkeyTemplate) {
        this.valkeyTemplate = valkeyTemplate;
    }

    public RateLimitDecision checkAndConsume(
        long tenantId, String clientKey, int limitPerWindow, int windowSeconds, Instant now
    ) {
        long bucket = now.getEpochSecond() / windowSeconds;
        long retryAfter = windowSeconds - (now.getEpochSecond() % windowSeconds);
        String key = "tenant:" + tenantId + ":ratelimit:" + clientKey + ":" + bucket;

        long count;
        if (valkeyTemplate != null) {
            Long incremented = valkeyTemplate.opsForValue().increment(key);
            count = incremented == null ? 1L : incremented;
            if (count == 1L) {
                valkeyTemplate.expire(key, Duration.ofSeconds(windowSeconds + 5L));
            }
        } else {
            String localKey = tenantId + ":" + clientKey;
            LocalWindow win = localBuckets.compute(localKey, (k, existing) ->
                existing == null || existing.windowBucket != bucket ? new LocalWindow(bucket) : existing
            );
            count = win.count.incrementAndGet();
        }

        boolean allowed = count <= limitPerWindow;
        int remaining = Math.max(0, (int) (limitPerWindow - count));
        return new RateLimitDecision(allowed, remaining, allowed ? 0 : retryAfter);
    }

    public void enforce(long tenantId, String clientKey, int limitPerWindow, int windowSeconds, Instant now) {
        RateLimitDecision decision = checkAndConsume(tenantId, clientKey, limitPerWindow, windowSeconds, now);
        if (!decision.allowed()) {
            throw new QmsException(
                HttpStatus.TOO_MANY_REQUESTS,
                "CLIENT_RATE_LIMIT_EXCEEDED",
                "Rate limit exceeded for client " + clientKey + "; retry after " + decision.retryAfterSeconds() + "s"
            );
        }
    }
}
