package com.oneqms.tokenengine.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional Outbox Relay (SRS Section 4.1, NFR-AVL-003).
 * Iterates active tenants with strict RLS context, polls pending outbox_events using
 * FOR UPDATE SKIP LOCKED, and fans them out to Valkey Pub/Sub (tenant:{tenantId}:...).
 * If Valkey is down, events remain safely in PostgreSQL for automatic retry.
 */
@Component
public class OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);

    public record PendingOutboxRow(
        long id,
        long tenantId,
        String eventType,
        String channel,
        String payloadJson
    ) {}

    private final JdbcClient jdbcClient;
    private final StringRedisTemplate valkeyTemplate;
    private final TenantRlsEnforcer rlsEnforcer;

    public OutboxRelayService(JdbcClient jdbcClient, StringRedisTemplate valkeyTemplate) {
        this(jdbcClient, valkeyTemplate, new TenantRlsEnforcer());
    }

    @Autowired
    public OutboxRelayService(
        @Autowired(required = false) JdbcClient jdbcClient,
        @Autowired(required = false) StringRedisTemplate valkeyTemplate,
        @Autowired(required = false) TenantRlsEnforcer rlsEnforcer
    ) {
        this.jdbcClient = jdbcClient;
        this.valkeyTemplate = valkeyTemplate;
        this.rlsEnforcer = rlsEnforcer != null ? rlsEnforcer : new TenantRlsEnforcer();
    }

    @Scheduled(fixedDelayString = "${qms.outbox.poll-ms:250}")
    @Transactional
    public int relayPendingBatch() {
        if (jdbcClient == null) {
            return 0;
        }
        List<Long> tenantIds = jdbcClient.sql("SELECT id FROM tenants WHERE status = 'ACTIVE'")
            .query(Long.class)
            .list();

        int published = 0;
        for (Long tenantId : tenantIds) {
            published += relayPendingForTenant(tenantId);
        }
        return published;
    }

    @Transactional
    public int relayPendingForTenant(long tenantId) {
        if (jdbcClient == null) {
            return 0;
        }
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        List<PendingOutboxRow> rows = jdbcClient.sql("""
            SELECT id, tenant_id, event_type, channel, payload::text AS payload_json
            FROM outbox_events
            WHERE tenant_id = :tenantId AND status = 'PENDING'
            ORDER BY id ASC
            FOR UPDATE SKIP LOCKED
            LIMIT 50
            """)
            .param("tenantId", tenantId)
            .query((rs, rowNum) -> new PendingOutboxRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getString("event_type"),
                rs.getString("channel"),
                rs.getString("payload_json")
            ))
            .list();

        int published = 0;
        for (PendingOutboxRow row : rows) {
            if (publishSingle(row)) {
                jdbcClient.sql("""
                    UPDATE outbox_events
                    SET status = 'PUBLISHED', published_at = now()
                    WHERE id = :id AND tenant_id = :tenantId
                    """)
                    .param("id", row.id())
                    .param("tenantId", tenantId)
                    .update();
                published++;
            } else {
                jdbcClient.sql("""
                    UPDATE outbox_events
                    SET retry_count = retry_count + 1
                    WHERE id = :id AND tenant_id = :tenantId
                    """)
                    .param("id", row.id())
                    .param("tenantId", tenantId)
                    .update();
            }
        }
        return published;
    }

    public boolean publishSingle(PendingOutboxRow row) {
        if (valkeyTemplate == null) {
            // DB-only fallback mode (NFR-AVL-003): REST polling reads DB directly
            return true;
        }
        try {
            String message = "{\"eventType\":\"" + row.eventType() + "\",\"payload\":" + row.payloadJson() + "}";
            valkeyTemplate.convertAndSend(row.channel(), message);
            return true;
        } catch (Exception ex) {
            log.warn("Valkey unavailable during outbox relay for id={} — will retry from PostgreSQL: {}",
                row.id(), ex.getMessage());
            return false;
        }
    }
}
