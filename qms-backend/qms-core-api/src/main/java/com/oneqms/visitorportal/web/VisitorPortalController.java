package com.oneqms.visitorportal.web;

import com.oneqms.shared.TenantContext;
import com.oneqms.visitorportal.EdgeNumberLeaseService;
import com.oneqms.visitorportal.EdgeSyncReconciliationService;
import com.oneqms.visitorportal.VisitorTokenPassService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Phase 4 Virtual Queue PWA, CSAT Feedback, and Hybrid Edge (DM-C) Sync Controller.
 * Authenticated routes enforce explicit @PreAuthorize (AC-14); public visitor endpoints
 * strictly require HMAC-SHA256 signed passes + sliding-window rate limiting (FR-SEC-012).
 */
@RestController
@RequestMapping("/api/v1")
public class VisitorPortalController {

    private final VisitorTokenPassService passService;
    private final EdgeSyncReconciliationService edgeSyncService;
    private final EdgeNumberLeaseService edgeLeaseService;

    public VisitorPortalController(
        VisitorTokenPassService passService,
        EdgeSyncReconciliationService edgeSyncService,
        EdgeNumberLeaseService edgeLeaseService
    ) {
        this.passService = passService;
        this.edgeSyncService = edgeSyncService;
        this.edgeLeaseService = edgeLeaseService;
    }

    public record IssuePassRequest(
        UUID journeyPublicId,
        String tokenNumber,
        String serviceName,
        Integer queueAhead,
        Integer activeCounters,
        Long ttlSeconds
    ) {}

    public record PublicFeedbackRequest(
        String pass,
        Integer rating,
        String comment,
        String locale
    ) {}

    public record PublicDelayRequest(String pass, Integer extraSlots) {}
    public record PublicLeaveRequest(String pass) {}
    public record EdgeLeaseRequest(String edgeNodeId, LocalDate businessDate, Integer blockSize) {}

    public record EdgeBatchSyncRequest(
        String edgeNodeId,
        Long batchSeq,
        String payloadSha256,
        List<EdgeSyncReconciliationService.EdgeEventItem> events
    ) {}

    @PostMapping("/visitor/passes")
    @PreAuthorize("hasAnyRole('TENANT_ADMIN','SITE_MANAGER','OPERATOR') or hasAuthority('SCOPE_token:issue')")
    public ResponseEntity<VisitorTokenPassService.IssuedVisitorPass> issueVisitorPass(
        @RequestBody IssuePassRequest req
    ) {
        long tenantId = TenantContext.requireTenantId();
        return ResponseEntity.ok(passService.issueSignedPass(
            tenantId,
            req.journeyPublicId(),
            req.tokenNumber(),
            req.serviceName(),
            req.queueAhead() == null ? 0 : req.queueAhead(),
            req.activeCounters() == null ? 1 : req.activeCounters(),
            req.ttlSeconds() == null ? 14400L : req.ttlSeconds()
        ));
    }

    /**
     * FR-SEC-012 Allow-Listed Signed & Rate-Limited Public Visitor Status Endpoint (Phase 4).
     */
    @GetMapping("/public/visitor/status")
    public ResponseEntity<VisitorTokenPassService.VisitorLiveStatus> publicVisitorStatus(
        @RequestParam("pass") String signedPass,
        HttpServletRequest request
    ) {
        return ResponseEntity.ok(passService.getLiveStatusBySignedPass(signedPass, request.getRemoteAddr()));
    }

    /**
     * FR-SEC-012 Allow-Listed Signed & Rate-Limited Public Visitor CSAT Feedback Endpoint (Phase 4).
     */
    @PostMapping("/public/visitor/feedback")
    public ResponseEntity<VisitorTokenPassService.FeedbackEntry> publicVisitorFeedback(
        @RequestBody PublicFeedbackRequest req,
        HttpServletRequest request
    ) {
        return ResponseEntity.ok(passService.submitFeedbackBySignedPass(
            req.pass(),
            req.rating() == null ? 0 : req.rating(),
            req.comment(),
            req.locale(),
            request.getRemoteAddr()
        ));
    }

    /**
     * INT-WS-006 Allow-Listed Signed & Rate-Limited SSE Fallback Stream for Visitor PWA.
     */
    @GetMapping(value = "/public/visitor/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter publicVisitorStream(
        @RequestParam("pass") String signedPass,
        HttpServletRequest request
    ) {
        VisitorTokenPassService.VisitorLiveStatus snapshot = passService.getLiveStatusBySignedPass(
            signedPass, request.getRemoteAddr()
        );
        SseEmitter emitter = new SseEmitter(60_000L);
        try {
            emitter.send(SseEmitter.event().name("status").data(snapshot));
        } catch (IOException ignored) {
            emitter.complete();
        }
        return emitter;
    }

    /**
     * FR-VQ-004 Allow-Listed Signed & Rate-Limited One-Time Delay Endpoint.
     */
    @PostMapping("/public/visitor/delay")
    public ResponseEntity<VisitorTokenPassService.VisitorLiveStatus> publicVisitorDelay(
        @RequestBody PublicDelayRequest req,
        HttpServletRequest request
    ) {
        return ResponseEntity.ok(passService.delayTokenOnceBySignedPass(
            req.pass(), req.extraSlots() == null ? 3 : req.extraSlots(), request.getRemoteAddr()
        ));
    }

    /**
     * FR-VQ-004 Allow-Listed Signed & Rate-Limited Leave-Queue Endpoint.
     */
    @PostMapping("/public/visitor/leave")
    public ResponseEntity<Map<String, Object>> publicVisitorLeave(
        @RequestBody PublicLeaveRequest req,
        HttpServletRequest request
    ) {
        return ResponseEntity.ok(passService.leaveQueueBySignedPass(req.pass(), request.getRemoteAddr()));
    }

    @PostMapping("/edge/leases")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_edge:sync')")
    public ResponseEntity<EdgeNumberLeaseService.NumberRangeLease> leaseEdgeNumberRange(
        @RequestBody EdgeLeaseRequest req
    ) {
        long tenantId = TenantContext.requireTenantId();
        return ResponseEntity.ok(edgeLeaseService.allocateRange(
            tenantId,
            req.edgeNodeId(),
            req.businessDate() == null ? LocalDate.now() : req.businessDate(),
            req.blockSize() == null ? 1000 : req.blockSize()
        ));
    }

    @PostMapping("/edge/sync/batches")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_edge:sync')")
    public ResponseEntity<EdgeSyncReconciliationService.EdgeSyncReceipt> ingestEdgeSyncBatch(
        @RequestBody EdgeBatchSyncRequest req
    ) {
        long tenantId = TenantContext.requireTenantId();
        return ResponseEntity.ok(edgeSyncService.reconcileBatch(
            tenantId,
            req.edgeNodeId(),
            req.batchSeq() == null ? 0L : req.batchSeq(),
            req.payloadSha256(),
            req.events()
        ));
    }
}
