package com.mohammedsamir.halaqati.perf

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
import java.io.File
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import java.util.Locale
import kotlin.math.ceil

/**
 * Standalone Kotlin JVM host runner for Report Engine V2 — P8 isolated benchmarks.
 *
 * Uses `ManagementFactory.getMemoryPoolMXBeans()` (not available on Android unit-test
 * compile classpath) to report true JVM heap-pool peak usage (`resetPeakUsage()` before
 * timed runs, summing `peakUsage.used` across `MemoryType.HEAP` pools afterward).
 *
 * Emits JSON matching `report-engine-v2-sandbox/perf/run-p8-benchmarks.mjs --json`
 * (`benchmark1_validateSnapshot`, `benchmark2_hashSnapshot`, `benchmark3_canonicalRequestKey`)
 * so `compare-node-kotlin-p8.mjs` can verify 64/64-char SHA-256 parity directly.
 *
 * Usage:
 *   ./gradlew run --args="--json ../kotlin-p8-results.json"
 */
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

private data class ScaleResult(
    val students: Int,
    val sessions: Int,
    val matrixCells: Int,
    val recitations: Int,
    val contentHash: String,
    val valid: Boolean,
    val stats: BenchStats,
)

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
 * Valid Hafs/Madinah surah ayah counts mirroring `VALID_SURAH_POOL` in
 * `run-p8-benchmarks.mjs` and verified against `QuranMetadata` in Android unit tests.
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
    require(startAyah in 1..spec.maxAyah && endAyah in startAyah..spec.maxAyah) {
        "Out-of-bounds Quran range ${spec.surah}:$startAyah-$endAyah (max=${spec.maxAyah})"
    }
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

private fun jsonEsc(s: String): String = buildString(s.length + 2) {
    append('"')
    for (ch in s) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
    append('"')
}

private fun scaleResultToJson(r: ScaleResult, includeValid: Boolean): String = buildString {
    append("    {\n")
    append("      \"students\": ${r.students},\n")
    append("      \"sessions\": ${r.sessions},\n")
    append("      \"matrixCells\": ${r.matrixCells},\n")
    append("      \"recitations\": ${r.recitations},\n")
    append("      \"contentHash\": ${jsonEsc(r.contentHash)},\n")
    if (includeValid) {
        append("      \"valid\": ${r.valid},\n")
    }
    append("      \"name\": ${jsonEsc(r.stats.label)},\n")
    append("      \"warmupRuns\": $WARMUP_RUNS,\n")
    append("      \"timedRuns\": $TIMED_RUNS,\n")
    append("      \"p50Ms\": ${fmt(r.stats.p50Ms)},\n")
    append("      \"p95Ms\": ${fmt(r.stats.p95Ms)},\n")
    append("      \"maxMs\": ${fmt(r.stats.maxMs)},\n")
    append("      \"meanMs\": ${fmt(r.stats.meanMs)},\n")
    append("      \"heapBeforeMiB\": ${fmt(r.stats.heapBeforeMiB)},\n")
    append("      \"heapAfterMiB\": ${fmt(r.stats.heapAfterMiB)},\n")
    append("      \"peakHeapPoolsMiB\": ${fmt(r.stats.peakHeapPoolsMiB)}\n")
    append("    }")
}

