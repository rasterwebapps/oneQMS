package com.oneqms.reportinganalytics;

import java.util.List;

/**
 * Authoritative Release 1 MIS Report Catalog (FR-RPT-001..009).
 * Every report reads exclusively from pre-aggregated rollup tables or read replicas (never live OLTP token_events).
 */
public final class MisReportCatalog {

    private MisReportCatalog() {}

    public enum ReportType {
        FOOTFALL_MIX,
        SERVICE_WISE_BREAKUP,
        MONTHLY_TREND,
        OPERATOR_PRODUCTIVITY_ACTED_BY,
        MANDATORY_BREAKS,
        SKIPPED_NO_SHOW,
        TOKEN_REMARKS_AUDIT,
        OUT_OF_TURN_FORWARD_BACK_AUDIT,
        UNIFIED_GLOBAL_TOKEN_JOURNEY,
        WORKFORCE_STAFFING_HEATMAP
    }

    public record ReportDefinition(
        ReportType code,
        String title,
        String rollupSource,
        boolean supportsRedSlaHighlight,
        List<String> exportFormats
    ) {}

    private static final List<String> ALL_FORMATS = List.of("PDF", "XLSX", "CSV", "DOCX");

    public static List<ReportDefinition> allReports() {
        return List.of(
            new ReportDefinition(ReportType.FOOTFALL_MIX, "Footfall & Visitor Category Mix", "rollup_hourly_service_stats", true, ALL_FORMATS),
            new ReportDefinition(ReportType.SERVICE_WISE_BREAKUP, "Service-Wise Wait & Service SLA Breakup", "rollup_hourly_service_stats", true, ALL_FORMATS),
            new ReportDefinition(ReportType.MONTHLY_TREND, "Monthly Volume & SLA Trend", "rollup_hourly_service_stats", true, ALL_FORMATS),
            new ReportDefinition(ReportType.OPERATOR_PRODUCTIVITY_ACTED_BY, "Operator Productivity (incl. Headless actedBy)", "rollup_daily_operator_stats", true, ALL_FORMATS),
            new ReportDefinition(ReportType.MANDATORY_BREAKS, "Operator Mandatory Break Reason Summary", "rollup_daily_operator_stats", false, ALL_FORMATS),
            new ReportDefinition(ReportType.SKIPPED_NO_SHOW, "Skipped, Reinstated & No-Show Audit", "rollup_hourly_service_stats", true, ALL_FORMATS),
            new ReportDefinition(ReportType.TOKEN_REMARKS_AUDIT, "Immutable Token Remarks Audit Trail", "read_replica:token_remarks", false, ALL_FORMATS),
            new ReportDefinition(ReportType.OUT_OF_TURN_FORWARD_BACK_AUDIT, "Out-of-Turn & Forward-Back Override Audit", "read_replica:token_events_archive", false, ALL_FORMATS),
            new ReportDefinition(ReportType.UNIFIED_GLOBAL_TOKEN_JOURNEY, "Unified Cross-Area Global Token Journey", "read_replica:token_journeys", true, ALL_FORMATS),
            new ReportDefinition(ReportType.WORKFORCE_STAFFING_HEATMAP, "Hourly Arrival & Staffing Heatmap", "rollup_hourly_service_stats", true, ALL_FORMATS)
        );
    }
}
