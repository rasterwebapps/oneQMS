package com.oneqms.displaysignage.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for display_units, display_language_requests,
 * media_assets, signage_playlists, and emergency_broadcasts (V007, V010).
 */
@Repository
public class DisplaySignagePostgresRepository {

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public DisplaySignagePostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional
    public long upsertDisplayUnit(
        long tenantId, UUID publicId, long siteId, String code, String name,
        String layoutPreset, String splitRatio, String orientation, String protocolProfile, List<String> languages
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO display_units (
                public_id, tenant_id, site_id, code, name, layout_preset,
                split_ratio, orientation, protocol_profile, languages_json
            ) VALUES (
                :publicId, :tenantId, :siteId, :code, :name, :layoutPreset,
                :splitRatio, :orientation, :protocolProfile, CAST(:langsJson AS jsonb)
            )
            ON CONFLICT (public_id) DO UPDATE SET
                layout_preset = EXCLUDED.layout_preset,
                split_ratio = EXCLUDED.split_ratio,
                languages_json = EXCLUDED.languages_json,
                updated_at = now(),
                version = display_units.version + 1
            RETURNING id
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("code", code)
            .param("name", name)
            .param("layoutPreset", layoutPreset)
            .param("splitRatio", splitRatio)
            .param("orientation", orientation)
            .param("protocolProfile", protocolProfile)
            .param("langsJson", toJsonArray(languages))
            .query(Long.class)
            .single();
    }

    @Transactional
    public void upsertLanguageRequest(
        long tenantId, UUID publicId, long siteId, long displayUnitId,
        List<String> requestedLanguages, String reason, String requestedBy, String status, String reviewedBy
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO display_language_requests (
                public_id, tenant_id, site_id, display_unit_id, requested_languages, reason, requested_by, status, reviewed_by
            ) VALUES (
                :publicId, :tenantId, :siteId, :displayUnitId, CAST(:langsJson AS jsonb), :reason, :requestedBy, :status, :reviewedBy
            )
            ON CONFLICT (public_id) DO UPDATE SET
                status = EXCLUDED.status,
                reviewed_by = EXCLUDED.reviewed_by,
                reviewed_at = now()
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("displayUnitId", displayUnitId)
            .param("langsJson", toJsonArray(requestedLanguages))
            .param("reason", reason)
            .param("requestedBy", requestedBy)
            .param("status", status)
            .param("reviewedBy", reviewedBy)
            .update();
    }

    @Transactional
    public void insertMediaAsset(
        long tenantId, UUID publicId, Long siteId, String name, String mimeType,
        long sizeBytes, String sha256Hex, String relativeKey, int durationSeconds, String uploadedBy
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO media_assets (
                public_id, tenant_id, site_id, name, mime_type, size_bytes,
                sha256_hex, relative_object_key, duration_seconds, uploaded_by
            ) VALUES (
                :publicId, :tenantId, :siteId, :name, :mimeType, :sizeBytes,
                :sha256, :relKey, :duration, :uploadedBy
            ) ON CONFLICT (public_id) DO NOTHING
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("name", name)
            .param("mimeType", mimeType)
            .param("sizeBytes", sizeBytes)
            .param("sha256", sha256Hex)
            .param("relKey", relativeKey)
            .param("duration", durationSeconds)
            .param("uploadedBy", uploadedBy)
            .update();
    }

