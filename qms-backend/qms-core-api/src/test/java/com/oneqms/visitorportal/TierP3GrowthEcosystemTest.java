package com.oneqms.visitorportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.notification.NotificationConsentService;
import com.oneqms.notification.NotificationDispatcherService;
import com.oneqms.notification.internal.WebPushNotificationAdapter;
import com.oneqms.reportinganalytics.BiColdArchiveExporter;
import com.oneqms.routingpolicy.EtaPredictionService;
import com.oneqms.routingpolicy.StaffingForecastService;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.VisualJourneyDesignerService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TierP3GrowthEcosystemTest {

    @Test
    void rotatingQrValidatesLiveWindowAndRejectsExpiredCodes() {
        RotatingQrGuardService qr = new RotatingQrGuardService("qr-test-secret");
        Instant t0 = Instant.ofEpochSecond(1_766_000_000L);
        String code = qr.generateRotatingCode(1L, 10L, t0);

        qr.requireValidRotatingCode(1L, 10L, code, t0.plusSeconds(20));

        // 90 seconds later (3 steps away) must fail anti-abuse check
        assertThatThrownBy(() -> qr.requireValidRotatingCode(1L, 10L, code, t0.plusSeconds(90)))
            .isInstanceOf(QmsException.class)
            .extracting(e -> ((QmsException) e).getStatus())
            .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void visitorOneTimeDelayAndLeaveQueueEnforceStrictStateRules() {
        VisitorTokenPassService svc = new VisitorTokenPassService(new EtaPredictionService(), "pass-secret");
        var pass = svc.issueSignedPass(1L, UUID.randomUUID(), "V-101", "OPD", 3, 2, 3600);

        var delayed = svc.delayTokenOnceBySignedPass(pass.signedPass(), 4, "198.51.100.1");
        assertThat(delayed.queueAhead()).isEqualTo(7);

        // Second delay rejected with 409 CONFLICT
        assertThatThrownBy(() -> svc.delayTokenOnceBySignedPass(pass.signedPass(), 2, "198.51.100.1"))
            .isInstanceOf(QmsException.class)
            .extracting(e -> ((QmsException) e).getStatus())
            .isEqualTo(HttpStatus.CONFLICT);

        Map<String, Object> left = svc.leaveQueueBySignedPass(pass.signedPass(), "198.51.100.1");
        assertThat(left.get("status")).isEqualTo("LEFT_QUEUE");
    }

    @Test
    void edgeNumberLeaseAllocatesDisjointBlocksAndVisualJourneyRejectsCycles() {
        EdgeNumberLeaseService leases = new EdgeNumberLeaseService();
        LocalDate day = LocalDate.of(2026, 12, 18);
        var b1 = leases.allocateRange(1L, "edge-branch-1", day, 1000);
        var b2 = leases.allocateRange(1L, "edge-branch-2", day, 1000);
        assertThat(b1.rangeStart()).isEqualTo(1L);
        assertThat(b1.rangeEnd()).isEqualTo(1000L);
        assertThat(b2.rangeStart()).isEqualTo(1001L);
        assertThat(b2.rangeEnd()).isEqualTo(2000L);

        VisualJourneyDesignerService designer = new VisualJourneyDesignerService();
        var dag = designer.saveValidatedTemplate(
            1L, "OPD Standard", List.of("REG", "VITALS", "DOC"),
            List.of(
                new VisualJourneyDesignerService.JourneyEdge("REG", "VITALS", "ALWAYS"),
                new VisualJourneyDesignerService.JourneyEdge("VITALS", "DOC", "ALWAYS")
            )
        );
        assertThat(dag.orderedStages()).containsExactly("REG", "VITALS", "DOC");

        // Circular loop REG -> DOC -> REG must be rejected with 422
        assertThatThrownBy(() -> designer.saveValidatedTemplate(
            1L, "Broken Loop", List.of("REG", "DOC"),
            List.of(
                new VisualJourneyDesignerService.JourneyEdge("REG", "DOC", "ALWAYS"),
                new VisualJourneyDesignerService.JourneyEdge("DOC", "REG", "ALWAYS")
            )
        )).isInstanceOf(QmsException.class)
            .extracting(e -> ((QmsException) e).getStatus())
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void staffingForecastConsentOptOutWebPushAndBiColdArchiveWork() {
        StaffingForecastService forecast = new StaffingForecastService();
        var rec = forecast.forecastRequiredCounters(60, 240, 0.80);
        assertThat(rec.offeredTrafficErlangs()).isEqualTo(4.0);
        assertThat(rec.recommendedActiveCounters()).isGreaterThanOrEqualTo(5);

        NotificationConsentService consent = new NotificationConsentService();
        consent.recordOptOut(1L, "SMS", "+919876543210");
        assertThatThrownBy(() -> consent.requireConsent(1L, "SMS", "+919876543210"))
            .isInstanceOf(QmsException.class)
            .extracting(e -> ((QmsException) e).getStatus())
            .isEqualTo(HttpStatus.FORBIDDEN);

        NotificationDispatcherService dispatcher = new NotificationDispatcherService(List.of(new WebPushNotificationAdapter()));
        assertThat(dispatcher.dispatch("WEB_PUSH", "https://push.browser.local/sub/1", "TOKEN_NEAR", Map.of("locale", "ta")))
            .isEqualTo("WebPushNotificationAdapter");

        BiColdArchiveExporter exporter = new BiColdArchiveExporter();
        var archive = exporter.exportAnonymizedBatch(1L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 18), List.of(
            new BiColdArchiveExporter.AnonymizedJourneyRow(UUID.randomUUID().toString(), 1L, 1L, LocalDate.of(2026, 12, 18), "OPD", 320, 210, "COMPLETED")
        ));
        assertThat(archive.rowCount()).isEqualTo(1);
        assertThat(archive.sha256Hex()).hasSize(64);
        assertThat(new String(archive.ndjsonBytes(), StandardCharsets.UTF_8)).contains("\"serviceCode\":\"OPD\"");
    }
}
