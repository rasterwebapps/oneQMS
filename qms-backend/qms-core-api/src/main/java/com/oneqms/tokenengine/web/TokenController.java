package com.oneqms.tokenengine.web;

import com.oneqms.securityregistry.MfaStepUpValidator;
import com.oneqms.shared.QmsException;
import com.oneqms.shared.TenantContext;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.TicketImageRenderer;
import com.oneqms.tokenengine.TokenModels.GlobalLookupSummary;
import com.oneqms.tokenengine.TokenModels.GlobalTokenPolicy;
import com.oneqms.tokenengine.TokenModels.NumberScope;
import com.oneqms.tokenengine.TokenModels.TokenJourneyView;
import com.oneqms.tokenengine.TokenModels.TokenRemarkView;
import com.oneqms.tokenengine.TokenOrchestrationService;
import com.oneqms.tokenengine.TokenOrchestrationService.IssueTokenCommand;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.GuardResult;
import com.oneqms.tokenengine.domain.GlobalTokenGuardService.ToggleExecutionMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Token Issuance, Cross-Area Global Check-In, Lookup & Global Policy REST API (FR-TKN, FR-GLB, DEC-03/05).
 * Every route explicitly declares @PreAuthorize (verified by AC-14 route scanner).
 */
@RestController
@RequestMapping("/api/v1")
public class TokenController {

    private final TokenOrchestrationService orchestrationService;
    private final TicketImageRenderer ticketImageRenderer;
    private final MfaStepUpValidator mfaStepUpValidator;
    private final TenantConfigService tenantConfigService;

    @org.springframework.beans.factory.annotation.Autowired
    public TokenController(
        TokenOrchestrationService orchestrationService,
        TicketImageRenderer ticketImageRenderer,
        @org.springframework.beans.factory.annotation.Autowired(required = false) MfaStepUpValidator mfaStepUpValidator,
        @org.springframework.beans.factory.annotation.Autowired(required = false) TenantConfigService tenantConfigService
    ) {
        this.orchestrationService = orchestrationService;
        this.ticketImageRenderer = ticketImageRenderer;
        this.mfaStepUpValidator = mfaStepUpValidator != null ? mfaStepUpValidator : new MfaStepUpValidator();
        this.tenantConfigService = tenantConfigService;
    }

    public record IssueTokenRequest(
        @NotEmpty List<UUID> serviceIds,
        Integer categoryWeight,
        Boolean checkedInAppointment,
        Boolean emergency,
        String preferredLanguage,
        String sourceChannel,
        String externalRef,
        NumberScope numberScope,
        Boolean roaming
    ) {}

    public record EnqueueAreaRequest(
        @NotNull UUID targetSiteId,
        @NotNull UUID targetServiceId,
        String enqueueSource
    ) {}

    public record AddRemarkRequest(
        @NotNull UUID servicePointId,
        @NotBlank String text
    ) {}

    public record UpdateGlobalPolicyRequest(
        Boolean enabled,
        @NotNull NumberScope uniquenessScope,
        @NotBlank String tokenPrefix,
        Boolean allowParallelQueues,
        Boolean allowMixedMode,
        ToggleExecutionMode executionMode,
        Boolean forceBreakGlass,
        @NotBlank String reason
    ) {}

    @PostMapping("/sites/{siteId}/tokens")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE') or hasAuthority('SCOPE_token:issue') or hasAuthority('SCOPE_token:issue:global')")
    public TokenJourneyView issueToken(
        @PathVariable UUID siteId,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestParam(value = "includeRenderedTicket", required = false) String includeRenderedTicket,
        @Valid @RequestBody IssueTokenRequest req,
        Authentication authentication
    ) {
        if (req.numberScope() == NumberScope.GLOBAL && authentication != null) {
            boolean allowedGlobal = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .anyMatch(a -> a.equals("SCOPE_token:issue:global")
                    || a.equals("ROLE_PLATFORM_ADMIN")
                    || a.equals("ROLE_TENANT_ADMIN")
                    || a.equals("ROLE_SITE_MANAGER")
                    || a.equals("ROLE_OPERATOR")
                    || a.equals("ROLE_DEVICE"));
            if (!allowedGlobal) {
                throw QmsException.forbidden(
                    "GLOBAL_TOKEN_SCOPE_REQUIRED",
                    "Issuing GLOBAL scope tokens requires SCOPE_token:issue:global (AC-19)"
                );
            }
        }
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return orchestrationService.issueToken(new IssueTokenCommand(
            TenantContext.requireTenantId(),
            siteId,
            req.serviceIds(),
            req.categoryWeight() != null ? req.categoryWeight() : 10,
            Boolean.TRUE.equals(req.checkedInAppointment()),
            Boolean.TRUE.equals(req.emergency()),
            req.preferredLanguage(),
            req.sourceChannel() != null ? req.sourceChannel() : "API",
            req.externalRef(),
            req.numberScope(),
            Boolean.TRUE.equals(req.roaming()),
            idempotencyKey,
            "html".equalsIgnoreCase(includeRenderedTicket),
            ctx.actorId(),
            ctx.clientId(),
            ctx.traceId()
        ));
    }

