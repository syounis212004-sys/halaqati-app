package com.mohammedsamir.halaqati.reports.experiment

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2
import com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence
import com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent
import com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive
import com.mohammedsamir.halaqati.data.report.EmeraldBadge
import com.mohammedsamir.halaqati.data.report.EmeraldBranding
import com.mohammedsamir.halaqati.data.report.emeraldScopedTypes
import com.mohammedsamir.halaqati.data.report.emeraldComprehensiveTypes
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

    private fun hasRenderedColor(file: File, target: Int): Boolean {
        val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try { android.graphics.pdf.PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
        renderer.use { pdf ->
            for (index in 0 until pdf.pageCount) {
                pdf.openPage(index).use { page ->
                    val bitmap = android.graphics.Bitmap.createBitmap(
                        page.width * 2, page.height * 2, android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val row = IntArray(bitmap.width)
                        for (y in 0 until bitmap.height) {
                            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
                            if (row.any { it == target }) return true
                        }
                    } finally { bitmap.recycle() }
                }
            }
        }
        return false
    }

    @Test fun stageBothEnginesForAllFamiliesAndRetainReviewArtifacts() = runBlocking {
        val activity = compose.activity
        val dir = File(activity.filesDir, "native-report-synthetic-qa")
        // Never accept leftover PDFs from an earlier test execution.
        if (dir.exists()) check(dir.deleteRecursively())
        check(dir.mkdirs())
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
        val style = LivePremiumStyle(cover = true, pattern = true, organizationLogos = true)
        val lines = mutableListOf("family,native_pages,web_pages,native_cells,native_shared_category_cells,native_shared_week_cells,minimum_projected_cells,native_bytes,web_bytes")
        val failures = mutableListOf<String>()
        for ((type, source) in fixtureSources) {
            try {
                val child = EmeraldRosterStudent("synthetic-child", "طالب تجريبي أول", "general_hifz", "الفئة الأولى")
                val second = EmeraldRosterStudent("synthetic-second", "طالب تجريبي ثان", "tathbit", "الفئة الثانية")
                val students = if (type in personal) listOf(child) else listOf(child, second)
                val dates = listOf("2026-12-01", "2026-12-08")
                val sessions = listOf("synthetic-session-1", "synthetic-session-2")
                val rows = students.flatMapIndexed { i, student ->
                    dates.mapIndexed { j, date ->
                        LiveReportRow(student.id, student.name, date, "سجل تجريبي QA${i + 1}${j + 1}",
                            recordId = "record-$i-$j", sessionId = sessions[j], sourceKind = source,
                            quranRange = if (source == "recitation") RecordedQuranRangeV2(
                                if (i == 0) if (j == 0) "new_hifz" else "sard" else "tathbit",
                                114, 1, 114, 6).copy(pages = "2") else null,
                            recordedAttendance = if (source == "attendance") if (j == 0) "present" else "late" else null,
                            behaviorState = if (source == "behavior") if (j == 0) "good" else "excellent" else null,
                            teacherNote = if (source == "behavior") "ملاحظة تجريبية طويلة لا تحتوي أي بيانات حقيقية" else null)
                    }
                }
                val evidence = if (type in emeraldComprehensiveTypes) rows + students.flatMapIndexed { i, student ->
                    dates.mapIndexed { j, date -> LiveReportRow(student.id, student.name, date, "حاضر",
                        recordId = "attendance-$i-$j", sessionId = sessions[j], sourceKind = "attendance",
                        recordedAttendance = "present", closedAttendance = "present") }
                } else rows
                val draft = LiveReportDraft("synthetic-account", "synthetic-circle", "2026-12-01", "2026-12-14",
                    type, 100L, evidence, "synthetic-token",
                    if (type == ReportTypeV2.GUARDIAN) UserRole.GUARDIAN else UserRole.TEACHER, 1L,
                    studentId = if (type in personal) child.id else null,
                    emeraldScope = if (type in emeraldScopedTypes) EmeraldScopeEvidence(students, dates, sessions) else null,
                    emeraldPlans = if (type == ReportTypeV2.PLANS) students.map {
                        EmeraldPlanArchive(it.id, "2026-12-01", it.track, "خطة تجريبية", "10", "5", "8", "4")
                    } + EmeraldPlanArchive(child.id, "2026-12-01", "synthetic_unknown", "أرشيف تجريبي", null, null, null, null) else null,
                    emeraldBadges = if (type == ReportTypeV2.AWARDS) students.map {
                        EmeraldBadge(it.id, "synthetic-badge", "شارة تجريبية", "2026-12-01")
                    } else null,
                    emeraldBranding = if (type != ReportTypeV2.GUARDIAN)
                        EmeraldBranding("حلقة تجريبية", null, "مركز تجريبي", null) else null)
                val model = LivePremiumModelV2.build(draft, "تقرير تجريبي", "حلقة تجريبية")
                val plan = NativeReportPlanV2.project(model)
                if (type == ReportTypeV2.PLANS) {
                    val labels = plan.tables.filter { it.id.startsWith("emerald-plan-") }.flatMap { table ->
                        val col = table.columns.indexOfFirst { it.id == "plan" }
                        if (col < 0) emptyList() else table.rows.map { it.cells[col] }
                    }
                    val archived = plan.tables.first { it.id == "emerald-plan-general_hifz" }
                    val typeIndex = archived.columns.indexOfFirst { it.id == "plan" }
                    val rateIndex = archived.columns.indexOfFirst { it.id == "rate" }
                    val sardRateIndex = archived.columns.indexOfFirst { it.id == "sard_rate" }
                    val recorded = archived.rows.single { it.cells[typeIndex].startsWith("خطة تجريبية") }
                    assertEquals(mapOf(rateIndex to 50.0, sardRateIndex to 50.0), recorded.rateMeters)
                    val missing = archived.rows.single { it.cells[typeIndex].startsWith("أرشيف تجريبي") }
                    assertTrue(missing.rateMeters.isEmpty())
                    assertEquals(setOf("خطة تجريبية · الحفظ والسرد", "خطة تجريبية · التثبيت",
                        "أرشيف تجريبي · نوع خطة غير محدد"), labels.toSet())
                }
                val native = NativeReportPdfV2.stage(activity, model, style, false, false, true)
                val web = LivePremiumPdfDraftV2.stage(activity, model, false, false, true, style)
                val minimum = plan.tables.sumOf { it.rows.size.toLong() * it.columns.size }
                // An equivalent cell is explicitly credited only if the fixture shows the
                // equal canonical value a second way; geometry/Arabic cell extraction still run.
                val expectedSharedCells = if (type in emeraldComprehensiveTypes) 4L else 0L
                assertEquals("category cell credits: ${type.wireName}", expectedSharedCells, native.sharedCategoryCells)
                assertEquals("weekly cell credits: ${type.wireName}", expectedSharedCells, native.sharedWeekCells)
                assertTrue("projected cell coverage: ${type.wireName}",
                    native.renderedCells + native.sharedCategoryCells + native.sharedWeekCells >= minimum)
                if (type in emeraldComprehensiveTypes) {
                    assertTrue(plan.tables.any { it.id == "emerald-general_hifz" })
                    assertTrue(plan.tables.any { it.id == "emerald-tathbit" })
                }
                if (type == ReportTypeV2.AWARDS) assertTrue(plan.tables.any { it.id == "emerald-badges" })
                assertTrue(native.pages > 0 && web.pageCount > 0)
                val nativeFile = File(dir, "${type.wireName}-native.pdf")
                nativeFile.writeBytes(native.bytes)
                if (type == ReportTypeV2.INDIVIDUAL) {
                    assertTrue("student calendar must render the Emerald tile outline", hasRenderedColor(nativeFile, 0xffc2dece.toInt()))
                }
                if (type == ReportTypeV2.WEEKLY) {
                    val series = plan.tables.single { it.id == "chart-weekly" }.rows.map { it.chartSeries }
                    assertEquals(2, series.size)
                    assertEquals(listOf(.5, 0.0, .5), series[0])
                    assertEquals(listOf(0.0, .5, .5), series[1])
                    assertTrue("weekly KPIs must render the Emerald card outlines",
                        hasRenderedColor(nativeFile, 0xffb5d7c3.toInt()))
                    assertTrue("weekly page chart must render the Emerald blue series",
                        hasRenderedColor(nativeFile, 0xff507eab.toInt()))
                    assertTrue("weekly page chart must retain the distinct Emerald chart series",
                        hasRenderedColor(nativeFile, 0xff9270a5.toInt()))
                    assertTrue("weekly progress plot must render the Emerald axis grid",
                        hasRenderedColor(nativeFile, 0xffc9dfd1.toInt()))
                    assertTrue("weekly category chart must render Emerald category bar tracks",
                        hasRenderedColor(nativeFile, 0xffdce9df.toInt()))
                }
                File(dir, "${type.wireName}-web.pdf").writeBytes(web.bytes)
                File(dir, "${type.wireName}-model.json").writeText(model)
                lines.add("${type.wireName},${native.pages},${web.pageCount},${native.renderedCells},${native.sharedCategoryCells},${native.sharedWeekCells},$minimum,${native.bytes.size},${web.bytes.size}")
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (e: Exception) { failures.add("${type.wireName}: ${e.javaClass.simpleName}: ${e.message.orEmpty().take(200)}") }
            catch (e: AssertionError) { failures.add("${type.wireName}: ${e.message.orEmpty().take(200).ifBlank { "assertion" }}") }
        }
        File(dir, "summary.csv").writeText(lines.joinToString("\n"))
        File(dir, "failures.txt").writeText(failures.joinToString("\n"))
        assertTrue(failures.joinToString(), failures.isEmpty())
        assertEquals(20, lines.size)
    }
}
