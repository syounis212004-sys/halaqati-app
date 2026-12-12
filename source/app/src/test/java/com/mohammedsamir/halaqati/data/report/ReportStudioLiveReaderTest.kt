package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.junit.Assert.*
import org.junit.Test

class ReportStudioLiveReaderTest {
    private val account = "12345678-1234-1234-1234-123456789abc"
    private val circle = "12345678-1234-1234-1234-123456789def"
    private val validRow = LiveAttendanceRow("student", "اسم", "2026-12-01", "present")
    private inner class Port : LiveAttendancePort {
        var marker = "session-a"
        var epoch = 1L
        var pending = 0
        var allowed = true
        var role = UserRole.TEACHER
        var frozen = false
        var rows = listOf(validRow)
        var reads = 0
        var reportRows = listOf(LiveReportRow("student", "اسم", "2026-12-01", "تسميع"))
        var requested: ReportTypeV2? = null
        var onRead: () -> Unit = {}
        override fun binding(accountId: String) = marker
        override fun profile(accountId: String) = Profile(account, "test", role, "approved", frozen = frozen)
        override fun scopeAllowed(accountId: String, halaqaId: String) = allowed
        override fun pending(accountId: String) = pending
        override fun mutationEpoch() = epoch
        override fun report(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2): List<LiveReportRow> {
            reads++
            requested = type
            onRead()
            return reportRows
        }
        override fun attendance(accountId: String, halaqaId: String, from: String, to: String): List<LiveAttendanceRow> {
            reads++
            onRead()
            return rows
        }
    }
    private fun read(reader: ReportStudioLiveReader) =
        reader.readAttendance(account, circle, "2026-12-01", "2026-12-11")
    @Test fun readFreshRowsAndRejectChangedDataAtRevalidation() {
        val port = Port()
        val reader = ReportStudioLiveReader(port, { 123L })
        val draft = read(reader)
        assertEquals(listOf(validRow), draft.rows)
        assertEquals(123L, draft.readAtMillis)
        assertTrue(reader.revalidate(draft))
        port.rows = emptyList()
        assertFalse(reader.revalidate(draft))
    }
    @Test fun denyUnapprovedScopeAndNonStaffBeforeReading() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.allowed = false
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.allowed = true
        port.role = UserRole.GUARDIAN
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.role = UserRole.TEACHER
        port.frozen = true
        assertThrows(IllegalStateException::class.java) { read(reader) }
        assertEquals(0, port.reads)
    }
    @Test fun pendingAndSessionChangesCannotPublishDraft() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.pending = 1
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.pending = 0
        port.onRead = { port.marker = "session-b" }
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.onRead = {}
        val draft = read(reader)
        port.epoch++
        assertFalse(reader.revalidate(draft))
    }
    @Test fun scopeRevocationDuringReadCannotPublish() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.onRead = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) { read(reader) }
        assertEquals(1, port.reads)
    }
    @Test fun immutableDraftCannotAccidentallyExposeMutatedSourceList() {
        val port = Port()
        val source = mutableListOf(validRow)
        port.rows = source
        val draft = read(ReportStudioLiveReader(port))
        source.clear()
        assertEquals(listOf(validRow), draft.rows)
        assertThrows(UnsupportedOperationException::class.java) {
            (draft.rows as MutableList<LiveAttendanceRow>).clear()
        }
    }
    @Test fun invalidScopeOrRangeIsRejectedBeforeAnyDataRead() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        assertThrows(IllegalArgumentException::class.java) {
            reader.readAttendance(account, "all", "2026-12-01", "2026-12-11")
        }
        assertThrows(IllegalArgumentException::class.java) {
            reader.readAttendance(account, circle, "2026-12-11", "2026-12-01")
        }
        assertEquals(0, port.reads)
    }
    @Test fun rejectsIncompleteOrUnknownPostgrestCount() {
        assertTrue(ReportStudioReadCount.isComplete("0-1/2", 2))
        assertTrue(ReportStudioReadCount.isComplete("*/0", 0))
        assertFalse(ReportStudioReadCount.isComplete("0-1/*", 2))
        assertFalse(ReportStudioReadCount.isComplete("0-1/3", 2))
        assertFalse(ReportStudioReadCount.isComplete("*/1", 0))
        assertFalse(ReportStudioReadCount.isComplete(null, 0))
        assertFalse(ReportStudioReadCount.isComplete("0-999/1000", 1000))
    }
    @Test fun reportFamilyIsBoundAndChangedSourceInvalidatesDraft() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        val draft = reader.readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.RECITATION_LOG)
        assertEquals(ReportTypeV2.RECITATION_LOG, port.requested)
        assertEquals(ReportTypeV2.RECITATION_LOG, draft.type)
        assertTrue(reader.revalidate(draft))
        port.reportRows = emptyList()
        assertFalse(reader.revalidate(draft))
    }

    @Test fun recordedPointsAndPlanDefinitionsAreScopeBoundAndRevalidated() {
        for (type in listOf(ReportTypeV2.POINTS, ReportTypeV2.PLANS)) {
            val port = Port()
            val reader = ReportStudioLiveReader(port)
            val draft = reader.readReport(account, circle, "2026-12-01", "2026-12-11", type)
            assertEquals(type, port.requested)
            assertTrue(reader.revalidate(draft))
            port.allowed = false
            assertFalse(reader.revalidate(draft))
        }
    }

    @Test fun unsupportedFamilyIsRejectedBeforeRead() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        assertThrows(IllegalArgumentException::class.java) {
            reader.readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.GUARDIAN)
        }
        assertEquals(0, port.reads)
    }

    @Test fun newSourcesStillRejectScopeRevocationDuringRead() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.onRead = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) {
            reader.readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.BEHAVIOR_GROUP)
        }
    }
    @Test fun recordedMatrixKeepsAttendanceOnlyAndSeparatesSameDaySessions() {
        val attendance = listOf(
            validRow.copy(recordId = "a", sessionId = "s1"),
            validRow.copy(studentId = "other", recordId = "b", sessionId = "s1"),
        )
        val recitation = listOf(
            LiveReportRow("student", "اسم", "2026-12-01", "تسميع", "r1", "s1"),
            LiveReportRow("student", "اسم", "2026-12-01", "مراجعة", "r2", "s2"),
        )
        val cells = buildRecordedMatrix(attendance, recitation)
        assertEquals(3, cells.size)
        assertTrue(cells.any { it.studentId == "other" && it.recordId == "b" })
        assertTrue(cells.any { it.sessionId == "s1" && it.recordId == "a,r1" })
        assertTrue(cells.any { it.sessionId == "s2" && it.recordId == "r2" })
    }

    @Test fun compactLivePreviewKeepsEvidenceSeparateAndNonOfficial() {
        val port=Port()
        val reader=ReportStudioLiveReader(port,{123L})
        val draft=reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.SUMMARY_COMPACT)
        assertEquals(listOf("attendance","recitation"),draft.rows.map{it.sourceKind})
        assertTrue(reader.revalidate(draft))
        val json=com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2.build(draft,"الشامل المختصر","حلقة اختبار")
        assertTrue(json.contains("LIVE_DIAGNOSTIC_ONLY"))
        assertTrue(json.contains("\"snapshotState\":\"partial\""))
        assertTrue(json.contains("\"consistencyState\":\"unverified\""))
        assertTrue(json.contains("recorded-attendance")&&json.contains("recorded-recitation"))
        assertFalse(json.contains(account))
        assertFalse(json.contains("session-a"))
        port.rows=emptyList()
        assertFalse(reader.revalidate(draft))
    }

    @Test fun compactRejectsOverflowAcrossBothSources() {
        val port=Port()
        port.rows=List(500){validRow}
        port.reportRows=List(500){LiveReportRow("student","اسم","2026-12-01","تسميع")}
        val reader=ReportStudioLiveReader(port)
        assertThrows(IllegalStateException::class.java){
            reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.SUMMARY_COMPACT)
        }
    }

    @Test fun liveOfficeUsesSameModelAndMarksEveryWorksheet(){
        val reader=ReportStudioLiveReader(Port(),{123L})
        val draft=reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.SUMMARY_COMPACT)
        val model=com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2.build(draft,"الشامل المختصر","حلقة اختبار")
        fun entries(bytes:ByteArray):Map<String,String>{
            val result=linkedMapOf<String,String>()
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use{zip->
                while(true){val e=zip.nextEntry?:break;result[e.name]=zip.readBytes().toString(Charsets.UTF_8);zip.closeEntry()}
            }
            return result
        }
        val exporter=com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticOfficeExportV2
        val x=exporter.render(model,com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2.XLSX)
        val d=exporter.render(model,com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2.DOCX)
        val sheets=entries(x.bytes)
        val mark="مسودة سجلات مباشرة — غير معتمدة رسميًا"
        for(i in listOf(1,3)){
            val sheet=sheets.getValue("xl/worksheets/sheet"+i+".xml")
            assertTrue(sheet.contains(mark))
            assertTrue(sheet.contains("autoFilter ref=\"A2:C3\""))
            assertTrue(sheet.contains("r=\"A3\""))
        }
        assertTrue(entries(d.bytes).getValue("word/document.xml").contains(mark))
        assertTrue(x.manifest.draftWatermarked&&d.manifest.draftWatermarked)
        assertTrue(x.manifest.includesAllRows&&d.manifest.includesAllRows)
        assertThrows(IllegalArgumentException::class.java){exporter.render(model.replace("unverified","verified"),com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2.XLSX)}
    }
}
