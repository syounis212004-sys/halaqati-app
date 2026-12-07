package com.mohammedsamir.halaqati.domain.report.v2.perf

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportConsistencyV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportDecimalRulesV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportPeriodV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportRequestV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportSemanticValidatorV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportSnapshotV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportSortSpecV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportSourceV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.quran.QuranMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import java.util.Locale
import kotlin.math.ceil

/**
 * Pure Kotlin JVM P8 isolated performance benchmark test.
 *
 * Follows R2 `08-verification-release-ar.md`:
 *   - 5 warmup runs + 20 timed runs per scale
 *   - Synthetic student scales: 1, 3, 44, 121, 200 students (12 monthly sessions,
 *     realistic Arabic names, matrixCells, and recitationLog entries with 100%
 *     valid Hafs/Madinah surah/ayah coordinates verified against QuranMetadata)
 *   - Reports exact p50 / p95 / max (ms), full 64-character SHA-256 digests, and
 *     honest JVM heap-pool peak usage via ManagementFactory.getMemoryPoolMXBeans()
 *     (calling resetPeakUsage() before each benchmark and reading peakUsage.used after)
 *   - Enforces generous non-flaky CI sanity ceilings
 *
 * Scope boundary (R2 O10):
 *   Desktop OpenJDK heap-pool peak metrics are distinct from the Android ART
 *   PSS/RSS budget (<= 64 MiB). Actual XLSX/DOCX/PDF export timing, low-memory
 *   Android device (minSdk 23 & Android 16) profiling, and throttled network
 *   (300 KB/s, 200 ms RTT) benchmarks remain deferred until integration per R2 O10.
 */
class ReportPerformanceV2BenchmarkTest {

    private data class SurahSpec(val surah: Int, val maxAyah: Int)

    private data class BenchStats(
        val label: String,
        val p50Ms: Double,
        val p95Ms: Double,
        val maxMs: Double,
        val meanMs: Double,
        val heapBeforeMiB: Double,
        val heapAfterMiB: Double,
        val peakHeapPoolsMiB: Double,
    )

    companion object {
        private const val WARMUP_RUNS = 5
        private const val TIMED_RUNS = 20
        private const val REQUEST_KEY_BATCH = 1000
        private val STUDENT_SCALES = listOf(1, 3, 44, 121, 200)

        private val FIRST_NAMES = listOf(
            "محمد", "أحمد", "عبدالله", "عبدالرحمن", "عمر", "خالد", "يوسف", "إبراهيم",
            "أنس", "حمزة", "بلال", "زيد", "طارق", "سلمان", "معاذ", "صهيب",
            "فاطمة", "عائشة", "مريم", "خديجة", "حفصة", "زينب", "آمنة", "سارة",
        )
        private val FATHER_NAMES = listOf(
            "سمير", "يوسف", "محمود", "حسن", "علي", "سعيد", "ناصر", "كريم",
            "وليد", "ماجد", "جمال", "فؤاد", "رشيد", "توفيق", "صالح", "منصور",
        )
        private val FAMILY_NAMES = listOf(
            "النجار", "الأغا", "الفرا", "أبو شمالة", "الأسطل", "شراب", "المصري", "العقاد",
            "القدرة", "أبو دقة", "البردويل", "الحاج", "الخطيب", "الشاعر", "الدالي", "أبو عاصي",
        )
        private val SESSION_DATES = listOf(
            "2026-11-01", "2026-11-03", "2026-11-05", "2026-11-08",
            "2026-11-10", "2026-11-12", "2026-11-15", "2026-11-17",
            "2026-11-19", "2026-11-22", "2026-11-24", "2026-11-26",
        )

        /**
         * Strictly valid Hafs/Madinah surah ayah counts verified against QuranMetadata.
         * Mirrors VALID_SURAH_POOL in `report-engine-v2-sandbox/perf/run-p8-benchmarks.mjs`.
         */
        private val VALID_SURAH_POOL = listOf(
            SurahSpec(2, 286),   // البقرة
            SurahSpec(18, 110),  // الكهف
            SurahSpec(36, 83),   // يس
            SurahSpec(67, 30),   // الملك
            SurahSpec(78, 40),   // النبأ
            SurahSpec(79, 46),   // النازعات
            SurahSpec(80, 42),   // عبس
            SurahSpec(87, 19),   // الأعلى
            SurahSpec(89, 30),   // الفجر
            SurahSpec(96, 19),   // العلق
            SurahSpec(112, 4),   // الإخلاص
            SurahSpec(113, 5),   // الفلق
            SurahSpec(114, 6),   // الناس
        )

        private val SCOPE_HASH = ReportCanonicalHasherV2.sha256Hex("scope:p8-perf:circle:c-synth-01")
        private val COV_HASH = ReportCanonicalHasherV2.sha256Hex("cov:p8-perf:v2")

        // Pinned full 64-char SHA-256 digests verified bit-for-bit against Node.js run-p8-benchmarks.mjs
        private val EXPECTED_NODE_SHA256 = mapOf(
            1 to "ae4f974ff993c5f4f11b198d21ebef176b6f9b9cf8aefba7dcd6f204c080033e",
            3 to "9ead8c87f86cd7a1906548885f299cf8ed68db0c86f0124bc56650665bb1a9ed",
            44 to "ec71051675ce449e512321c1e2cf8b3e72ac3e3869b6baf60f98aafd6719e449",
            121 to "e1de474c5861fabc0056539e1f69d98d825c8d87f3fa534b87eb3601f17eaf9f",
            200 to "4ed9f510d6b70be5bb978ff717204e4cd519126ac1d775b925c3d9023489e03c",
        )
    }

