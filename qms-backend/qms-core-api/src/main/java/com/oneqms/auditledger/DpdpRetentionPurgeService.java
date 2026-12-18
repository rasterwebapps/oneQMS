package com.oneqms.auditledger;

import com.oneqms.shared.TenantRlsEnforcer;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Automated India DPDP / Privacy Data Retention Purge Service (DEC-13).
 * Iterates active tenants with strict RLS context, respects each tenant's retention_policy.contactPiiDays,
 * and nullifies expired optional contact_encrypted PII while preserving anonymized statistical rows.
 */
@Service
public class DpdpRetentionPurgeService {

    private static final Logger log = LoggerFactory.getLogger(DpdpRetentionPurgeService.class);

    private record TenantRetention(long tenantId, int contactPiiDays) {}

    private final JdbcClient jdbcClient;
    private final AuditLedgerService auditLedger;
    private final TenantRlsEnforcer rlsEnforcer;
    private final int defaultContactPiiRetentionDays;

    public DpdpRetentionPurgeService(
        JdbcClient jdbcClient,
        AuditLedgerService auditLedger,
        int defaultContactPiiRetentionDays
    ) {
        this(jdbcClient, auditLedger, new TenantRlsEnforcer(), defaultContactPiiRetentionDays);
    }

    @Autowired
    public DpdpRetentionPurgeService(
        @Autowired(required = false) JdbcClient jdbcClient,
        AuditLedgerService auditLedger,
        @Autowired(required = false) TenantRlsEnforcer rlsEnforcer,
        @Value("${qms.privacy.contact-pii-retention-days:30}") int defaultContactPiiRetentionDays
    ) {
        this.jdbcClient = jdbcClient;
        this.auditLedger = auditLedger;
        this.rlsEnforcer = rlsEnforcer != null ? rlsEnforcer : new TenantRlsEnforcer();
        this.defaultContactPiiRetentionDays = Math.max(1, defaultContactPiiRetentionDays);
    }

    @Scheduled(cron = "${qms.privacy.purge-cron:0 30 2 * * *}")
    @Transactional
    public int purgeExpiredContactPii() {
        if (jdbcClient == null) {
            return purgeExpiredContactPiiBefore(Instant.now().minus(defaultContactPiiRetentionDays, ChronoUnit.DAYS));
        }
        List<TenantRetention> tenants = jdbcClient.sql("""
            SELECT id,
                   GREATEST(1, COALESCE((retention_policy->>'contactPiiDays')::INT, :defaultDays)) AS contact_pii_days
            FROM tenants
            WHERE status = 'ACTIVE'
            """)
            .param("defaultDays", defaultContactPiiRetentionDays)
            .query((rs, rowNum) -> new TenantRetention(rs.getLong("id"), rs.getInt("contact_pii_days")))
            .list();

        int totalScrubbed = 0;
        Instant now = Instant.now();
        for (TenantRetention t : tenants) {
            Instant cutoff = now.minus(t.contactPiiDays(), ChronoUnit.DAYS);
            totalScrubbed += purgeForTenantBefore(t.tenantId(), cutoff);
        }
        log.info("DPDP scheduled purge completed totalScrubbed={} tenants={}", totalScrubbed, tenants.size());
        return totalScrubbed;
    }

    @Transactional
    public int purgeForTenantBefore(long tenantId, Instant cutoffUtc) {
        int scrubbed = 0;
        if (jdbcClient != null) {
            rlsEnforcer.applyTenant(jdbcClient, tenantId);
            scrubbed = jdbcClient.sql("""
                UPDATE token_journeys
                SET contact_encrypted = NULL,
                    display_label = NULL
                WHERE tenant_id = :tenantId
                  AND contact_encrypted IS NOT NULL
                  AND issued_at < :cutoff
                """)
                .param("tenantId", tenantId)
                .param("cutoff", Timestamp.from(cutoffUtc))
                .update();
        }
        auditLedger.record(new AuditLedgerService.AuditEntry(
            tenantId, "system-dpdp-purge", null, "internal",
            "DPDP_CONTACT_PII_PURGED", "TOKEN_JOURNEY", "BATCH",
            "ALLOW", "Scrubbed contact PII rows=" + scrubbed + " cutoff=" + cutoffUtc,
            "dpdp-purge", Instant.now()
        ));
        return scrubbed;
    }

    @Transactional
    public int purgeExpiredContactPiiBefore(Instant cutoffUtc) {
        if (jdbcClient == null) {
            auditLedger.record(new AuditLedgerService.AuditEntry(
                1L, "system-dpdp-purge", null, "internal",
                "DPDP_CONTACT_PII_PURGED", "TOKEN_JOURNEY", "BATCH",
                "ALLOW", "Scrubbed contact PII rows=0 cutoff=" + cutoffUtc,
                "dpdp-purge", Instant.now()
            ));
            return 0;
        }
        List<Long> tenantIds = jdbcClient.sql("SELECT id FROM tenants WHERE status = 'ACTIVE'")
            .query(Long.class)
            .list();
        int total = 0;
        for (Long tenantId : tenantIds) {
            total += purgeForTenantBefore(tenantId, cutoffUtc);
        }
        log.info("DPDP purge completed scrubbedRows={} cutoffUtc={}", total, cutoffUtc);
        return total;
    }
}
