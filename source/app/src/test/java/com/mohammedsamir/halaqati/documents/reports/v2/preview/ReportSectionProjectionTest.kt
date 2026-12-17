package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.data.report.*
import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.*
import org.junit.Test
import com.mohammedsamir.halaqati.documents.reports.v2.export.ExportCellV2

class ReportSectionProjectionTest {
    private val day = "2026-11-01"
    private val student = EmeraldRosterStudent("s", "طالب تجريبي", "general_hifz", "فئة")
    private val draft = LiveReportDraft("account","circle",day,"2026-11-30", ReportTypeV2.SUMMARY_COMPACT,123L,
        listOf(LiveReportRow("s",student.name,day,"حاضر","a","session","attendance",recordedAttendance="present")),
        "token",UserRole.TEACHER,1L,emeraldScope=EmeraldScopeEvidence(listOf(student),listOf(day),listOf("session")))

    @Test fun officeAndPreviewUsePresentationWhileRawKeepsSourceRows() {
        val config = MonthlyColumnsV2(hiddenSections=setOf("diagnostic","emerald-weekly"),hiddenKpis=setOf("emerald-pages"))
        val model = LivePremiumModelV2.build(draft,"تقرير","حلقة",config)
        val visible = DocumentModelP6BridgeV2.adaptLiveDiagnostic(model, visibleOnly=true)
        assertTrue("diagnostic" in visible.sectionIds)
        assertFalse("recorded-attendance" in visible.tableIds)
        assertFalse("emerald-weekly" in visible.tableIds)
        assertFalse(model.contains("\"id\":\"emerald-pages\""))
        assertFalse("monthly-quran-range" in visible.tableIds)
        val monthly = config.copy(showMonthlyTable=true)
        assertEquals(monthly, MonthlyColumnsV2.decode(monthly.encode()))
        val ranges = LivePremiumModelV2.build(draft,"تقرير","حلقة",monthly)
        assertTrue("monthly-quran-range" in DocumentModelP6BridgeV2.adaptLiveDiagnostic(ranges, visibleOnly=true).tableIds)
        val detail = LivePremiumModelV2.build(draft,"تقرير","حلقة",config.copy(includeDetails=true))
        assertTrue("recorded-attendance" in DocumentModelP6BridgeV2.adaptLiveDiagnostic(detail, visibleOnly=true).tableIds)
        val raw = DocumentModelP6BridgeV2.adaptLiveDiagnostic(model, raw=true)
        assertEquals(listOf("recorded-attendance","recorded-recitation"),raw.tableIds)
        assertTrue(raw.table.provenance.requiresDraftWatermark)
        assertThrows(IllegalArgumentException::class.java) {
            DocumentModelP6BridgeV2.adaptLiveDiagnostic(model.replace("حاضر","تم"), raw=true)
        }
    }

    @Test fun recitationFieldsRemainOrderedAndTypedInFormattedOfficeTables() {
        val row=LiveReportRow("s",student.name,day,"نص تفصيلي مستبعد","r","session","recitation",
            quranRange=RecordedQuranRangeV2("new_hifz",114,1,114,6,mistakes="0",evaluation="excellent"))
        val records=LiveReportDraft("account","circle",day,day,ReportTypeV2.RECITATION_LOG,123L,
            listOf(row),"token",UserRole.TEACHER,1L)
        val fields=listOf("end","start","points","mistakes","evaluation","activity")
        val config=MonthlyColumnsV2(tableColumns=mapOf("records" to fields))
        val model=LivePremiumModelV2.build(records,"سجل","حلقة",config)
        val table=DocumentModelP6BridgeV2.adaptLiveDiagnostic(model,visibleOnly=true).table
        assertEquals(listOf("name")+fields,table.columns.map { it.id })
        val cells=table.rows.single().cellsByColumnId
        assertEquals(table.columns.map { it.id }.toSet(),cells.keys)
        assertTrue(cells["mistakes"] is ExportCellV2.NumericCell)
        assertTrue(cells["points"] is ExportCellV2.MissingCell)
        assertTrue(model.contains("ممتاز"))
        assertFalse(model.contains(row.detail))
    }
}