    private fun arabicName(index: Int): String {
        val f = FIRST_NAMES[index % FIRST_NAMES.size]
        val m = FATHER_NAMES[(index / FIRST_NAMES.size) % FATHER_NAMES.size]
        val l = FAMILY_NAMES[(index / 7) % FAMILY_NAMES.size]
        return "$f $m $l (${index + 1})"
    }

    private fun pad(n: Int, width: Int): String = n.toString().padStart(width, '0')

    private fun buildValidQuranRange(sIdx: Int, mIdx: Int, k: Int): Triple<Int, Int, Int> {
        val spec = VALID_SURAH_POOL[(sIdx + mIdx + k) % VALID_SURAH_POOL.size]
        val span = minOf(4 + (k % 3), spec.maxAyah)
        val maxStart = spec.maxAyah - span + 1
        val startAyah = 1 + ((sIdx * 3 + mIdx) % maxStart)
        val endAyah = startAyah + span - 1
        val metadataMax = QuranMetadata.maxAyah(spec.surah)
        assertEquals("Surah ${spec.surah} maxAyah mismatch with QuranMetadata", metadataMax, spec.maxAyah)
        assertTrue(
            "Out-of-bounds Quran range ${spec.surah}:$startAyah-$endAyah (max=$metadataMax)",
            startAyah in 1..metadataMax && endAyah in startAyah..metadataMax,
        )
        return Triple(spec.surah, startAyah, endAyah)
    }

