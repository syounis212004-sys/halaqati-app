package com.mohammedsamir.halaqati.documents.reports.v2.nativepdf

import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.data.report.MonthlyColumnV2
import com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.*
import org.junit.Test

class NativeReportPlanV2Test {
    private fun model(type: ReportTypeV2, source: String, role: UserRole = UserRole.TEACHER,
                      selected: String? = null, columns: MonthlyColumnsV2 = MonthlyColumnsV2()): String {
        val row = LiveReportRow(studentId = "synthetic-child", studentName = "طالب تجريبي",
            sessionDate = "2026-12-01", detail = "سجل تجريبي", sourceKind = source,
            quranRange = if (source == "recitation") RecordedQuranRangeV2("new_hifz",114,1,114,6) else null)
        val draft = LiveReportDraft(accountId = "synthetic-account", halaqaId = "synthetic-circle",
            from = "2026-12-01", to = "2026-12-31", type = type, readAtMillis = 100L,
            rows = listOf(row), binding = "synthetic-token", role = role, mutationEpoch = 1L,
            studentId = selected)
        return LivePremiumModelV2.build(draft, "تقرير تجريبي", "حلقة تجريبية", columns)
    }

    @Test fun validatedMonthlyProjectionRetainsCustomizedRangesAndSelectedTables() {
        val columns = MonthlyColumnsV2(listOf(MonthlyColumnV2.SARD_END,
            MonthlyColumnV2.HIFZ_START, MonthlyColumnV2.HIFZ_END), explicit = true, showMonthlyTable = true)
        val json = model(ReportTypeV2.MONTHLY, "recitation", columns = columns)
        val native = NativeReportPlanV2.project(json)
        val expected = DocumentModelP6BridgeV2.adaptLiveDiagnostic(json, visibleOnly = true)
        assertEquals(expected.table.provenance.contentHash, native.contentHash)
        assertTrue(native.watermark.contains("غير معتمدة"))
        assertTrue(native.tables.map { it.id }.containsAll(expected.tableIds))
        val monthly = native.tables.first { it.id == "monthly-quran-range" }
        assertEquals(listOf("name", "month", "sard_end", "hifz_start", "hifz_end"), monthly.columns.map { it.id })
        assertTrue(monthly.rows.flatMap { it.cells }.any { it.contains("الناس") })
        assertFalse(native.toString().contains("synthetic-token"))
    }

    @Test fun guardianAndTamperedModelFailClosed() {
        val json = model(ReportTypeV2.GUARDIAN, "guardian", UserRole.GUARDIAN, "synthetic-child")
        val native = NativeReportPlanV2.project(json)
        assertEquals("guardian", native.family)
        assertTrue(native.tables.any { it.id == "recorded-guardian" })
        assertFalse(native.toString().contains("synthetic-account"))
        assertTrue(runCatching { NativeReportPlanV2.project(json.replace("طالب تجريبي", "طالب آخر")) }.isFailure)
    }

    @Test fun syntheticCoverageMatrixEnumeratesAllNineteenReportFamilies() {
        val fixtures = mapOf(
            ReportTypeV2.SUMMARY_COMPACT to "recitation",
            ReportTypeV2.SUMMARY_ANALYTIC to "recitation",
            ReportTypeV2.RECITATION_MATRIX to "recitation",
            ReportTypeV2.RECITATION_LOG to "recitation",
            ReportTypeV2.WEEKLY to "recitation",
            ReportTypeV2.MONTHLY to "recitation",
            ReportTypeV2.PLANS to "plans",
            ReportTypeV2.INDIVIDUAL to "recitation",
            ReportTypeV2.STUDENT_TREND to "recitation",
            ReportTypeV2.ATTENDANCE to "attendance",
            ReportTypeV2.BEHAVIOR_INDIVIDUAL to "behavior",
            ReportTypeV2.BEHAVIOR_GROUP to "behavior",
            ReportTypeV2.POINTS to "points",
            ReportTypeV2.LEADERS to "leaders",
            ReportTypeV2.AWARDS to "awards",
            ReportTypeV2.PROGRAM to "program",
            ReportTypeV2.COURSE_COMPLETION to "course_completion",
            ReportTypeV2.COMPETITION to "competition",
            ReportTypeV2.GUARDIAN to "guardian"
        )
        assertEquals(19, fixtures.size)
        val personal = setOf(ReportTypeV2.INDIVIDUAL, ReportTypeV2.STUDENT_TREND,
            ReportTypeV2.BEHAVIOR_INDIVIDUAL, ReportTypeV2.GUARDIAN)
        for ((family, source) in fixtures) {
            val json = model(family, source,
                if (family == ReportTypeV2.GUARDIAN) UserRole.GUARDIAN else UserRole.TEACHER,
                if (family in personal) "synthetic-child" else null)
            val plan = NativeReportPlanV2.project(json)
            assertEquals(family.wireName, plan.family)
            assertTrue(plan.tables.isNotEmpty())
            assertTrue(plan.tables.any { it.id == "diagnostic" })
            plan.tables.forEach { table ->
                assertTrue(table.rows.all { it.cells.size == table.columns.size })
            }
        }
    }

