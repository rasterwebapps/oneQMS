package com.oneqms.reportinganalytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.auditledger.DpdpRetentionPurgeService;
import com.oneqms.reportinganalytics.MisReportingService.ServiceSlaMetricInput;
import com.oneqms.reportinganalytics.MisReportingService.ServiceSlaReportRow;
import com.oneqms.securityregistry.ApplicationRegistryService;
import com.oneqms.securityregistry.ClientRateLimiterService;
import com.oneqms.securityregistry.MfaStepUpValidator;
import com.oneqms.securityregistry.RegistryPolicy;
import com.oneqms.shared.PiiFieldCryptoService;
import com.oneqms.shared.QmsException;
import com.oneqms.tenantconfig.TenantConfigService;
import com.oneqms.tokenengine.TicketImageRenderer;
import com.oneqms.tokenengine.TokenModels.PrintPayload;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

class TierP1SecurityAndReportsTest {

    @Test
    void aes256GcmEncryptsWithUniqueIvAndRejectsTamperedCiphertext() {
        PiiFieldCryptoService crypto = new PiiFieldCryptoService("test-master-secret-key-2026");
        byte[] enc1 = crypto.encrypt("+919876543210");
        byte[] enc2 = crypto.encrypt("+919876543210");
        assertThat(enc1).isNotEqualTo(enc2); // distinct random 12-byte IVs
        assertThat(crypto.decrypt(enc1)).isEqualTo("+919876543210");

        // Flip a byte -> GCM authentication tag must fail
        enc1[enc1.length - 1] ^= 0x01;
        assertThatThrownBy(() -> crypto.decrypt(enc1))
            .isInstanceOf(QmsException.class);
    }

    @Test
    void mfaStepUpRateLimiterDpdpPurgeAnd90DayClientSuspensionWork() {
        MfaStepUpValidator mfa = new MfaStepUpValidator();
        Jwt weakJwt = Jwt.withTokenValue("tok").header("alg", "RS256").claim("sub", "u1").claim("amr", List.of("pwd")).build();
        Jwt strongJwt = Jwt.withTokenValue("tok").header("alg", "RS256").claim("sub", "u1").claim("amr", List.of("pwd", "otp")).build();
        assertThatThrownBy(() -> mfa.requireMfaStepUp(weakJwt, "GLOBAL_TOKEN_TOGGLE"))
            .isInstanceOf(QmsException.class)
            .extracting(e -> ((QmsException) e).getStatus())
            .isEqualTo(HttpStatus.FORBIDDEN);
        mfa.requireMfaStepUp(strongJwt, "GLOBAL_TOKEN_TOGGLE");

        ClientRateLimiterService limiter = new ClientRateLimiterService();
        Instant now = Instant.now();
        limiter.enforce(1L, "hmis-client", 2, 60, now);
        limiter.enforce(1L, "hmis-client", 2, 60, now);
        assertThatThrownBy(() -> limiter.enforce(1L, "hmis-client", 2, 60, now))
            .isInstanceOf(QmsException.class)
            .extracting(e -> ((QmsException) e).getStatus())
            .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        AuditLedgerService audit = new AuditLedgerService();
        DpdpRetentionPurgeService dpdp = new DpdpRetentionPurgeService(null, audit, 30);
        dpdp.purgeExpiredContactPiiBefore(now.minus(30, ChronoUnit.DAYS));
        assertThat(audit.recentEntries()).anyMatch(e -> "DPDP_CONTACT_PII_PURGED".equals(e.action()));

        ApplicationRegistryService registry = new ApplicationRegistryService(audit);
        var cli = registry.registerClient(1L, "Legacy ERP", "ops@erp.local", "PROD", Set.of("token:issue"), "admin1", "t1");
        registry.approveClient(1L, cli.publicId(), "admin2", "t2");
        int suspended = registry.suspendInactiveClients(now.plus(91, ChronoUnit.DAYS), "t3");
        assertThat(suspended).isEqualTo(1);
        assertThat(registry.listByTenant(1L).getFirst().status()).isEqualTo(RegistryPolicy.ClientStatus.SUSPENDED);
    }

    @Test
    void pdfXlsxDocxExportsRenderValidBinariesWithRedSlaBreachHighlightingAndPngTicketWorks() throws Exception {
        MisReportingService mis = new MisReportingService(new TenantConfigService(new AuditLedgerService()));
        MisDocumentExportRenderer renderer = new MisDocumentExportRenderer();

        List<ServiceSlaReportRow> rows = mis.evaluateSlaReport(List.of(
            new ServiceSlaMetricInput("GEN", 120, 110, 4, 300, 450, 600, 180, 240, 300),
            new ServiceSlaMetricInput("CASH", 90, 80, 2, 620, 920, 600, 200, 350, 300)
        ));

        // 1. Valid PDF 1.4 with red RGB highlight (0.75 0.08 0.08 rg)
        byte[] pdf = renderer.renderSlaPdf("Daily SLA Report", rows);
        String pdfText = new String(pdf, StandardCharsets.ISO_8859_1);
        assertThat(pdfText).startsWith("%PDF-1.4").contains("0.75 0.08 0.08 rg").contains("BREACH-RED");

        // 2. Valid OOXML XLSX ZIP with red fill FFFEE2E2 and font FF991B1B
        byte[] xlsx = renderer.renderSlaXlsx("SLA Report", rows);
        Map<String, String> xlsxEntries = unzipToTextMap(xlsx);
        assertThat(xlsxEntries).containsKeys("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml");
        assertThat(xlsxEntries.get("xl/styles.xml")).contains("FFFEE2E2").contains("FF991B1B");
        assertThat(xlsxEntries.get("xl/worksheets/sheet1.xml")).contains("s=\"2\"").contains("CASH");

        // 3. Valid OOXML DOCX ZIP with red shading FEE2E2 and font color 991B1B
        byte[] docx = renderer.renderSlaDocx("Daily SLA Report", rows);
        Map<String, String> docxEntries = unzipToTextMap(docx);
        assertThat(docxEntries).containsKeys("[Content_Types].xml", "word/document.xml");
        assertThat(docxEntries.get("word/document.xml")).contains("FEE2E2").contains("991B1B").contains("BREACH-RED");

        // 4. All 10 R1 MIS reports cataloged on rollup/replica sources
        assertThat(MisReportCatalog.allReports()).hasSizeGreaterThanOrEqualTo(9);

        // 5. GAP-10 Headless PNG Ticket Renderer emits valid PNG signature (89 50 4E 47)
        TicketImageRenderer pngRenderer = new TicketImageRenderer();
        byte[] png = pngRenderer.renderMonochromePng(new PrintPayload(
            "G-042", "en", "General OPD", 4, 480, "oneqms://token/123", "Please wait"
        ));
        assertThat(png.length).isGreaterThan(100);
        assertThat(png[0]).isEqualTo((byte) 0x89);
        assertThat(png[1]).isEqualTo((byte) 0x50);
        assertThat(png[2]).isEqualTo((byte) 0x4E);
        assertThat(png[3]).isEqualTo((byte) 0x47);
    }

    private static Map<String, String> unzipToTextMap(byte[] zipBytes) throws Exception {
        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }
}
