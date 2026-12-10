package com.mohammedsamir.halaqati.documents.reports.v2.export

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Supported P6 report export formats.
 * Note: [HTML_PRINT_BUNDLE] is an offline Arabic RTL HTML print bundle, not a PDF binary.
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
    HTML_PRINT_BUNDLE(
        extension = "html",
        mimeType = "text/html; charset=utf-8",
    ),
    BATCH_ZIP(
        extension = "zip",
        mimeType = "application/zip",
    ),
}

/**
 * Numeric display/format hint aligned with P4/P5 DocumentModel v0.1 (`$defs/cell` decimal `formatHint`).
 */
enum class NumericFormatHintV2(val wireName: String) {
    PERCENT("percent"),
    RATIO("ratio"),
    PAGES("pages"),
    JUZ("juz"),
    SCORE("score"),
    DURATION_DAYS("duration_days"),
    PLAIN("plain"),
}

/**
 * Typed cell hierarchy aligned with P4/P5 DocumentModel v0.1 (`document-model.schema.json`):
 * - Numeric precision is kept separate from localized display and validated against P0 canonical regex.
 * - Missing values are explicit and never silently coerced to zero.
 * - Date, DateTime, Range, and Percentage cells are first-class without silent field dropping.
 */
sealed interface ExportCellV2 {
    data class TextCell(
        val value: String,
    ) : ExportCellV2

    data class NumericCell(
        val canonicalValue: String,
        val displayValue: String = canonicalValue,
        val unit: String? = null,
        val formatHint: NumericFormatHintV2 = NumericFormatHintV2.PLAIN,
    ) : ExportCellV2 {
        init {
            require(ReportDecimalRulesV2.canonicalDecimalRegex.matches(canonicalValue)) {
                "NumericCell requires P0 canonical decimal string, got: $canonicalValue"
            }
        }

        /**
         * Excel stores `<c t="n">` values as IEEE-754 binary64 (~15 significant decimal digits).
         * Returns true ONLY when the canonical decimal fits within 15 significant digits, does not
         * overflow to Infinity, does not underflow to 0.0 or subnormal range, and round-trips at
         * IEEE-754 shortest-decimal precision (`BigDecimal.valueOf(asDouble) == bd`).
         * Otherwise callers MUST fall back to lossless text (`inlineStr`) and increment
         * `losslessTextFallbackCount`.
         */
        fun fitsExcelDecimalFidelity(): Boolean = checkExcelDecimalFidelity(canonicalValue)

        /**
         * Backward-compatible alias for [fitsExcelDecimalFidelity].
         */
        fun isExcelDoubleExact(): Boolean = fitsExcelDecimalFidelity()

        /**
         * Strict IEEE-754 binary64 mathematical exactness check (`BigDecimal(asDouble) == bd`).
         * Distinct from [fitsExcelDecimalFidelity]: e.g. `0.5` is binary64-exact, while `0.1`
         * passes Excel decimal fidelity but is not exact in binary64.
         */
        fun isBinary64Exact(): Boolean = checkBinary64Exact(canonicalValue)

        companion object {
            internal fun checkExcelDecimalFidelity(canonicalValue: String): Boolean {
                if (!ReportDecimalRulesV2.canonicalDecimalRegex.matches(canonicalValue)) return false
                val bd = try {
                    BigDecimal(canonicalValue).stripTrailingZeros()
                } catch (_: NumberFormatException) {
                    return false
                }
                if (bd.signum() == 0) return true
                val sigDigits = bd.unscaledValue().abs().toString().length
                if (sigDigits > 15) return false
                val asDouble = canonicalValue.toDoubleOrNull() ?: return false
                if (!asDouble.isFinite()) return false
                // Reject underflow-to-zero and subnormal precision loss for non-zero decimals
                if (asDouble == 0.0 || abs(asDouble) < java.lang.Double.MIN_NORMAL) return false
                return BigDecimal.valueOf(asDouble).compareTo(bd) == 0
            }

            internal fun checkBinary64Exact(canonicalValue: String): Boolean {
                if (!ReportDecimalRulesV2.canonicalDecimalRegex.matches(canonicalValue)) return false
                val bd = try {
                    BigDecimal(canonicalValue)
                } catch (_: NumberFormatException) {
                    return false
                }
                if (bd.signum() == 0) return true
                val asDouble = canonicalValue.toDoubleOrNull() ?: return false
                if (!asDouble.isFinite() || asDouble == 0.0) return false
                return BigDecimal(asDouble).compareTo(bd) == 0
            }

            fun of(
                value: Int,
                unit: String? = null,
                formatHint: NumericFormatHintV2 = NumericFormatHintV2.PLAIN,
            ): NumericCell = NumericCell(
                canonicalValue = value.toString(),
                unit = unit,
                formatHint = formatHint,
            )

            fun of(
                value: Long,
                unit: String? = null,
                formatHint: NumericFormatHintV2 = NumericFormatHintV2.PLAIN,
            ): NumericCell = NumericCell(
                canonicalValue = value.toString(),
                unit = unit,
                formatHint = formatHint,
            )

            fun ofDecimal(
                canonicalValue: String,
                displayValue: String = canonicalValue,
                unit: String? = null,
                formatHint: NumericFormatHintV2 = NumericFormatHintV2.PLAIN,
            ): NumericCell = NumericCell(
                canonicalValue = canonicalValue,
                displayValue = displayValue,
                unit = unit,
                formatHint = formatHint,
            )
        }
    }

