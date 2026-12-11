package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.junit.Assert.*
import org.junit.Test

class StudioPremiumDraftHtmlTest {
    @Test fun allRowsAndUnapprovedNoticeAreVisible() {
        val rows = List(999) { StudioPremiumRow("طالب $it", "2026-12-01", "حاضر") }
        val html = StudioPremiumDraftHtml.build("الحضور والغياب", "حلقة", "2026-12-01", "2026-12-10", rows, compact = true, economic = true)
        assertEquals(999, Regex("<tr><td>").findAll(html).count())
        assertTrue(html.contains("طالب 998"))
        assertTrue(html.contains("غير معتمد"))
        assertTrue(html.contains("التصدير والأرشفة غير متاحين"))
        assertTrue(html.contains("rpt-density-compact rpt-economy"))
    }

    @Test fun reportTextCannotBecomeMarkupOrScript() {
        val attack = "<script>alert('x')</script>"
        val html = StudioPremiumDraftHtml.build(attack, attack, attack, attack, listOf(StudioPremiumRow(attack, attack, attack)))
        assertFalse(html.contains("<script>"))
        assertFalse(html.contains("alert('x')"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("script-src 'none'"))
    }

    @Test fun familySpecificLabelsDoNotImplyOfficialTotals() {
        val rows = listOf(StudioPremiumRow("نطاق الحلقة", "2026-12-01", "بيانات"))
        val plans = StudioPremiumDraftHtml.build("الخطط", "حلقة", "", "", rows, type = ReportTypeV2.PLANS)
        assertTrue(plans.contains("النطاق / الطالب"))
        assertTrue(plans.contains("بداية الخطة"))
        assertTrue(plans.contains("ليست مقررًا يوميًا"))
        val points = StudioPremiumDraftHtml.build("النقاط", "حلقة", "", "", rows, type = ReportTypeV2.POINTS)
        assertTrue(points.contains("لا تشمل النقاط الإضافية"))
    }

    @Test fun emptyReportHasExplicitEmptyState() {
        val html = StudioPremiumDraftHtml.build("الحضور", "حلقة", "", "", emptyList())
        assertTrue(html.contains("لا توجد سجلات متاحة"))
        assertFalse(html.contains("<tbody>"))
    }
}
