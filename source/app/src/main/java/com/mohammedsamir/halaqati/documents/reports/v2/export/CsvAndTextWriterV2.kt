package com.mohammedsamir.halaqati.documents.reports.v2.export

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin JVM RFC 4180 UTF-8 CSV writer with optional UTF-8 BOM and strict
 * spreadsheet formula-injection neutralization for string cells (leaving typed numeric cells untouched).
 */
object CsvWriterV2 {

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val FORMULA_TRIGGERS = charArrayOf('=', '+', '-', '@', '\t', '\r')

    fun export(
        table: ExportTableV2,
        includeBom: Boolean = true,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): ExportArtifactResultV2 {
        cancellationToken.throwIfCancelled()
        var exportedRowIds: List<String> = emptyList()
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            exportedRowIds = writeToStreamWithRowIds(
                table = table,
                outputStream = out,
                includeBom = includeBom,
                cancellationToken = cancellationToken,
            )
        }
        cancellationToken.throwIfCancelled()
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.CSV)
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
            mimeType = ExportFormatV2.CSV.mimeType,
            format = ExportFormatV2.CSV,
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
        includeBom: Boolean = true,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Int = writeToStreamWithRowIds(table, outputStream, includeBom, cancellationToken).size

    internal fun writeToStreamWithRowIds(
        table: ExportTableV2,
        outputStream: OutputStream,
        includeBom: Boolean = true,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): List<String> {
        cancellationToken.throwIfCancelled()
        if (includeBom) {
            outputStream.write(UTF8_BOM)
        }
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8), 16 * 1024)

        // Header row
        writeCsvRecord(
            writer = writer,
            fields = table.columns.map { neutralizeFormulaString(it.headerText()) },
        )

        // Data rows — ALL rows written with zero silent truncation
        val exportedRowIds = ArrayList<String>(table.rows.size)
        for (row in table.rows) {
            cancellationToken.throwIfCancelled()
            writeCsvRecord(writer, mapRowToCsvFields(table.resolveCells(row)))
            exportedRowIds.add(row.id)
        }

        // Summary rows (if any)
        for (sumRow in table.summaryRows) {
            cancellationToken.throwIfCancelled()
            writeCsvRecord(writer, mapRowToCsvFields(table.resolveCells(sumRow)))
        }

        writer.flush()
        return exportedRowIds
    }

    private fun mapRowToCsvFields(cells: List<ExportCellV2>): List<String> = cells.map { cell ->
        when (cell) {
            is ExportCellV2.NumericCell -> cell.canonicalValue
            is ExportCellV2.PercentageCell -> cell.canonicalValue
            is ExportCellV2.TextCell -> neutralizeFormulaString(cell.value)
            is ExportCellV2.DateCell -> neutralizeFormulaString(cell.iso)
            is ExportCellV2.DateTimeCell -> neutralizeFormulaString(cell.iso)
            is ExportCellV2.RangeCell -> neutralizeFormulaString(cell.displayValue)
            is ExportCellV2.MissingCell -> neutralizeFormulaString(cell.displayValue)
            is ExportCellV2.BooleanCell -> neutralizeFormulaString(cell.localizedLabel())
        }
    }

    /**
     * Neutralizes CSV formula injection for string cells by prefixing a single quote `'`
     * whenever the string starts with `=`, `+`, `-`, `@`, `\t`, or `\r`.
     */
    fun neutralizeFormulaString(raw: String): String {
        if (raw.isEmpty()) return raw
        val first = raw[0]
        return if (first in FORMULA_TRIGGERS) "'$raw" else raw
    }

    /**
     * RFC 4180 field quoting: wrap in double quotes if the field contains `,`, `"`, `\r`, or `\n`,
     * escaping internal double quotes as `""`.
     */
    fun escapeCsvField(field: String): String {
        var needsQuotes = false
        for (ch in field) {
            if (ch == ',' || ch == '"' || ch == '\r' || ch == '\n') {
                needsQuotes = true
                break
            }
        }
        if (!needsQuotes) return field
        val sb = StringBuilder(field.length + 4)
        sb.append('"')
        for (ch in field) {
            if (ch == '"') sb.append("\"\"") else sb.append(ch)
        }
        sb.append('"')
        return sb.toString()
    }

    private fun writeCsvRecord(writer: BufferedWriter, fields: List<String>) {
        fields.forEachIndexed { idx, field ->
            if (idx > 0) writer.write(",")
            writer.write(escapeCsvField(field))
        }
        writer.write("\r\n")
    }
}

/**
 * Pure Kotlin JVM Arabic summary text exporter with provenance, as-of timestamp,
 * draft/consistency/redaction warnings, KPIs, summary rows, additional sections, and complete row listing.
 */
