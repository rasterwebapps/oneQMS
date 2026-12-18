package com.oneqms.visitorportal;

import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.visitorportal.internal.VisitorPortalPostgresRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Phase 4 Hybrid Edge (DM-C) Store-and-Forward Batch Reconciliation Service.
 * Accepts idempotent offline batches from branch edge nodes using uuidv7() public_id keys
 * and SHA-256 payload integrity verification.
 */
@Service
public class EdgeSyncReconciliationService {

    public record EdgeEventItem(
        UUID journeyPublicId,
        String eventType,
        Instant occurredAtUtc
    ) {}

    public record EdgeSyncReceipt(
        UUID batchPublicId,
        String edgeNodeId,
        long batchSeq,
        int acceptedEvents,
        String status,
        Instant reconciledAtUtc
    ) {}

    private final VisitorPortalPostgresRepository postgresRepository;
    private final TenantConfigService configService;
    private final Map<String, EdgeSyncReceipt> processedBatches = new ConcurrentHashMap<>();

    public EdgeSyncReconciliationService() {
        this(null, null);
    }

    @Autowired
    public EdgeSyncReconciliationService(
        @Autowired(required = false) VisitorPortalPostgresRepository postgresRepository,
        @Autowired(required = false) TenantConfigService configService
    ) {
        this.postgresRepository = postgresRepository;
        this.configService = configService;
    }

    public EdgeSyncReceipt reconcileBatch(
        long tenantId,
        String edgeNodeId,
        long batchSeq,
        String declaredSha256,
        List<EdgeEventItem> events
    ) {
        if (edgeNodeId == null || edgeNodeId.isBlank() || batchSeq <= 0) {
            throw new QmsException(HttpStatus.BAD_REQUEST, "INVALID_EDGE_BATCH", "edgeNodeId and positive batchSeq required");
        }
        String computedHash = computeEventsSha256(edgeNodeId, batchSeq, events);
        if (declaredSha256 == null || !declaredSha256.equalsIgnoreCase(computedHash)) {
            throw new QmsException(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "EDGE_BATCH_CHECKSUM_MISMATCH",
                "Batch SHA-256 checksum failed integrity verification"
            );
        }

        String dedupeKey = tenantId + ":" + edgeNodeId + ":" + batchSeq;
        EdgeSyncReceipt existing = processedBatches.get(dedupeKey);
        if (existing != null) {
            return new EdgeSyncReceipt(
                existing.batchPublicId(),
                existing.edgeNodeId(),
                existing.batchSeq(),
                existing.acceptedEvents(),
                "DUPLICATE",
                existing.reconciledAtUtc()
            );
        }

        EdgeSyncReceipt receipt = new EdgeSyncReceipt(
            UUID.randomUUID(),
            edgeNodeId,
            batchSeq,
            events == null ? 0 : events.size(),
            "ACCEPTED",
            Instant.now()
        );
        processedBatches.put(dedupeKey, receipt);
        if (postgresRepository != null && configService != null) {
            var sites = configService.listSites(tenantId);
            if (!sites.isEmpty()) {
                postgresRepository.insertEdgeSyncBatch(
                    tenantId, sites.getFirst().id(), receipt.batchPublicId(), edgeNodeId, batchSeq,
                    receipt.acceptedEvents(), declaredSha256, receipt.status()
                );
            }
        }
        return receipt;
    }

    public static String computeEventsSha256(String edgeNodeId, long batchSeq, List<EdgeEventItem> events) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder canonical = new StringBuilder();
            canonical.append(edgeNodeId).append('|').append(batchSeq);
            if (events != null) {
                for (EdgeEventItem item : events) {
                    canonical.append('|')
                        .append(item.journeyPublicId())
                        .append(':')
                        .append(item.eventType())
                        .append(':')
                        .append(item.occurredAtUtc().toEpochMilli());
                }
            }
            byte[] hash = digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
