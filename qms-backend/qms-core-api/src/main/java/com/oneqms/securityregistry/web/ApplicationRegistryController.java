package com.oneqms.securityregistry.web;

import com.oneqms.securityregistry.ApplicationRegistryService;
import com.oneqms.securityregistry.ApplicationRegistryService.ApiClientView;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Set;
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
 * Application Registry REST API (FR-SEC-001..004, FR-SEC-015).
 * Every route explicitly declares @PreAuthorize (verified by AC-14 route scanner).
 */
@RestController
@RequestMapping("/api/v1/clients")
public class ApplicationRegistryController {

    private final ApplicationRegistryService registryService;

    public ApplicationRegistryController(ApplicationRegistryService registryService) {
        this.registryService = registryService;
    }

    public record RegisterClientRequest(
        @NotBlank String name,
        @NotBlank String ownerContact,
        @NotBlank String environment,
        @NotEmpty Set<String> requestedScopes
    ) {}

    public record RevokeClientRequest(@NotBlank String reason) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public ApiClientView register(@Valid @RequestBody RegisterClientRequest request) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return registryService.registerClient(
            TenantContext.requireTenantId(),
            request.name(),
            request.ownerContact(),
            request.environment(),
            request.requestedScopes(),
            ctx.actorId(),
            ctx.traceId()
        );
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','AUDITOR')")
    public List<ApiClientView> list() {
        return registryService.listByTenant(TenantContext.requireTenantId());
    }

    @PostMapping("/{publicId}/approve")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public ApiClientView approve(@PathVariable UUID publicId) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return registryService.approveClient(
            TenantContext.requireTenantId(),
            publicId,
            ctx.actorId(),
            ctx.traceId()
        );
    }

    @PostMapping("/{publicId}/revoke")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public ApiClientView revoke(@PathVariable UUID publicId, @Valid @RequestBody RevokeClientRequest request) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return registryService.revokeClient(
            TenantContext.requireTenantId(),
            publicId,
            ctx.actorId(),
            request.reason(),
            ctx.traceId()
        );
    }
}
