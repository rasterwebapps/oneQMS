package com.oneqms.devicefleet.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for devices & device_telemetry (V007, AC-20).
 */
@Repository
public class DeviceFleetPostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public DeviceFleetPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public long upsertDevice(
        long tenantId, UUID publicId, long siteId, String deviceType, String provisioningMode,
        String pairingCode, String name, String status, Instant lastHeartbeatAt
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO devices (
                public_id, tenant_id, site_id, device_type, provisioning_mode,
                pairing_code, name, status, last_heartbeat_at
            ) VALUES (
                :publicId, :tenantId, :siteId, :deviceType, :provMode,
                :pairingCode, :name, :status, :heartbeat
            )
            ON CONFLICT (public_id) DO UPDATE SET
                status = EXCLUDED.status,
                last_heartbeat_at = EXCLUDED.last_heartbeat_at,
                updated_at = now(),
                version = devices.version + 1
            RETURNING id
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("deviceType", deviceType)
            .param("provMode", provisioningMode)
            .param("pairingCode", pairingCode)
            .param("name", name)
            .param("status", status)
            .param("heartbeat", lastHeartbeatAt == null ? null : Timestamp.from(lastHeartbeatAt))
            .query(Long.class)
            .single();
    }

    @Transactional
    public void insertTelemetry(long tenantId, long deviceId, String eventCode, String severity, String detailsJson) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO device_telemetry (tenant_id, device_id, event_code, severity, details_json)
            VALUES (:tenantId, :deviceId, :eventCode, :severity, CAST(:details AS jsonb))
            """)
            .param("tenantId", tenantId)
            .param("deviceId", deviceId)
            .param("eventCode", eventCode)
            .param("severity", severity)
            .param("details", detailsJson == null ? "{}" : detailsJson)
            .update();
    }

    public record DeviceRow(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        String deviceType,
        String provisioningMode,
        String pairingCode,
        String name,
        String status,
        Instant lastHeartbeatAt
    ) {}

    @Transactional(readOnly = true)
    public java.util.Optional<DeviceRow> findDeviceByPublicId(long tenantId, UUID publicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, device_type, provisioning_mode,
                   pairing_code, name, status, last_heartbeat_at
            FROM devices
            WHERE tenant_id = :tenantId AND public_id = :publicId
            """)
            .param("tenantId", tenantId)
            .param("publicId", publicId)
            .query((rs, n) -> {
                Timestamp hb = rs.getTimestamp("last_heartbeat_at");
                return new DeviceRow(
                    rs.getLong("id"),
                    rs.getObject("public_id", UUID.class),
                    rs.getLong("tenant_id"),
                    rs.getLong("site_id"),
                    rs.getString("device_type"),
                    rs.getString("provisioning_mode"),
                    rs.getString("pairing_code"),
                    rs.getString("name"),
                    rs.getString("status"),
                    hb != null ? hb.toInstant() : null
                );
            })
            .optional();
    }
}
