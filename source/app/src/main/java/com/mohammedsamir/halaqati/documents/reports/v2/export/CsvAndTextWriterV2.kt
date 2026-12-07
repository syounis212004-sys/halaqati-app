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
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            writeToStream(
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
            rowCount = table.rows.size,
            losslessTextFallbackCount = 0,
            includesAllRows = true,
            draftWatermarked = table.provenance.requiresDraftWatermark,
        )
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = ExportFormatV2.CSV.mimeType,
            format = ExportFormatV2.CSV,
            bytes = bytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(bytes),
            rowCount = table.rows.size,
            reportType = table.provenance.reportType,
            manifest = manifest,
        )
    }

    fun writeToStream(
        table: ExportTableV2,
        outputStream: OutputStream,
        includeBom: Boolean = true,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ) {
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
        for (row in table.rows) {
            cancellationToken.throwIfCancelled()
            val fields = row.cells.map { cell ->
                when (cell) {
                    is ExportCellV2.NumericCell -> cell.canonicalValue
                    is ExportCellV2.TextCell -> neutralizeFormulaString(cell.value)
                    is ExportCellV2.MissingCell -> neutralizeFormulaString(cell.displayValue)
                    is ExportCellV2.BooleanCell -> neutralizeFormulaString(cell.localizedLabel())
                }
            }
            writeCsvRecord(writer, fields)
        }

        writer.flush()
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
            if (idx > 0) writer.write(',')
            writer.write(escapeCsvField(field))
        }
        writer.write("\r\n")
    }
}

/**
 * Pure Kotlin JVM Arabic summary text exporter with provenance, as-of timestamp,
 * draft/consistency warnings, KPIs, and complete row listing.
 */
object ArabicSummaryTextWriterV2 {

    fun export(
        table: ExportTableV2,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): ExportArtifactResultV2 {
        cancellationToken.throwIfCancelled()
        val bytes = ExportWriterSupportV2.buildByteArray { out ->
            writeToStream(table, out, cancellationToken)
        }
        cancellationToken.throwIfCancelled()
        val fileName = ExportFileNameBuilderV2.build(table.provenance, ExportFormatV2.TEXT)
        val manifest = ExportCoverageManifestV2(
            reportType = table.provenance.reportType,
            tableId = table.id,
            columnCount = table.columns.size,
            rowCount = table.rows.size,
            losslessTextFallbackCount = 0,
            includesAllRows = true,
            draftWatermarked = table.provenance.requiresDraftWatermark,
        )
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = ExportFormatV2.TEXT.mimeType,
            format = ExportFormatV2.TEXT,
            bytes = bytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(bytes),
            rowCount = table.rows.size,
            reportType = table.provenance.reportType,
            manifest = manifest,
        )
    }

    fun writeToStream(
        table: ExportTableV2,
        outputStream: OutputStream,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ) {
        cancellationToken.throwIfCancelled()
        val p = table.provenance
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8), 16 * 1024)

        writer.write("${table.title}\n")
        writer.write("========================================\n")
        writer.write("نوع التقرير: ${p.reportType}\n")
        writer.write("النطاق: ${p.scopeAlias}\n")
        writer.write("الفترة: ${p.periodFrom} إلى ${p.periodTo} (${p.timezone})\n")
        if (p.asOf.isNotBlank()) {
            writer.write("اعتباراً من (As-Of): ${p.asOf}\n")
        }
        writer.write("إصدار المحرك: ${p.engineVersion} (مراجعة العقد: r${p.contractRevision}) | إصدار المقاييس: ${p.metricVersion}\n")
        writer.write("حالة اللقطة: ${p.snapshotState} | حالة الاتساق: ${p.consistencyState}\n")
        writer.write("بصمة المحتوى (SHA-256): ${p.contentHash}\n")

        if (p.requiresDraftWatermark || p.warningCodes.isNotEmpty()) {
            writer.write("----------------------------------------\n")
            if (p.requiresDraftWatermark) {
                writer.write("تنبيه: نسخة مسودة غير معتمدة (حالة=${p.snapshotState}، اتساق=${p.consistencyState}، تعديلات محلية معلقة=${p.pendingLocalEdits})\n")
            }
            if (p.warningCodes.isNotEmpty()) {
                writer.write("رموز التنبيهات: ${p.warningCodes.joinToString("، ")}\n")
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
            val formatted = row.cells.joinToString(" | ") { ExportWriterSupportV2.formatCellDisplay(it) }
            writer.write("${idx + 1}. $formatted\n")
        }

        writer.write("----------------------------------------\n")
        writer.write("ملاحظة: هذه خلاصة نصية آلية من لقطة التقرير دون اعتماد رسمي أو توقيع إلكتروني.\n")
        writer.flush()
    }
}
