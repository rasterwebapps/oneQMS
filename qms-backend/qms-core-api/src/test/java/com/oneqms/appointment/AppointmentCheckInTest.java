package com.oneqms.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.appointment.AppointmentService.PunctualityPolicy;
import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.TokenOrchestrationService;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AppointmentCheckInTest {

    @Test
    void enforcesPunctualityWindowsIdempotentCheckInAndLateConversionToWalkIn() {
        var audit = new AuditLedgerService();
        var config = new TenantConfigService(audit);
        var tokens = new TokenOrchestrationService(config, audit);
        var appointments = new AppointmentService(tokens);

        var site = config.createSite(1L, "HOSP", "Hospital", "Asia/Kolkata", LocalTime.MIDNIGHT, "admin", "t0");
        var opd = config.createService(1L, site.publicId(), null, "OPD", Map.of("en", "OPD"), "O", 900, 600, false, false);

        Instant slotStart = Instant.parse("2026-12-18T10:00:00Z");
        Instant slotEnd = slotStart.plus(15, ChronoUnit.MINUTES);
        var defaults = PunctualityPolicy.balancedDefaults(); // 30m early, 15m late

        appointments.upsertAppointment(1L, site.publicId(), opd.publicId(), "APT-ON-TIME", "DR-1", slotStart, slotEnd, "ta");
        appointments.upsertAppointment(1L, site.publicId(), opd.publicId(), "APT-LATE", "DR-1", slotStart, slotEnd, "en");

        // 1. Too early (45 min before slot) -> 422 CHECKIN_WINDOW_NOT_OPEN
        assertThatThrownBy(() -> appointments.checkIn(1L, "APT-ON-TIME", defaults, slotStart.minus(45, ChronoUnit.MINUTES), "k1", "k1", "t1"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("CHECKIN_WINDOW_NOT_OPEN"));

        // 2. On time (10 min before slot) -> appointment priority granted + idempotent duplicate check-in
        var first = appointments.checkIn(1L, "APT-ON-TIME", defaults, slotStart.minus(10, ChronoUnit.MINUTES), "k1", "k1", "t2");
        assertThat(first.receivedAppointmentPriority()).isTrue();
        assertThat(first.token().stages().get(0).priorityScore()).isEqualTo(40); // 10 base + 30 appointment bonus

        var dup = appointments.checkIn(1L, "APT-ON-TIME", defaults, slotStart.minus(5, ChronoUnit.MINUTES), "k1", "k1", "t3");
        assertThat(dup.token().publicId()).isEqualTo(first.token().publicId());

        // 3. Late arrival (25 min past slot > 15m grace) -> converts to walk-in (DEC-07)
        var late = appointments.checkIn(1L, "APT-LATE", defaults, slotStart.plus(25, ChronoUnit.MINUTES), "k1", "k1", "t4");
        assertThat(late.receivedAppointmentPriority()).isFalse();
        assertThat(late.token().stages().get(0).priorityScore()).isEqualTo(10); // walk-in weight only
    }
}
