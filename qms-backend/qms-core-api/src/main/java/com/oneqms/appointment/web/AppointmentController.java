package com.oneqms.appointment.web;

import com.oneqms.appointment.AppointmentService;
import com.oneqms.appointment.AppointmentService.AppointmentView;
import com.oneqms.appointment.AppointmentService.CheckInResult;
import com.oneqms.appointment.AppointmentService.PunctualityPolicy;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Appointment Projection & Idempotent Check-In REST API (FR-APT-001..005).
 */
@RestController
@RequestMapping("/api/v1")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    public record UpsertAppointmentRequest(
        @NotNull UUID siteId,
        @NotNull UUID serviceId,
        @NotBlank String externalRef,
        String externalResourceId,
        @NotNull Instant slotStartUtc,
        @NotNull Instant slotEndUtc,
        String preferredLanguage
    ) {}

    public record CheckInAppointmentRequest(@NotBlank String externalRef) {}

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCOPE_appointment:write') or hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public AppointmentView upsert(@Valid @RequestBody UpsertAppointmentRequest req) {
        return appointmentService.upsertAppointment(
            TenantContext.requireTenantId(), req.siteId(), req.serviceId(), req.externalRef(),
            req.externalResourceId(), req.slotStartUtc(), req.slotEndUtc(), req.preferredLanguage()
        );
    }

    @DeleteMapping("/appointments/{appointmentId}")
    @PreAuthorize("hasAuthority('SCOPE_appointment:write') or hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public AppointmentView cancel(@PathVariable UUID appointmentId) {
        return appointmentService.cancelAppointment(TenantContext.requireTenantId(), appointmentId);
    }

    @PostMapping("/sites/{siteId}/appointments/checkin")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE') or hasAuthority('SCOPE_token:issue') or hasAuthority('SCOPE_appointment:write')")
    public CheckInResult checkIn(@PathVariable UUID siteId, @Valid @RequestBody CheckInAppointmentRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return appointmentService.checkIn(
            TenantContext.requireTenantId(), req.externalRef(), PunctualityPolicy.balancedDefaults(),
            Instant.now(), ctx.actorId(), ctx.clientId(), ctx.traceId()
        );
    }
}
