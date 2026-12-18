package com.oneqms.reportinganalytics;

import com.oneqms.reportinganalytics.MisReportingService.ServiceSlaReportRow;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Component;

/**
 * Pure-JDK 25 multi-format MIS report exporter (PDF 1.4, OOXML XLSX, OOXML DOCX)
 * with explicit Red SLA breach highlighting (AC-21) and zero AGPLv3/proprietary dependencies.
 */
@Component
public class MisDocumentExportRenderer {

    /**
     * Generates a valid PDF 1.4 document with red RGB (0.75 0.08 0.08 rg) highlighting on SLA-breached rows.
     */
    public byte[] renderSlaPdf(String title, List<ServiceSlaReportRow> rows) {
        StringBuilder stream = new StringBuilder();
        stream.append("BT\n/F1 14 Tf\n40 760 Td\n0 0 0 rg\n(").append(pdfEscape(title)).append(") Tj\n");
        stream.append("/F1 9 Tf\n0 -22 Td\n(Service | Issued | Done | Skip | AvgWait(s) | MaxWait(s) | WaitSLA | AvgSvc(s) | SvcSLA) Tj\n");

        int yOffset = -16;
        for (ServiceSlaReportRow r : rows) {
            boolean red = r.waitSlaBreachedHighlightRed() || r.serviceSlaBreachedHighlightRed();
            String colorOp = red ? "0.75 0.08 0.08 rg" : "0.08 0.12 0.18 rg";
            String line = String.format(
                "%s | %d | %d | %d | %d | %d | %s | %d | %s",
                r.serviceCode(), r.tokensIssued(), r.tokensCompleted(), r.tokensSkipped(),
                r.avgWaitSec(), r.maxWaitSec(),
                r.waitSlaBreachedHighlightRed() ? "BREACH-RED" : "OK",
                r.avgServiceSec(),
                r.serviceSlaBreachedHighlightRed() ? "BREACH-RED" : "OK"
            );
            stream.append("0 ").append(yOffset).append(" Td\n")
                .append(colorOp).append("\n(").append(pdfEscape(line)).append(") Tj\n");
        }
        stream.append("ET\n");
        byte[] contentBytes = stream.toString().getBytes(StandardCharsets.ISO_8859_1);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        writeAscii(out, "%PDF-1.4\n");

        offsets.add(out.size());
        writeAscii(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");

        offsets.add(out.size());
        writeAscii(out, "5 0 obj\n<< /Length " + contentBytes.length + " >>\nstream\n");
        out.writeBytes(contentBytes);
        writeAscii(out, "endstream\nendobj\n");

        int xrefPos = out.size();
        writeAscii(out, "xref\n0 6\n0000000000 65535 f \n");
        for (int off : offsets) {
            writeAscii(out, String.format("%010d 00000 n \n", off));
        }
        writeAscii(out, "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + xrefPos + "\n%%EOF\n");
        return out.toByteArray();
    }

    /**
     * Generates a valid OOXML .xlsx spreadsheet with red fill (#FEE2E2) & red bold font (#991B1B)
     * style index 2 applied to SLA-breached rows (AC-21).
     */
    public byte[] renderSlaXlsx(String sheetTitle, List<ServiceSlaReportRow> rows) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            putZipEntry(zip, "[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                </Types>
                """);

            putZipEntry(zip, "_rels/.rels", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>
                """);

            putZipEntry(zip, "xl/_rels/workbook.xml.rels", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
                </Relationships>
                """);

            putZipEntry(zip, "xl/workbook.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="%s" sheetId="1" r:id="rId1"/></sheets>
                </workbook>
                """.formatted(xmlEscape(sheetTitle.length() > 30 ? sheetTitle.substring(0, 30) : sheetTitle)));

            // Style 0 = normal, Style 1 = header bold, Style 2 = RED SLA BREACH (#FEE2E2 fill + #991B1B bold text)
            putZipEntry(zip, "xl/styles.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <fonts count="3">
                    <font><sz val="11"/><name val="Calibri"/></font>
                    <font><b/><sz val="11"/><name val="Calibri"/></font>
                    <font><b/><color rgb="FF991B1B"/><sz val="11"/><name val="Calibri"/></font>
                  </fonts>
                  <fills count="3">
                    <fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill>
                    <fill><patternFill patternType="solid"><fgColor rgb="FFFEE2E2"/></patternFill></fill>
                  </fills>
                  <borders count="1"><border/></borders>
                  <cellXfs count="3">
                    <xf fontId="0" fillId="0" borderId="0"/>
                    <xf fontId="1" fillId="0" borderId="0" applyFont="1"/>
                    <xf fontId="2" fillId="2" borderId="0" applyFont="1" applyFill="1"/>
                  </cellXfs>
                </styleSheet>
                """);

            StringBuilder sheet = new StringBuilder();
            sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
            sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            sheet.append(xlsxRow(1, 1, List.of("Service", "Issued", "Completed", "Skipped", "AvgWaitSec", "MaxWaitSec", "WaitSLA", "AvgSvcSec", "SvcSLA")));
            int rowIdx = 2;
            for (ServiceSlaReportRow r : rows) {
                int style = (r.waitSlaBreachedHighlightRed() || r.serviceSlaBreachedHighlightRed()) ? 2 : 0;
                sheet.append(xlsxRow(rowIdx++, style, List.of(
                    r.serviceCode(),
                    String.valueOf(r.tokensIssued()),
                    String.valueOf(r.tokensCompleted()),
                    String.valueOf(r.tokensSkipped()),
                    String.valueOf(r.avgWaitSec()),
                    String.valueOf(r.maxWaitSec()),
                    r.waitSlaBreachedHighlightRed() ? "BREACH" : "OK",
                    String.valueOf(r.avgServiceSec()),
                    r.serviceSlaBreachedHighlightRed() ? "BREACH" : "OK"
                )));
            }
            sheet.append("</sheetData></worksheet>");
            putZipEntry(zip, "xl/worksheets/sheet1.xml", sheet.toString());
        } catch (IOException e) {
            throw new IllegalStateException("XLSX generation failed", e);
        }
        return baos.toByteArray();
    }

    /**
     * Generates a valid OOXML .docx Word report with red shading (#FEE2E2) & red text (#991B1B)
     * on SLA-breached rows (AC-21).
     */
    public byte[] renderSlaDocx(String title, List<ServiceSlaReportRow> rows) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            putZipEntry(zip, "[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
                """);

            putZipEntry(zip, "_rels/.rels", """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>
                """);

            StringBuilder doc = new StringBuilder();
            doc.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
            doc.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
            doc.append("<w:p><w:r><w:rPr><w:b/></w:rPr><w:t>").append(xmlEscape(title)).append("</w:t></w:r></w:p>");
            doc.append("<w:tbl>");
            doc.append(docxRow(List.of("Service", "Issued", "Completed", "MaxWait(s)", "WaitSLA", "SvcSLA"), false));
            for (ServiceSlaReportRow r : rows) {
                boolean red = r.waitSlaBreachedHighlightRed() || r.serviceSlaBreachedHighlightRed();
                doc.append(docxRow(List.of(
                    r.serviceCode(),
                    String.valueOf(r.tokensIssued()),
                    String.valueOf(r.tokensCompleted()),
                    String.valueOf(r.maxWaitSec()),
                    r.waitSlaBreachedHighlightRed() ? "BREACH-RED" : "OK",
                    r.serviceSlaBreachedHighlightRed() ? "BREACH-RED" : "OK"
                ), red));
            }
            doc.append("</w:tbl></w:body></w:document>");
            putZipEntry(zip, "word/document.xml", doc.toString());
        } catch (IOException e) {
            throw new IllegalStateException("DOCX generation failed", e);
        }
        return baos.toByteArray();
    }

