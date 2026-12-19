package com.oneqms.reportinganalytics;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Phase 4 BI Cold Archive Exporter (FR-RPT-010, GAP-09).
 * Exports anonymized, PII-stripped NDJSON batches + SHA-256 manifest ready for Parquet/DuckDB ingestion.
 */
@Service
public class BiColdArchiveExporter {

    public record AnonymizedJourneyRow(
        String journeyPublicId,
        long tenantId,
        long siteId,
        LocalDate businessDate,
        String serviceCode,
        int waitSeconds,
        int serviceSeconds,
        String finalStatus
    ) {}

    public record BiArchiveBundle(
        String archiveFileName,
        int rowCount,
        String sha256Hex,
        byte[] ndjsonBytes,
        Instant generatedAtUtc
    ) {}

    public BiArchiveBundle exportAnonymizedBatch(long tenantId, LocalDate fromDate, LocalDate toDate, List<AnonymizedJourneyRow> rows) {
        StringBuilder sb = new StringBuilder();
        for (AnonymizedJourneyRow r : rows) {
            sb.append("{\"journeyPublicId\":\"").append(r.journeyPublicId())
                .append("\",\"tenantId\":").append(r.tenantId())
                .append(",\"siteId\":").append(r.siteId())
                .append(",\"businessDate\":\"").append(r.businessDate())
                .append("\",\"serviceCode\":\"").append(r.serviceCode())
                .append("\",\"waitSeconds\":").append(r.waitSeconds())
                .append(",\"serviceSeconds\":").append(r.serviceSeconds())
                .append(",\"finalStatus\":\"").append(r.finalStatus())
                .append("\"}\n");
        }
        byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
        String sha256 = sha256Hex(bytes);
        String fileName = "tenants/" + tenantId + "/cold-archive/journeys_" + fromDate + "_to_" + toDate + ".ndjson";
        return new BiArchiveBundle(fileName, rows.size(), sha256, bytes, Instant.now());
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
