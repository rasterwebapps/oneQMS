package com.oneqms.visitorportal.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for Phase 4 visitor_feedback & edge_sync_batches (V012).
 */
@Repository
public class VisitorPortalPostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public VisitorPortalPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public void insertFeedback(long tenantId, long siteId, UUID journeyPublicId, int rating, String comment, String locale) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO visitor_feedback (tenant_id, site_id, journey_public_id, rating, comment_text, locale)
            VALUES (:tenantId, :siteId, :journeyPublicId, :rating, :comment, :locale)
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("journeyPublicId", journeyPublicId)
            .param("rating", rating)
            .param("comment", comment)
            .param("locale", locale)
            .update();
    }

    @Transactional
    public void insertEdgeSyncBatch(
        long tenantId, long siteId, UUID publicId, String edgeNodeId, long batchSeq,
        int eventCount, String payloadSha256, String status
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO edge_sync_batches (
                public_id, tenant_id, site_id, edge_node_id, batch_seq, event_count, payload_sha256, status
            ) VALUES (
                :publicId, :tenantId, :siteId, :edgeNodeId, :batchSeq, :eventCount, :sha256, :status
            ) ON CONFLICT (tenant_id, edge_node_id, batch_seq) DO NOTHING
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("edgeNodeId", edgeNodeId)
            .param("batchSeq", batchSeq)
            .param("eventCount", eventCount)
            .param("sha256", payloadSha256)
            .param("status", status)
            .update();
    }
}
