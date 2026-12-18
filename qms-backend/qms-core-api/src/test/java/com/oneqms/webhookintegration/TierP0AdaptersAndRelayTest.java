package com.oneqms.webhookintegration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.oneqms.audiotts.internal.OfflinePiperIndicAudioAdapter;
import com.oneqms.notification.internal.SmtpEmailNotificationAdapter;
import com.oneqms.shared.QmsException;
import com.oneqms.tokenengine.internal.OutboxRelayService;
import com.oneqms.webhookintegration.internal.WebhookDeliveryWorker;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class TierP0AdaptersAndRelayTest {

    @Test
    void webhookDeliveryWorkerSignsPayloadHandlesBackoffDlqAndBlocksSsrf() {
        WebhookSecurityValidator validator = new WebhookSecurityValidator();
        AtomicReference<Map<String, String>> capturedHeaders = new AtomicReference<>();

        WebhookDeliveryWorker okWorker = new WebhookDeliveryWorker(validator, null, (url, headers, body) -> {
            capturedHeaders.set(headers);
            return 202;
        });

        Instant now = Instant.now();
        WebhookDeliveryWorker.DeliveryOutcome delivered = okWorker.deliverAttempt(
            1L, 10L, UUID.randomUUID(), "TOKEN_CALLED", "https://hmis.example.org/hooks/qms",
            "super-secret-key", false, Set.of(), "{\"token\":\"G-042\"}", 1, now
        );
        assertThat(delivered.status()).isEqualTo("DELIVERED");
        assertThat(delivered.httpStatus()).isEqualTo(202);
        assertThat(capturedHeaders.get()).containsKey("X-QMS-Signature").containsKey("X-QMS-Timestamp");

        // Failure triggers exponential backoff -> RETRYING, then DLQ at MAX_ATTEMPTS
        WebhookDeliveryWorker failingWorker = new WebhookDeliveryWorker(validator, null, (url, headers, body) -> 503);
        WebhookDeliveryWorker.DeliveryOutcome retrying = failingWorker.deliverAttempt(
            1L, 10L, UUID.randomUUID(), "TOKEN_CALLED", "https://hmis.example.org/hooks/qms",
            "super-secret-key", false, Set.of(), "{}", 2, now
        );
        assertThat(retrying.status()).isEqualTo("RETRYING");
        assertThat(retrying.nextRetryAt()).isEqualTo(now.plusSeconds(60));

        WebhookDeliveryWorker.DeliveryOutcome dlq = failingWorker.deliverAttempt(
            1L, 10L, UUID.randomUUID(), "TOKEN_CALLED", "https://hmis.example.org/hooks/qms",
            "super-secret-key", false, Set.of(), "{}", WebhookDeliveryWorker.MAX_ATTEMPTS, now
        );
        assertThat(dlq.status()).isEqualTo("DLQ");
        assertThat(dlq.nextRetryAt()).isNull();

        // SSRF loopback blocked
        assertThatThrownBy(() -> okWorker.deliverAttempt(
            1L, 10L, UUID.randomUUID(), "TOKEN_CALLED", "http://127.0.0.1:8080/internal",
            "super-secret-key", false, Set.of(), "{}", 1, now
        )).isInstanceOf(QmsException.class);
    }

    @Test
    void smtpAdapterInvokesJavaMailSenderAndTtsAdapterFallsBackSafely() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SmtpEmailNotificationAdapter smtp = new SmtpEmailNotificationAdapter(mailSender, "alerts@oneqms.local", true);
        smtp.send("EMAIL", "manager@hospital.org", "SLA_BREACH", Map.of("service", "OPD"));
        verify(mailSender).send(any(SimpleMailMessage.class));

        // Unreachable sidecar gracefully falls back without crashing live queue calls
        OfflinePiperIndicAudioAdapter tts = new OfflinePiperIndicAudioAdapter("http://127.0.0.1:1", true);
        byte[] clip = tts.synthesizeNormalizedMp3("ta", "ta-in-v1", "Token G-042, Counter 2");
        assertThat(clip).isNotEmpty();

        // Outbox relay DB-only fallback succeeds when Valkey is not configured
        OutboxRelayService relay = new OutboxRelayService(null, null);
        assertThat(relay.publishSingle(new OutboxRelayService.PendingOutboxRow(
            1L, 10L, "TOKEN_CALLED", "tenant:10:site:1:display", "{\"token\":\"G-042\"}"
        ))).isTrue();
    }
}
