package com.oneqms.webhookintegration.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for webhook_subscriptions and partitioned webhook_deliveries (V009).
 */
@Repository
public class WebhookPostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public WebhookPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public long insertSubscription(
        long tenantId, UUID publicId, Long siteId, String targetUrl,
        Set<String> eventTypes, String signingSecretRef, boolean allowLanIpDmB
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO webhook_subscriptions (
                public_id, tenant_id, site_id, target_url, event_types_json, signing_secret_ref, allow_lan_ip_dmb
            ) VALUES (
                :publicId, :tenantId, :siteId, :targetUrl, CAST(:eventTypesJson AS jsonb), :secretRef, :allowLan
            ) RETURNING id
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("targetUrl", targetUrl)
            .param("eventTypesJson", toJsonArray(eventTypes))
            .param("secretRef", signingSecretRef)
            .param("allowLan", allowLanIpDmB)
            .query(Long.class)
            .single();
    }

    @Transactional
    public void recordDeliveryAttempt(
        long tenantId, long subscriptionId, UUID eventId, String eventType,
        String payloadJson, String status, int attemptCount, Integer httpStatus, Instant nextRetryAt
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO webhook_deliveries (
                tenant_id, subscription_id, event_id, event_type, payload,
                status, attempt_count, last_http_status, next_retry_at
            ) VALUES (
                :tenantId, :subId, :eventId, :eventType, CAST(:payload AS jsonb),
                :status, :attempts, :httpStatus, :nextRetry
            )
            """)
            .param("tenantId", tenantId)
            .param("subId", subscriptionId)
            .param("eventId", eventId)
            .param("eventType", eventType)
            .param("payload", payloadJson == null ? "{}" : payloadJson)
            .param("status", status)
            .param("attempts", attemptCount)
            .param("httpStatus", httpStatus)
            .param("nextRetry", nextRetryAt == null ? null : Timestamp.from(nextRetryAt))
            .update();
    }

    public record SubscriptionRow(
        long id,
        UUID publicId,
        long tenantId,
        String targetUrl,
        String eventTypesJson,
        boolean allowLanIpDmB,
        boolean active,
        Instant createdAt
    ) {}

    public record PendingDeliveryRow(
        long deliveryId,
        long tenantId,
        long subscriptionId,
        UUID eventId,
        String eventType,
        String targetUrl,
        boolean allowLanIpDmB,
        String payloadJson,
        int attemptCount
    ) {}

    @Transactional(readOnly = true)
    public java.util.List<SubscriptionRow> findByTenant(long tenantId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, target_url, event_types_json::text AS event_types_json,
                   allow_lan_ip_dmb, is_active, created_at
            FROM webhook_subscriptions
            WHERE tenant_id = :tenantId
            ORDER BY id DESC
            """)
            .param("tenantId", tenantId)
            .query((rs, n) -> new SubscriptionRow(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getString("target_url"),
                rs.getString("event_types_json"),
                rs.getBoolean("allow_lan_ip_dmb"),
                rs.getBoolean("is_active"),
                rs.getTimestamp("created_at").toInstant()
            ))
            .list();
    }

    @Transactional(readOnly = true)
    public java.util.List<PendingDeliveryRow> findDueRetriesForTenant(long tenantId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT d.id, d.tenant_id, d.subscription_id, d.event_id, d.event_type,
                   s.target_url, s.allow_lan_ip_dmb, d.payload::text AS payload_json, d.attempt_count
            FROM webhook_deliveries d
            JOIN webhook_subscriptions s ON s.id = d.subscription_id AND s.tenant_id = d.tenant_id
            WHERE d.tenant_id = :tenantId
              AND d.status = 'RETRYING'
              AND d.next_retry_at <= now()
              AND s.is_active = TRUE
            ORDER BY d.next_retry_at ASC
            LIMIT 25
            """)
            .param("tenantId", tenantId)
            .query((rs, n) -> new PendingDeliveryRow(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getLong("subscription_id"),
                rs.getObject("event_id", UUID.class),
                rs.getString("event_type"),
                rs.getString("target_url"),
                rs.getBoolean("allow_lan_ip_dmb"),
                rs.getString("payload_json"),
                rs.getInt("attempt_count")
            ))
            .list();
    }

    @Transactional
    public void updateDeliveryStatus(long tenantId, long deliveryId, String status, int attemptCount, Integer httpStatus, Instant nextRetryAt) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            UPDATE webhook_deliveries
            SET status = :status,
                attempt_count = :attempts,
                last_http_status = :httpStatus,
                next_retry_at = :nextRetry
            WHERE id = :id AND tenant_id = :tenantId
            """)
            .param("status", status)
            .param("attempts", attemptCount)
            .param("httpStatus", httpStatus)
            .param("nextRetry", nextRetryAt == null ? null : Timestamp.from(nextRetryAt))
            .param("id", deliveryId)
            .param("tenantId", tenantId)
            .update();
    }

    @Transactional(readOnly = true)
    public java.util.List<Long> findActiveTenantIds() {
        return jdbcClient.sql("SELECT id FROM tenants WHERE status = 'ACTIVE'")
            .query(Long.class)
            .list();
    }

    public record DlqDeliveryRow(
        long deliveryId,
        long subscriptionId,
        UUID eventId,
        String eventType,
        String targetUrl,
        int attemptCount,
        Integer lastHttpStatus,
        Instant createdAt
    ) {}

    @Transactional(readOnly = true)
    public java.util.List<DlqDeliveryRow> findDlqByTenant(long tenantId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT d.id, d.subscription_id, d.event_id, d.event_type, s.target_url,
                   d.attempt_count, d.last_http_status, d.created_at
            FROM webhook_deliveries d
            JOIN webhook_subscriptions s ON s.id = d.subscription_id AND s.tenant_id = d.tenant_id
            WHERE d.tenant_id = :tenantId AND d.status = 'DLQ'
            ORDER BY d.created_at DESC
            LIMIT 100
            """)
            .param("tenantId", tenantId)
            .query((rs, n) -> new DlqDeliveryRow(
                rs.getLong("id"),
                rs.getLong("subscription_id"),
                rs.getObject("event_id", UUID.class),
                rs.getString("event_type"),
                rs.getString("target_url"),
                rs.getInt("attempt_count"),
                rs.getObject("last_http_status", Integer.class),
                rs.getTimestamp("created_at").toInstant()
            ))
            .list();
    }

    @Transactional
    public boolean requeueDeliveryForReplay(long tenantId, long deliveryId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        int updated = jdbcClient.sql("""
            UPDATE webhook_deliveries
            SET status = 'RETRYING',
                attempt_count = 0,
                next_retry_at = now()
            WHERE id = :id AND tenant_id = :tenantId AND status IN ('DLQ', 'RETRYING')
            """)
            .param("id", deliveryId)
            .param("tenantId", tenantId)
            .update();
        return updated > 0;
    }

    private static String toJsonArray(Set<String> items) {
        if (items == null || items.isEmpty()) {
            return "[]";
        }
        return items.stream()
            .map(s -> "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
            .collect(Collectors.joining(",", "[", "]"));
    }
}
