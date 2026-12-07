package com.mohammedsamir.halaqati.domain.report.v2.analytics

import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import java.io.File
import java.io.InputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest

/**
 * Traversal direction used by Halaqati recitation and hifz plans.
 */
enum class QuranRouteV2(val wireName: String) {
    FORWARD("forward"),
    REVERSE_SURAHS_FORWARD_AYAHS("reverse_surahs_forward_ayahs");

    companion object {
        private val byWire = entries.associateBy { it.wireName }
        fun fromWire(value: String): QuranRouteV2? = byWire[value]
    }
}

/**
 * 1-based Quran coordinate (surah 1..114, ayah 1..ayahCount(surah)).
 */
data class AyahCoordinateV2(
    val surah: Int,
    val ayah: Int,
) {
    init {
        require(surah in 1..Qcf4LayoutOracleV2.SURAH_COUNT) {
            "Surah must be in 1..${Qcf4LayoutOracleV2.SURAH_COUNT}, got $surah"
        }
        val maxAyah = Qcf4LayoutOracleV2.ayahCount(surah)
        require(ayah in 1..maxAyah) {
            "Ayah for surah $surah must be in 1..$maxAyah, got $ayah"
        }
    }
}

/**
 * Decoded 3-byte QCF4 layout entry for a single ayah.
 */
data class AyahLayoutEntryV2(
    val surah: Int,
    val ayah: Int,
    val page: Int,
    val startLine: Int,
    val endLine: Int,
) {
    fun lineKeys(): List<String> = (startLine..endLine).map { line -> "$page:$line" }
}

/**
 * Inclusive ayah segment within a single surah.
 */
data class SurahSegmentV2(
    val surah: Int,
    val fromAyah: Int,
    val toAyah: Int,
) {
    init {
        require(surah in 1..Qcf4LayoutOracleV2.SURAH_COUNT) { "Invalid surah: $surah" }
        val maxAyah = Qcf4LayoutOracleV2.ayahCount(surah)
        require(fromAyah in 1..maxAyah && toAyah in 1..maxAyah && fromAyah <= toAyah) {
            "Invalid ayah segment $surah:$fromAyah..$toAyah (max=$maxAyah)"
        }
    }
}

/**
 * A single recitation span entry defined by start and end ayah coordinates.
 */
data class AyahSpanEntryV2(
    val start: AyahCoordinateV2,
    val end: AyahCoordinateV2,
)

/**
 * Exact line-first measurement result derived from the pinned QCF4 binary layout.
 *
 * Exact line counts are accumulated first and divided by [linesPerPage] (default 15)
 * exactly once via [ReportDecimalRulesV2.exactLinesToCanonicalPages].
 */
data class SpanMeasurementV2(
    val route: QuranRouteV2,
    val segments: List<SurahSegmentV2>,
    val uniqueLineKeys: List<String>,
    val uniqueLineCount: Long,
    val rawSummedLineCount: Long,
    val linesPerPage: Long,
    val achievementPagesCanonical: String,
    val workloadPagesCanonical: String,
    val achievementPagesDisplay: String,
    val workloadPagesDisplay: String,
)

/**
 * Pure JVM reader and span oracle for `qcf4-layout-v2.bin`.
 *
 * Binary format (18,708 bytes = 6,236 ayahs * 3 bytes):
 * - bytes 0..1: unsigned big-endian 16-bit Mushaf page number (1..604)
 * - byte 2 high nibble: 1-based start line (1..15)
 * - byte 2 low nibble: 1-based end line (1..15)
 *
 * Production factories ([fromBytes], [fromFile], [fromStream]) enforce [PINNED_ASSET_SHA256]
 * by default. Synthetic tests must explicitly opt into [fromUnverifiedBytesForTesting].
 */