object ArabicSummaryTextWriterV2 {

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
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.TEXT)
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
            mimeType = ExportFormatV2.TEXT.mimeType,
            format = ExportFormatV2.TEXT,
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
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8), 16 * 1024)
        val exportedRowIds = ArrayList<String>(table.rows.size)

        writer.write("${table.title}\n")
        writer.write("========================================\n")
        writer.write("نوع التقرير: ${p.reportType}\n")
        writer.write("النطاق: ${p.scopeAlias}\n")
        val tzInfo = if (p.displayTimezone != p.timezone) "${p.timezone} / العرض: ${p.displayTimezone}" else p.timezone
        writer.write("الفترة: ${p.periodFrom} إلى ${p.periodTo} ($tzInfo)\n")
        if (p.asOf.isNotBlank()) {
            writer.write("اعتباراً من (As-Of): ${p.asOf}\n")
        }
        writer.write("إصدار المحرك: ${p.engineVersion} (مراجعة العقد: r${p.contractRevision}) | إصدار المقاييس: ${p.metricVersion}\n")
        writer.write("حالة اللقطة: ${p.snapshotState} | حالة الاتساق: ${p.consistencyState}\n")
        writer.write("بصمة المحتوى (SHA-256): ${p.contentHash}\n")

        if (p.requiresDraftWatermark || p.warningCodes.isNotEmpty() || p.redactedFieldCodes.isNotEmpty()) {
            writer.write("----------------------------------------\n")
            p.effectiveWatermarkText?.let { watermark ->
                writer.write("تنبيه: $watermark (تعديلات محلية معلقة=${p.pendingLocalEdits})\n")
            }
            if (p.warningCodes.isNotEmpty()) {
                writer.write("رموز التنبيهات: ${p.warningCodes.joinToString("، ")}\n")
            }
            if (p.redactedFieldCodes.isNotEmpty()) {
                writer.write("حقول محجوبة: ${p.redactedFieldCodes.joinToString("، ")}\n")
            }
        }

        if (table.kpis.isNotEmpty()) {
            writer.write("----------------------------------------\n")
            writer.write("المؤشرات الرئيسية:\n")
            for (kpi in table.kpis) {
                cancellationToken.throwIfCancelled()
                val valStr = ExportWriterSupportV2.formatCellDisplay(kpi.value)
                val unit = kpi.unit
                val unitSuffix = if (unit.isNullOrBlank() || valStr.endsWith(unit)) "" else " $unit"
                writer.write("- ${kpi.label}: $valStr$unitSuffix\n")
            }
        }

        writer.write("----------------------------------------\n")
        writer.write("البيانات (${table.rows.size} صف):\n")
        writer.write(table.columns.joinToString(" | ") { it.headerText() })
        writer.write("\n")

        table.rows.forEachIndexed { idx, row ->
            cancellationToken.throwIfCancelled()
            val formatted = table.resolveCells(row).joinToString(" | ") { ExportWriterSupportV2.formatCellDisplay(it) }
            writer.write("${idx + 1}. $formatted\n")
            exportedRowIds.add(row.id)
        }

        if (table.summaryRows.isNotEmpty()) {
            writer.write("الملخص:\n")
            for (sumRow in table.summaryRows) {
                cancellationToken.throwIfCancelled()
                val formatted = table.resolveCells(sumRow).joinToString(" | ") { ExportWriterSupportV2.formatCellDisplay(it) }
                writer.write("* $formatted\n")
            }
        }

        for (section in table.additionalSections) {
            cancellationToken.throwIfCancelled()
            writer.write("----------------------------------------\n")
            when (section) {
                is ExportSectionV2.IdentitySection -> {
                    writer.write("${section.title}:\n")
                    for (field in section.fields) {
                        writer.write("- ${field.label}: ${ExportWriterSupportV2.formatCellDisplay(field.cell)}\n")
                    }
                }
                is ExportSectionV2.NoticeSection -> {
                    writer.write("[${section.code}] (${section.severity}): ${section.message}\n")
                }
                is ExportSectionV2.TableSection -> {
                    writer.write("${section.title} (${section.rows.size} صف):\n")
                    writer.write(section.columns.joinToString(" | ") { it.headerText() })
                    writer.write("\n")
                    section.rows.forEachIndexed { idx, row ->
                        val formatted = row.resolveCells(section.columns).joinToString(" | ") { ExportWriterSupportV2.formatCellDisplay(it) }
                        writer.write("${idx + 1}. $formatted\n")
                    }
                }
            }
        }

        writer.write("----------------------------------------\n")
        writer.write("ملاحظة: هذه خلاصة نصية آلية من لقطة التقرير دون اعتماد رسمي أو توقيع إلكتروني.\n")
        writer.flush()
        return exportedRowIds
    }
}
