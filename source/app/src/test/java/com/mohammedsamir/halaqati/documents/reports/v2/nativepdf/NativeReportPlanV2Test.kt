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
}
