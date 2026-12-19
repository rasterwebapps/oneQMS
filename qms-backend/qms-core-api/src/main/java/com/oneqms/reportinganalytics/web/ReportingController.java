package com.oneqms.reportinganalytics.web;

import com.oneqms.reportinganalytics.MisDocumentExportRenderer;
import com.oneqms.reportinganalytics.MisReportCatalog;
import com.oneqms.reportinganalytics.MisReportingService;
import com.oneqms.reportinganalytics.MisReportingService.PerSiteLogicalBackup;
import com.oneqms.reportinganalytics.MisReportingService.ServiceSlaMetricInput;
import com.oneqms.reportinganalytics.MisReportingService.ServiceSlaReportRow;
import com.oneqms.shared.QmsException;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MIS Reporting (9+ R1 Reports, PDF/XLSX/DOCX/CSV with Red SLA Highlighting — AC-21)
 * & Per-Site Logical Backup Export API (FR-RPT, GAP-09).
 */
@RestController
@RequestMapping("/api/v1")
public class ReportingController {

    private final MisReportingService reportingService;
    private final MisDocumentExportRenderer exportRenderer;

    public ReportingController(
        MisReportingService reportingService,
        MisDocumentExportRenderer exportRenderer
    ) {
        this.reportingService = reportingService;
        this.exportRenderer = exportRenderer;
    }

    public record SlaExportRequest(String title, List<ServiceSlaMetricInput> metrics) {}

    @GetMapping("/reports/catalog")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','ANALYST','AUDITOR') or hasAuthority('SCOPE_report:read')")
    public List<MisReportCatalog.ReportDefinition> listReportCatalog() {
        return MisReportCatalog.allReports();
    }

    @GetMapping("/reports/sites/{siteId}/summary")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','ANALYST','AUDITOR') or hasAuthority('SCOPE_report:read')")
    public List<ServiceSlaReportRow> getSiteSummary(
        @PathVariable UUID siteId,
        @RequestParam(value = "businessDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate
    ) {
        return reportingService.getSiteSummaryRollups(TenantContext.requireTenantId(), siteId, businessDate);
    }

    @GetMapping(value = "/reports/sites/{siteId}/export.csv", produces = "text/csv; charset=UTF-8")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','ANALYST') or hasAuthority('SCOPE_report:export')")
    public ResponseEntity<byte[]> exportSiteSummaryCsv(
        @PathVariable UUID siteId,
        @RequestParam(value = "businessDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate businessDate
    ) {
        List<ServiceSlaReportRow> rows = reportingService.getSiteSummaryRollups(
            TenantContext.requireTenantId(), siteId, businessDate
        );
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=oneqms-site-sla-report.csv")
            .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
            .body(reportingService.exportSlaReportToCsv(rows).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/reports/sla/export/{format}")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','ANALYST') or hasAuthority('SCOPE_report:export')")
    public ResponseEntity<byte[]> exportSlaReport(
        @PathVariable String format,
        @Valid @RequestBody SlaExportRequest req
    ) {
        String title = (req.title() == null || req.title().isBlank()) ? "oneQMS SLA Report" : req.title();
        List<ServiceSlaReportRow> rows = reportingService.evaluateSlaReport(req.metrics() == null ? List.of() : req.metrics());
        return switch (format.toLowerCase()) {
            case "pdf" -> ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=oneqms-sla-report.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(exportRenderer.renderSlaPdf(title, rows));
            case "xlsx" -> ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=oneqms-sla-report.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(exportRenderer.renderSlaXlsx(title, rows));
            case "docx" -> ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=oneqms-sla-report.docx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .body(exportRenderer.renderSlaDocx(title, rows));
            case "csv" -> ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=oneqms-sla-report.csv")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(reportingService.exportSlaReportToCsv(rows).getBytes(StandardCharsets.UTF_8));
            default -> throw QmsException.badRequest("UNSUPPORTED_EXPORT_FORMAT", "Supported formats: pdf, xlsx, docx, csv");
        };
    }

    @PostMapping("/sites/{siteId}/backup")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN') or hasAuthority('SCOPE_report:export')")
    public PerSiteLogicalBackup exportSiteBackup(@PathVariable UUID siteId) {
        return reportingService.exportPerSiteLogicalBackup(TenantContext.requireTenantId(), siteId);
    }
}
