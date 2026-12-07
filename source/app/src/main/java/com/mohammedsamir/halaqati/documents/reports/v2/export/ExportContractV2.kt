package com.mohammedsamir.halaqati.documents.reports.v2.export

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Supported P6 report export formats.
 */
enum class ExportFormatV2(
    val extension: String,
    val mimeType: String,
) {
    XLSX(
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    ),
    DOCX(
        extension = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    ),
    CSV(
        extension = "csv",
        mimeType = "text/csv; charset=utf-8",
    ),
    TEXT(
        extension = "txt",
        mimeType = "text/plain; charset=utf-8",
    ),
    PDF_HTML_BUNDLE(
        extension = "html",
        mimeType = "text/html; charset=utf-8",
    ),
}

/**
 * Typed cell hierarchy aligned with P4/P5 DocumentModel interop draft (v0.1):
 * - Numeric precision is kept separate from localized display.
 * - Missing values are explicit and never silently coerced to zero.
 */
sealed interface ExportCellV2 {
    data class TextCell(
        val value: String,
    ) : ExportCellV2

    data class NumericCell(
        val canonicalValue: String,
        val displayValue: String = canonicalValue,
        val unit: String? = null,
    ) : ExportCellV2 {
        init {
            require(CANONICAL_NUMERIC_REGEX.matches(canonicalValue)) {
                "NumericCell requires canonical decimal/integer string, got: $canonicalValue"
            }
        }

        /**
         * Excel stores numeric cells (<c t="n">) as IEEE-754 binary64 (~15 significant digits).
         * Values exceeding 15 significant digits or binary64 range must fall back to lossless text
         * in XLSX and be counted in the coverage manifest.
         */
        fun isExcelDoubleExact(): Boolean {
            val bd = try {
                BigDecimal(canonicalValue).stripTrailingZeros()
            } catch (_: NumberFormatException) {
                return false
            }
            if (bd.compareTo(BigDecimal.ZERO) == 0) return true
            val sigDigits = bd.unscaledValue().abs().toString().length
            if (sigDigits > 15) return false
            val asDouble = canonicalValue.toDoubleOrNull() ?: return false
            return asDouble.isFinite()
        }

        companion object {
            private val CANONICAL_NUMERIC_REGEX = Regex("^-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?$")

            fun of(value: Int, unit: String? = null): NumericCell =
                NumericCell(canonicalValue = value.toString(), unit = unit)

            fun of(value: Long, unit: String? = null): NumericCell =
                NumericCell(canonicalValue = value.toString(), unit = unit)

            fun ofDecimal(
                canonicalValue: String,
                displayValue: String = canonicalValue,
                unit: String? = null,
            ): NumericCell = NumericCell(
                canonicalValue = canonicalValue,
                displayValue = displayValue,
                unit = unit,
            )
        }
    }

    data class MissingCell(
        val reason: String,
        val displayValue: String = "—",
    ) : ExportCellV2

    data class BooleanCell(
        val value: Boolean,
        val trueLabel: String = "نعم",
        val falseLabel: String = "لا",
    ) : ExportCellV2 {
        fun localizedLabel(): String = if (value) trueLabel else falseLabel
    }
}

/**
 * Column descriptor aligned with DocumentModel table column metadata.
 */
data class ExportColumnV2(
    val id: String,
    val label: String,
    val unit: String? = null,
    val requiredContext: Boolean = false,
    val repeatOnHorizontalSplit: Boolean = false,
) {
    fun headerText(): String =
        if (unit.isNullOrBlank()) label else "$label ($unit)"
}

/**
 * Row with stable local snapshot ID and typed cells aligned to columns.
 */
data class ExportRowV2(
    val id: String,
    val cells: List<ExportCellV2>,
)

/**
 * Optional KPI entry aligned with DocumentModel `kpis` section.
 */
data class ExportKpiV2(
    val id: String,
    val label: String,
    val value: ExportCellV2,
    val unit: String? = null,
)

/**
 * Provenance metadata carried from verified ReportSnapshotV2 / DocumentModel.
 * Exporters never invent metrics, grant authorization, or assert official approval.
 */
