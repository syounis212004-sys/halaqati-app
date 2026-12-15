package com.mohammedsamir.halaqati.reports.experiment

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPdfV2
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPlanV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2
import com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Same canonical input, paper, orientation and style. Synthetic fixture only.
 * Both paths include staging/validation. No publication and no real records.
 * Different visual layouts are expected; timing alone cannot approve migration.
 */
class NativeReportComparisonTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun compareNativeAndWebViewOnSameCanonicalModel() {
        val activity = compose.activity
        val style = LivePremiumStyle(cover = false, pattern = false, organizationLogos = false,
            includeDetails = true)
        runBlocking {
            for (count in listOf(20, 120, 1000)) {
                val rows = (1..count).map { i ->
                    LiveReportRow(studentId = "synthetic-$i", studentName = "طالب تجريبي $i",
                        sessionDate = "2026-12-15", detail = "البقرة ١–١٠",
                        sourceKind = "recitation", recordId = "record-$i")
                }
                val draft = LiveReportDraft(accountId = "synthetic-account", halaqaId = "synthetic-circle",
                    from = "2026-12-01", to = "2026-12-31", type = ReportTypeV2.RECITATION_LOG,
                    readAtMillis = 100L, rows = rows, binding = "synthetic-token",
                    role = UserRole.TEACHER, mutationEpoch = 1L)
                val json = LivePremiumModelV2.build(draft, "كشف التسميع التجريبي", "حلقة تجريبية")
                val plan = NativeReportPlanV2.project(json)
                val table = plan.tables.first { it.id == "records" }
                assertEquals(count, table.rows.size)
                repeat(2) { iteration ->
                    suspend fun native() {
                        val start = SystemClock.elapsedRealtime()
                        val result = NativeReportPdfV2.stage(activity, json, style,
                            compact = false, economic = false, landscape = true)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        assertTrue(result.pages > 0 && result.renderedCells >= count.toLong() * table.columns.size)
                        Log.i("NativeReportComparison", "engine=native rows=$count iteration=$iteration ms=$elapsed pages=${result.pages} bytes=${result.bytes.size} cells=${result.renderedCells}")
                    }
                    suspend fun web() {
                        val start = SystemClock.elapsedRealtime()
                        val result = LivePremiumPdfDraftV2.stage(activity, json, false, false, true, style)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        assertTrue(result.pageCount > 0 && result.bytes.isNotEmpty())
                        Log.i("NativeReportComparison", "engine=web rows=$count iteration=$iteration ms=$elapsed pages=${result.pageCount} bytes=${result.bytes.size}")
                    }
                    // Alternate order to reduce systematic warm-up bias. Two samples
                    // are smoke measurements, not statistically meaningful p95.
                    if (iteration == 0) { native(); web() } else { web(); native() }
                }
            }
        }
    }
}
