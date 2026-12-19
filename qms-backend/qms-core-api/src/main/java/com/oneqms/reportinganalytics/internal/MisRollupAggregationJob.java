package com.oneqms.reportinganalytics.internal;

import com.oneqms.shared.TenantRlsEnforcer;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scheduled Hourly/Daily MIS Rollup Aggregator (DR-006, V011).
 * Iterates active tenants with strict RLS context and populates rollup_hourly_service_stats
 * so MIS dashboards never scan live OLTP token_events.
 */
@Component
public class MisRollupAggregationJob {

    private static final Logger log = LoggerFactory.getLogger(MisRollupAggregationJob.class);

    private final JdbcClient jdbcClient;
    private final TenantRlsEnforcer rlsEnforcer;

    public MisRollupAggregationJob(JdbcClient jdbcClient) {
        this(jdbcClient, new TenantRlsEnforcer());
    }

    @Autowired
    public MisRollupAggregationJob(
        @Autowired(required = false) JdbcClient jdbcClient,
        @Autowired(required = false) TenantRlsEnforcer rlsEnforcer
    ) {
        this.jdbcClient = jdbcClient;
        this.rlsEnforcer = rlsEnforcer != null ? rlsEnforcer : new TenantRlsEnforcer();
    }

    @Scheduled(cron = "${qms.reporting.rollup-cron:0 5 * * * *}")
    @Transactional
    public int refreshHourlyServiceRollups() {
        if (jdbcClient == null) {
            return 0;
        }
        List<Long> activeTenants = jdbcClient.sql("SELECT id FROM tenants WHERE status = 'ACTIVE'")
            .query(Long.class)
            .list();
        int totalUpdated = 0;
        for (Long tenantId : activeTenants) {
            totalUpdated += refreshForTenant(tenantId);
        }
        log.info("MIS hourly rollup refresh upserted {} rows across {} active tenants", totalUpdated, activeTenants.size());
        return totalUpdated;
    }

    @Transactional
    public int refreshForTenant(long tenantId) {
        if (jdbcClient == null) {
            return 0;
        }
        rlsEnforcer.applyTenant(jdbcClient, tenantId);
        return jdbcClient.sql("""
            INSERT INTO rollup_hourly_service_stats (
                tenant_id, site_id, service_id, bucket_hour_utc,
                tokens_issued, tokens_completed, tokens_skipped,
                avg_wait_seconds, max_wait_seconds, avg_service_seconds, max_service_seconds,
                wait_sla_breaches, service_sla_breaches
            )
            SELECT
                s.tenant_id,
                s.site_id,
                s.service_id,
                date_trunc('hour', s.enqueued_at) AS bucket_hour_utc,
                COUNT(*)::INT AS tokens_issued,
                COUNT(*) FILTER (WHERE s.stage_status = 'COMPLETED')::INT AS tokens_completed,
                COUNT(*) FILTER (WHERE s.stage_status IN ('SKIPPED', 'NO_SHOW'))::INT AS tokens_skipped,
                COALESCE(AVG(EXTRACT(EPOCH FROM (s.called_at - s.enqueued_at))) FILTER (WHERE s.called_at IS NOT NULL), 0)::INT,
                COALESCE(MAX(EXTRACT(EPOCH FROM (s.called_at - s.enqueued_at))) FILTER (WHERE s.called_at IS NOT NULL), 0)::INT,
                COALESCE(AVG(EXTRACT(EPOCH FROM (s.completed_at - s.serving_started_at))) FILTER (WHERE s.completed_at IS NOT NULL AND s.serving_started_at IS NOT NULL), 0)::INT,
                COALESCE(MAX(EXTRACT(EPOCH FROM (s.completed_at - s.serving_started_at))) FILTER (WHERE s.completed_at IS NOT NULL AND s.serving_started_at IS NOT NULL), 0)::INT,
                COUNT(*) FILTER (WHERE s.wait_breached)::INT,
                COUNT(*) FILTER (WHERE s.service_breached)::INT
            FROM token_stages s
            WHERE s.tenant_id = :tenantId
              AND s.enqueued_at >= now() - INTERVAL '2 hours'
            GROUP BY s.tenant_id, s.site_id, s.service_id, date_trunc('hour', s.enqueued_at)
            ON CONFLICT (tenant_id, site_id, service_id, bucket_hour_utc)
            DO UPDATE SET
                tokens_issued = EXCLUDED.tokens_issued,
                tokens_completed = EXCLUDED.tokens_completed,
                tokens_skipped = EXCLUDED.tokens_skipped,
                avg_wait_seconds = EXCLUDED.avg_wait_seconds,
                max_wait_seconds = EXCLUDED.max_wait_seconds,
                avg_service_seconds = EXCLUDED.avg_service_seconds,
                max_service_seconds = EXCLUDED.max_service_seconds,
                wait_sla_breaches = EXCLUDED.wait_sla_breaches,
                service_sla_breaches = EXCLUDED.service_sla_breaches
            """)
            .param("tenantId", tenantId)
            .update();
    }
}