class Qcf4LayoutOracleV2 private constructor(
    private val rawBytes: ByteArray,
    verifyPinnedSha256: Boolean,
) {
    val assetSha256: String

    /** True when the loaded bytes match [PINNED_ASSET_SHA256]. */
    val isPinnedAssetVerified: Boolean

    init {
        require(rawBytes.size == EXPECTED_BYTE_SIZE) {
            "qcf4-layout-v2.bin must be exactly $EXPECTED_BYTE_SIZE bytes ($TOTAL_AYAHS ayahs * $BYTES_PER_AYAH), got ${rawBytes.size}"
        }
        for (index in 0 until TOTAL_AYAHS) {
            val offset = index * BYTES_PER_AYAH
            val page = ((rawBytes[offset].toInt() and 0xFF) shl 8) or (rawBytes[offset + 1].toInt() and 0xFF)
            val lineByte = rawBytes[offset + 2].toInt() and 0xFF
            val startLine = (lineByte ushr 4) and 0x0F
            val endLine = lineByte and 0x0F
            require(page in 1..MAX_MUSHAF_PAGE) {
                "Invalid page $page at global ayah index $index"
            }
            require(startLine in 1..DEFAULT_LINES_PER_PAGE.toInt() && endLine in 1..DEFAULT_LINES_PER_PAGE.toInt() && startLine <= endLine) {
                "Invalid line range $startLine..$endLine on page $page at global ayah index $index"
            }
        }
        assetSha256 = computeSha256Hex(rawBytes)
        isPinnedAssetVerified = assetSha256 == PINNED_ASSET_SHA256
        if (verifyPinnedSha256) {
            require(isPinnedAssetVerified) {
                "qcf4-layout-v2.bin SHA-256 mismatch: expected $PINNED_ASSET_SHA256, got $assetSha256"
            }
        }
    }

    /**
     * SHA-256 lowercase hex digest of the loaded QCF4 binary asset.
     */
    fun sha256Hex(): String = assetSha256

    /**
     * Decodes the layout entry for a single 1-based (surah, ayah).
     */
    fun layoutOf(surah: Int, ayah: Int): AyahLayoutEntryV2 {
        val coord = AyahCoordinateV2(surah, ayah)
        val globalIndex = SURAH_START_OFFSETS[coord.surah - 1] + (coord.ayah - 1)
        val offset = globalIndex * BYTES_PER_AYAH
        val page = ((rawBytes[offset].toInt() and 0xFF) shl 8) or (rawBytes[offset + 1].toInt() and 0xFF)
        val lineByte = rawBytes[offset + 2].toInt() and 0xFF
        val startLine = (lineByte ushr 4) and 0x0F
        val endLine = lineByte and 0x0F
        return AyahLayoutEntryV2(
            surah = coord.surah,
            ayah = coord.ayah,
            page = page,
            startLine = startLine,
            endLine = endLine,
        )
    }

    /**
     * Expands a single [start]..[end] span into ordered [SurahSegmentV2] slices along [route].
     */
    fun expandSegments(
        start: AyahCoordinateV2,
        end: AyahCoordinateV2,
        route: QuranRouteV2,
    ): List<SurahSegmentV2> {
        return when (route) {
            QuranRouteV2.FORWARD -> {
                require(start.surah < end.surah || (start.surah == end.surah && start.ayah <= end.ayah)) {
                    "Span ${start.surah}:${start.ayah}->${end.surah}:${end.ayah} is inverted for route ${route.wireName}"
                }
                if (start.surah == end.surah) {
                    listOf(SurahSegmentV2(start.surah, start.ayah, end.ayah))
                } else {
                    buildList {
                        add(SurahSegmentV2(start.surah, start.ayah, ayahCount(start.surah)))
                        for (s in (start.surah + 1) until end.surah) {
                            add(SurahSegmentV2(s, 1, ayahCount(s)))
                        }
                        add(SurahSegmentV2(end.surah, 1, end.ayah))
                    }
                }
            }

            QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS -> {
                require(start.surah > end.surah || (start.surah == end.surah && start.ayah <= end.ayah)) {
                    "Span ${start.surah}:${start.ayah}->${end.surah}:${end.ayah} is inverted for route ${route.wireName}"
                }
                if (start.surah == end.surah) {
                    listOf(SurahSegmentV2(start.surah, start.ayah, end.ayah))
                } else {
                    buildList {
                        add(SurahSegmentV2(start.surah, start.ayah, ayahCount(start.surah)))
                        for (s in (start.surah - 1) downTo (end.surah + 1)) {
                            add(SurahSegmentV2(s, 1, ayahCount(s)))
                        }
                        add(SurahSegmentV2(end.surah, 1, end.ayah))
                    }
                }
            }
        }
    }

    /**
     * Measures a single span along [route].
     */
    fun measureSpan(
        start: AyahCoordinateV2,
        end: AyahCoordinateV2,
        route: QuranRouteV2,
        linesPerPage: Long = DEFAULT_LINES_PER_PAGE,
    ): SpanMeasurementV2 = measureEntries(
        entries = listOf(AyahSpanEntryV2(start, end)),
        route = route,
        linesPerPage = linesPerPage,
        continuousAchievement = false,
    )

    /**
     * Measures one or more recitation span entries along [route].
     *
     * - [SpanMeasurementV2.rawSummedLineCount] is always the sum of each entry's unique line count
     *   (workload, preserving repeated recitations).
     * - [SpanMeasurementV2.uniqueLineCount] is the deduplicated line count (achievement):
     *   when [continuousAchievement] is `true`, uses the continuous stretch from the earliest
     *   route start to the farthest route end (matching `HifzSpanRules`); when `false`, uses
     *   the exact union of unique `page:line` keys across all entries.
     */
    fun measureEntries(
        entries: List<AyahSpanEntryV2>,
        route: QuranRouteV2,
        linesPerPage: Long = DEFAULT_LINES_PER_PAGE,
        continuousAchievement: Boolean = false,
    ): SpanMeasurementV2 {
        require(linesPerPage > 0L) { "linesPerPage must be positive, got $linesPerPage" }
        if (entries.isEmpty()) {
            return SpanMeasurementV2(
                route = route,
                segments = emptyList(),
                uniqueLineKeys = emptyList(),
                uniqueLineCount = 0L,
                rawSummedLineCount = 0L,
                linesPerPage = linesPerPage,
                achievementPagesCanonical = "0",
                workloadPagesCanonical = "0",
                achievementPagesDisplay = "0.00",
                workloadPagesDisplay = "0.00",
            )
        }

        val allSegments = mutableListOf<SurahSegmentV2>()
        val unionLineKeys = LinkedHashSet<String>()
        var rawWorkloadLines = 0L

        for (entry in entries) {
            val segments = expandSegments(entry.start, entry.end, route)
            allSegments.addAll(segments)
            val entryLineKeys = collectLineKeys(segments)
            rawWorkloadLines += entryLineKeys.size.toLong()
            unionLineKeys.addAll(entryLineKeys)
        }

        val (achievementSegments, achievementKeys) = if (continuousAchievement && entries.size > 1) {
            val firstStart = entries.minBy { routeOrderIndex(it.start, route) }.start
            val lastEnd = entries.maxBy { routeOrderIndex(it.end, route) }.end
            val spanSegments = expandSegments(firstStart, lastEnd, route)
            spanSegments to collectLineKeys(spanSegments)
        } else {
            allSegments to unionLineKeys.toList()
        }

        val uniqueLines = achievementKeys.size.toLong()
        val achievementCanonical = ReportDecimalRulesV2.exactLinesToCanonicalPages(uniqueLines, linesPerPage)
        val workloadCanonical = ReportDecimalRulesV2.exactLinesToCanonicalPages(rawWorkloadLines, linesPerPage)

        return SpanMeasurementV2(
            route = route,
            segments = achievementSegments,
            uniqueLineKeys = achievementKeys,
            uniqueLineCount = uniqueLines,
            rawSummedLineCount = rawWorkloadLines,
            linesPerPage = linesPerPage,
            achievementPagesCanonical = achievementCanonical,
            workloadPagesCanonical = workloadCanonical,
            achievementPagesDisplay = formatDisplayPages(achievementCanonical),
            workloadPagesDisplay = formatDisplayPages(workloadCanonical),
        )
    }

    private fun collectLineKeys(segments: List<SurahSegmentV2>): List<String> {
        val seen = LinkedHashSet<String>()
        for (segment in segments) {
            for (ayah in segment.fromAyah..segment.toAyah) {
                val layout = layoutOf(segment.surah, ayah)
                for (line in layout.startLine..layout.endLine) {
                    seen.add("${layout.page}:$line")
                }
            }
        }
        return seen.toList()
    }

    companion object {
        const val SURAH_COUNT: Int = 114
        const val TOTAL_AYAHS: Int = 6_236
        const val BYTES_PER_AYAH: Int = 3
        const val EXPECTED_BYTE_SIZE: Int = TOTAL_AYAHS * BYTES_PER_AYAH // 18,708 bytes
        const val MAX_MUSHAF_PAGE: Int = 604
        const val DEFAULT_LINES_PER_PAGE: Long = 15L
        const val PINNED_ASSET_SHA256: String = "cce7cd58921b99196ed2a9f081572e3bde2211f2d9ea09fabf1bde6eff8986c4"

        private const val HEX_CHARS = "0123456789abcdef"

        // Standard Hafs 'an 'Asim ayah counts for Surahs 1..114 (sum = 6,236).
        private val SURAH_AYAH_COUNTS = intArrayOf(
            7, 286, 200, 176, 120, 165, 206, 75, 129, 109,
            123, 111, 43, 52, 99, 128, 111, 110, 98, 135,
            112, 78, 118, 64, 77, 227, 93, 88, 69, 60,
            34, 30, 73, 54, 45, 83, 182, 88, 75, 85,
            54, 53, 89, 59, 37, 35, 38, 29, 18, 45,
            60, 49, 62, 55, 78, 96, 29, 22, 24, 13,
            14, 11, 11, 18, 12, 12, 30, 52, 52, 44,
            28, 28, 20, 56, 40, 31, 50, 40, 46, 42,
            29, 19, 36, 25, 22, 17, 19, 26, 30, 20,
            15, 21, 11, 8, 8, 19, 5, 8, 8, 11,
            11, 8, 3, 9, 5, 4, 7, 3, 6, 3,
            5, 4, 5, 6,
        )

        private val SURAH_START_OFFSETS = IntArray(SURAH_COUNT).also { offsets ->
            var acc = 0
            for (i in 0 until SURAH_COUNT) {
                offsets[i] = acc
                acc += SURAH_AYAH_COUNTS[i]
            }
            check(acc == TOTAL_AYAHS) { "Surah ayah table must sum to $TOTAL_AYAHS, got $acc" }
        }

        private fun computeSha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(HEX_CHARS[(b.toInt() ushr 4) and 0x0F])
                sb.append(HEX_CHARS[b.toInt() and 0x0F])
            }
            return sb.toString()
        }

        fun ayahCount(surah: Int): Int {
            require(surah in 1..SURAH_COUNT) { "Surah must be in 1..$SURAH_COUNT, got $surah" }
            return SURAH_AYAH_COUNTS[surah - 1]
        }

        /**
         * Monotonic 0-based position along [route] for ordering coordinates.
         */
        fun routeOrderIndex(coord: AyahCoordinateV2, route: QuranRouteV2): Int {
            return when (route) {
                QuranRouteV2.FORWARD -> SURAH_START_OFFSETS[coord.surah - 1] + (coord.ayah - 1)
                QuranRouteV2.REVERSE_SURAHS_FORWARD_AYAHS -> {
                    var offset = 0
                    for (s in SURAH_COUNT downTo (coord.surah + 1)) {
                        offset += SURAH_AYAH_COUNTS[s - 1]
                    }
                    offset + (coord.ayah - 1)
                }
            }
        }

        /**
         * Legacy buggy page formula `(endPage - startPage + 1).coerceAtLeast(0)` retained strictly
         * as a diagnostic/regression oracle showing why reverse spans collapsed to `"0"`.
         */
        fun legacyPageFormula(startPage: Int, endPage: Int): String =
            (endPage - startPage + 1).coerceAtLeast(0).toString()

        fun formatDisplayPages(canonicalPages: String, decimalPlaces: Int = 2): String {
            val normalized = ReportDecimalRulesV2.normalizeDecimalString(canonicalPages)
            return BigDecimal(normalized)
                .setScale(decimalPlaces, RoundingMode.HALF_UP)
                .toPlainString()
        }

        /** Production factory: enforces [PINNED_ASSET_SHA256]. */
        fun fromBytes(bytes: ByteArray): Qcf4LayoutOracleV2 =
            Qcf4LayoutOracleV2(bytes.copyOf(), verifyPinnedSha256 = true)

        /** Production factory: enforces [PINNED_ASSET_SHA256]. */
        fun fromFile(file: File): Qcf4LayoutOracleV2 =
            Qcf4LayoutOracleV2(file.readBytes(), verifyPinnedSha256 = true)

        /** Production factory: enforces [PINNED_ASSET_SHA256]. */
        fun fromStream(stream: InputStream): Qcf4LayoutOracleV2 =
            Qcf4LayoutOracleV2(stream.readBytes(), verifyPinnedSha256 = true)

        /**
         * Test-only factory allowing structurally valid synthetic QCF4 bytes without matching
         * [PINNED_ASSET_SHA256]. Never use in production report pipelines.
         */
        fun fromUnverifiedBytesForTesting(bytes: ByteArray): Qcf4LayoutOracleV2 =
            Qcf4LayoutOracleV2(bytes.copyOf(), verifyPinnedSha256 = false)
    }
}