    @Test fun everyDataColumnAppearsExactlyOnceAndContextRepeatsAcrossBands() {
        val columns = (0..18).map { NativeReportPlanV2.Column("c$it", "عنوان $it", it < 2) }
        val bands = NativeReportPlanV2.bands(columns, 500, 90)
        assertTrue(bands.size > 1)
        assertEquals((2..18).toList(), bands.flatMap { it.indexes.filter { i -> i >= 2 } })
        bands.forEach {
            assertTrue(it.indexes.containsAll(listOf(0, 1)))
            assertEquals(500, it.widths.sum())
            assertTrue(it.widths.all { w -> w >= 90 })
        }
        assertTrue(runCatching { NativeReportPlanV2.bands(columns, 180, 90) }.isFailure)
    }
    @Test fun scopedComprehensiveFixtureExercisesChartsAndBranding() {
        val row = LiveReportRow("synthetic-child", "طالب تجريبي", "2026-12-01", "تسميع",
            sourceKind = "recitation", quranRange = RecordedQuranRangeV2("new_hifz", 114, 1, 114, 6))
        val attendance = row.copy(sourceKind = "attendance", quranRange = null, recordedAttendance = "present")
        val scope = com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(
            listOf(com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("synthetic-child", "طالب تجريبي", "general_hifz", "فئة أولى")),
            listOf("2026-12-01"), listOf("synthetic-session"))
        fun plan(config: MonthlyColumnsV2): NativeReportPlanV2.Plan {
            val draft = LiveReportDraft("synthetic-account", "synthetic-circle", "2026-12-01", "2026-12-31",
                ReportTypeV2.SUMMARY_ANALYTIC, 100L, listOf(row, attendance), "synthetic-token", UserRole.TEACHER, 1L,
                emeraldScope = scope, emeraldBranding = com.mohammedsamir.halaqati.data.report.EmeraldBranding("حلقة تجريبية", null, "مركز تجريبي", null))
            return NativeReportPlanV2.project(LivePremiumModelV2.build(draft, "شامل تجريبي", "حلقة تجريبية", config))
        }
        val native = plan(MonthlyColumnsV2())
        assertEquals(2, native.brands.size)
        assertTrue(native.tables.any { it.id == "emerald-general_hifz" })
        assertTrue(native.tables.any { it.id == "chart-categories" })
        assertTrue(native.tables.any { it.id == "chart-attendance" })
        assertTrue(native.tables.filter { it.layout == NativeReportPlanV2.Layout.CHART }
            .flatMap { it.rows }.all { it.chartRatio == null || it.chartRatio in 0.0..1.0 })
    }

    @Test fun percentageColumnsPreserveUnitsWithoutInventingMissingValues() {
        fun numeric(kind: String, value: Number, display: String? = null, unit: String? = null) =
            mapOf("kind" to kind, "value" to value, "display" to display, "unit" to unit)
        assertEquals("100%", NativeReportPlanV2.tableCell("rate", numeric("integer", 100)))
        assertEquals("61.5%", NativeReportPlanV2.tableCell("sard_rate", numeric("decimal", 61.5, "61.5")))
        assertEquals("61.5%", NativeReportPlanV2.tableCell("rate", numeric("decimal", 61.5, "61.5", "%")))
        assertEquals("10", NativeReportPlanV2.tableCell("pages", numeric("integer", 10)))
        assertEquals("غير متاح (not_recorded)", NativeReportPlanV2.tableCell(
            "rate", mapOf("kind" to "missing", "reason" to "not_recorded")))
    }

