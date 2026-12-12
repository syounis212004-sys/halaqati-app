package com.mohammedsamir.halaqati.reportstudio

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.screens.LivePremiumImageV2
import com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Real Android print path, using synthetic evidence only. Never contacts production. */
class LivePremiumPdfDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<ReportStudioDebugActivity>()

    @Test fun measuredHostProducesActualA4Pdf(){
        val rows = (1..45).map { n ->
            LiveReportRow(
                studentId = "s$n", studentName = "طالب اختبار $n", sessionDate = "2026-12-01",
                detail = "ROW" + n.toString().padStart(4, '0'), recordId = "r$n", sessionId = "session"
            )
        }
        val draft = LiveReportDraft(
            accountId = "synthetic", halaqaId = "synthetic", from = "2026-12-01", to = "2026-12-12",
            type = ReportTypeV2.ATTENDANCE, readAtMillis = 123L, rows = rows, binding = "fixture",
            role = UserRole.TEACHER, mutationEpoch = 1L
        )
        val json=LivePremiumModelV2.build(draft,"اختبار PDF على Android","حلقة اختبار")
        val result=runBlocking{LivePremiumPdfDraftV2.stage(compose.activity,json,true,false,false)}
        assertTrue(result.pageCount>1)
        assertTrue(result.bytes.size>100)
        assertEquals("%PDF-",result.bytes.copyOfRange(0,5).toString(Charsets.US_ASCII))
        File(compose.activity.cacheDir,"premium-v2-device.pdf").writeBytes(result.bytes)
        val png = LivePremiumImageV2.render(compose.activity, result, 0)
        assertArrayEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10), png.copyOfRange(0, 8))
        File(compose.activity.cacheDir, "premium-v2-first-page.png").writeBytes(png)
        assertThrows(LivePremiumImageV2.PageOutOfRange::class.java) {
            LivePremiumImageV2.render(compose.activity, result, result.pageCount)
        }
        println("PREMIUM_ANDROID_PDF_PAGES="+result.pageCount)
    }

    @Test fun everyExportableFamilyPrintsThroughAndroid() {
        val folder = File(compose.activity.cacheDir, "premium-catalog").apply { mkdirs() }
        for (type in ReportTypeV2.entries) {
            val source = when (type) {
                ReportTypeV2.BEHAVIOR_INDIVIDUAL -> "behavior"
                ReportTypeV2.INDIVIDUAL, ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC,
                ReportTypeV2.STUDENT_TREND, ReportTypeV2.WEEKLY, ReportTypeV2.MONTHLY -> "attendance"
                else -> type.wireName
            }
            val draft = LiveReportDraft(
                accountId = "synthetic", halaqaId = "synthetic", from = "2026-12-01", to = "2026-12-12",
                type = type, readAtMillis = 123L, binding = "fixture", mutationEpoch = 1L,
                role = if (type == ReportTypeV2.GUARDIAN) UserRole.GUARDIAN else UserRole.TEACHER,
                studentId = if (type in com.mohammedsamir.halaqati.data.report.studentEvidenceFamilies) "s1" else null,
                rows = listOf(LiveReportRow("s1", "طالب اختبار", "2026-12-01", "CHECK1234", sourceKind = source)),
            )
            val title = com.mohammedsamir.halaqati.ui.screens.reportStudioCatalog.getValue(type)
            val model = LivePremiumModelV2.build(draft, title, "حلقة اختبار")
            if (type == ReportTypeV2.GUARDIAN) {
                assertThrows(IllegalArgumentException::class.java) {
                    com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
                }
                continue
            }
            val result = runBlocking {
                LivePremiumPdfDraftV2.stage(compose.activity, model, false, type.ordinal % 3 == 0,
                    type.ordinal % 2 == 0, com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle(
                        fontSize = "12", bold = true, margins = "wide", table = "grid"))
            }
            assertTrue(type.name, result.pageCount > 0)
            File(folder, type.wireName + ".pdf").writeBytes(result.bytes)
        }
        assertEquals(18, folder.listFiles()?.size)
    }
}