data class ExportProvenanceV2(
    val reportType: String,
    val scopeAlias: String,
    val periodFrom: String,
    val periodTo: String,
    val timezone: String = "Asia/Gaza",
    val engineVersion: String = "v2.0",
    val contractRevision: Int = 2,
    val metricVersion: String = "v2.0",
    val contentHash: String,
    val snapshotState: String = "fresh",
    val consistencyState: String = "verified",
    val pendingLocalEdits: Boolean = false,
    val asOf: String = "",
    val warningCodes: List<String> = emptyList(),
    val locale: String = "ar",
    val direction: String = "rtl",
) {
    val requiresDraftWatermark: Boolean
        get() = (snapshotState != "fresh" && snapshotState != "cached") ||
            consistencyState != "verified" ||
            pendingLocalEdits
}

/**
 * Format-independent semantic table payload consumed by P6 exporters.
 */
data class ExportTableV2(
    val id: String = "primary",
    val title: String,
    val columns: List<ExportColumnV2>,
    val rows: List<ExportRowV2>,
    val provenance: ExportProvenanceV2,
    val kpis: List<ExportKpiV2> = emptyList(),
    val signatureLabels: List<String> = DEFAULT_SIGNATURE_LABELS,
) {
    init {
        require(columns.isNotEmpty()) { "ExportTableV2 requires at least one column" }
        val colCount = columns.size
        rows.forEachIndexed { index, row ->
            require(row.cells.size == colCount) {
                "Row index $index (id=${row.id}) has ${row.cells.size} cells; expected $colCount"
            }
        }
    }

    companion object {
        val DEFAULT_SIGNATURE_LABELS: List<String> = listOf(
            "معلم الحلقة",
            "المشرف التربوي",
            "إدارة المركز",
        )
    }
}

/**
 * Coverage manifest returned alongside every exported artifact for P4/P5/P6 parity checks.
 */
data class ExportCoverageManifestV2(
    val reportType: String,
    val tableId: String,
    val columnCount: Int,
    val rowCount: Int,
    val losslessTextFallbackCount: Int = 0,
    val includesAllRows: Boolean = true,
    val draftWatermarked: Boolean = false,
)

/**
 * Immutable export result with SHA-256 artifact hash and coverage manifest.
 */
data class ExportArtifactResultV2(
    val fileName: String,
    val mimeType: String,
    val format: ExportFormatV2,
    val bytes: ByteArray,
    val artifactHash: String,
    val rowCount: Int,
    val reportType: String,
    val manifest: ExportCoverageManifestV2,
) {
    val byteCount: Long
        get() = bytes.size.toLong()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExportArtifactResultV2) return false
        return fileName == other.fileName &&
            mimeType == other.mimeType &&
            format == other.format &&
            bytes.contentEquals(other.bytes) &&
            artifactHash == other.artifactHash &&
            rowCount == other.rowCount &&
            reportType == other.reportType &&
            manifest == other.manifest
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + format.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + artifactHash.hashCode()
        result = 31 * result + rowCount
        result = 31 * result + reportType.hashCode()
        result = 31 * result + manifest.hashCode()
        return result
    }
}

/**
 * Cooperative cancellation exception thrown when an export is aborted mid-flight.
 */
class ExportCancelledException(
    message: String = "Report export cancelled",
) : RuntimeException(message)

/**
 * Cooperative cancellation token checked across streaming row loops and atomic file writes.
 */
interface ExportCancellationToken {
    fun isCancelled(): Boolean

    fun throwIfCancelled() {
        if (isCancelled()) throw ExportCancelledException()
    }
}

object NonCancellableExportToken : ExportCancellationToken {
    override fun isCancelled(): Boolean = false
}

class AtomicExportCancellationToken(
    initialCancelled: Boolean = false,
) : ExportCancellationToken {
    private val cancelled = AtomicBoolean(initialCancelled)

    fun cancel() {
        cancelled.set(true)
    }

    override fun isCancelled(): Boolean = cancelled.get()
}

/**
 * Safe deterministic filename builder:
 * `type_scopeAlias_from_to_engineVersion_revision.ext`
 *
 * Strips path traversal sequences, control characters, and unsafe filesystem punctuation
 * without leaking internal database IDs.
 */
object ExportFileNameBuilderV2 {
    private const val MAX_SEGMENT_LENGTH = 48
    private val UNSAFE_CHARS_REGEX = Regex("[^A-Za-z0-9\\u0621-\\u064A\\u0660-\\u0669-]")
    private val MULTI_DASH_REGEX = Regex("-{2,}")

