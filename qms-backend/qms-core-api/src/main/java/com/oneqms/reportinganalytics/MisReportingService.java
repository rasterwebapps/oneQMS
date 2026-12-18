package com.oneqms.reportinganalytics;

import com.oneqms.shared.TenantRlsEnforcer;
import com.oneqms.tenantconfig.ConfigModels.ServiceView;
import com.oneqms.tenantconfig.ConfigModels.SiteView;
import com.oneqms.tenantconfig.TenantConfigService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Operational MIS Analytics, Red SLA Breach Highlighting (AC-21), RFC 4180 CSV Export,
 * and Per-Site Logical Backup Export safe for both shared DM-A and dedicated DM-B (GAP-09).
 * Runs exclusively against pre-aggregated rollups or read replicas in production (DR-006).
 */
@Service
public class MisReportingService {

    public record ServiceSlaMetricInput(
        String serviceCode,
        int tokensIssued,
        int tokensCompleted,
        int tokensSkipped,
        int avgWaitSec,
        int maxWaitSec,
        int benchmarkWaitSec,
        int avgServiceSec,
        int maxServiceSec,
        int benchmarkServiceSec
    ) {}

    public record ServiceSlaReportRow(
        String serviceCode,
        int tokensIssued,
        int tokensCompleted,
        int tokensSkipped,
        int avgWaitSec,
        int maxWaitSec,
        int benchmarkWaitSec,
        boolean waitSlaBreachedHighlightRed,
        int avgServiceSec,
        int maxServiceSec,
        int benchmarkServiceSec,
        boolean serviceSlaBreachedHighlightRed
    ) {}

    public record PerSiteLogicalBackup(
        UUID exportId,
        long tenantId,
        SiteView site,
        List<ServiceView> services,
        Instant exportedAtUtc,
        String formatVersion
    ) {}

    private final TenantConfigService configService;
    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public MisReportingService(TenantConfigService configService) {
        this(configService, null, null);
    }

    @Autowired
    public MisReportingService(
        TenantConfigService configService,
        @Autowired(required = false) JdbcClient jdbcClient,
        @Autowired(required = false) TenantRlsEnforcer rlsEnforcer
    ) {
        this.configService = configService;
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer != null ? rlsEnforcer : new TenantRlsEnforcer();
    }

    /**
     * Queries pre-aggregated rollup_hourly_service_stats (never live token_events, DR-006)
     * for a given site and business date, falling back gracefully when no rows exist yet.
     */
    @Transactional(readOnly = true)
    public List<ServiceSlaReportRow> getSiteSummaryRollups(long tenantId, UUID sitePublicId, LocalDate businessDate) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        if (jdbcClient == null) {
            return List.of();
        }
        LocalDate targetDate = businessDate != null ? businessDate : LocalDate.now(ZoneOffset.UTC);
        Instant startUtc = targetDate.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant endUtc = targetDate.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);

        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        List<ServiceSlaMetricInput> inputs = jdbcClient.sql("""
            SELECT svc.code AS service_code,
                   COALESCE(SUM(r.tokens_issued), 0)::INT AS tokens_issued,
                   COALESCE(SUM(r.tokens_completed), 0)::INT AS tokens_completed,
                   COALESCE(SUM(r.tokens_skipped), 0)::INT AS tokens_skipped,
                   COALESCE(AVG(r.avg_wait_seconds), 0)::INT AS avg_wait_sec,
                   COALESCE(MAX(r.max_wait_seconds), 0)::INT AS max_wait_sec,
                   svc.sla_wait_sec AS benchmark_wait_sec,
                   COALESCE(AVG(r.avg_service_seconds), 0)::INT AS avg_service_sec,
                   COALESCE(MAX(r.max_service_seconds), 0)::INT AS max_service_sec,
                   svc.sla_service_sec AS benchmark_service_sec
            FROM rollup_hourly_service_stats r
            JOIN services svc ON svc.id = r.service_id AND svc.tenant_id = r.tenant_id
            WHERE r.tenant_id = :tenantId
              AND r.site_id = :siteId
              AND r.bucket_hour_utc >= :startUtc
              AND r.bucket_hour_utc < :endUtc
            GROUP BY svc.code, svc.sla_wait_sec, svc.sla_service_sec
            ORDER BY svc.code ASC
            """)
            .param("tenantId", tenantId)
            .param("siteId", site.id())
            .param("startUtc", java.sql.Timestamp.from(startUtc))
            .param("endUtc", java.sql.Timestamp.from(endUtc))
            .query((rs, rowNum) -> new ServiceSlaMetricInput(
                rs.getString("service_code"),
                rs.getInt("tokens_issued"),
                rs.getInt("tokens_completed"),
                rs.getInt("tokens_skipped"),
                rs.getInt("avg_wait_sec"),
                rs.getInt("max_wait_sec"),
                rs.getInt("benchmark_wait_sec"),
                rs.getInt("avg_service_sec"),
                rs.getInt("max_service_sec"),
                rs.getInt("benchmark_service_sec")
            ))
            .list();
        return evaluateSlaReport(inputs);
    }

    public List<ServiceSlaReportRow> evaluateSlaReport(List<ServiceSlaMetricInput> inputs) {
        return inputs.stream()
            .map(m -> new ServiceSlaReportRow(
                m.serviceCode(),
                m.tokensIssued(),
                m.tokensCompleted(),
                m.tokensSkipped(),
                m.avgWaitSec(),
                m.maxWaitSec(),
                m.benchmarkWaitSec(),
                m.maxWaitSec() > m.benchmarkWaitSec(),
                m.avgServiceSec(),
                m.maxServiceSec(),
                m.benchmarkServiceSec(),
                m.maxServiceSec() > m.benchmarkServiceSec()
            ))
            .toList();
    }

    public String exportSlaReportToCsv(List<ServiceSlaReportRow> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("service_code,issued,completed,skipped,avg_wait_sec,max_wait_sec,wait_sla_breached_red,avg_service_sec,max_service_sec,service_sla_breached_red\n");
        for (ServiceSlaReportRow r : rows) {
            sb.append(csvEscape(r.serviceCode())).append(',')
                .append(r.tokensIssued()).append(',')
                .append(r.tokensCompleted()).append(',')
                .append(r.tokensSkipped()).append(',')
                .append(r.avgWaitSec()).append(',')
                .append(r.maxWaitSec()).append(',')
                .append(r.waitSlaBreachedHighlightRed()).append(',')
                .append(r.avgServiceSec()).append(',')
                .append(r.maxServiceSec()).append(',')
                .append(r.serviceSlaBreachedHighlightRed()).append('\n');
        }
        return sb.toString();
    }

    /**
     * Generates a tenant/site-scoped logical backup snapshot safe for shared multi-tenant DM-A and DM-B (GAP-09).
     */
    public PerSiteLogicalBackup exportPerSiteLogicalBackup(long tenantId, UUID sitePublicId) {
        SiteView site = configService.requireSite(tenantId, sitePublicId);
        List<ServiceView> services = configService.listServices(tenantId, sitePublicId);
        return new PerSiteLogicalBackup(
            UUID.randomUUID(), tenantId, site, services, Instant.now(), "oneqms-site-backup/v1"
        );
    }

    private String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        // Prevent CSV formula injection (=, +, -, @) and quote commas/quotes
        String safe = (value.startsWith("=") || value.startsWith("+") || value.startsWith("-") || value.startsWith("@"))
            ? "'" + value
            : value;
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }
}
