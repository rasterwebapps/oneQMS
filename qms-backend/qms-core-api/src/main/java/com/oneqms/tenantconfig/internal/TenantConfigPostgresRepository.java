package com.oneqms.tenantconfig.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneqms.shared.TenantRlsEnforcer;
import com.oneqms.tenantconfig.ConfigModels.HardwareType;
import com.oneqms.tenantconfig.ConfigModels.ServicePointStatus;
import com.oneqms.tenantconfig.ConfigModels.ServicePointView;
import com.oneqms.tenantconfig.ConfigModels.ServiceView;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.ConfigModels.ZoneView;
import java.sql.Time;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production PostgreSQL 18 repository for sites, zones, services, service_points,
 * and service_point_services (V003) with strict tenant RLS enforcement and full SELECT reads.
 */
@Repository
public class TenantConfigPostgresRepository {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, String>> MAP_TYPE = new TypeReference<>() {};

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public TenantConfigPostgresRepository(JdbcClient jdbcClient, TenantRlsEnforcer rlsEnforcer) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer;
    }

    @Transactional(readOnly = true)
    public boolean isGlobalTokenEntitled(long tenantId) {
        return jdbcClient.sql("SELECT global_token_entitled FROM tenants WHERE id = :tenantId")
            .param("tenantId", tenantId)
            .query(Boolean.class)
            .optional()
            .orElse(false);
    }

    @Transactional
    public long insertSite(SiteView site) {
        rlsEnforcer.applyTenant(jdbcClient, site.tenantId());
        return jdbcClient.sql("""
            INSERT INTO sites (public_id, tenant_id, code, name, iana_timezone, business_day_rollover_time, is_active)
            VALUES (:publicId, :tenantId, :code, :name, :tz, :rollover, :active)
            RETURNING id
            """)
            .param("publicId", site.publicId())
            .param("tenantId", site.tenantId())
            .param("code", site.code())
            .param("name", site.name())
            .param("tz", site.ianaTimezone())
            .param("rollover", Time.valueOf(site.businessDayRolloverTime()))
            .param("active", site.active())
            .query(Long.class)
            .single();
    }

    @Transactional(readOnly = true)
    public Optional<SiteView> findSiteByPublicId(long tenantId, UUID sitePublicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, code, name, iana_timezone, business_day_rollover_time, is_active
            FROM sites
            WHERE tenant_id = :tenantId AND public_id = :publicId
            """)
            .param("tenantId", tenantId)
            .param("publicId", sitePublicId)
            .query((rs, rowNum) -> new SiteView(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("iana_timezone"),
                rs.getTime("business_day_rollover_time").toLocalTime(),
                rs.getBoolean("is_active")
            ))
            .optional();
    }

    @Transactional(readOnly = true)
    public List<SiteView> findSitesByTenant(long tenantId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, code, name, iana_timezone, business_day_rollover_time, is_active
            FROM sites
            WHERE tenant_id = :tenantId
            ORDER BY id ASC
            """)
            .param("tenantId", tenantId)
            .query((rs, rowNum) -> new SiteView(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("iana_timezone"),
                rs.getTime("business_day_rollover_time").toLocalTime(),
                rs.getBoolean("is_active")
            ))
            .list();
    }

    @Transactional
    public long insertZone(ZoneView zone) {
        rlsEnforcer.applyTenant(jdbcClient, zone.tenantId());
        return jdbcClient.sql("""
            INSERT INTO zones (public_id, tenant_id, site_id, code, floor_no, names_i18n, accepts_global_tokens, is_active)
            VALUES (:publicId, :tenantId, :siteId, :code, :floorNo, CAST(:namesJson AS jsonb), :acceptsGlobal, :active)
            RETURNING id
            """)
            .param("publicId", zone.publicId())
            .param("tenantId", zone.tenantId())
            .param("siteId", zone.siteId())
            .param("code", zone.code())
            .param("floorNo", zone.floorNo())
            .param("namesJson", toJsonObject(zone.namesI18n()))
            .param("acceptsGlobal", zone.acceptsGlobalTokens())
            .param("active", zone.active())
            .query(Long.class)
            .single();
    }

    @Transactional(readOnly = true)
    public List<ZoneView> findZonesBySite(long tenantId, long siteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, code, floor_no, names_i18n::text AS names_json,
                   accepts_global_tokens, is_active
            FROM zones
            WHERE tenant_id = :tenantId AND site_id = :siteId
            ORDER BY id ASC
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .query((rs, rowNum) -> new ZoneView(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getLong("site_id"),
                rs.getString("code"),
                rs.getString("floor_no"),
                parseJsonMap(rs.getString("names_json")),
                rs.getBoolean("accepts_global_tokens"),
                rs.getBoolean("is_active")
            ))
            .list();
    }

    @Transactional
    public long insertService(ServiceView svc) {
        rlsEnforcer.applyTenant(jdbcClient, svc.tenantId());
        return jdbcClient.sql("""
            INSERT INTO services (
                public_id, tenant_id, site_id, parent_service_id, code, names_i18n,
                token_prefix, sla_wait_sec, sla_service_sec,
                is_internal_hidden_operator, is_internal_hidden_display, is_active
            ) VALUES (
                :publicId, :tenantId, :siteId, :parentId, :code, CAST(:namesJson AS jsonb),
                :prefix, :slaWait, :slaService, :hiddenOp, :hiddenDisp, :active
            ) RETURNING id
            """)
            .param("publicId", svc.publicId())
            .param("tenantId", svc.tenantId())
            .param("siteId", svc.siteId())
            .param("parentId", svc.parentServiceId())
            .param("code", svc.code())
            .param("namesJson", toJsonObject(svc.namesI18n()))
            .param("prefix", svc.tokenPrefix())
            .param("slaWait", svc.slaWaitSec())
            .param("slaService", svc.slaServiceSec())
            .param("hiddenOp", svc.internalHiddenOperator())
            .param("hiddenDisp", svc.internalHiddenDisplay())
            .param("active", svc.active())
            .query(Long.class)
            .single();
    }

    @Transactional(readOnly = true)
    public List<ServiceView> findServicesBySite(long tenantId, long siteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, parent_service_id, code, names_i18n::text AS names_json,
                   token_prefix, sla_wait_sec, sla_service_sec,
                   is_internal_hidden_operator, is_internal_hidden_display, is_active
            FROM services
            WHERE tenant_id = :tenantId AND site_id = :siteId
            ORDER BY id ASC
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .query((rs, rowNum) -> new ServiceView(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getLong("site_id"),
                rs.getObject("parent_service_id", Long.class),
                rs.getString("code"),
                parseJsonMap(rs.getString("names_json")),
                rs.getString("token_prefix"),
                rs.getInt("sla_wait_sec"),
                rs.getInt("sla_service_sec"),
                rs.getBoolean("is_internal_hidden_operator"),
                rs.getBoolean("is_internal_hidden_display"),
                rs.getBoolean("is_active")
            ))
            .list();
    }

    @Transactional(readOnly = true)
    public Optional<ServiceView> findServiceByPublicId(long tenantId, long siteId, UUID servicePublicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, parent_service_id, code, names_i18n::text AS names_json,
                   token_prefix, sla_wait_sec, sla_service_sec,
                   is_internal_hidden_operator, is_internal_hidden_display, is_active
            FROM services
            WHERE tenant_id = :tenantId AND site_id = :siteId AND public_id = :publicId
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .param("publicId", servicePublicId)
            .query((rs, rowNum) -> new ServiceView(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getLong("site_id"),
                rs.getObject("parent_service_id", Long.class),
                rs.getString("code"),
                parseJsonMap(rs.getString("names_json")),
                rs.getString("token_prefix"),
                rs.getInt("sla_wait_sec"),
                rs.getInt("sla_service_sec"),
                rs.getBoolean("is_internal_hidden_operator"),
                rs.getBoolean("is_internal_hidden_display"),
                rs.getBoolean("is_active")
            ))
            .optional();
    }

    @Transactional(readOnly = true)
    public Optional<ServiceView> findServiceById(long tenantId, long serviceId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, parent_service_id, code, names_i18n::text AS names_json,
                   token_prefix, sla_wait_sec, sla_service_sec,
                   is_internal_hidden_operator, is_internal_hidden_display, is_active
            FROM services
            WHERE tenant_id = :tenantId AND id = :id
            """)
            .param("tenantId", tenantId)
            .param("id", serviceId)
            .query((rs, rowNum) -> new ServiceView(
                rs.getLong("id"),
                rs.getObject("public_id", UUID.class),
                rs.getLong("tenant_id"),
                rs.getLong("site_id"),
                rs.getObject("parent_service_id", Long.class),
                rs.getString("code"),
                parseJsonMap(rs.getString("names_json")),
                rs.getString("token_prefix"),
                rs.getInt("sla_wait_sec"),
                rs.getInt("sla_service_sec"),
                rs.getBoolean("is_internal_hidden_operator"),
                rs.getBoolean("is_internal_hidden_display"),
                rs.getBoolean("is_active")
            ))
            .optional();
    }

    @Transactional
    public long insertServicePoint(ServicePointView sp) {
        rlsEnforcer.applyTenant(jdbcClient, sp.tenantId());
        long spId = jdbcClient.sql("""
            INSERT INTO service_points (
                public_id, tenant_id, site_id, zone_id, code, display_name_i18n, hardware_type, status
            ) VALUES (
                :publicId, :tenantId, :siteId, :zoneId, :code, CAST(:namesJson AS jsonb), :hwType, :status
            ) RETURNING id
            """)
            .param("publicId", sp.publicId())
            .param("tenantId", sp.tenantId())
            .param("siteId", sp.siteId())
            .param("zoneId", sp.zoneId())
            .param("code", sp.code())
            .param("namesJson", toJsonObject(sp.displayNameI18n()))
            .param("hwType", sp.hardwareType().name())
            .param("status", sp.status().name())
            .query(Long.class)
            .single();

        for (Long serviceId : sp.mappedServiceIds()) {
            jdbcClient.sql("""
                INSERT INTO service_point_services (tenant_id, service_point_id, service_id)
                VALUES (:tenantId, :spId, :svcId)
                ON CONFLICT (service_point_id, service_id) DO NOTHING
                """)
                .param("tenantId", sp.tenantId())
                .param("spId", spId)
                .param("svcId", serviceId)
                .update();
        }
        return spId;
    }

    @Transactional(readOnly = true)
    public Optional<ServicePointView> findServicePointByPublicId(long tenantId, UUID spPublicId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, zone_id, code, display_name_i18n::text AS names_json,
                   hardware_type, status
            FROM service_points
            WHERE tenant_id = :tenantId AND public_id = :publicId
            """)
            .param("tenantId", tenantId)
            .param("publicId", spPublicId)
            .query((rs, rowNum) -> {
                long spId = rs.getLong("id");
                return new ServicePointView(
                    spId,
                    rs.getObject("public_id", UUID.class),
                    rs.getLong("tenant_id"),
                    rs.getLong("site_id"),
                    rs.getObject("zone_id", Long.class),
                    rs.getString("code"),
                    parseJsonMap(rs.getString("names_json")),
                    HardwareType.valueOf(rs.getString("hardware_type")),
                    ServicePointStatus.valueOf(rs.getString("status")),
                    findMappedServiceIds(tenantId, spId),
                    null
                );
            })
            .optional();
    }

    @Transactional(readOnly = true)
    public List<ServicePointView> findServicePointsBySite(long tenantId, long siteId) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            SELECT id, public_id, tenant_id, site_id, zone_id, code, display_name_i18n::text AS names_json,
                   hardware_type, status
            FROM service_points
            WHERE tenant_id = :tenantId AND site_id = :siteId
            ORDER BY id ASC
            """)
            .param("tenantId", tenantId)
            .param("siteId", siteId)
            .query((rs, rowNum) -> {
                long spId = rs.getLong("id");
                return new ServicePointView(
                    spId,
                    rs.getObject("public_id", UUID.class),
                    rs.getLong("tenant_id"),
                    rs.getLong("site_id"),
                    rs.getObject("zone_id", Long.class),
                    rs.getString("code"),
                    parseJsonMap(rs.getString("names_json")),
                    HardwareType.valueOf(rs.getString("hardware_type")),
                    ServicePointStatus.valueOf(rs.getString("status")),
                    findMappedServiceIds(tenantId, spId),
                    null
                );
            })
            .list();
    }

    @Transactional
    public void updateServicePointStatus(long tenantId, long spId, String newStatus) {
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        jdbcClient.sql("""
            UPDATE service_points
            SET status = :status, updated_at = now(), version = version + 1
            WHERE id = :id AND tenant_id = :tenantId
            """)
            .param("status", newStatus)
            .param("id", spId)
            .param("tenantId", tenantId)
            .update();
    }

    private Set<Long> findMappedServiceIds(long tenantId, long spId) {
        List<Long> ids = jdbcClient.sql("""
            SELECT service_id FROM service_point_services
            WHERE tenant_id = :tenantId AND service_point_id = :spId
            """)
            .param("tenantId", tenantId)
            .param("spId", spId)
            .query(Long.class)
            .list();
        return new LinkedHashSet<>(ids);
    }

    private static Map<String, String> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return Map.copyOf(MAPPER.readValue(json, MAP_TYPE));
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static String toJsonObject(Map<String, String> map) {
        if (map == null || map.isEmpty()) {
            return "{}";
        }
        return map.entrySet().stream()
            .map(e -> "\"" + escape(e.getKey()) + "\":\"" + escape(e.getValue()) + "\"")
            .collect(Collectors.joining(",", "{", "}"));
    }

    private static String escape(String v) {
        return v == null ? "" : v.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