    @Transactional
    public void upsertEmergencyBroadcast(
        long tenantId, UUID publicId, long siteId, String messageJson,
        boolean playAudio, boolean active, String triggeredBy, Instant triggeredAt, String clearedBy
    ) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            INSERT INTO emergency_broadcasts (
                public_id, tenant_id, site_id, message_i18n, play_audio, is_active, triggered_by, triggered_at, cleared_by
            ) VALUES (
                :publicId, :tenantId, :siteId, CAST(:msgJson AS jsonb), :playAudio, :active, :triggeredBy, :triggeredAt, :clearedBy
            )
            ON CONFLICT (public_id) DO UPDATE SET
                is_active = EXCLUDED.is_active,
                cleared_by = EXCLUDED.cleared_by,
                cleared_at = CASE WHEN EXCLUDED.is_active = FALSE THEN now() ELSE cleared_at END
            """)
            .param("publicId", publicId)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("msgJson", messageJson)
            .param("playAudio", playAudio)
            .param("active", active)
            .param("triggeredBy", triggeredBy)
            .param("triggeredAt", Timestamp.from(triggeredAt))
            .param("clearedBy", clearedBy)
            .update();
    }

    private static String toJsonArray(List<String> items) {
        if (items == null || items.isEmpty()) {
            return "[\"en\"]";
        }
        return items.stream()
            .map(s -> "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
            .collect(Collectors.joining(",", "[", "]"));
    }

    public record DisplayRow(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        String code,
        String name,
        String layoutPreset,
        String splitRatio,
        String orientation,
        String protocolProfile,
        String languagesJson,
        long version
    ) {}

    public record LanguageRequestRow(
        long id,
        UUID publicId,
        long tenantId,
        long siteId,
        UUID displayPublicId,
        String requestedLanguagesJson,
        String reason,
        String requestedBy,
        String status,
        String reviewedBy,
        Instant createdAt,
        Instant reviewedAt
    ) {}

    @Transactional(readOnly = true)
    public java.util.Optional<DisplayRow> findDisplayByPublicId(long tenantId, UUID publicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, code, name, layout_preset,
                   split_ratio, orientation, protocol_profile, languages_json::text AS languages_json, version
            FROM display_units
            WHERE tenant_id = :tenantId AND public_id = :publicId
            """)
            .param("tenantId", tenantId)
            .param("publicId", publicId)
            .query((rs, n) -> mapDisplayRow(rs))
            .optional();
    }

    @Transactional(readOnly = true)
    public List<DisplayRow> findDisplaysBySite(long tenantId, long siteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, code, name, layout_preset,
                   split_ratio, orientation, protocol_profile, languages_json::text AS languages_json, version
            FROM display_units
            WHERE tenant_id = :tenantId AND site_id = :siteId
            ORDER BY id ASC
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .query((rs, n) -> mapDisplayRow(rs))
            .list();
    }

    @Transactional(readOnly = true)
    public List<LanguageRequestRow> findPendingLanguageRequests(long tenantId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT r.id, r.public_id, r.tenant_id, r.site_id, d.public_id AS display_public_id,
                   r.requested_languages::text AS requested_languages_json, r.reason, r.requested_by,
                   r.status, r.reviewed_by, r.created_at, r.reviewed_at
            FROM display_language_requests r
            JOIN display_units d ON d.id = r.display_unit_id AND d.tenant_id = r.tenant_id
            WHERE r.tenant_id = :tenantId AND r.status = 'PENDING'
            ORDER BY r.id DESC
            """)
            .param("tenantId", tenantId)
            .query((rs, n) -> {
                Timestamp reviewed = rs.getTimestamp("reviewed_at");
                return new LanguageRequestRow(
                    rs.getLong("id"),
                    rs.getObject("public_id", UUID.class),
                    rs.getLong("tenant_id"),
                    rs.getLong("site_id"),
                    rs.getObject("display_public_id", UUID.class),
                    rs.getString("requested_languages_json"),
                    rs.getString("reason"),
                    rs.getString("requested_by"),
                    rs.getString("status"),
                    rs.getString("reviewed_by"),
                    rs.getTimestamp("created_at").toInstant(),
                    reviewed != null ? reviewed.toInstant() : null
                );
            })
            .list();
    }

    private static DisplayRow mapDisplayRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new DisplayRow(
            rs.getLong("id"),
            rs.getObject("public_id", UUID.class),
            rs.getLong("tenant_id"),
            rs.getLong("site_id"),
            rs.getString("code"),
            rs.getString("name"),
            rs.getString("layout_preset"),
            rs.getString("split_ratio"),
            rs.getString("orientation"),
            rs.getString("protocol_profile"),
            rs.getString("languages_json"),
            rs.getLong("version")
        );
    }
}
