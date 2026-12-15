package com.mohammedsamir.halaqati.reports.experiment

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPdfV2
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPlanV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2
import com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Generates only synthetic QA artifacts; never calls repository or publication. */
class NativeReportFamilyParityTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun stageBothEnginesForAllFamiliesAndRetainReviewArtifacts() = runBlocking {
        val activity = compose.activity
        val dir = File(activity.filesDir, "native-report-synthetic-qa")
        check(dir.isDirectory || dir.mkdirs())
        val fixtureSources = mapOf(
            ReportTypeV2.SUMMARY_COMPACT to "recitation", ReportTypeV2.SUMMARY_ANALYTIC to "recitation",
            ReportTypeV2.RECITATION_MATRIX to "recitation", ReportTypeV2.RECITATION_LOG to "recitation",
            ReportTypeV2.WEEKLY to "recitation", ReportTypeV2.MONTHLY to "recitation",
            ReportTypeV2.PLANS to "plans", ReportTypeV2.INDIVIDUAL to "recitation",
            ReportTypeV2.STUDENT_TREND to "recitation", ReportTypeV2.ATTENDANCE to "attendance",
            ReportTypeV2.BEHAVIOR_INDIVIDUAL to "behavior", ReportTypeV2.BEHAVIOR_GROUP to "behavior",
            ReportTypeV2.POINTS to "points", ReportTypeV2.LEADERS to "leaders",
            ReportTypeV2.AWARDS to "awards", ReportTypeV2.PROGRAM to "program",
            ReportTypeV2.COURSE_COMPLETION to "course_completion", ReportTypeV2.COMPETITION to "competition",
            ReportTypeV2.GUARDIAN to "guardian")
        assertEquals(19, fixtureSources.size)
        val personal = setOf(ReportTypeV2.INDIVIDUAL, ReportTypeV2.STUDENT_TREND,
            ReportTypeV2.BEHAVIOR_INDIVIDUAL, ReportTypeV2.GUARDIAN)
        val style = LivePremiumStyle(cover = false, pattern = false, organizationLogos = false)
        val lines = mutableListOf("family,native_pages,web_pages,native_cells,minimum_projected_cells,native_bytes,web_bytes")
        val failures = mutableListOf<String>()
        for ((type, source) in fixtureSources) {
            try {
                val row = LiveReportRow("synthetic-child", "طالب تجريبي", "2026-12-01",
                    "سجل تجريبي QA123", recordId = "record-1", sourceKind = source,
                    quranRange = if (source == "recitation") RecordedQuranRangeV2("new_hifz",114,1,114,6) else null)
                val draft = LiveReportDraft("synthetic-account", "synthetic-circle", "2026-12-01", "2026-12-07",
                    type, 100L, listOf(row), "synthetic-token",
                    if (type == ReportTypeV2.GUARDIAN) UserRole.GUARDIAN else UserRole.TEACHER, 1L,
                    studentId = if (type in personal) row.studentId else null)
                val model = LivePremiumModelV2.build(draft, "تقرير تجريبي", "حلقة تجريبية")
                val plan = NativeReportPlanV2.project(model)
                val native = NativeReportPdfV2.stage(activity, model, style, false, false, true)
                val web = LivePremiumPdfDraftV2.stage(activity, model, false, false, true, style)
                val minimum = plan.tables.sumOf { it.rows.size.toLong() * it.columns.size }
                assertTrue(native.renderedCells >= minimum)
                assertTrue(native.pages > 0 && web.pageCount > 0)
                File(dir, "${type.wireName}-native.pdf").writeBytes(native.bytes)
                File(dir, "${type.wireName}-web.pdf").writeBytes(web.bytes)
                File(dir, "${type.wireName}-model.json").writeText(model)
                lines.add("${type.wireName},${native.pages},${web.pageCount},${native.renderedCells},$minimum,${native.bytes.size},${web.bytes.size}")
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (e: Exception) { failures.add("${type.wireName}: ${e.javaClass.simpleName}") }
            catch (e: AssertionError) { failures.add("${type.wireName}: assertion") }
        }
        File(dir, "summary.csv").writeText(lines.joinToString("\n"))
        File(dir, "failures.txt").writeText(failures.joinToString("\n"))
        assertTrue(failures.joinToString(), failures.isEmpty())
        assertEquals(20, lines.size)
    }
}
