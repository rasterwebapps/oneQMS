package com.oneqms.visitorportal;

import com.oneqms.shared.QmsException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Time-stepped Rotating QR Anti-Abuse Guard (FR-VQ-001..004).
 * Kiosk/Display QR codes rotate every 30s so remote users cannot share static QR photos to spam queues.
 */
@Service
public class RotatingQrGuardService {

    public static final long STEP_SECONDS = 30L;

    private final byte[] qrSecret;

    @Autowired
    public RotatingQrGuardService(
        @Value("${oneqms.visitor.qr-rotating-secret:dev-only-rotating-qr-hmac-secret}") String secret
    ) {
        this.qrSecret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String generateRotatingCode(long tenantId, long siteId, Instant nowUtc) {
        long step = nowUtc.getEpochSecond() / STEP_SECONDS;
        return computeStepCode(tenantId, siteId, step);
    }

    public boolean isValidRotatingCode(long tenantId, long siteId, String providedCode, Instant nowUtc) {
        if (providedCode == null || providedCode.isBlank()) {
            return false;
        }
        long currentStep = nowUtc.getEpochSecond() / STEP_SECONDS;
        // Allow current step +/- 1 step for minor clock skew / scan latency
        for (long delta = -1; delta <= 1; delta++) {
            String expected = computeStepCode(tenantId, siteId, currentStep + delta);
            if (MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedCode.getBytes(StandardCharsets.UTF_8)
            )) {
                return true;
            }
        }
        return false;
    }

    public void requireValidRotatingCode(long tenantId, long siteId, String providedCode, Instant nowUtc) {
        if (!isValidRotatingCode(tenantId, siteId, providedCode, nowUtc)) {
            throw new QmsException(
                HttpStatus.FORBIDDEN,
                "ROTATING_QR_EXPIRED_OR_INVALID",
                "QR code has expired or is invalid — please scan the live kiosk/display QR"
            );
        }
    }

    private String computeStepCode(long tenantId, long siteId, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(qrSecret, "HmacSHA256"));
            String input = tenantId + ":" + siteId + ":" + step;
            byte[] digest = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }
}
