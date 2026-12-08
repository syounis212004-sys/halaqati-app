package com.mohammedsamir.halaqati.documents.reports.v2.export

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin JVM offline Arabic RTL HTML print bundle exporter ([ExportFormatV2.HTML_PRINT_BUNDLE]).
 *
 * Guarantees:
 * - Explicitly HTML print bundle (never mislabeled as PDF).
 * - Offline Cairo font reference (`url('cairo.ttf')`) with zero external network URLs and zero `<script>` tags.
 * - Strict HTML escaping on all text, provenance, headers, KPIs, notices, and cell values (XSS-safe).
 * - Draft watermark banner & print overlay whenever [ExportProvenanceV2.requiresDraftWatermark] is true (O8).
 * - Blank decorative signature lines ONLY per O21 (no asserted official approval or embedded signature bytes).
 */
object HtmlPrintBundleAdapterV2 {

    fun export(
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): ExportArtifactResultV2 {
        cancellationToken.throwIfCancelled()
        var exportedRowIds: List<String> = emptyList()
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            exportedRowIds = writeToStreamWithRowIds(table, out, cancellationToken)
        }
        cancellationToken.throwIfCancelled()
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.HTML_PRINT_BUNDLE)
        val manifest = ExportCoverageManifestV2(
            reportType = table.provenance.reportType,
            tableId = table.id,
            columnCount = table.columns.size,
            expectedRowCount = table.rows.size,
            exportedRowCount = exportedRowIds.size,
            summaryRowCount = table.summaryRows.size,
            sectionCount = 1 + table.additionalSections.size,
            losslessTextFallbackCount = 0,
            draftWatermarked = table.provenance.requiresDraftWatermark,
            expectedRowIds = table.rows.map { it.id },
            exportedRowIds = exportedRowIds,
        )
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = ExportFormatV2.HTML_PRINT_BUNDLE.mimeType,
            format = ExportFormatV2.HTML_PRINT_BUNDLE,
            bytes = bytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(bytes),
            rowCount = exportedRowIds.size,
            reportType = table.provenance.reportType,
            manifest = manifest,
        )
    }

    fun writeToStream(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Int = writeToStreamWithRowIds(table, outputStream, cancellationToken).size

    internal fun writeToStreamWithRowIds(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): List<String> {
        cancellationToken.throwIfCancelled()
        val p = table.provenance
        val dir = if (p.direction.equals("ltr", ignoreCase = true)) "ltr" else "rtl"
        val lang = ExportWriterSupportV2.escapeHtml(p.locale.ifBlank { "ar" })
        val titleEsc = ExportWriterSupportV2.escapeHtml(table.title)
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8), 16 * 1024)
        var exportedRowIds: List<String> = emptyList()

        writer.write("<!DOCTYPE html>\n")
        writer.write("<html lang=\"$lang\" dir=\"$dir\">\n")
        writer.write("<head>\n")
        writer.write("<meta charset=\"UTF-8\">\n")
        writer.write("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n")
        writer.write("<title>$titleEsc</title>\n")
        writer.write("<style>\n")
        writer.write(OFFLINE_PRINT_CSS)
        writer.write("</style>\n")
        writer.write("</head>\n")
        writer.write("<body>\n")

        // Fixed print draft watermark overlay when required (O8)
        p.effectiveWatermarkText?.let { watermark ->
            val wmEsc = ExportWriterSupportV2.escapeHtml(watermark)
            writer.write("<div class=\"draft-watermark\" aria-hidden=\"true\">$wmEsc</div>\n")
        }

        writer.write("<main class=\"report-sheet\">\n")

        // Prominent notice banner for draft watermark, pending local edits, warnings, or redactions
        if (p.requiresDraftWatermark || p.warningCodes.isNotEmpty() || p.redactedFieldCodes.isNotEmpty()) {
            writer.write("<section class=\"notice-banner\" role=\"alert\">\n")
            p.effectiveWatermarkText?.let { watermark ->
                writer.write("<div><strong>${ExportWriterSupportV2.escapeHtml(watermark)}</strong></div>\n")
            }
            if (p.pendingLocalEdits) {
                writer.write("<div>توجد تعديلات محلية معلقة غير متزامنة</div>\n")
            }
            if (p.warningCodes.isNotEmpty()) {
                val codes = ExportWriterSupportV2.escapeHtml(p.warningCodes.joinToString("، "))
                writer.write("<div>تنبيهات: $codes</div>\n")
            }
            if (p.redactedFieldCodes.isNotEmpty()) {
                val redacted = ExportWriterSupportV2.escapeHtml(p.redactedFieldCodes.joinToString("، "))
                writer.write("<div>حقول محجوبة: $redacted</div>\n")
            }
            writer.write("</section>\n")
        }

        // Report Header & Provenance
        val tzInfo = if (p.displayTimezone != p.timezone) "${p.timezone} / ${p.displayTimezone}" else p.timezone
        writer.write("<header class=\"report-header\">\n")
        writer.write("<h1>$titleEsc</h1>\n")
        writer.write("<div class=\"meta-grid\">\n")
        writer.write("<span>نوع التقرير: ${ExportWriterSupportV2.escapeHtml(p.reportType)}</span>\n")
        writer.write("<span>النطاق: ${ExportWriterSupportV2.escapeHtml(p.scopeAlias)}</span>\n")
        writer.write("<span>الفترة: ${ExportWriterSupportV2.escapeHtml(p.periodFrom)} إلى ${ExportWriterSupportV2.escapeHtml(p.periodTo)} (${ExportWriterSupportV2.escapeHtml(tzInfo)})</span>\n")
        if (p.asOf.isNotBlank()) {
            writer.write("<span>اعتباراً من: ${ExportWriterSupportV2.escapeHtml(p.asOf)}</span>\n")
        }
        writer.write("<span>حالة اللقطة: ${ExportWriterSupportV2.escapeHtml(p.snapshotState)} | الاتساق: ${ExportWriterSupportV2.escapeHtml(p.consistencyState)}</span>\n")
        writer.write("<span>إصدار المقاييس: ${ExportWriterSupportV2.escapeHtml(p.metricVersion)} | مراجعة العقد: r${p.contractRevision}</span>\n")
        writer.write("<span class=\"hash\">بصمة المحتوى: ${ExportWriterSupportV2.escapeHtml(p.contentHash)}</span>\n")
        writer.write("</div>\n")
        writer.write("</header>\n")

        // KPI Strip
        if (table.kpis.isNotEmpty()) {
            writer.write("<section class=\"kpi-strip\">\n")
            for (kpi in table.kpis) {
                cancellationToken.throwIfCancelled()
                val cardClass = if (kpi.severity.equals("warning", ignoreCase = true)) "kpi-card kpi-warning" else "kpi-card"
                writer.write("<div class=\"$cardClass\">\n")
                writer.write("<div class=\"kpi-label\">${ExportWriterSupportV2.escapeHtml(kpi.label)}</div>\n")
                writer.write("<div class=\"kpi-value\">${ExportWriterSupportV2.escapeHtml(ExportWriterSupportV2.formatKpiValueWithDelta(kpi))}</div>\n")
                writer.write("</div>\n")
            }
            writer.write("</section>\n")
        }

        // Primary Data Table
        exportedRowIds = writeHtmlTable(
            writer = writer,
            tableId = table.id,
            columns = table.columns,
            rows = table.rows,
            summaryRows = table.summaryRows,
            cancellationToken = cancellationToken,
        )

        // Additional DocumentModel Sections
        for (section in table.additionalSections) {
            cancellationToken.throwIfCancelled()
            when (section) {
                is ExportSectionV2.IdentitySection -> {
                    writer.write("<section class=\"extra-section\">\n")
                    writer.write("<h2>${ExportWriterSupportV2.escapeHtml(section.title)}</h2>\n")
                    writer.write("<dl class=\"identity-list\">\n")
                    for (field in section.fields) {
                        writer.write("<dt>${ExportWriterSupportV2.escapeHtml(field.label)}</dt>")
                        writer.write("<dd>${ExportWriterSupportV2.escapeHtml(ExportWriterSupportV2.formatCellDisplay(field.cell))}</dd>\n")
                    }
                    writer.write("</dl>\n</section>\n")
                }
                is ExportSectionV2.NoticeSection -> {
                    writer.write("<section class=\"notice-banner\">\n")
                    writer.write("<strong>[${ExportWriterSupportV2.escapeHtml(section.code)}]</strong> ")
                    writer.write(ExportWriterSupportV2.escapeHtml(section.message))
                    writer.write("\n</section>\n")
                }
                is ExportSectionV2.TableSection -> {
                    writer.write("<section class=\"extra-section\">\n")
                    writer.write("<h2>${ExportWriterSupportV2.escapeHtml(section.title)}</h2>\n")
                    writeHtmlTable(
                        writer = writer,
                        tableId = section.id,
                        columns = section.columns,
                        rows = section.rows,
                        summaryRows = section.summaryRows,
                        cancellationToken = cancellationToken,
                    )
                    writer.write("</section>\n")
                }
            }
        }

        // Blank decorative signature block ONLY per O21
        if (table.signatureLabels.isNotEmpty()) {
            writer.write("<footer class=\"signatures\" data-decorative-only=\"true\">\n")
            for (label in table.signatureLabels) {
                writer.write("<div class=\"sig-slot\">\n")
                writer.write("<div class=\"sig-label\">${ExportWriterSupportV2.escapeHtml(label)}</div>\n")
                writer.write("<div class=\"sig-line\">____________________</div>\n")
                writer.write("</div>\n")
            }
            writer.write("</footer>\n")
        }

        writer.write("</main>\n")
        writer.write("</body>\n")
        writer.write("</html>\n")
        writer.flush()
        return exportedRowIds
    }

    private fun writeHtmlTable(
        writer: BufferedWriter,
        tableId: String,
        columns: List<ExportColumnV2>,
        rows: List<ExportRowV2>,
        summaryRows: List<ExportRowV2>,
        cancellationToken: ExportCancellationToken,
    ): List<String> {
        val exportedRowIds = ArrayList<String>(rows.size)
        writer.write("<table class=\"data-table\" data-table-id=\"${ExportWriterSupportV2.escapeHtml(tableId)}\">\n")
        writer.write("<thead><tr>")
        for (col in columns) {
            writer.write("<th data-col-id=\"${ExportWriterSupportV2.escapeHtml(col.id)}\">${ExportWriterSupportV2.escapeHtml(col.headerText())}</th>")
        }
        writer.write("</tr></thead>\n")
        writer.write("<tbody>\n")
        for (row in rows) {
            cancellationToken.throwIfCancelled()
            writer.write("<tr data-row-id=\"${ExportWriterSupportV2.escapeHtml(row.id)}\">")
            for (cell in row.resolveCells(columns)) {
                val cssClass = when (cell) {
                    is ExportCellV2.NumericCell, is ExportCellV2.PercentageCell -> "num"
                    is ExportCellV2.MissingCell -> "missing"
                    else -> "txt"
                }
                val text = ExportWriterSupportV2.escapeHtml(ExportWriterSupportV2.formatCellDisplay(cell))
                writer.write("<td class=\"$cssClass\">$text</td>")
            }
            writer.write("</tr>\n")
            exportedRowIds.add(row.id)
        }
        writer.write("</tbody>\n")
        if (summaryRows.isNotEmpty()) {
            writer.write("<tfoot>\n")
            for (sumRow in summaryRows) {
                cancellationToken.throwIfCancelled()
                writer.write("<tr class=\"summary-row\" data-row-id=\"${ExportWriterSupportV2.escapeHtml(sumRow.id)}\">")
                for (cell in sumRow.resolveCells(columns)) {
                    val text = ExportWriterSupportV2.escapeHtml(ExportWriterSupportV2.formatCellDisplay(cell))
                    writer.write("<td>$text</td>")
                }
                writer.write("</tr>\n")
            }
            writer.write("</tfoot>\n")
        }
        writer.write("</table>\n")
        return exportedRowIds
    }

    private const val OFFLINE_PRINT_CSS = """
@font-face {
  font-family: 'Cairo';
  src: local('Cairo'), url('cairo.ttf') format('truetype');
  font-display: swap;
}
* { box-sizing: border-box; }
body {
  margin: 0;
  padding: 20px;
  font-family: 'Cairo', 'Noto Sans Arabic', sans-serif;
  color: #1F2937;
  background: #FFFFFF;
  line-height: 1.5;
}
.report-sheet { max-width: 1024px; margin: 0 auto; position: relative; }
.draft-watermark {
  position: fixed;
  top: 42%;
  left: 50%;
  transform: translate(-50%, -50%) rotate(-24deg);
  font-size: 28px;
  font-weight: 700;
  color: rgba(185, 28, 28, 0.14);
  pointer-events: none;
  z-index: 10;
  white-space: nowrap;
}
.notice-banner {
  background: #FEF2F2;
  border: 1px solid #FECACA;
  color: #B91C1C;
  padding: 10px 14px;
  border-radius: 6px;
  margin-bottom: 14px;
  font-size: 13px;
}
.report-header h1 {
  margin: 0 0 8px 0;
  color: #1B5E20;
  font-size: 22px;
}
.meta-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
  font-size: 12px;
  color: #4B5563;
  margin-bottom: 14px;
}
.meta-grid .hash { font-family: monospace; font-size: 11px; }
.kpi-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
}
.kpi-card {
  border: 1px solid #D0D7DE;
  background: #F4F7F5;
  border-radius: 6px;
  padding: 8px 12px;
  min-width: 140px;
}
.kpi-card.kpi-warning { border-color: #FECACA; background: #FEF2F2; }
.kpi-label { font-size: 11px; color: #4B5563; }
.kpi-value { font-size: 15px; font-weight: 700; color: #1B5E20; }
.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  margin-bottom: 18px;
}
.data-table th, .data-table td {
  border: 1px solid #D0D7DE;
  padding: 6px 8px;
}
.data-table th {
  background: #1B5E20;
  color: #FFFFFF;
  text-align: center;
}
.data-table tbody tr:nth-child(even) { background: #F4F7F5; }
.data-table td.num { text-align: center; font-variant-numeric: tabular-nums; }
.data-table td.missing { text-align: center; color: #6B7280; font-style: italic; }
.data-table tfoot .summary-row td {
  background: #E8F5E9;
  color: #1B5E20;
  font-weight: 700;
}
.extra-section h2 { font-size: 16px; color: #1B5E20; margin: 14px 0 8px 0; }
.identity-list { display: flex; flex-wrap: wrap; gap: 6px 18px; font-size: 13px; }
.identity-list dt { font-weight: 700; }
.identity-list dd { margin: 0; }
.signatures {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-top: 28px;
  padding-top: 12px;
}
.sig-slot { flex: 1; text-align: center; }
.sig-label { font-weight: 700; color: #374151; margin-bottom: 18px; }
.sig-line { color: #9CA3AF; }
@media print {
  body { padding: 0; }
  thead { display: table-header-group; }
  tr { page-break-inside: avoid; }
}
"""
}
