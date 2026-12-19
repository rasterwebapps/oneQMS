package com.oneqms.appointment;

import com.oneqms.appointment.internal.AppointmentPostgresRepository;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.TokenModels.TokenJourneyView;
import com.oneqms.tokenengine.TokenOrchestrationService;
import com.oneqms.tokenengine.TokenOrchestrationService.IssueTokenCommand;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Host Appointment Projection & Configurable Punctuality Check-In Service (FR-APT-001..005, DEC-07).
 * Host system remains authoritative for slot booking; QMS handles idempotent check-in & priority routing.
 */
@Service
public class AppointmentService {

    public enum AppointmentStatus {
        BOOKED, CHECKED_IN, CANCELLED
    }

    public enum LateArrivalPolicy {
        CONVERT_TO_WALKIN, REJECT_LATE
    }

    public record PunctualityPolicy(
        int earlyCheckInMinutes,
        int lateGraceMinutes,
        LateArrivalPolicy lateArrivalPolicy
    ) {
        public static PunctualityPolicy balancedDefaults() {
            return new PunctualityPolicy(30, 15, LateArrivalPolicy.CONVERT_TO_WALKIN);
        }
    }

    public record AppointmentView(
        long id,
        UUID publicId,
        long tenantId,
        UUID sitePublicId,
        UUID servicePublicId,
        String externalRef,
        String externalResourceId,
        Instant slotStartUtc,
        Instant slotEndUtc,
        String preferredLanguage,
        AppointmentStatus status,
        UUID checkedInTokenPublicId
    ) {}

    public record CheckInResult(
        AppointmentView appointment,
        TokenJourneyView token,
        boolean receivedAppointmentPriority
    ) {}

    private final TokenOrchestrationService tokenService;
    private final AppointmentPostgresRepository postgresRepository;
    private final TenantConfigService configService;
    private final AtomicLong seq = new AtomicLong(1);
    private final Map<String, AppointmentView> byTenantAndRef = new ConcurrentHashMap<>();
    private final Map<UUID, AppointmentView> byPublicId = new ConcurrentHashMap<>();

    public AppointmentService(TokenOrchestrationService tokenService) {
        this(tokenService, null, null);
    }

    @Autowired
    public AppointmentService(
        TokenOrchestrationService tokenService,
        @Autowired(required = false) AppointmentPostgresRepository postgresRepository,
        @Autowired(required = false) TenantConfigService configService
    ) {
        this.tokenService = tokenService;
        this.postgresRepository = postgresRepository;
        this.configService = configService;
    }

    public AppointmentView upsertAppointment(
        long tenantId, UUID sitePublicId, UUID servicePublicId, String externalRef,
        String externalResourceId, Instant slotStartUtc, Instant slotEndUtc, String preferredLanguage
    ) {
        String key = tenantId + ":" + externalRef;
        AppointmentView existing = byTenantAndRef.get(key);
        UUID publicId = existing != null ? existing.publicId() : UUID.randomUUID();
        long id = existing != null ? existing.id() : seq.getAndIncrement();
        AppointmentStatus status = existing != null ? existing.status() : AppointmentStatus.BOOKED;

        AppointmentView view = new AppointmentView(
            id, publicId, tenantId, sitePublicId, servicePublicId, externalRef,
            externalResourceId, slotStartUtc, slotEndUtc,
            (preferredLanguage != null && !preferredLanguage.isBlank()) ? preferredLanguage : "en",
            status, existing != null ? existing.checkedInTokenPublicId() : null
        );
        byTenantAndRef.put(key, view);
        byPublicId.put(publicId, view);
        persistIfWired(view, null);
        return view;
    }

    public AppointmentView cancelAppointment(long tenantId, UUID appointmentPublicId) {
        AppointmentView existing = requireAppointment(tenantId, appointmentPublicId);
        AppointmentView cancelled = new AppointmentView(
            existing.id(), existing.publicId(), existing.tenantId(), existing.sitePublicId(),
            existing.servicePublicId(), existing.externalRef(), existing.externalResourceId(),
            existing.slotStartUtc(), existing.slotEndUtc(), existing.preferredLanguage(),
            AppointmentStatus.CANCELLED, existing.checkedInTokenPublicId()
        );
        byPublicId.put(appointmentPublicId, cancelled);
        byTenantAndRef.put(tenantId + ":" + cancelled.externalRef(), cancelled);
        persistIfWired(cancelled, null);
        return cancelled;
    }