    data class PercentageCell(
        val canonicalValue: String,
        val displayValue: String = "$canonicalValue%",
        val formatHint: NumericFormatHintV2 = NumericFormatHintV2.PERCENT,
    ) : ExportCellV2 {
        init {
            require(ReportDecimalRulesV2.canonicalDecimalRegex.matches(canonicalValue)) {
                "PercentageCell requires P0 canonical decimal string, got: $canonicalValue"
            }
        }

        fun fitsExcelDecimalFidelity(): Boolean = NumericCell.checkExcelDecimalFidelity(canonicalValue)
    }

    data class DateCell(
        val iso: String,
        val displayValue: String = iso,
        val timezone: String = "Asia/Gaza",
    ) : ExportCellV2

    data class DateTimeCell(
        val iso: String,
        val displayValue: String = iso,
        val timezone: String = "Asia/Gaza",
    ) : ExportCellV2

    data class RangeCell(
        val start: String,
        val end: String,
        val displayValue: String = "$start – $end",
    ) : ExportCellV2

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
 * Column descriptor aligned with DocumentModel v0.1 `$defs/column`.
 */
data class ExportColumnV2(
    val id: String,
    val label: String,
    val unit: String? = null,
    val requiredContext: Boolean = false,
    val repeatOnHorizontalSplit: Boolean = false,
    val kind: String = "text",
    val align: String? = null,
    val priority: Int? = null,
    val groupId: String? = null,
) {
    init {
        require(id.isNotBlank()) { "ExportColumnV2 requires a non-blank stable column id" }
    }

    fun headerText(): String =
        if (unit.isNullOrBlank()) label else "$label ($unit)"
}

/**
 * Row with stable local snapshot ID and typed cells aligned to columns either positionally
 * or by stable column IDs (`cellsByColumnId`, matching DocumentModel v0.1 `$defs/row`).
 */
data class ExportRowV2(
    val id: String,
    val cells: List<ExportCellV2> = emptyList(),
    val cellsByColumnId: Map<String, ExportCellV2> = emptyMap(),
) {
    init {
        require(id.isNotBlank()) { "ExportRowV2 requires a non-blank stable row id" }
    }

    fun resolveCells(columns: List<ExportColumnV2>): List<ExportCellV2> {
        if (cellsByColumnId.isNotEmpty()) {
            return columns.map { col ->
                cellsByColumnId[col.id]
                    ?: throw IllegalArgumentException("Row id=$id missing cell for column id=${col.id}")
            }
        }
        require(cells.size == columns.size) {
            "Row id=$id has ${cells.size} cells; expected ${columns.size}"
        }
        return cells
    }

    companion object {
        fun keyed(
            id: String,
            cellsByColumnId: Map<String, ExportCellV2>,
        ): ExportRowV2 = ExportRowV2(
            id = id,
            cells = emptyList(),
            cellsByColumnId = cellsByColumnId,
        )
    }
}

/**
 * Optional KPI entry aligned with DocumentModel v0.1 `kpis` section.
 */
data class ExportKpiV2(
    val id: String,
    val label: String,
    val value: ExportCellV2,
    val unit: String? = null,
    val delta: ExportCellV2? = null,
    val severity: String = "info",
)

/**
 * Additional DocumentModel v0.1 sections so multi-section reports are preserved without silent drops.
 */
sealed interface ExportSectionV2 {
    val id: String