    private static String xlsxRow(int rowNum, int styleIdx, List<String> values) {
        StringBuilder sb = new StringBuilder("<row r=\"").append(rowNum).append("\">");
        for (int i = 0; i < values.size(); i++) {
            char col = (char) ('A' + i);
            sb.append("<c r=\"").append(col).append(rowNum).append("\" t=\"inlineStr\" s=\"").append(styleIdx)
                .append("\"><is><t>").append(xmlEscape(values.get(i))).append("</t></is></c>");
        }
        return sb.append("</row>").toString();
    }

    private static String docxRow(List<String> cells, boolean highlightRed) {
        StringBuilder sb = new StringBuilder("<w:tr>");
        for (String cell : cells) {
            sb.append("<w:tc>");
            if (highlightRed) {
                sb.append("<w:tcPr><w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"FEE2E2\"/></w:tcPr>");
            }
            sb.append("<w:p><w:r>");
            if (highlightRed) {
                sb.append("<w:rPr><w:b/><w:color w:val=\"991B1B\"/></w:rPr>");
            }
            sb.append("<w:t>").append(xmlEscape(cell)).append("</w:t></w:r></w:p></w:tc>");
        }
        return sb.append("</w:tr>").toString();
    }

    private static void putZipEntry(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void writeAscii(ByteArrayOutputStream out, String text) {
        out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String pdfEscape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
    }

    private static String xmlEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