    fun sanitizeSegment(raw: String, fallback: String): String {
        val cleaned = raw
            .trim()
            .replace("..", "")
            .replace('/', '-')
            .replace('\\', '-')
            .replace('.', '-')
            .replace('_', '-')
            .replace(Regex("\\s+"), "-")
            .replace(UNSAFE_CHARS_REGEX, "")
            .replace(MULTI_DASH_REGEX, "-")
            .trim('-')
            .take(MAX_SEGMENT_LENGTH)
            .trim('-')
        return cleaned.ifEmpty { fallback }
    }

    fun build(
        provenance: ExportProvenanceV2,
        format: ExportFormatV2,
    ): String {
        val type = sanitizeSegment(provenance.reportType, "report")
        val scope = sanitizeSegment(provenance.scopeAlias, "scope")
        val from = sanitizeSegment(provenance.periodFrom, "from")
        val to = sanitizeSegment(provenance.periodTo, "to")
        val engine = sanitizeSegment(provenance.engineVersion, "v2")
        val rev = "r${provenance.contractRevision}"
        return "${type}_${scope}_${from}_${to}_${engine}_${rev}.${format.extension}"
    }
}

/**
 * Atomic temp-file write helper guaranteeing zero leftover temp files on cancellation or I/O error.
 */
object ExportFileWriterV2 {
    private const val CHUNK_SIZE = 8192

    fun writeAtomically(
        targetDirectory: Path,
        result: ExportArtifactResultV2,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
    ): Path {
        cancellationToken.throwIfCancelled()
        Files.createDirectories(targetDirectory)
        val finalPath = targetDirectory.resolve(result.fileName).normalize()
        require(finalPath.startsWith(targetDirectory.normalize())) {
            "Resolved export path escapes target directory: ${result.fileName}"
        }
        return writeStreamAtomically(
            targetPath = finalPath,
            cancellationToken = cancellationToken,
        ) { out ->
            var offset = 0
            val bytes = result.bytes
            while (offset < bytes.size) {
                cancellationToken.throwIfCancelled()
                val len = minOf(CHUNK_SIZE, bytes.size - offset)
                out.write(bytes, offset, len)
                offset += len
            }
        }
    }

    fun writeStreamAtomically(
        targetPath: Path,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
        writer: (OutputStream) -> Unit,
    ): Path {
        cancellationToken.throwIfCancelled()
        val parent = targetPath.parent
            ?: throw IOException("Target path has no parent directory: $targetPath")
        Files.createDirectories(parent)
        val tempFile = parent.resolve(".halaqati-export-${UUID.randomUUID()}.tmp")
        try {
            Files.newOutputStream(tempFile).use { out ->
                writer(out)
                out.flush()
            }
            cancellationToken.throwIfCancelled()
            try {
                Files.move(
                    tempFile,
                    targetPath,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tempFile,
                    targetPath,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            return targetPath
        } catch (t: Throwable) {
            runCatching { Files.deleteIfExists(tempFile) }
            throw t
        }
    }
}

/**
 * Shared XML 1.0 escaping, SHA-256 hashing, and deterministic ZIP utilities for P6 writers.
 */
internal object ExportWriterSupportV2 {
    /** Fixed epoch timestamp so ZIP container bytes & SHA-256 artifactHash are deterministic. */
    const val DETERMINISTIC_ZIP_TIME_MS: Long = 1700000000000L

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX_DIGITS[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_DIGITS[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private val HEX_DIGITS = "0123456789abcdef".toCharArray()

    /**
     * Escapes XML 1.0 special characters and strips illegal XML 1.0 control characters
     * (keeping TAB 0x09, LF 0x0A, CR 0x0D).
     */
    fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            val code = ch.code
            val validXmlChar = code == 0x09 ||
                code == 0x0A ||
                code == 0x0D ||
                (code in 0x20..0xD7FF) ||
                (code in 0xE000..0xFFFD)
            if (!validXmlChar) continue
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatCellDisplay(cell: ExportCellV2): String = when (cell) {
        is ExportCellV2.TextCell -> cell.value
        is ExportCellV2.NumericCell ->
            if (cell.unit.isNullOrBlank()) cell.displayValue else "${cell.displayValue} ${cell.unit}"
        is ExportCellV2.MissingCell -> cell.displayValue
        is ExportCellV2.BooleanCell -> cell.localizedLabel()
    }

    fun buildByteArray(block: (ByteArrayOutputStream) -> Unit): ByteArray {
        val baos = ByteArrayOutputStream(16 * 1024)
        block(baos)
        return baos.toByteArray()
    }

    fun utf8Bytes(text: String): ByteArray = text.toByteArray(StandardCharsets.UTF_8)
}
