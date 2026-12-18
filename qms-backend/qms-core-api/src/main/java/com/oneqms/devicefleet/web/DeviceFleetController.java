package com.oneqms.devicefleet.web;

import com.oneqms.devicefleet.DeviceFleetService;
import com.oneqms.devicefleet.DeviceFleetService.DeviceType;
import com.oneqms.devicefleet.DeviceFleetService.DeviceView;
import com.oneqms.devicefleet.DeviceFleetService.ProvisioningMode;
import com.oneqms.devicefleet.DeviceFleetService.TelemetryAlert;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Device Fleet Pairing, Embedded SoC Pre-Provisioning & Printer Fault Telemetry API (FR-DEV-001..002, AC-20).
 */
@RestController
@RequestMapping("/api/v1")
public class DeviceFleetController {

    private final DeviceFleetService deviceService;

    public DeviceFleetController(DeviceFleetService deviceService) {
        this.deviceService = deviceService;
    }

    public record RegisterDeviceRequest(
        @NotNull UUID siteId,
        UUID displayUnitId,
        @NotNull DeviceType deviceType,
        ProvisioningMode provisioningMode,
        @NotBlank String name
    ) {}

    public record PairDeviceRequest(@NotBlank String pairingCode) {}

    public record TelemetryRequest(
        @NotBlank String eventCode,
        Map<String, Object> details
    ) {}

    public record RevokeDeviceRequest(@NotBlank String reason) {}

    @PostMapping("/devices")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public DeviceView register(@Valid @RequestBody RegisterDeviceRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return deviceService.registerDevice(
            TenantContext.requireTenantId(), req.siteId(), req.displayUnitId(),
            req.deviceType(), req.provisioningMode(), req.name(), ctx.actorId(), ctx.traceId()
        );
    }

    @PostMapping("/devices/{deviceId}/pair")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public DeviceView pair(@PathVariable UUID deviceId, @Valid @RequestBody PairDeviceRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return deviceService.approvePairing(
            TenantContext.requireTenantId(), deviceId, req.pairingCode(), ctx.actorId(), ctx.traceId()
        );
    }

    @PostMapping("/devices/{deviceId}/telemetry")
    @PreAuthorize("hasRole('DEVICE') or hasAuthority('SCOPE_device:telemetry') or hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public TelemetryAlert ingestTelemetry(@PathVariable UUID deviceId, @Valid @RequestBody TelemetryRequest req) {
        return deviceService.recordTelemetry(
            TenantContext.requireTenantId(), deviceId, req.eventCode(), req.details()
        );
    }

    @GetMapping("/devices/alerts")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public List<TelemetryAlert> listAlerts() {
        return deviceService.activeAlertsForTenant(TenantContext.requireTenantId());
    }

    @PostMapping("/devices/{deviceId}/revoke")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public DeviceView revoke(@PathVariable UUID deviceId, @Valid @RequestBody RevokeDeviceRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return deviceService.revokeDevice(
            TenantContext.requireTenantId(), deviceId, ctx.actorId(), req.reason(), ctx.traceId()
        );
    }
}