    @Test fun categoryPaletteMatchesEmeraldWebLabels() {
        assertEquals(0, NativeReportPlanV2.categoryChip("فئة السنابل"))
        assertEquals(1, NativeReportPlanV2.categoryChip("الرواد"))
        assertEquals(2, NativeReportPlanV2.categoryChip("براعم القرآن"))
        assertEquals(3, NativeReportPlanV2.categoryChip("غير محددة"))
    }

    @Test fun textRichColumnsReceiveMoreWidthWithoutLosingSpace() {
        val columns = listOf(NativeReportPlanV2.Column("number", "رقم"),
            NativeReportPlanV2.Column("name", "الطالب"), NativeReportPlanV2.Column("detail", "التفاصيل"))
        val band = NativeReportPlanV2.bands(columns, 540, 80).single()
        assertEquals(540, band.widths.sum())
        assertTrue(band.widths[1] > band.widths[0] && band.widths[2] > band.widths[0])
    }

    @Test fun comprehensiveStudentTablesFollowEmeraldColumnLimitsWithoutLosingData() {
        val keys = listOf("number", "name", "category") + (4..12).map { "column-$it" }
        val columns = keys.mapIndexed { i, id -> NativeReportPlanV2.Column(id, id, repeat = i < 3) }
        val table = NativeReportPlanV2.Table("emerald-general_hifz", "طلاب الحفظ والسرد", columns, emptyList())
        for (family in listOf("summary_compact", "summary_analytic", "weekly", "monthly")) {
            val landscape = NativeReportPlanV2.reportBands(family, table, 712, compact = false, landscape = true).single()
            assertEquals(columns.indices.toList(), landscape.indexes)
            assertEquals(712, landscape.widths.sum())
            assertTrue(landscape.widths.all { it >= 52 })
            assertTrue(landscape.widths[1] > landscape.widths[0])
            val portrait = NativeReportPlanV2.reportBands(family, table, 515, compact = false, landscape = false)
            assertEquals((3..11).toList(), portrait.flatMap { it.indexes.filter { index -> index >= 3 } })
            assertTrue(portrait.all { it.indexes.take(3) == listOf(0, 1, 2) && it.indexes.size <= 7 && it.widths.sum() == 515 })
        }
        assertTrue(NativeReportPlanV2.reportBands("attendance", table, 712, compact = false, landscape = true).size > 1)
    }

    @Test fun compactEmeraldFlowsKeepOverviewDetailsAndClosingDistinct() {
        val render = NativeReportPlanV2
        val plot = NativeReportPlanV2.Table("chart-weekly", "", emptyList(), emptyList(), NativeReportPlanV2.Layout.CHART)
        val notice = NativeReportPlanV2.Table("diagnostic", "", emptyList(), emptyList(), NativeReportPlanV2.Layout.NOTICE)
        val phases = listOf(false, null, true).map { render.placement(true, plot, it).flow }
        assertEquals(listOf(NativeReportPlanV2.Flow.OVERVIEW, NativeReportPlanV2.Flow.DETAIL,
            NativeReportPlanV2.Flow.FINAL), phases)
        assertEquals(NativeReportPlanV2.Flow.OVERVIEW, render.placement(true, notice).flow)
        assertEquals(NativeReportPlanV2.Flow.ORIGINAL, render.placement(false, plot, true).flow)
    }

    @Test fun categoryTableCanBeReplacedOnlyByAnExactLegend() {
        val api = NativeReportPlanV2
        val cols = listOf(NativeReportPlanV2.Column("category", "الفئة"), NativeReportPlanV2.Column("count", "العدد"))
        val row = NativeReportPlanV2.Row("cat-one", listOf("سنابل", "3"))
        val raw = NativeReportPlanV2.Table("emerald-categories", "الفئات", cols, listOf(row))
        val chart = raw.copy(id = "chart-categories", layout = NativeReportPlanV2.Layout.CHART)
        assertTrue(api.categoryChartCarriesAllCells(raw, chart))
        assertFalse(api.categoryChartCarriesAllCells(raw, chart.copy(rows = listOf(row.copy(cells = listOf("سنابل", "4"))))))
        assertFalse(api.categoryChartCarriesAllCells(raw.copy(rows = listOf(row.copy(summary = true))), chart))
        assertFalse(api.categoryChartCarriesAllCells(raw.copy(columns = cols + cols.last()), chart))
    }
}