    private fun buildSyntheticMatrixSnapshot(studentCount: Int): ReportSnapshotV2 {
        val period = ReportPeriodV2(from = "2026-11-01", to = "2026-11-30", timezone = "Asia/Gaza")
        val sortSpec = ReportSortSpecV2(metricId = "achievement_rate", direction = "desc", tiePolicy = "competition")
        val requestKey = ReportCanonicalHasherV2.canonicalRequestKey(
            ReportRequestV2(
                reportType = ReportTypeV2.RECITATION_MATRIX,
                scopeDigest = SCOPE_HASH,
                period = period,
                rosterMode = "historical",
                sortSpec = sortSpec,
                metricVersion = "v2.0",
            )
        )

        val sessions = SESSION_DATES.mapIndexed { idx, date ->
            linkedMapOf<String, Any?>(
                "sessionKey" to "M${pad(idx + 1, 2)}",
                "date" to date,
                "type" to if (idx % 4 == 3) "review" else "regular",
                "held" to true,
                "label" to "اللقاء رقم ${idx + 1}",
                "scopeKey" to "C1",
            )
        }

        val rows = ArrayList<Map<String, Any?>>(studentCount)
        for (i in 0 until studentCount) {
            val rowKey = "S${pad(i + 1, 3)}"
            val lines = 15L + ((i * 7) % 90).toLong()
            rows.add(
                linkedMapOf(
                    "rowKey" to rowKey,
                    "rank" to (i + 1).toLong(),
                    "identity" to linkedMapOf(
                        "kind" to "student",
                        "label" to arabicName(i),
                        "category" to if (i % 2 == 0) "فتيان" else "أشبال",
                        "track" to if (i % 5 == 0) "تلاوة" else "حفظ",
                        "membershipState" to if (i % 19 == 18) "former" else "active",
                        "historyKnown" to true,
                    ),
                    "metrics" to linkedMapOf(
                        "attendance_rate" to linkedMapOf(
                            "state" to "known",
                            "unit" to "percent",
                            "value" to (75 + (i % 26)).toString(),
                            "denominator" to sessions.size.toString(),
                            "sampleCount" to sessions.size.toLong(),
                            "evaluatedCount" to sessions.size.toLong(),
                        ),
                        "hifz_pages" to linkedMapOf(
                            "state" to "known",
                            "unit" to "pages",
                            "value" to ReportDecimalRulesV2.exactLinesToCanonicalPages(lines),
                        ),
                        "quality_avg" to linkedMapOf(
                            "state" to "known",
                            "unit" to "percent",
                            "value" to (82 + (i % 18)).toString(),
                            "denominator" to lines.toString(),
                            "sampleCount" to 10L,
                            "evaluatedCount" to 10L,
                        ),
                    ),
                )
            )
        }

        val recitationLog = ArrayList<Map<String, Any?>>(studentCount * 15)
        val matrixCells = ArrayList<Map<String, Any?>>(studentCount * sessions.size)
        var entryCounter = 0

        for (sIdx in 0 until studentCount) {
            val rowKey = "S${pad(sIdx + 1, 3)}"
            for (mIdx in sessions.indices) {
                val sessionKey = sessions[mIdx]["sessionKey"] as String
                val absent = (sIdx + mIdx) % 11 == 0
                val entryKeys = mutableListOf<String>()

                if (!absent) {
                    val entriesThisSession = if (mIdx % 3 == 0) 2 else 1
                    for (k in 0 until entriesThisSession) {
                        entryCounter++
                        val entryKey = "E${pad(entryCounter, 5)}"
                        entryKeys.add(entryKey)
                        val lines = 5L + ((sIdx + mIdx + k) % 15).toLong()
                        val (surah, startAyah, endAyah) = buildValidQuranRange(sIdx, mIdx, k)
                        recitationLog.add(
                            linkedMapOf(
                                "entryKey" to entryKey,
                                "rowKey" to rowKey,
                                "sessionKey" to sessionKey,
                                "activity" to if (k == 0) "new_hifz" else "review",
                                "start" to linkedMapOf("surah" to surah.toLong(), "ayah" to startAyah.toLong()),
                                "end" to linkedMapOf("surah" to surah.toLong(), "ayah" to endAyah.toLong()),
                                "route" to "forward_surahs_forward_ayahs",
                                "pages" to linkedMapOf(
                                    "state" to "known",
                                    "unit" to "pages",
                                    "value" to ReportDecimalRulesV2.exactLinesToCanonicalPages(lines),
                                ),
                                "quality" to linkedMapOf(
                                    "state" to "known",
                                    "unit" to "percent",
                                    "value" to (85 + ((sIdx + mIdx) % 16)).toString(),
                                    "denominator" to lines.toString(),
                                    "sampleCount" to 1L,
                                    "evaluatedCount" to 1L,
                                ),
                                "mistakes" to ((sIdx + mIdx) % 3).toLong(),
                                "prompts" to ((sIdx + k) % 2).toLong(),
                                "points" to linkedMapOf(
                                    "state" to "known",
                                    "unit" to "points",
                                    "value" to (10 + ((sIdx + mIdx) % 6)).toString(),
                                ),
                            )
                        )
                    }
                }

                matrixCells.add(
                    linkedMapOf(
                        "rowKey" to rowKey,
                        "sessionKey" to sessionKey,
                        "expected" to "yes",
                        "attendance" to if (absent) "absent" else "present",
                        "entryKeys" to entryKeys,
                        "flags" to if (absent) listOf("excused") else emptyList<String>(),
                    )
                )
            }
        }

        val payload = linkedMapOf<String, Any?>(
            "sessions" to sessions,
            "matrixCells" to matrixCells,
            "recitationLog" to recitationLog,
        )

        val base = ReportSnapshotV2(
            schemaVersion = 2,
            contractRevision = 2,
            reportType = ReportTypeV2.RECITATION_MATRIX.wireName,
            engineVersion = "2.0.0-p8",
            metricVersion = "v2.0",
            mushafVersion = "qcf4-v2",
            permissionEpoch = "perm-epoch-p8",
            requestKey = requestKey,
            scopeDigest = SCOPE_HASH,
            createdAt = "2026-12-07T18:00:00Z",
            period = period,
            rosterMode = "historical",
            sortSpec = sortSpec,
            sources = listOf(
                ReportSourceV2(
                    source = "sessions",
                    required = true,
                    state = "fresh",
                    complete = true,
                    knownEmpty = false,
                    truncated = false,
                    rowCount = sessions.size.toLong(),
                    coverageDigest = COV_HASH,
                    reasonCode = null,
                    savedAt = "2026-12-07T17:59:00Z",
                    readAt = "2026-12-07T17:59:01Z",
                    version = "v2-rev-p8",
                ),
                ReportSourceV2(
                    source = "roster",
                    required = true,
                    state = "fresh",
                    complete = true,
                    knownEmpty = false,
                    truncated = false,
                    rowCount = studentCount.toLong(),
                    coverageDigest = COV_HASH,
                    reasonCode = null,
                    savedAt = "2026-12-07T17:59:00Z",
                    readAt = "2026-12-07T17:59:01Z",
                    version = "v2-rev-p8",
                ),
                ReportSourceV2(
                    source = "recitations",
                    required = true,
                    state = "fresh",
                    complete = true,
                    knownEmpty = recitationLog.isEmpty(),
                    truncated = false,
                    rowCount = recitationLog.size.toLong(),
                    coverageDigest = COV_HASH,
                    reasonCode = null,
                    savedAt = "2026-12-07T17:59:00Z",
                    readAt = "2026-12-07T17:59:01Z",
                    version = "v2-rev-p8",
                ),
            ),
            state = "fresh",
            pendingLocalEdits = false,
            warnings = emptyList(),
            rows = rows,
            metrics = linkedMapOf(
                "student_count" to linkedMapOf("state" to "known", "unit" to "count", "value" to studentCount.toString()),
                "held_sessions" to linkedMapOf("state" to "known", "unit" to "count", "value" to sessions.size.toString()),
                "attendance_rate" to linkedMapOf(
                    "state" to "known",
                    "unit" to "percent",
                    "value" to "90.9",
                    "denominator" to (studentCount * sessions.size).toString(),
                    "sampleCount" to (studentCount * sessions.size).toLong(),
                    "evaluatedCount" to (studentCount * sessions.size).toLong(),
                ),
            ),
            payload = payload,
            consistency = ReportConsistencyV2(state = "verified", method = "single_statement"),
            contentHash = "0".repeat(64),
        )

        val digest = ReportCanonicalHasherV2.hashSnapshot(base)
        return base.copy(contentHash = digest)
    }

