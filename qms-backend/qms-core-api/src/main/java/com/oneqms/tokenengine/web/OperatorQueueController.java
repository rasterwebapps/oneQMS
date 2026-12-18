package com.oneqms.tokenengine.web;

import com.oneqms.shared.TenantContext;
import com.oneqms.tokenengine.TokenModels.FloorCounterStatusView;
import com.oneqms.tokenengine.TokenModels.TokenJourneyView;
import com.oneqms.tokenengine.TokenModels.TokenStageView;
import com.oneqms.tokenengine.TokenOrchestrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operator & Headless Host Proxy Queue Operations API (FR-OPR, FR-QE, DEC-03, GAP-01, GAP-02).
 * Every route explicitly declares @PreAuthorize (verified by AC-14 route scanner).
 */
@RestController
@RequestMapping("/api/v1")
public class OperatorQueueController {

    private final TokenOrchestrationService orchestrationService;

    public OperatorQueueController(TokenOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    public record CallNextRequest(
        Boolean completeCurrent,
        String overrideLanguage
    ) {}

    public record ForwardBackRequest(
        @NotNull UUID targetServiceId
    ) {}

    @PostMapping("/service-points/{servicePointId}/call-next")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public ResponseEntity<TokenStageView> callNext(
        @PathVariable UUID servicePointId,
        @RequestBody(required = false) CallNextRequest req
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        boolean completeCurrent = req != null && Boolean.TRUE.equals(req.completeCurrent());
        String overrideLang = req != null ? req.overrideLanguage() : null;

        return orchestrationService.callNext(
            TenantContext.requireTenantId(),
            servicePointId,
            completeCurrent,
            overrideLang,
            ctx.actorId(),
            ctx.actedByExternalUserId(),
            ctx.traceId()
        ).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    public record RecallRequest(
        String overrideLanguage
    ) {}

    @PostMapping("/stages/{stageId}/recall")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView recallStage(
        @PathVariable UUID stageId,
        @RequestBody(required = false) RecallRequest req
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return orchestrationService.recallStage(
            TenantContext.requireTenantId(), stageId,
            req != null ? req.overrideLanguage() : null,
            ctx.actorId(), ctx.actedByExternalUserId(), ctx.traceId()
        );
    }

    @PostMapping("/stages/{stageId}/hold")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView holdStage(@PathVariable UUID stageId) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return orchestrationService.holdStage(TenantContext.requireTenantId(), stageId, ctx.actorId(), ctx.traceId());
    }

    @PostMapping("/stages/{stageId}/no-show")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView noShowStage(@PathVariable UUID stageId) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return orchestrationService.markNoShowStage(TenantContext.requireTenantId(), stageId, ctx.actorId(), ctx.traceId());
    }

    @PostMapping("/stages/{stageId}/start")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView startServing(@PathVariable UUID stageId) {
        return orchestrationService.startServing(TenantContext.requireTenantId(), stageId);
    }

    @PostMapping("/stages/{stageId}/complete")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenJourneyView completeStage(@PathVariable UUID stageId) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        return orchestrationService.completeStage(
            TenantContext.requireTenantId(), stageId, ctx.actorId(), ctx.actedByExternalUserId(), ctx.traceId()
        );
    }

    @PostMapping("/stages/{stageId}/skip")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView skipStage(@PathVariable UUID stageId) {
        return orchestrationService.skipStage(TenantContext.requireTenantId(), stageId);
    }

    @PostMapping("/stages/{stageId}/reinstate")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView reinstateStage(@PathVariable UUID stageId) {
        return orchestrationService.reinstateSkippedStage(TenantContext.requireTenantId(), stageId);
    }

    @PostMapping("/stages/{stageId}/forward-back")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_queue:operate') or hasAuthority('SCOPE_queue:operate:proxy')")
    public TokenStageView forwardBackStage(
        @PathVariable UUID stageId,
        @Valid @RequestBody ForwardBackRequest req
    ) {
        return orchestrationService.forwardBackStage(
            TenantContext.requireTenantId(), stageId, req.targetServiceId()
        );
    }

    @GetMapping("/sites/{siteId}/floor-status")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','ANALYST') or hasAuthority('SCOPE_token:read')")
    public List<FloorCounterStatusView> siteFloorStatus(@PathVariable UUID siteId) {
        return orchestrationService.getSiteFloorStatus(TenantContext.requireTenantId(), siteId);
    }
}