    data class IdentityFieldV2(
        val label: String,
        val cell: ExportCellV2,
    )

    data class IdentitySection(
        override val id: String,
        val title: String,
        val fields: List<IdentityFieldV2>,
    ) : ExportSectionV2

    data class NoticeSection(
        override val id: String,
        val severity: String,
        val code: String,
        val message: String,
    ) : ExportSectionV2

    data class TableSection(
        override val id: String,
        val title: String,
        val columns: List<ExportColumnV2>,
        val rows: List<ExportRowV2>,
        val summaryRows: List<ExportRowV2> = emptyList(),
    ) : ExportSectionV2 {
        init {
            require(columns.isNotEmpty()) { "TableSection $id requires at least one column" }
            val colIds = columns.map { it.id }
            require(colIds.distinct().size == colIds.size) {
                "TableSection $id contains duplicate column IDs"
            }
            rows.forEach { it.resolveCells(columns) }
            summaryRows.forEach { it.resolveCells(columns) }
        }
    }
}

/**
 * Provenance metadata carried from verified ReportSnapshotV2 / DocumentModel v0.1.
 * Exporters never invent metrics, grant authorization, or assert official approval.
 *
 * Per owner-approved rule O8: `cached`, `partial`, and `failed` snapshot states ALL trigger
 * `requiresDraftWatermark = true`; only `snapshotState == "fresh"` + `consistencyState == "verified"`
 * + `!pendingLocalEdits` + no explicit `watermarkText` is unwatermarked.
 */
data class ExportProvenanceV2(
    val reportType: String,
    val scopeAlias: String,
    val periodFrom: String,
    val periodTo: String,
    val timezone: String = "Asia/Gaza",
    val displayTimezone: String = timezone,
    val engineVersion: String = "v2.0",
    val contractRevision: Int = 2,
    val metricVersion: String = "v2.0",
    val contentHash: String,
    val snapshotState: String = "fresh",
    val consistencyState: String = "verified",
    val pendingLocalEdits: Boolean = false,
    val asOf: String = "",
    val warningCodes: List<String> = emptyList(),
    val watermarkText: String? = null,
    val redactedFieldCodes: List<String> = emptyList(),
    val locale: String = "ar",
    val direction: String = "rtl",
) {
    /**
     * Owner-approved O8: `cached` MUST trigger draft watermark (only `fresh` + `verified` +
     * no pending local edits + no explicit watermarkText is clean).
     */
    val requiresDraftWatermark: Boolean
        get() = snapshotState != "fresh" ||
            consistencyState != "verified" ||
            pendingLocalEdits ||
            !watermarkText.isNullOrBlank()

    val effectiveWatermarkText: String?
        get() = when {
            !watermarkText.isNullOrBlank() -> watermarkText
            requiresDraftWatermark -> "مسودة غير معتمدة — الحالة: $snapshotState | الاتساق: $consistencyState"
            else -> null
        }
}

/**
 * Format-independent semantic report payload consumed by P6 exporters, aligned with DocumentModel v0.1.
 */
data class ExportTableV2(
    val id: String = "primary",
    val title: String,
    val columns: List<ExportColumnV2>,
    val rows: List<ExportRowV2>,
    val provenance: ExportProvenanceV2,
    val summaryRows: List<ExportRowV2> = emptyList(),
    val kpis: List<ExportKpiV2> = emptyList(),
    val additionalSections: List<ExportSectionV2> = emptyList(),
    val signatureLabels: List<String> = DEFAULT_SIGNATURE_LABELS,
) {
    init {
        require(columns.isNotEmpty()) { "ExportTableV2 requires at least one column" }
        val colIds = columns.map { it.id }
        require(colIds.distinct().size == colIds.size) {
            "ExportTableV2 contains duplicate column IDs: $colIds"
        }
        val rowIds = HashSet<String>(rows.size)
        rows.forEachIndexed { index, row ->
            require(rowIds.add(row.id)) {
                "Duplicate stable row id at index $index: ${row.id}"
            }
            row.resolveCells(columns)
        }
        val summaryIds = HashSet<String>(summaryRows.size)
        summaryRows.forEachIndexed { index, row ->
            require(summaryIds.add(row.id)) {
                "Duplicate stable summary row id at index $index: ${row.id}"
            }
            row.resolveCells(columns)
        }
    }

    fun resolveCells(row: ExportRowV2): List<ExportCellV2> = row.resolveCells(columns)

    companion object {
        val DEFAULT_SIGNATURE_LABELS: List<String> = listOf(
            "معلم الحلقة",
            "المشرف التربوي",
            "إدارة المركز",
        )
    }
}

/**
 * Independently verified coverage manifest returned alongside every exported artifact.
 * `includesAllRows` verifies BOTH count equality AND stable row-ID set integrity
 * (no duplicate row IDs, no missing/swapped expected row IDs, and matching SHA-256 `rowIdsDigest`).
 */
data class ExportCoverageManifestV2(
    val reportType: String,
    val tableId: String,
    val columnCount: Int,
    val expectedRowCount: Int,
    val exportedRowCount: Int,
    val summaryRowCount: Int = 0,
    val sectionCount: Int = 1,
    val losslessTextFallbackCount: Int = 0,
    val draftWatermarked: Boolean = false,
    val expectedRowIds: List<String> = emptyList(),
    val exportedRowIds: List<String> = emptyList(),
    val rowIdsDigest: String = computeRowIdsDigest(exportedRowIds),
) {
    val rowCount: Int
        get() = exportedRowCount

    val hasUniqueExpectedRowIds: Boolean
        get() = expectedRowIds.size == expectedRowIds.distinct().size

    val hasUniqueExportedRowIds: Boolean
        get() = exportedRowIds.size == exportedRowIds.distinct().size

    val includesAllRows: Boolean
        get() {
            if (exportedRowCount != expectedRowCount) return false
            if (expectedRowIds.size != expectedRowCount) return false
            if (exportedRowIds.size != exportedRowCount) return false
            if (!hasUniqueExpectedRowIds || !hasUniqueExportedRowIds) return false
            if (rowIdsDigest != computeRowIdsDigest(exportedRowIds)) return false
            return expectedRowIds.toSet() == exportedRowIds.toSet()
        }

    companion object {
        fun computeRowIdsDigest(rowIds: List<String>): String {
            val canonical = rowIds.sorted().joinToString("\n")
            return ExportWriterSupportV2.sha256Hex(ExportWriterSupportV2.utf8Bytes(canonical))
        }
    }
}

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
 * Android API 23 (`minSdk 23`) compatible atomic temp-file writer using `java.io.File`.
 *
 * - Defaults to immutable target semantics (`allowOverwrite = false`), throwing [IOException]
 *   if the target file already exists.
 * - Recovers stale `.lock` files left behind by an abrupt crash when older than [staleLockTimeoutMs],
 *   while rejecting active concurrent writes.
 * - Writes to a sibling `.tmp` file, flushes + fsyncs, renames into place, and guarantees
 *   cleanup of temp and lock files on cancellation or any I/O failure.
 */
object ExportFileWriterV2 {
    private const val CHUNK_SIZE = 8192
    const val DEFAULT_STALE_LOCK_TIMEOUT_MS: Long = 5 * 60 * 1000L
    private val PATH_LOCK_STRIPES: Array<Any> = Array(64) { Any() }

