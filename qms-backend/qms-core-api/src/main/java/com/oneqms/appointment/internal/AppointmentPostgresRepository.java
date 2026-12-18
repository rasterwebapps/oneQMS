package com.oneqms.appointment.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for appointments (V009).
 */
@Repository
public class AppointmentPostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public AppointmentPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public void upsertAppointment(
        long tenantId, UUID publicId, long siteId, long serviceId, String externalRef,
        String externalResourceId, Instant slotStartUtc, Instant slotEndUtc,
        String preferredLanguage, String status, Long checkedInJourneyId
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO appointments (
                public_id, tenant_id, site_id, service_id, external_ref, external_resource_id,
                slot_start_utc, slot_end_utc, preferred_language, status, checked_in_journey_id
            ) VALUES (
                :publicId, :tenantId, :siteId, :serviceId, :extRef, :extRes,
                :slotStart, :slotEnd, :lang, :status, :journeyId
            )
            ON CONFLICT (tenant_id, external_ref) DO UPDATE SET
                status = EXCLUDED.status,
                checked_in_journey_id = COALESCE(EXCLUDED.checked_in_journey_id, appointments.checked_in_journey_id),
                updated_at = now(),
                version = appointments.version + 1
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("serviceId", serviceId)
            .param("extRef", externalRef)
            .param("extRes", externalResourceId)
            .param("slotStart", Timestamp.from(slotStartUtc))
            .param("slotEnd", Timestamp.from(slotEndUtc))
            .param("lang", preferredLanguage)
            .param("status", status)
            .param("journeyId", checkedInJourneyId)
            .update();
    }

    public record AppointmentRow(
        long id,
        UUID publicId,
        long tenantId,
        UUID sitePublicId,
        UUID servicePublicId,
        String externalRef,
        String externalResourceId,
        Instant slotStartUtc,
        Instant slotEndUtc,
        String preferredLanguage,
        String status,
        UUID checkedInTokenPublicId
    ) {}

    @Transactional(readOnly = true)
    public java.util.Optional<AppointmentRow> findByExternalRef(long tenantId, String externalRef) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT a.id, a.public_id, a.tenant_id, s.public_id AS site_public_id,
                   svc.public_id AS service_public_id, a.external_ref, a.external_resource_id,
                   a.slot_start_utc, a.slot_end_utc, a.preferred_language, a.status,
                   j.public_id AS token_public_id
            FROM appointments a
            JOIN sites s ON s.id = a.site_id AND s.tenant_id = a.tenant_id
            JOIN services svc ON svc.id = a.service_id AND svc.tenant_id = a.tenant_id
            LEFT JOIN token_journeys j ON j.id = a.checked_in_journey_id AND j.tenant_id = a.tenant_id
            WHERE a.tenant_id = :tenantId AND a.external_ref = :extRef
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("extRef", externalRef)
            .query((rs, n) -> mapRow(rs))
            .optional();
    }

    @Transactional(readOnly = true)
    public java.util.Optional<AppointmentRow> findByPublicId(long tenantId, UUID publicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT a.id, a.public_id, a.tenant_id, s.public_id AS site_public_id,
                   svc.public_id AS service_public_id, a.external_ref, a.external_resource_id,
                   a.slot_start_utc, a.slot_end_utc, a.preferred_language, a.status,
                   j.public_id AS token_public_id
            FROM appointments a
            JOIN sites s ON s.id = a.site_id AND s.tenant_id = a.tenant_id
            JOIN services svc ON svc.id = a.service_id AND svc.tenant_id = a.tenant_id
            LEFT JOIN token_journeys j ON j.id = a.checked_in_journey_id AND j.tenant_id = a.tenant_id
            WHERE a.tenant_id = :tenantId AND a.public_id = :publicId
            LIMIT 1
            """)
            .param("tenantId", tenantId)
            .param("publicId", publicId)
            .query((rs, n) -> mapRow(rs))
            .optional();
    }

    private static AppointmentRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AppointmentRow(
            rs.getLong("id"),
            rs.getObject("public_id", UUID.class),
            rs.getLong("tenant_id"),
            rs.getObject("site_public_id", UUID.class),
            rs.getObject("service_public_id", UUID.class),
            rs.getString("external_ref"),
            rs.getString("external_resource_id"),
            rs.getTimestamp("slot_start_utc").toInstant(),
            rs.getTimestamp("slot_end_utc").toInstant(),
            rs.getString("preferred_language"),
            rs.getString("status"),
            rs.getObject("token_public_id", UUID.class)
        );
    }
}
