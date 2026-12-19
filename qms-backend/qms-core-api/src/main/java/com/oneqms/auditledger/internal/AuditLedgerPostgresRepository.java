package com.oneqms.auditledger.internal;

import com.oneqms.auditledger.AuditLedgerService.AuditEntry;
import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Timestamp;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 append-only repository for monthly range-partitioned audit_logs (V002).
 */
@Repository
public class AuditLedgerPostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public AuditLedgerPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public void append(AuditEntry entry) {
        if (entry.tenantId() == null) {
            return;
        }
        rlsEnforcer.applyTenant(jdbcClient, entry.tenantId());
        jdbcClient.sql("""
            INSERT INTO audit_logs (
                tenant_id, actor_id, client_id, source_ip, action,
                resource_type, resource_id, decision, reason, trace_id, occurred_at
            ) VALUES (
                :tenantId, :actorId, :clientId, :sourceIp, :action,
                :resourceType, :resourceId, :decision, :reason, :traceId, :occurredAt
            )
            """)
            .param("tenantId", entry.tenantId())
            .param("actorId", entry.actorId() == null ? "system" : entry.actorId())
            .param("clientId", entry.clientId())
            .param("sourceIp", entry.sourceIp())
            .param("action", entry.action())
            .param("resourceType", entry.resourceType())
            .param("resourceId", entry.resourceId())
            .param("decision", entry.decision())
            .param("reason", entry.reason())
            .param("traceId", entry.traceId() == null ? "n/a" : entry.traceId())
            .param("occurredAt", Timestamp.from(entry.occurredAt()))
            .update();
    }
}
