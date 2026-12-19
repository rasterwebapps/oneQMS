package com.oneqms.webhookintegration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Verifies AC-09, AC-15 (HMAC-SHA256 + 5-min anti-replay), and INT-WH-004 (SSRF blocking + DM-B LAN allow-list).
 */
class WebhookSecurityAndSsrfTest {

    private final WebhookSecurityValidator validator = new WebhookSecurityValidator();
    private final WebhookSubscriptionService service = new WebhookSubscriptionService(validator);

    @Test
    void verifiesHmacSignatureAndRejectsTamperedOrReplayedPayloads() {
        Instant now = Instant.parse("2026-12-18T10:00:00Z");
        String secret = "whsec_test_991122";
        String body = "{\"event\":\"token.called\",\"token\":\"G-042\"}";

        String sig = validator.signPayload(secret, now, body);
        assertThat(validator.verifySignature(secret, now, sig, body, now.plusSeconds(60))).isTrue();

        // Tampered body fails verification
        assertThat(validator.verifySignature(secret, now, sig, body + " ", now.plusSeconds(60))).isFalse();

        // Expired / replayed > 5 minutes (301s) rejected (AC-15)
        assertThat(validator.verifySignature(secret, now, sig, body, now.plusSeconds(301))).isFalse();
    }

    @Test
    void blocksSsrfPrivateAndMetadataUrlsByDefaultButPermitsExplicitDmBLanAllowList() {
        // Cloud metadata endpoint 169.254.169.254 MUST be blocked!
        assertThatThrownBy(() -> service.createSubscription(
            1L, "https://169.254.169.254/latest/meta-data", Set.of("token.called"), "sec", false, Set.of()
        ))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("WEBHOOK_SSRF_BLOCKED"));

        // Private hospital LAN IP blocked when allowLanDmB=false
        assertThatThrownBy(() -> service.createSubscription(
            1L, "https://192.168.10.50/hmis/webhook", Set.of("token.called"), "sec", false, Set.of()
        ))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("WEBHOOK_SSRF_BLOCKED"));

        // Explicitly allow-listed DM-B in-LAN HMIS succeeds (INT-WH-004)
        var sub = service.createSubscription(
            1L, "http://192.168.10.50:8080/hmis/webhook", Set.of("token.called"),
            "hmis-secret", true, Set.of("192.168.10.50")
        );
        var delivery = service.buildSignedDelivery(1L, sub.publicId(), UUID.randomUUID(), "{\"ok\":true}", Instant.now());
        assertThat(delivery.signatureHeader()).startsWith("v1=");
    }
}
