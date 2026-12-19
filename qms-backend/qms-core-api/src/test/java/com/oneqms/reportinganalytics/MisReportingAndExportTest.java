package com.oneqms.reportinganalytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.reportinganalytics.MisReportingService.ServiceSlaMetricInput;
import com.oneqms.tenantconfig.TenantConfigService;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MisReportingAndExportTest {

    @Test
    void flagsSlaBreachesInRedGeneratesSafeCsvAndExportsPerSiteLogicalBackup() {
        var config = new TenantConfigService(new AuditLedgerService());
        var reporting = new MisReportingService(config);

        var site = config.createSite(1L, "KCGMC-OPD", "KCGMC", "Asia/Kolkata", LocalTime.MIDNIGHT, "admin", "t0");
        config.createService(1L, site.publicId(), null, "OPD", Map.of("en", "OPD"), "O", 900, 600, false, false);

        var rows = reporting.evaluateSlaReport(List.of(
            new ServiceSlaMetricInput("OPD", 450, 420, 30, 500, 1200, 900, 320, 580, 600),
            new ServiceSlaMetricInput("LAB", 200, 195, 5, 300, 600, 900, 410, 720, 600)
        ));

        // OPD breached maxWait (1200 > 900); LAB breached maxService (720 > 600) (AC-21)
        assertThat(rows.get(0).waitSlaBreachedHighlightRed()).isTrue();
        assertThat(rows.get(0).serviceSlaBreachedHighlightRed()).isFalse();
        assertThat(rows.get(1).waitSlaBreachedHighlightRed()).isFalse();
        assertThat(rows.get(1).serviceSlaBreachedHighlightRed()).isTrue();

        String csv = reporting.exportSlaReportToCsv(rows);
        assertThat(csv).contains("OPD,450,420,30,500,1200,true,320,580,false");

        // Per-Site Logical Backup safe for DM-A & DM-B (GAP-09)
        var backup = reporting.exportPerSiteLogicalBackup(1L, site.publicId());
        assertThat(backup.site().code()).isEqualTo("KCGMC-OPD");
        assertThat(backup.services()).hasSize(1);
    }
}
