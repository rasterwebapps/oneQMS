package com.oneqms.licensing.web;

import com.oneqms.licensing.LicenseEnforcementService;
import com.oneqms.licensing.LicenseEnforcementService.LicenseStatusView;
import com.oneqms.licensing.LicensePayload;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-Provider License Status & Entitlement Loading API (DEC-02, GAP-05).
 */
@RestController
@RequestMapping("/api/v1/admin/license")
public class LicenseController {

    private final LicenseEnforcementService licenseService;

    public LicenseController(LicenseEnforcementService licenseService) {
        this.licenseService = licenseService;
    }

    public record LoadLicenseRequest(
        UUID tenantPublicId,
        @Min(1) int maxSites,
        @Min(1) int maxActiveServicePoints,
        Set<String> enabledFeatures,
        @NotNull Instant validUntil,
        @Min(0) int graceDays
    ) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','AUDITOR') or hasAuthority('SCOPE_config:admin')")
    public LicenseStatusView status() {
        return licenseService.getLicenseStatus(TenantContext.requireTenantId());
    }

    @PostMapping
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public LicenseStatusView registerLicense(@Valid @RequestBody LoadLicenseRequest req) {
        LicensePayload payload = new LicensePayload(
            req.tenantPublicId() != null ? req.tenantPublicId() : UUID.randomUUID(),
            req.maxSites(),
            req.maxActiveServicePoints(),
            req.enabledFeatures() != null ? Set.copyOf(req.enabledFeatures()) : Set.of("GLOBAL_TOKEN", "NEURAL_TTS"),
            req.validUntil(),
            req.graceDays()
        );
        return licenseService.registerTenantLicense(TenantContext.requireTenantId(), payload);
    }
}
