package com.mohammedsamir.halaqati.documents.reports.v2.export

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Result of an all-or-explicit-failure deterministic P6 batch export ZIP.
 */
data class BatchExportResultV2(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val artifactHash: String,
    val manifestJson: String,
    val artifacts: List<ExportArtifactResultV2>,
    val totalExpectedRows: Int,
    val totalExportedRows: Int,
) {
    val byteCount: Long
        get() = bytes.size.toLong()

    val allRowsIncluded: Boolean
        get() = totalExportedRows == totalExpectedRows && artifacts.all { it.manifest.includesAllRows }

    fun toArtifactResult(batchReportType: String = "batch"): ExportArtifactResultV2 {
        val batchExpectedRowIds = artifacts.flatMap { artifact ->
            artifact.manifest.expectedRowIds.map { "${artifact.fileName}#$it" }
        }
        val batchExportedRowIds = artifacts.flatMap { artifact ->
            artifact.manifest.exportedRowIds.map { "${artifact.fileName}#$it" }
        }
        return ExportArtifactResultV2(
            fileName = fileName,
            mimeType = mimeType,
            format = ExportFormatV2.BATCH_ZIP,
            bytes = bytes,
            artifactHash = artifactHash,
            rowCount = totalExportedRows,
            reportType = batchReportType,
            manifest = ExportCoverageManifestV2(
                reportType = batchReportType,
                tableId = "batch",
                columnCount = artifacts.size,
                expectedRowCount = totalExpectedRows,
                exportedRowCount = totalExportedRows,
                sectionCount = artifacts.size,
                losslessTextFallbackCount = artifacts.sumOf { it.manifest.losslessTextFallbackCount },
                draftWatermarked = artifacts.any { it.manifest.draftWatermarked },
                expectedRowIds = batchExpectedRowIds,
                exportedRowIds = batchExportedRowIds,
            ),
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BatchExportResultV2) return false
        return fileName == other.fileName &&
            mimeType == other.mimeType &&
            bytes.contentEquals(other.bytes) &&
            artifactHash == other.artifactHash &&
            manifestJson == other.manifestJson &&
            artifacts == other.artifacts &&
            totalExpectedRows == other.totalExpectedRows &&
            totalExportedRows == other.totalExportedRows
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + artifactHash.hashCode()
        result = 31 * result + manifestJson.hashCode()
        result = 31 * result + artifacts.hashCode()
        result = 31 * result + totalExpectedRows
        result = 31 * result + totalExportedRows
        return result
    }
}

/**
 * All-or-explicit-failure deterministic ZIP batch exporter for P6.
 *
 * Guarantees:
 * - Zero partial official batch: if ANY report/format fails or is cancelled, the entire batch
 *   throws and no partial ZIP is produced or written.
 * - Deterministic ZIP entry ordering and fixed entry timestamps -> identical SHA-256 `artifactHash`.
 * - Embeds `manifest.json` with artifact count, row coverage (`expectedRowCount`, `exportedRowCount`,
 *   `includesAllRows`), and per-file SHA-256 `artifactHash`.
 */
object BatchExporterV2 {

    val DEFAULT_FORMATS: List<ExportFormatV2> = listOf(
        ExportFormatV2.XLSX,
        ExportFormatV2.DOCX,
        ExportFormatV2.CSV,
        ExportFormatV2.TEXT,
        ExportFormatV2.HTML_PRINT_BUNDLE,
    )

    fun exportBatch(
        tables: List<ExportTableV2>,
        formats: List<ExportFormatV2> = DEFAULT_FORMATS,
        batchAlias: String = "halaqati-batch",
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): BatchExportResultV2 {
        cancellationToken.throwIfCancelled()
        require(tables.isNotEmpty()) { "BatchExporterV2 requires at least one table" }
        require(formats.isNotEmpty()) { "BatchExporterV2 requires at least one export format" }
        require(formats.none { it == ExportFormatV2.BATCH_ZIP }) {
            "BatchExporterV2 cannot nest BATCH_ZIP inside a batch"
        }

        val distinctFormats = formats.distinct()
        val generated = mutableListOf<ExportArtifactResultV2>()
        val seenNames = HashSet<String>()

        for (table in tables) {
            for (format in distinctFormats) {
                cancellationToken.throwIfCancelled()
                val artifact = exportSingle(table, format, cancellationToken)
                require(artifact.manifest.includesAllRows) {
                    "Incomplete row coverage in batch item ${artifact.fileName}: " +
                        "exported=${artifact.manifest.exportedRowCount}, expected=${artifact.manifest.expectedRowCount}"
                }
                require(seenNames.add(artifact.fileName)) {
                    "Duplicate artifact filename in batch (refusing silent overwrite): ${artifact.fileName}"
                }
                generated.add(artifact)
            }
        }

        cancellationToken.throwIfCancelled()
        val sortedArtifacts = generated.sortedBy { it.fileName }
        val totalExpectedRows = sortedArtifacts.sumOf { it.manifest.expectedRowCount }
        val totalExportedRows = sortedArtifacts.sumOf { it.manifest.exportedRowCount }
        val manifestJson = buildManifestJson(
            batchAlias = batchAlias,
            reportCount = tables.size,
            artifacts = sortedArtifacts,
            totalExpectedRows = totalExpectedRows,
            totalExportedRows = totalExportedRows,
        )

        val zipBytes = ExportWriterSupportV2.buildByteArray { out ->
            ZipOutputStream(out).use { zip ->
                val manifestEntry = ZipEntry("manifest.json").apply {
                    time = ExportWriterSupportV2.DETERMINISTIC_ZIP_TIME_MS
                }
                zip.putNextEntry(manifestEntry)
                zip.write(ExportWriterSupportV2.utf8Bytes(manifestJson))
                zip.closeEntry()

                for (artifact in sortedArtifacts) {
                    cancellationToken.throwIfCancelled()
                    val entry = ZipEntry(artifact.fileName).apply {
                        time = ExportWriterSupportV2.DETERMINISTIC_ZIP_TIME_MS
                    }
                    zip.putNextEntry(entry)
                    zip.write(artifact.bytes)
                    zip.closeEntry()
                }
            }
        }

        cancellationToken.throwIfCancelled()
        val safeAlias = ExportFileNameBuilderV2.sanitizeSegment(batchAlias, "batch")
        val zipFileName = "${safeAlias}_batch_v2-0_r2.zip"
        return BatchExportResultV2(
            fileName = zipFileName,
            mimeType = ExportFormatV2.BATCH_ZIP.mimeType,
            bytes = zipBytes,
            artifactHash = ExportWriterSupportV2.sha256Hex(zipBytes),
            manifestJson = manifestJson,
            artifacts = sortedArtifacts,
            totalExpectedRows = totalExpectedRows,
            totalExportedRows = totalExportedRows,
        )
    }

