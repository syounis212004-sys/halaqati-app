package com.mohammedsamir.halaqati.domain.report.v2.perf

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportPeriodV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportRequestV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportSortSpecV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.ceil

/**
 * Android-classpath-safe P8 smoke benchmark (zero java.lang.management imports).
 * Full host-JVM ManagementFactory memory-pool benchmarks live in the standalone
 * Kotlin JVM project under `report-engine-v2-sandbox/perf/kotlin-jvm/` (JDK 17 / Kotlin 2.2.21).
 */
class ReportPerformanceV2BenchmarkTest {

    private fun percentile(sorted: List<Double>, p: Double): Double {
        val idx = (ceil(p * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    @Test
    fun androidClasspathSafeCanonicalRequestKeyThroughput() {
        val scopeDigest = ReportCanonicalHasherV2.sha256Hex("scope:perf:circle-01")
        val req = ReportRequestV2(
            reportType = ReportTypeV2.RECITATION_MATRIX,
            scopeDigest = scopeDigest,
            period = ReportPeriodV2("2026-11-01", "2026-11-30", "Asia/Gaza"),
            rosterMode = "historical",
            sortSpec = ReportSortSpecV2("achievement_rate", "desc", "competition"),
            metricVersion = "v2.0",
            filters = mapOf("track" to "حفظ", "activeOnly" to true),
        )
        val expectedKey = ReportCanonicalHasherV2.canonicalRequestKey(req)
        assertEquals(64, expectedKey.length)

        repeat(5) {
            repeat(200) { ReportCanonicalHasherV2.canonicalRequestKey(req) }
        }
        val samplesMs = ArrayList<Double>(20)
        repeat(20) {
            val t0 = System.nanoTime()
            repeat(200) {
                val k = ReportCanonicalHasherV2.canonicalRequestKey(req)
                assertEquals(expectedKey, k)
            }
            samplesMs.add((System.nanoTime() - t0) / 1_000_000.0)
        }
        val sorted = samplesMs.sorted()
        val p50 = percentile(sorted, 0.50)
        val p95 = percentile(sorted, 0.95)
        println(
            String.format(
                Locale.US,
                "P8 Android-safe requestKey (200 ops/run): p50=%.3f ms, p95=%.3f ms, max=%.3f ms",
                p50, p95, sorted.last(),
            )
        )
        assertTrue("Expected p95 < 1000 ms on CI runner, got $p95 ms", p95 < 1000.0)
    }
}