    @GetMapping("/tokens/{tokenId}")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','AUDITOR') or hasAuthority('SCOPE_token:read')")
    public TokenJourneyView getToken(@PathVariable UUID tokenId) {
        return orchestrationService.getToken(TenantContext.requireTenantId(), tokenId);
    }

    @GetMapping(value = "/tokens/{tokenId}/ticket.png", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE') or hasAuthority('SCOPE_token:read') or hasAuthority('SCOPE_token:issue')")
    public ResponseEntity<byte[]> getRenderedTicketPng(@PathVariable UUID tokenId) {
        TokenJourneyView view = orchestrationService.getToken(TenantContext.requireTenantId(), tokenId);
        return ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            .body(ticketImageRenderer.renderMonochromePng(view.printPayload()));
    }

    @GetMapping("/tokens/by-number/{tokenNumber}")
    @PreAuthorize("hasAuthority('SCOPE_token:read:global') or hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR')")
    public GlobalLookupSummary lookupByNumber(@PathVariable String tokenNumber) {
        return orchestrationService.lookupGlobalMinimal(TenantContext.requireTenantId(), tokenNumber);
    }

    @PostMapping("/tokens/{tokenId}/enqueue")
    @PreAuthorize("hasAuthority('SCOPE_token:route:global') or hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE')")
    public TokenJourneyView enqueueGlobalToken(
        @PathVariable UUID tokenId,
        @Valid @RequestBody EnqueueAreaRequest req
    ) {
        return orchestrationService.enqueueGlobalTokenInArea(
            TenantContext.requireTenantId(), tokenId, req.targetSiteId(), req.targetServiceId(), req.enqueueSource()
        );
    }

    @PostMapping("/tokens/{tokenId}/close")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenJourneyView closeGlobalToken(@PathVariable UUID tokenId) {
        return orchestrationService.closeGlobalToken(TenantContext.requireTenantId(), tokenId);
    }

    @PostMapping("/tokens/{tokenId}/remarks")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenRemarkView addRemark(
        @PathVariable UUID tokenId,
        @Valid @RequestBody AddRemarkRequest req
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        String operator = ctx.actedByExternalUserId() != null ? ctx.actedByExternalUserId() : ctx.actorId();
        return orchestrationService.addRemark(
            TenantContext.requireTenantId(), tokenId, req.servicePointId(), operator, req.text()
        );
    }

    @PatchMapping("/sites/{siteId}/global-token-policy")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER')")
    public GuardResult updateGlobalPolicy(
        @PathVariable UUID siteId,
        @Valid @RequestBody UpdateGlobalPolicyRequest req,
        Authentication authentication
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        long tenantId = TenantContext.requireTenantId();

        var roles = authentication.getAuthorities().stream()
            .map(a -> a.getAuthority().replace("ROLE_", ""))
            .collect(java.util.stream.Collectors.toSet());
        String primaryRole = roles.contains("PLATFORM_ADMIN") ? "PLATFORM_ADMIN"
            : roles.contains("TENANT_ADMIN") ? "TENANT_ADMIN"
            : roles.contains("SITE_MANAGER") ? "SITE_MANAGER"
            : "UNKNOWN";

        // FR-SEC-017: Verify real MFA step-up from JWT amr/acr claims (never hardcoded true)
        boolean mfaVerified = false;
        if (authentication instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwtAuth) {
            mfaVerified = mfaStepUpValidator.hasStrongMfa(jwtAuth.getToken());
        }

        // DEC-05: Check tenant Global Token entitlement from persistent config / license
        boolean tenantEntitled = tenantConfigService == null || tenantConfigService.isGlobalTokenEntitled(tenantId);

        return orchestrationService.updateGlobalTokenPolicy(
            tenantId,
            siteId,
            tenantEntitled,
            primaryRole,
            mfaVerified,
            new GlobalTokenPolicy(
                Boolean.TRUE.equals(req.enabled()), req.uniquenessScope(), req.tokenPrefix(),
                Boolean.TRUE.equals(req.allowParallelQueues()),
                req.allowMixedMode() == null || req.allowMixedMode()
            ),
            req.executionMode() != null ? req.executionMode() : ToggleExecutionMode.AUTO_SCHEDULE_IF_ACTIVE,
            Boolean.TRUE.equals(req.forceBreakGlass()),
            req.reason(),
            ctx.actorId(),
            ctx.traceId()
        );
    }
}
