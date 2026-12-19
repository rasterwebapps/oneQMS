package com.oneqms.visitorportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.notification.NotificationDispatcherService;
import com.oneqms.notification.internal.SmsDltNotificationAdapter;
import com.oneqms.notification.internal.SmtpEmailNotificationAdapter;
import com.oneqms.notification.internal.WhatsAppNotificationAdapter;
import com.oneqms.routingpolicy.EtaPredictionService;
import com.oneqms.shared.QmsException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class Phase4GrowthModulesTest {

    @Test
    void smsDltAndWhatsAppDispatchThroughNotificationPortSpiWithPiiMasking() {
        NotificationDispatcherService dispatcher = new NotificationDispatcherService(List.of(
            new SmtpEmailNotificationAdapter(),
            new SmsDltNotificationAdapter(),
            new WhatsAppNotificationAdapter()
        ));

        assertThat(SmsDltNotificationAdapter.maskPhone("+919876543210")).isEqualTo("******3210");

        // Missing DLT IDs rejected
        assertThatThrownBy(() -> dispatcher.dispatch("SMS", "+919876543210", "TOKEN_NEAR", Map.of()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("DLT");

        String smsAdapter = dispatcher.dispatch("SMS", "+919876543210", "TOKEN_NEAR", Map.of(
            "dltEntityId", "1101555500000012345",
            "dltTemplateId", "1107169999999999999"
        ));
        assertThat(smsAdapter).isEqualTo("SmsDltNotificationAdapter");

        String waAdapter = dispatcher.dispatch("WHATSAPP", "+919876543210", "token_ready_en", Map.of("locale", "ta"));
        assertThat(waAdapter).isEqualTo("WhatsAppNotificationAdapter");
    }

    @Test
    void ewmaEtaPredictorHandlesNormalQueueAndColdStartSafely() {
        EtaPredictionService eta = new EtaPredictionService();
        EtaPredictionService.EtaEstimate estimate = eta.predictWaitTime(6, 2, List.of(180, 200, 220, 240, 210), 1.0);
        assertThat(estimate.estimatedWaitMinutes()).isBetween(10, 15);
        assertThat(estimate.confidenceBandMinutes()).isGreaterThanOrEqualTo(1);

        EtaPredictionService.EtaEstimate zeroQueue = eta.predictWaitTime(0, 3, List.of(), 1.0);
        assertThat(zeroQueue.estimatedWaitMinutes()).isZero();
    }

    @Test
    void signedVisitorPassVerifiesTamperingCapturesFeedbackOnceAndPreventsDuplicates() {
        EtaPredictionService eta = new EtaPredictionService();
        VisitorTokenPassService service = new VisitorTokenPassService(eta, "unit-test-secret-key");

        UUID journeyId = UUID.randomUUID();
        VisitorTokenPassService.IssuedVisitorPass issued = service.issueSignedPass(
            101L, journeyId, "G-042", "General OPD", 4, 2, 3600
        );

        VisitorTokenPassService.VisitorLiveStatus status = service.getLiveStatusBySignedPass(
            issued.signedPass(), "203.0.113.10"
        );
        assertThat(status.tokenNumber()).isEqualTo("G-042");
        assertThat(status.estimatedWaitMinutes()).isGreaterThan(0);
        assertThat(status.feedbackSubmitted()).isFalse();

        // Tampered pass rejected
        assertThatThrownBy(() -> service.getLiveStatusBySignedPass(issued.signedPass() + "tamper", "203.0.113.10"))
            .isInstanceOf(QmsException.class)
            .extracting(ex -> ((QmsException) ex).getStatus())
            .isEqualTo(HttpStatus.UNAUTHORIZED);

        // Submit 5-star feedback once
        VisitorTokenPassService.FeedbackEntry fb = service.submitFeedbackBySignedPass(
            issued.signedPass(), 5, "Fast service!", "ta", "203.0.113.10"
        );
        assertThat(fb.rating()).isEqualTo(5);

        // Second feedback submission returns 409 CONFLICT
        assertThatThrownBy(() -> service.submitFeedbackBySignedPass(
            issued.signedPass(), 4, "Duplicate", "ta", "203.0.113.10"
        ))
            .isInstanceOf(QmsException.class)
            .extracting(ex -> ((QmsException) ex).getStatus())
            .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void hybridEdgeDmCSyncBatchIsIdempotentAndRejectsChecksumMismatch() {
        EdgeSyncReconciliationService sync = new EdgeSyncReconciliationService();
        List<EdgeSyncReconciliationService.EdgeEventItem> events = List.of(
            new EdgeSyncReconciliationService.EdgeEventItem(UUID.randomUUID(), "TOKEN_ISSUED", Instant.now()),
            new EdgeSyncReconciliationService.EdgeEventItem(UUID.randomUUID(), "TOKEN_COMPLETED", Instant.now())
        );
        String validHash = EdgeSyncReconciliationService.computeEventsSha256("edge-branch-01", 1L, events);

        EdgeSyncReconciliationService.EdgeSyncReceipt first = sync.reconcileBatch(
            101L, "edge-branch-01", 1L, validHash, events
        );
        assertThat(first.status()).isEqualTo("ACCEPTED");
        assertThat(first.acceptedEvents()).isEqualTo(2);

        // Re-sending identical batch returns DUPLICATE idempotently
        EdgeSyncReconciliationService.EdgeSyncReceipt replay = sync.reconcileBatch(
            101L, "edge-branch-01", 1L, validHash, events
        );
        assertThat(replay.status()).isEqualTo("DUPLICATE");
        assertThat(replay.batchPublicId()).isEqualTo(first.batchPublicId());

        // Tampered hash rejected with 422
        assertThatThrownBy(() -> sync.reconcileBatch(
            101L, "edge-branch-01", 2L, "deadbeef", events
        ))
            .isInstanceOf(QmsException.class)
            .extracting(ex -> ((QmsException) ex).getStatus())
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    }
}
