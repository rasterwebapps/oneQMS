package com.oneqms.tenantconfig.web;

import com.oneqms.shared.TenantContext;
import com.oneqms.tenantconfig.ConfigModels.HardwareType;
import com.oneqms.tenantconfig.ConfigModels.ServicePointStatus;
import com.oneqms.tenantconfig.ConfigModels.ServicePointView;
import com.oneqms.tenantconfig.ConfigModels.ServiceView;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.ConfigModels.ZoneView;
import com.oneqms.tenantconfig.TenantConfigService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Site, Zone, Service & Counter configuration REST API (FR-CFG-001..008).
 * Every route declares @PreAuthorize (AC-14).
 */
@RestController
@RequestMapping("/api/v1")
public class TenantConfigController {

    private final TenantConfigService configService;

    public TenantConfigController(TenantConfigService configService) {
        this.configService = configService;
    }

    public record CreateSiteRequest(
        @NotBlank String code,
        @NotBlank String name,
        @NotBlank String ianaTimezone,
        LocalTime businessDayRolloverTime
    ) {}

    public record CreateZoneRequest(
        @NotBlank String code,
        String floorNo,
        @NotNull Map<String, String> namesI18n,
        boolean acceptsGlobalTokens
    ) {}

    public record CreateServiceRequest(
        Long parentServiceId,
        @NotBlank String code,
        @NotNull Map<String, String> namesI18n,
        @NotBlank String tokenPrefix,
        int slaWaitSec,
        int slaServiceSec,
        boolean internalHiddenOperator,
        boolean internalHiddenDisplay
    ) {}

    public record CreateServicePointRequest(
        Long zoneId,
        @NotBlank String code,
        @NotNull Map<String, String> displayNameI18n,
        @NotNull HardwareType hardwareType,
        @NotNull Set<Long> mappedServiceIds
    ) {}

    public record UpdateServicePointStatusRequest(
        @NotNull ServicePointStatus status,
        String breakReason
    ) {}

    @PostMapping("/sites")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN') or hasAuthority('SCOPE_config:admin')")
    public SiteView createSite(@Valid @RequestBody CreateSiteRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return configService.createSite(
            TenantContext.requireTenantId(), req.code(), req.name(),
            req.ianaTimezone(), req.businessDayRolloverTime(), ctx.actorId(), ctx.traceId()
        );
    }

    @GetMapping("/sites")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','AUDITOR') or hasAuthority('SCOPE_token:read')")
    public List<SiteView> listSites() {
        return configService.listSites(TenantContext.requireTenantId());
    }

    @PostMapping("/sites/{siteId}/zones")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_config:admin')")
    public ZoneView createZone(@PathVariable UUID siteId, @Valid @RequestBody CreateZoneRequest req) {
        return configService.createZone(
            TenantContext.requireTenantId(), siteId, req.code(), req.floorNo(),
            req.namesI18n(), req.acceptsGlobalTokens()
        );
    }

    @GetMapping("/sites/{siteId}/zones")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','AUDITOR') or hasAuthority('SCOPE_token:read')")
    public List<ZoneView> listZones(@PathVariable UUID siteId) {
        return configService.listZones(TenantContext.requireTenantId(), siteId);
    }

    @PostMapping("/sites/{siteId}/services")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_config:admin')")
    public ServiceView createService(@PathVariable UUID siteId, @Valid @RequestBody CreateServiceRequest req) {
        return configService.createService(
            TenantContext.requireTenantId(), siteId, req.parentServiceId(), req.code(),
            req.namesI18n(), req.tokenPrefix(), req.slaWaitSec(), req.slaServiceSec(),
            req.internalHiddenOperator(), req.internalHiddenDisplay()
        );
    }

    @GetMapping("/sites/{siteId}/services")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE') or hasAuthority('SCOPE_token:issue') or hasAuthority('SCOPE_token:read')")
    public List<ServiceView> listServices(@PathVariable UUID siteId) {
        return configService.listServices(TenantContext.requireTenantId(), siteId);
    }

    @PostMapping("/sites/{siteId}/service-points")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_config:admin')")
    public ServicePointView createServicePoint(@PathVariable UUID siteId, @Valid @RequestBody CreateServicePointRequest req) {
        return configService.createServicePoint(
            TenantContext.requireTenantId(), siteId, req.zoneId(), req.code(),
            req.displayNameI18n(), req.hardwareType(), req.mappedServiceIds()
        );
    }

    @GetMapping("/sites/{siteId}/service-points")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','AUDITOR') or hasAuthority('SCOPE_token:read')")
    public List<ServicePointView> listServicePoints(@PathVariable UUID siteId) {
        return configService.listServicePoints(TenantContext.requireTenantId(), siteId);
    }

    @PatchMapping("/service-points/{servicePointId}/status")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public ServicePointView updateServicePointStatus(
        @PathVariable UUID servicePointId,
        @Valid @RequestBody UpdateServicePointStatusRequest req
    ) {
        return configService.updateServicePointStatus(
            TenantContext.requireTenantId(), servicePointId, req.status(), req.breakReason()
        );
    }
}