fun main(args: Array<String>) {
    var jsonOutPath: String? = null
    var idx = 0
    while (idx < args.size) {
        val arg = args[idx]
        when {
            arg == "--json" && idx + 1 < args.size -> {
                jsonOutPath = args[idx + 1]
                idx += 2
            }
            arg.startsWith("--json=") -> {
                jsonOutPath = arg.substringAfter("--json=")
                idx += 1
            }
            else -> idx += 1
        }
    }

    val validateResults = mutableListOf<ScaleResult>()
    val hashResults = mutableListOf<ScaleResult>()

    for (n in STUDENT_SCALES) {
        val snap = buildSyntheticMatrixSnapshot(n)
        check(snap.contentHash.length == 64) {
            "Expected full 64-char SHA-256 hex digest at n=$n, got ${snap.contentHash.length}"
        }
        val recCount = (snap.payload["recitationLog"] as List<*>).size
        val cellCount = (snap.payload["matrixCells"] as List<*>).size

        var lastValid = false
        val valStats = measure("validateSnapshot(n=$n)") {
            val r = ReportSemanticValidatorV2.validateSnapshot(snap)
            check(r.valid) { "Snapshot validation failed for n=$n: ${r.errors}" }
            lastValid = r.valid
        }
        validateResults.add(
            ScaleResult(
                students = n,
                sessions = SESSION_DATES.size,
                matrixCells = cellCount,
                recitations = recCount,
                contentHash = snap.contentHash,
                valid = lastValid,
                stats = valStats,
            )
        )

        val hashStats = measure("hashSnapshot(n=$n)") {
            val h = ReportCanonicalHasherV2.hashSnapshot(snap)
            check(h == snap.contentHash) { "Non-deterministic hashSnapshot at n=$n" }
        }
        hashResults.add(
            ScaleResult(
                students = n,
                sessions = SESSION_DATES.size,
                matrixCells = cellCount,
                recitations = recCount,
                contentHash = snap.contentHash,
                valid = lastValid,
                stats = hashStats,
            )
        )
    }

    val requests = ReportTypeV2.entries.mapIndexed { rIdx, type ->
        ReportRequestV2(
            reportType = type,
            scopeDigest = SCOPE_HASH,
            period = ReportPeriodV2(from = "2026-11-01", to = "2026-11-30", timezone = "Asia/Gaza"),
            rosterMode = if (rIdx % 2 == 0) "historical" else "active",
            sortSpec = ReportSortSpecV2(metricId = "achievement_rate", direction = "desc", tiePolicy = "competition"),
            metricVersion = "v2.0",
            filters = linkedMapOf(
                "track" to if (rIdx % 3 == 0) "حفظ" else "تلاوة",
                "category" to "فتيان",
                "circleLabel" to "حلقة النور ${rIdx + 1}",
                "nested" to linkedMapOf("includeArchived" to false, "minSessions" to 2L),
            ),
        )
    }

    val reqStats = measure("canonicalRequestKey($REQUEST_KEY_BATCH ops/run)") {
        var last = ""
        for (i in 0 until REQUEST_KEY_BATCH) {
            last = ReportCanonicalHasherV2.canonicalRequestKey(requests[i % requests.size])
        }
        check(last.length == 64) { "Expected 64-char requestKey, got ${last.length}" }
    }
    val p50OpsSec = (REQUEST_KEY_BATCH / reqStats.p50Ms * 1000.0).toLong()
    val p95OpsSec = (REQUEST_KEY_BATCH / reqStats.p95Ms * 1000.0).toLong()

    val json = buildString {
        append("{\n")
        append("  \"meta\": {\n")
        append("    \"suite\": \"Report Engine V2 — P8 Isolated Performance Benchmark Suite (Kotlin JVM Host)\",\n")
        append("    \"jvmName\": ${jsonEsc(System.getProperty("java.vm.name") ?: "unknown")},\n")
        append("    \"jvmVersion\": ${jsonEsc(System.getProperty("java.version") ?: "unknown")},\n")
        append("    \"os\": ${jsonEsc("${System.getProperty("os.name")} ${System.getProperty("os.arch")}")},\n")
        append("    \"warmupRuns\": $WARMUP_RUNS,\n")
        append("    \"timedRuns\": $TIMED_RUNS,\n")
        append("    \"studentScales\": [${STUDENT_SCALES.joinToString(", ")}],\n")
        append("    \"memoryMethodology\": \"ManagementFactory.getMemoryPoolMXBeans() HEAP pools with resetPeakUsage() before timed runs and summed peakUsage.used afterward (distinct from Android ART PSS/RSS <= 64 MiB).\",\n")
        append("    \"deferredScope\": \"Actual XLSX/DOCX/PDF export timing, low-memory Android device (minSdk 23 & Android 16) ART profiling, and throttled network (300 KB/s, 200 ms RTT) remain deferred until cross-track integration per R2 O10.\"\n")
        append("  },\n")
        append("  \"benchmark1_validateSnapshot\": [\n")
        append(validateResults.joinToString(",\n") { scaleResultToJson(it, includeValid = true) })
        append("\n  ],\n")
        append("  \"benchmark2_hashSnapshot\": [\n")
        append(hashResults.joinToString(",\n") { scaleResultToJson(it, includeValid = false) })
        append("\n  ],\n")
        append("  \"benchmark3_canonicalRequestKey\": {\n")
        append("    \"opsPerRun\": $REQUEST_KEY_BATCH,\n")
        append("    \"p50Ms\": ${fmt(reqStats.p50Ms)},\n")
        append("    \"p95Ms\": ${fmt(reqStats.p95Ms)},\n")
        append("    \"maxMs\": ${fmt(reqStats.maxMs)},\n")
        append("    \"meanMs\": ${fmt(reqStats.meanMs)},\n")
        append("    \"p50OpsSec\": $p50OpsSec,\n")
        append("    \"p95OpsSec\": $p95OpsSec,\n")
        append("    \"heapBeforeMiB\": ${fmt(reqStats.heapBeforeMiB)},\n")
        append("    \"heapAfterMiB\": ${fmt(reqStats.heapAfterMiB)},\n")
        append("    \"peakHeapPoolsMiB\": ${fmt(reqStats.peakHeapPoolsMiB)}\n")
        append("  }\n")
        append("}\n")
    }

    if (jsonOutPath != null) {
        if (jsonOutPath == "-") {
            print(json)
        } else {
            val outFile = File(jsonOutPath)
            outFile.parentFile?.mkdirs()
            outFile.writeText(json, Charsets.UTF_8)
            println("Wrote Kotlin JVM P8 benchmark JSON to ${outFile.absolutePath}")
        }
    } else {
        println("=== Report Engine V2 — P8 Kotlin JVM Host Benchmarks (5 warmup + 20 runs) ===")
        for (r in hashResults) {
            println(
                "P8_KOTLIN_HASH | students=${r.students} | recitations=${r.recitations} | matrixCells=${r.matrixCells} | " +
                    "p50=${fmt(r.stats.p50Ms)}ms | p95=${fmt(r.stats.p95Ms)}ms | max=${fmt(r.stats.maxMs)}ms | " +
                    "peakHeapPools=${fmt(r.stats.peakHeapPoolsMiB)}MiB | sha256=${r.contentHash}"
            )
        }
        for (r in validateResults) {
            println(
                "P8_KOTLIN_VALIDATE | students=${r.students} | valid=${r.valid} | " +
                    "p50=${fmt(r.stats.p50Ms)}ms | p95=${fmt(r.stats.p95Ms)}ms | max=${fmt(r.stats.maxMs)}ms | " +
                    "peakHeapPools=${fmt(r.stats.peakHeapPoolsMiB)}MiB"
            )
        }
        println(
            "P8_KOTLIN_REQUEST_KEY | opsPerRun=$REQUEST_KEY_BATCH | " +
                "p50=${fmt(reqStats.p50Ms)}ms (${p50OpsSec} ops/s) | p95=${fmt(reqStats.p95Ms)}ms (${p95OpsSec} ops/s) | " +
                "peakHeapPools=${fmt(reqStats.peakHeapPoolsMiB)}MiB"
        )
    }
}