    private fun percentile(sorted: List<Double>, p: Double): Double {
        val idx = (ceil(p * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    /**
     * Measures latency and true JVM heap-pool peak usage using
     * `ManagementFactory.getMemoryPoolMXBeans()`:
     * calls `resetPeakUsage()` on all HEAP memory pools before the timed runs,
     * then sums `peakUsage.used` across HEAP pools afterward.
     */
    private fun measure(label: String, block: () -> Unit): BenchStats {
        repeat(WARMUP_RUNS) { block() }

        val heapPools = ManagementFactory.getMemoryPoolMXBeans()
            .filter { it.type == MemoryType.HEAP }
        val memBean = ManagementFactory.getMemoryMXBean()

        for (pool in heapPools) {
            pool.resetPeakUsage()
        }
        val heapBeforeBytes = memBean.heapMemoryUsage.used
        val samplesMs = ArrayList<Double>(TIMED_RUNS)

        repeat(TIMED_RUNS) {
            val t0 = System.nanoTime()
            block()
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            samplesMs.add(dtMs)
        }

        val heapAfterBytes = memBean.heapMemoryUsage.used
        val peakHeapPoolsBytes = heapPools.sumOf { it.peakUsage?.used?.coerceAtLeast(0L) ?: 0L }
        val sorted = samplesMs.sorted()
        val mib = 1024.0 * 1024.0

        return BenchStats(
            label = label,
            p50Ms = percentile(sorted, 0.50),
            p95Ms = percentile(sorted, 0.95),
            maxMs = sorted.last(),
            meanMs = samplesMs.average(),
            heapBeforeMiB = heapBeforeBytes / mib,
            heapAfterMiB = heapAfterBytes / mib,
            peakHeapPoolsMiB = peakHeapPoolsBytes / mib,
        )
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.3f", v)

    @Test
    fun benchmarkHashAndValidateAcrossSyntheticStudentScales() {
        val ciCeilingsHashMs = mapOf(1 to 250.0, 3 to 350.0, 44 to 1000.0, 121 to 2000.0, 200 to 3000.0)
        val ciCeilingsValidateMs = mapOf(1 to 350.0, 3 to 500.0, 44 to 1500.0, 121 to 3000.0, 200 to 4000.0)

        println("=== Report Engine V2 — P8 Kotlin JVM Isolated Benchmarks (5 warmup + 20 runs) ===")
        println("JVM: ${System.getProperty("java.vm.name")} ${System.getProperty("java.version")} | OS: ${System.getProperty("os.name")} ${System.getProperty("os.arch")}")

        for (n in STUDENT_SCALES) {
            val snap = buildSyntheticMatrixSnapshot(n)
            assertEquals("Expected full 64-char SHA-256 hex digest", 64, snap.contentHash.length)
            assertEquals(
                "Full 64-char Kotlin vs Node.js SHA-256 parity mismatch at n=$n",
                EXPECTED_NODE_SHA256.getValue(n),
                snap.contentHash,
            )
            val recCount = (snap.payload["recitationLog"] as List<*>).size
            val cellCount = (snap.payload["matrixCells"] as List<*>).size

            val hashStats = measure("kotlin.hashSnapshot(n=$n)") {
                val h = ReportCanonicalHasherV2.hashSnapshot(snap)
                assertEquals(snap.contentHash, h)
            }
            println(
                "P8_KOTLIN_HASH | students=$n | recitations=$recCount | matrixCells=$cellCount | " +
                    "p50=${fmt(hashStats.p50Ms)}ms | p95=${fmt(hashStats.p95Ms)}ms | max=${fmt(hashStats.maxMs)}ms | " +
                    "heapBefore=${fmt(hashStats.heapBeforeMiB)}MiB | heapAfter=${fmt(hashStats.heapAfterMiB)}MiB | " +
                    "peakHeapPools=${fmt(hashStats.peakHeapPoolsMiB)}MiB | sha256=${snap.contentHash}"
            )
            val hashCeiling = ciCeilingsHashMs.getValue(n)
            assertTrue(
                "Kotlin hashSnapshot(n=$n) p95=${fmt(hashStats.p95Ms)}ms exceeded CI sanity ceiling ${hashCeiling}ms",
                hashStats.p95Ms <= hashCeiling,
            )

            val valStats = measure("kotlin.validateSnapshot(n=$n)") {
                val r = ReportSemanticValidatorV2.validateSnapshot(snap)
                assertTrue("Snapshot validation failed for n=$n: ${r.errors}", r.valid)
            }
            println(
                "P8_KOTLIN_VALIDATE | students=$n | recitations=$recCount | matrixCells=$cellCount | " +
                    "p50=${fmt(valStats.p50Ms)}ms | p95=${fmt(valStats.p95Ms)}ms | max=${fmt(valStats.maxMs)}ms | " +
                    "heapBefore=${fmt(valStats.heapBeforeMiB)}MiB | heapAfter=${fmt(valStats.heapAfterMiB)}MiB | " +
                    "peakHeapPools=${fmt(valStats.peakHeapPoolsMiB)}MiB"
            )
            val valCeiling = ciCeilingsValidateMs.getValue(n)
            assertTrue(
                "Kotlin validateSnapshot(n=$n) p95=${fmt(valStats.p95Ms)}ms exceeded CI sanity ceiling ${valCeiling}ms",
                valStats.p95Ms <= valCeiling,
            )
        }
    }

    @Test
    fun benchmarkCanonicalRequestKeyThroughput() {
        val requests = ReportTypeV2.entries.mapIndexed { idx, type ->
            ReportRequestV2(
                reportType = type,
                scopeDigest = SCOPE_HASH,
                period = ReportPeriodV2(from = "2026-11-01", to = "2026-11-30", timezone = "Asia/Gaza"),
                rosterMode = if (idx % 2 == 0) "historical" else "active",
                sortSpec = ReportSortSpecV2(metricId = "achievement_rate", direction = "desc", tiePolicy = "competition"),
                metricVersion = "v2.0",
                filters = linkedMapOf(
                    "track" to if (idx % 3 == 0) "حفظ" else "تلاوة",
                    "category" to "فتيان",
                    "circleLabel" to "حلقة النور ${idx + 1}",
                    "nested" to linkedMapOf("includeArchived" to false, "minSessions" to 2L),
                ),
            )
        }

        val stats = measure("kotlin.canonicalRequestKey($REQUEST_KEY_BATCH ops/run)") {
            var last = ""
            for (i in 0 until REQUEST_KEY_BATCH) {
                last = ReportCanonicalHasherV2.canonicalRequestKey(requests[i % requests.size])
            }
            assertEquals(64, last.length)
        }

        val p50OpsSec = (REQUEST_KEY_BATCH / stats.p50Ms * 1000.0).toLong()
        val p95OpsSec = (REQUEST_KEY_BATCH / stats.p95Ms * 1000.0).toLong()
        println(
            "P8_KOTLIN_REQUEST_KEY | opsPerRun=$REQUEST_KEY_BATCH | " +
                "p50=${fmt(stats.p50Ms)}ms (${p50OpsSec} ops/s) | p95=${fmt(stats.p95Ms)}ms (${p95OpsSec} ops/s) | " +
                "max=${fmt(stats.maxMs)}ms | peakHeapPools=${fmt(stats.peakHeapPoolsMiB)}MiB"
        )
        assertTrue(
            "Kotlin canonicalRequestKey($REQUEST_KEY_BATCH ops) p95=${fmt(stats.p95Ms)}ms exceeded CI sanity ceiling 1000.0ms",
            stats.p95Ms <= 1000.0,
        )
    }
}