    private fun stripeLockFor(canonicalPath: String): Any =
        PATH_LOCK_STRIPES[(canonicalPath.hashCode() and 0x7FFFFFFF) % PATH_LOCK_STRIPES.size]

    private fun acquireLockFile(lockFile: File, canonicalTargetPath: String, staleLockTimeoutMs: Long) {
        if (lockFile.createNewFile()) {
            runCatching { lockFile.writeText("lockedAt=${System.currentTimeMillis()}\n", StandardCharsets.UTF_8) }
            return
        }
        val ageMs = System.currentTimeMillis() - lockFile.lastModified()
        if (staleLockTimeoutMs > 0L && lockFile.exists() && ageMs > staleLockTimeoutMs) {
            runCatching { lockFile.delete() }
            if (lockFile.createNewFile()) {
                runCatching { lockFile.writeText("recoveredAt=${System.currentTimeMillis()}\n", StandardCharsets.UTF_8) }
                return
            }
        }
        throw IOException("Concurrent export write already in progress for target: $canonicalTargetPath")
    }

    fun writeAtomically(
        targetDirectory: File,
        result: ExportArtifactResultV2,
        allowOverwrite: Boolean = false,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
        staleLockTimeoutMs: Long = DEFAULT_STALE_LOCK_TIMEOUT_MS,
    ): File {
        cancellationToken.throwIfCancelled()
        if (!targetDirectory.exists() && !targetDirectory.mkdirs() && !targetDirectory.isDirectory) {
            throw IOException("Failed to create target directory: ${targetDirectory.path}")
        }
        val canonicalDir = targetDirectory.canonicalFile
        val finalFile = File(canonicalDir, result.fileName).canonicalFile
        val dirPrefix = canonicalDir.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        require(finalFile.path.startsWith(dirPrefix)) {
            "Resolved export path escapes target directory: ${result.fileName}"
        }
        return writeStreamAtomically(
            targetFile = finalFile,
            allowOverwrite = allowOverwrite,
            cancellationToken = cancellationToken,
            staleLockTimeoutMs = staleLockTimeoutMs,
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
        targetFile: File,
        allowOverwrite: Boolean = false,
        cancellationToken: ExportCancellationToken = NonCancellableExportToken,
        staleLockTimeoutMs: Long = DEFAULT_STALE_LOCK_TIMEOUT_MS,
        writer: (OutputStream) -> Unit,
    ): File {
        cancellationToken.throwIfCancelled()
        val canonicalTarget = targetFile.canonicalFile
        val parent = canonicalTarget.parentFile
            ?: throw IOException("Target file has no parent directory: ${canonicalTarget.path}")
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Failed to create parent directory: ${parent.path}")
        }

        synchronized(stripeLockFor(canonicalTarget.path)) {
            cancellationToken.throwIfCancelled()
            if (!allowOverwrite && canonicalTarget.exists()) {
                throw IOException(
                    "Immutable export target already exists (allowOverwrite=false): ${canonicalTarget.path}",
                )
            }
            val lockFile = File(parent, ".${canonicalTarget.name}.lock")
            acquireLockFile(lockFile, canonicalTarget.path, staleLockTimeoutMs)
            val tempFile = File(parent, ".halaqati-export-${UUID.randomUUID()}.tmp")
            try {
                if (!allowOverwrite && canonicalTarget.exists()) {
                    throw IOException(
                        "Immutable export target already exists (allowOverwrite=false): ${canonicalTarget.path}",
                    )
                }
                FileOutputStream(tempFile).use { fos ->
                    writer(fos)
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                cancellationToken.throwIfCancelled()
                if (!allowOverwrite && canonicalTarget.exists()) {
                    throw IOException(
                        "Immutable export target already exists (allowOverwrite=false): ${canonicalTarget.path}",
                    )
                }
                if (allowOverwrite && canonicalTarget.exists() && !canonicalTarget.delete()) {
                    throw IOException(
                        "Failed to remove existing target file before overwrite: ${canonicalTarget.path}",
                    )
                }
                if (!tempFile.isFile) {
                    throw IOException(
                        "Temp export file missing after stream write: ${tempFile.path} (usableSpace=${parent.usableSpace})",
                    )
                }
                if (!tempFile.renameTo(canonicalTarget)) {
                    throw IOException(
                        "Atomic rename failed from ${tempFile.path} to ${canonicalTarget.path} (usableSpace=${parent.usableSpace})",
                    )
                }
                return canonicalTarget
            } catch (t: Throwable) {
                runCatching { if (tempFile.exists()) tempFile.delete() }
                throw t
            } finally {
                runCatching { if (lockFile.exists()) lockFile.delete() }
            }
        }
    }
}

/**
 * Shared XML 1.0 escaping (with valid UTF-16 supplementary surrogate-pair preservation and
 * unpaired-surrogate rejection), HTML escaping, SHA-256 hashing, and deterministic ZIP utilities.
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

    fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 >= raw.length || !Character.isLowSurrogate(raw[i + 1])) {
                    throw IllegalArgumentException(
                        "Unpaired high surrogate U+${ch.code.toString(16).uppercase().padStart(4, '0')} at index $i",
                    )
                }
                val low = raw[i + 1]
                val cp = Character.toCodePoint(ch, low)
                if (cp in 0x10000..0x10FFFF) {
                    sb.append(ch)
                    sb.append(low)
                }
                i += 2
                continue
            }
            if (Character.isLowSurrogate(ch)) {
                throw IllegalArgumentException(
                    "Unpaired low surrogate U+${ch.code.toString(16).uppercase().padStart(4, '0')} at index $i",
                )
            }
            val code = ch.code
            val validXmlChar = code == 0x09 ||
                code == 0x0A ||
                code == 0x0D ||
                (code in 0x20..0xD7FF) ||
                (code in 0xE000..0xFFFD)
            if (!validXmlChar) {
                i++
                continue
            }
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    fun escapeHtml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 >= raw.length || !Character.isLowSurrogate(raw[i + 1])) {
                    throw IllegalArgumentException(
                        "Unpaired high surrogate U+${ch.code.toString(16).uppercase().padStart(4, '0')} at index $i",
                    )
                }
                sb.append(ch)
                sb.append(raw[i + 1])
                i += 2
                continue
            }
            if (Character.isLowSurrogate(ch)) {
                throw IllegalArgumentException(
                    "Unpaired low surrogate U+${ch.code.toString(16).uppercase().padStart(4, '0')} at index $i",
                )
            }
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    fun formatCellDisplay(cell: ExportCellV2): String = when (cell) {
        is ExportCellV2.TextCell -> cell.value
        is ExportCellV2.NumericCell ->
            if (cell.unit.isNullOrBlank()) cell.displayValue else "${cell.displayValue} ${cell.unit}"
        is ExportCellV2.PercentageCell -> cell.displayValue
        is ExportCellV2.DateCell -> cell.displayValue
        is ExportCellV2.DateTimeCell -> cell.displayValue
        is ExportCellV2.RangeCell -> cell.displayValue
        is ExportCellV2.MissingCell -> cell.displayValue
        is ExportCellV2.BooleanCell -> cell.localizedLabel()
    }

    fun formatKpiValueWithDelta(kpi: ExportKpiV2): String {
        val valStr = formatCellDisplay(kpi.value)
        val unit = kpi.unit
        val unitSuffix = if (unit.isNullOrBlank() || valStr.endsWith(unit)) "" else " $unit"
        val deltaSuffix = kpi.delta?.let { " (Δ ${formatCellDisplay(it)})" } ?: ""
        val warnSuffix = if (kpi.severity.equals("warning", ignoreCase = true)) " [تنبيه]" else ""
        return "$valStr$unitSuffix$deltaSuffix$warnSuffix"
    }

    fun buildByteArray(block: (ByteArrayOutputStream) -> Unit): ByteArray {
        val baos = ByteArrayOutputStream(16 * 1024)
        block(baos)
        return baos.toByteArray()
    }

    fun utf8Bytes(text: String): ByteArray = text.toByteArray(StandardCharsets.UTF_8)
}
