package com.oneqms.displaysignage.web;

import com.oneqms.displaysignage.DisplayManagementService;
import com.oneqms.displaysignage.DisplayModels.CounterSection;
import com.oneqms.displaysignage.DisplayModels.DisplayLanguageRequestView;
import com.oneqms.displaysignage.DisplayModels.DisplayUnitView;
import com.oneqms.displaysignage.DisplayModels.LayoutPreset;
import com.oneqms.displaysignage.DisplayModels.Orientation;
import com.oneqms.displaysignage.DisplayModels.ProtocolProfile;
import com.oneqms.displaysignage.DisplayModels.SplitRatio;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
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
 * Per-TDU Layout, Multi-Section Counter Mapping, Synced Language Config & Approval Workflow API.
 * Strictly RBAC-enforced: TENANT_ADMIN/SITE_MANAGER configure TDUs; OPERATOR submits 1-click requests.
 */
@RestController
@RequestMapping("/api/v1")
public class DisplayController {

    private final DisplayManagementService displayService;

    public DisplayController(DisplayManagementService displayService) {
        this.displayService = displayService;
    }

    public record CreateDisplayRequest(
        @NotBlank String code,
        @NotBlank String name,
        LayoutPreset layoutPreset,
        SplitRatio splitRatio,
        Orientation orientation,
        ProtocolProfile protocolProfile,
        List<String> syncedLanguages,
        Integer rowsPerPage,
        Integer paginationSeconds,
        List<CounterSection> sections,
        Map<String, String> tickerTextI18n
    ) {}

    public record UpdateLanguagesRequest(
        @NotEmpty List<String> languages,
        @NotBlank String reason
    ) {}

    public record LanguageRequestReview(String note) {}

    @PostMapping("/sites/{siteId}/displays")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_config:admin')")
    public DisplayUnitView createDisplay(@PathVariable UUID siteId, @Valid @RequestBody CreateDisplayRequest req) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return displayService.createDisplay(
            TenantContext.requireTenantId(), siteId, req.code(), req.name(),
            req.layoutPreset(), req.splitRatio(), req.orientation(), req.protocolProfile(),
            req.syncedLanguages(),
            req.rowsPerPage() != null ? req.rowsPerPage() : 8,
            req.paginationSeconds() != null ? req.paginationSeconds() : 8,
            req.sections(), req.tickerTextI18n(), ctx.actorId(), ctx.traceId()
        );
    }

    @GetMapping("/sites/{siteId}/displays")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE') or hasAuthority('SCOPE_display:subscribe')")
    public List<DisplayUnitView> listDisplays(@PathVariable UUID siteId) {
        return displayService.listDisplaysForSite(TenantContext.requireTenantId(), siteId);
    }

    @GetMapping("/displays/{displayId}/snapshot")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE') or hasAuthority('SCOPE_display:subscribe')")
    public DisplayUnitView getSnapshot(@PathVariable UUID displayId) {
        return displayService.requireDisplay(TenantContext.requireTenantId(), displayId);
    }

    @PatchMapping("/displays/{displayId}/languages")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_config:admin')")
    public DisplayUnitView updateLanguagesDirect(
        @PathVariable UUID displayId,
        @Valid @RequestBody UpdateLanguagesRequest req
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return displayService.updateDisplayLanguagesDirect(
            TenantContext.requireTenantId(), displayId, req.languages(),
            ctx.actorId(), req.reason(), ctx.traceId()
        );
    }

    @GetMapping("/displays/language-requests")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR')")
    public List<DisplayLanguageRequestView> listPendingLanguageRequests() {
        return displayService.listPendingLanguageRequests(TenantContext.requireTenantId());
    }

    @PostMapping("/displays/{displayId}/language-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR')")
    public DisplayLanguageRequestView submitLanguageRequest(
        @PathVariable UUID displayId,
        @Valid @RequestBody UpdateLanguagesRequest req
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return displayService.submitLanguageChangeRequest(
            TenantContext.requireTenantId(), displayId, req.languages(),
            req.reason(), ctx.actorId(), ctx.traceId()
        );
    }

    @PostMapping("/displays/language-requests/{requestId}/approve")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public DisplayLanguageRequestView approveLanguageRequest(
        @PathVariable UUID requestId,
        @RequestBody(required = false) LanguageRequestReview review
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return displayService.reviewLanguageChangeRequest(
            TenantContext.requireTenantId(), requestId, true,
            review != null ? review.note() : "Approved", ctx.actorId(), ctx.traceId()
        );
    }

    @PostMapping("/displays/language-requests/{requestId}/reject")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public DisplayLanguageRequestView rejectLanguageRequest(
        @PathVariable UUID requestId,
        @RequestBody(required = false) LanguageRequestReview review
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return displayService.reviewLanguageChangeRequest(
            TenantContext.requireTenantId(), requestId, false,
            review != null ? review.note() : "Rejected", ctx.actorId(), ctx.traceId()
        );
    }
}