    /**
     * Idempotent appointment check-in enforcing configurable punctuality rules (DEC-07).
     */
    public CheckInResult checkIn(
        long tenantId,
        String externalRef,
        PunctualityPolicy policy,
        Instant nowUtc,
        String actorId,
        String clientId,
        String traceId
    ) {
        AppointmentView apt = byTenantAndRef.get(tenantId + ":" + externalRef);
        if (apt == null && postgresRepository != null) {
            apt = postgresRepository.findByExternalRef(tenantId, externalRef)
                .map(this::fromRow)
                .orElse(null);
            if (apt != null) {
                byTenantAndRef.put(tenantId + ":" + apt.externalRef(), apt);
                byPublicId.put(apt.publicId(), apt);
            }
        }
        if (apt == null) {
            throw QmsException.notFound("APPOINTMENT_NOT_FOUND", "Appointment not found: " + externalRef);
        }
        if (apt.status() == AppointmentStatus.CANCELLED) {
            throw QmsException.conflict("APPOINTMENT_CANCELLED", "Cancelled appointment cannot check in");
        }
        // Idempotent duplicate check-in returns original token (FR-APT-002)
        if (apt.status() == AppointmentStatus.CHECKED_IN && apt.checkedInTokenPublicId() != null) {
            TokenJourneyView existingToken = tokenService.getToken(tenantId, apt.checkedInTokenPublicId());
            return new CheckInResult(apt, existingToken, true);
        }

        PunctualityPolicy effective = policy != null ? policy : PunctualityPolicy.balancedDefaults();
        Instant earliestAllowed = apt.slotStartUtc().minus(Duration.ofMinutes(effective.earlyCheckInMinutes()));
        Instant graceDeadline = apt.slotStartUtc().plus(Duration.ofMinutes(effective.lateGraceMinutes()));

        if (nowUtc.isBefore(earliestAllowed)) {
            throw QmsException.unprocessable(
                "CHECKIN_WINDOW_NOT_OPEN",
                "Check-in opens " + effective.earlyCheckInMinutes() + " minutes before scheduled slot"
            );
        }

        boolean withinGrace = !nowUtc.isAfter(graceDeadline);
        if (!withinGrace && effective.lateArrivalPolicy() == LateArrivalPolicy.REJECT_LATE) {
            throw QmsException.unprocessable("APPOINTMENT_LATE_REJECTED", "Arrival exceeded appointment grace window");
        }

        TokenJourneyView token = tokenService.issueToken(new IssueTokenCommand(
            tenantId, apt.sitePublicId(), List.of(apt.servicePublicId()),
            10, withinGrace, false, apt.preferredLanguage(),
            "APPOINTMENT", apt.externalRef(), null, false,
            "apt-checkin:" + apt.publicId(), false, actorId, clientId, traceId
        ));

        AppointmentView checkedIn = new AppointmentView(
            apt.id(), apt.publicId(), apt.tenantId(), apt.sitePublicId(), apt.servicePublicId(),
            apt.externalRef(), apt.externalResourceId(), apt.slotStartUtc(), apt.slotEndUtc(),
            apt.preferredLanguage(), AppointmentStatus.CHECKED_IN, token.publicId()
        );
        byPublicId.put(checkedIn.publicId(), checkedIn);
        byTenantAndRef.put(tenantId + ":" + checkedIn.externalRef(), checkedIn);
        persistIfWired(checkedIn, token.id());
        return new CheckInResult(checkedIn, token, withinGrace);
    }

    private void persistIfWired(AppointmentView view, Long checkedInJourneyId) {
        if (postgresRepository == null) {
            return;
        }
        long resolvedSiteId;
        long resolvedServiceId;
        if (configService != null) {
            var site = configService.requireSite(view.tenantId(), view.sitePublicId());
            var svc = configService.requireActiveService(view.tenantId(), site.id(), view.servicePublicId());
            resolvedSiteId = site.id();
            resolvedServiceId = svc.id();
        } else {
            return;
        }
        postgresRepository.upsertAppointment(
            view.tenantId(), view.publicId(), resolvedSiteId, resolvedServiceId,
            view.externalRef(), view.externalResourceId(),
            view.slotStartUtc(), view.slotEndUtc(), view.preferredLanguage(),
            view.status().name(), checkedInJourneyId
        );
    }

    private AppointmentView requireAppointment(long tenantId, UUID publicId) {
        AppointmentView apt = byPublicId.get(publicId);
        if (apt == null && postgresRepository != null) {
            apt = postgresRepository.findByPublicId(tenantId, publicId)
                .map(this::fromRow)
                .orElse(null);
            if (apt != null) {
                byPublicId.put(apt.publicId(), apt);
                byTenantAndRef.put(tenantId + ":" + apt.externalRef(), apt);
            }
        }
        if (apt == null || apt.tenantId() != tenantId) {
            throw QmsException.notFound("APPOINTMENT_NOT_FOUND", "Appointment not found");
        }
        return apt;
    }

    private AppointmentView fromRow(AppointmentPostgresRepository.AppointmentRow row) {
        AppointmentStatus status;
        try {
            status = AppointmentStatus.valueOf(row.status());
        } catch (IllegalArgumentException ignored) {
            status = AppointmentStatus.BOOKED;
        }
        return new AppointmentView(
            row.id(), row.publicId(), row.tenantId(), row.sitePublicId(), row.servicePublicId(),
            row.externalRef(), row.externalResourceId(), row.slotStartUtc(), row.slotEndUtc(),
            row.preferredLanguage(), status, row.checkedInTokenPublicId()
        );
    }
}