    fun writeBatchAtomically(
        targetDirectory: File,
        tables: List<ExportTableV2>,
        formats: List<ExportFormatV2> = DEFAULT_FORMATS,
        batchAlias: String = "halaqati-batch",
        allowOverwrite: Boolean = false,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Pair<File, BatchExportResultV2> {
        val batch = exportBatch(
            tables = tables,
            formats = formats,
            batchAlias = batchAlias,
            cancellationToken = cancellationToken,
        )
        val written = ExportFileWriterV2.writeAtomically(
            targetDirectory = targetDirectory,
            result = batch.toArtifactResult(),
            allowOverwrite = allowOverwrite,
            cancellationToken = cancellationToken,
        )
        return written to batch
    }

    private fun exportSingle(
        table: ExportTableV2,
        format: ExportFormatV2,
        cancellationToken: ExportCancellationToken,
    ): ExportArtifactResultV2 = when (format) {
        ExportFormatV2.XLSX -> XlsxStreamingWriterV2.export(table, cancellationToken)
        ExportFormatV2.DOCX -> DocxStreamingWriterV2.export(table, cancellationToken)
        ExportFormatV2.CSV -> CsvWriterV2.export(table, includeBom = true, cancellationToken = cancellationToken)
        ExportFormatV2.TEXT -> ArabicSummaryTextWriterV2.export(table, cancellationToken)
        ExportFormatV2.HTML_PRINT_BUNDLE -> HtmlPrintBundleAdapterV2.export(table, cancellationToken)
        ExportFormatV2.BATCH_ZIP -> throw IllegalArgumentException("Nested BATCH_ZIP is not supported")
    }

    private fun buildManifestJson(
        batchAlias: String,
        reportCount: Int,
        artifacts: List<ExportArtifactResultV2>,
        totalExpectedRows: Int,
        totalExportedRows: Int,
    ): String {
        val allRowsIncluded = totalExportedRows == totalExpectedRows && artifacts.all { it.manifest.includesAllRows }
        val containsDraft = artifacts.any { it.manifest.draftWatermarked }
        val sb = StringBuilder(4096)
        sb.append("{\n")
        sb.append("  \"schemaVersion\": 2,\n")
        sb.append("  \"batchAlias\": \"${escapeJson(batchAlias)}\",\n")
        sb.append("  \"reportCount\": $reportCount,\n")
        sb.append("  \"artifactCount\": ${artifacts.size},\n")
        sb.append("  \"totalExpectedRows\": $totalExpectedRows,\n")
        sb.append("  \"totalExportedRows\": $totalExportedRows,\n")
        sb.append("  \"allRowsIncluded\": $allRowsIncluded,\n")
        sb.append("  \"containsDraftArtifacts\": $containsDraft,\n")
        sb.append("  \"artifacts\": [\n")
        artifacts.forEachIndexed { idx, a ->
            sb.append("    {\n")
            sb.append("      \"fileName\": \"${escapeJson(a.fileName)}\",\n")
            sb.append("      \"reportType\": \"${escapeJson(a.reportType)}\",\n")
            sb.append("      \"format\": \"${escapeJson(a.format.name)}\",\n")
            sb.append("      \"mimeType\": \"${escapeJson(a.mimeType)}\",\n")
            sb.append("      \"bytes\": ${a.byteCount},\n")
            sb.append("      \"expectedRowCount\": ${a.manifest.expectedRowCount},\n")
            sb.append("      \"exportedRowCount\": ${a.manifest.exportedRowCount},\n")
            sb.append("      \"includesAllRows\": ${a.manifest.includesAllRows},\n")
            sb.append("      \"losslessTextFallbackCount\": ${a.manifest.losslessTextFallbackCount},\n")
            sb.append("      \"draftWatermarked\": ${a.manifest.draftWatermarked},\n")
            sb.append("      \"rowIdsDigest\": \"${escapeJson(a.manifest.rowIdsDigest)}\",\n")
            sb.append("      \"artifactHash\": \"${escapeJson(a.artifactHash)}\"\n")
            sb.append(if (idx + 1 < artifacts.size) "    },\n" else "    }\n")
        }
        sb.append("  ]\n")
        sb.append("}\n")
        return sb.toString()
    }

    private fun escapeJson(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }
}
