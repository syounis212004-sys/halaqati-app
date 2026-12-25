package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.junit.Assert.*
import org.junit.Test
import com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2

class ReportStudioLiveReaderTest {
    private val account = "12345678-1234-1234-1234-123456789abc"
    private val circle = "12345678-1234-1234-1234-123456789def"
    private val validRow = LiveAttendanceRow("student", "اسم", "2026-12-01", "present")
    private inner class Port : LiveAttendancePort {
        var atomicResult: com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Evidence? = null
        var staffSession: AuthorizedSession? = null
        override fun authorizedStaffSession(accountId: String, request: com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Request) =
            staffSession?.also { onAtomic() }
        var atomicFailure = false
        override fun atomic(accountId:String,request:com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Request):com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Evidence? {
            check(!atomicFailure)
            onAtomic()
            return atomicResult
        }
        var core:CoreReportSnapshot?=null
        var coreReads=0
        var coreChecks=0
        var revisionMatches=true
        override fun coreSnapshot(accountId:String,halaqaId:String,from:String,to:String,track:String,kind:String):CoreReportSnapshot? {
            coreReads++
            return core
        }
        override fun coreRevisionMatches(draft:LiveReportDraft):Boolean {
            coreChecks++
            return revisionMatches
        }
        var marker = "session-a"
        var epoch = 1L
        var pending = 0
        var allowed = true
        var role = UserRole.TEACHER
        var frozen = false
        var rows = listOf(validRow)
        var reads = 0
        var profileReads = 0
        var scopeReads = 0
        var onAtomic: () -> Unit = {}
        var brandingReads=0
        var brandingEnabled=false
        var brand:EmeraldBranding?=null
        var onBranding:()->Unit={}
        override val readsEmeraldBranding:Boolean get()=brandingEnabled
        override fun emeraldBranding(accountId:String,halaqaId:String):EmeraldBranding? {
            brandingReads++
            onBranding()
            return brand
        }
        var rosterReads = 0
        var archiveReads = 0
        var rosterEvidence: EmeraldScopeEvidence? = null
        var onRoster: () -> Unit = {}
        var onArchive: () -> Unit = {}
        override fun emeraldScope(accountId:String,halaqaId:String,from:String,to:String,track:String,sessionType:String):EmeraldScopeEvidence? {
            rosterReads++
            onRoster()
            return rosterEvidence
        }
        override fun emeraldPlans(accountId:String,halaqaId:String,from:String,to:String):List<EmeraldPlanArchive> {
            archiveReads++
            onArchive()
            return emptyList()
        }
        var ignoreStudentFilter = false
        val filters = mutableListOf<Pair<String, String>>()
        var reportRows = listOf(LiveReportRow("student", "اسم", "2026-12-01", "تسميع"))
        var requested: ReportTypeV2? = null
        var onRead: () -> Unit = {}
        var onChoices: () -> Unit = {}
        val choicesRead = mutableListOf<Pair<String, Boolean>>()
        override fun studentRoster(accountId: String, halaqaId: String, track: String, activeOnly: Boolean): Map<String, String> {
            check(accountId == account && halaqaId == circle)
            choicesRead.add(track to activeOnly)
            onChoices()
            return reportRows.associate { it.studentId to it.studentName }
        }
        override fun guardianChoices(accountId: String, halaqaId: String) = reportRows.associate { it.studentId to it.studentName }
        override fun guardian(accountId: String, halaqaId: String, from: String, to: String, studentId: String) =
            reportRows.map { it.copy(sourceKind = "guardian") }
        override fun binding(accountId: String) = marker
        override fun profile(accountId: String): Profile { profileReads++; return Profile(account, "test", role, "approved", frozen = frozen) }
        override fun scopeAllowed(accountId: String, halaqaId: String): Boolean { scopeReads++; return allowed }
        override fun pending(accountId: String) = pending
        override fun mutationEpoch() = epoch
        override fun report(accountId: String, halaqaId: String, from: String, to: String, type: ReportTypeV2, track: String, sessionType: String, studentId: String?): List<LiveReportRow> {
            filters.add(track to sessionType)
            reads++
            requested = type
            onRead()
            return reportRows.filter { ignoreStudentFilter || studentId == null || studentId == it.studentId }
        }
        override fun attendance(accountId: String, halaqaId: String, from: String, to: String, track: String, sessionType: String, studentId: String?): List<LiveAttendanceRow> {
            filters.add(track to sessionType)
            reads++
            onRead()
            return rows.filter { ignoreStudentFilter || studentId == null || studentId == it.studentId }
        }
    }
    private fun read(reader: ReportStudioLiveReader) =
        reader.readAttendance(account, circle, "2026-12-01", "2026-12-11")
    @Test fun coreSnapshotUsesSingleEvidenceAndRevisionOnlyWithLocalGuards() {
        val row=validRow.copy(recordId="a",sessionId="s",sessionClosed=true)
        val rec=LiveReportRow("student","اسم","2026-12-01","تسميع","r","s")
        val session=AtomicSessionSourceV2.Session("s","2026-12-01","lesson",true)
        val atomic=AtomicSessionSourceV2.Evidence(listOf(AtomicSessionSourceV2.Attendance("a",session,"student","اسم","present")),
            listOf(AtomicSessionSourceV2.Recitation("r",session,"student","اسم","new_hifz",mapOf("pages" to "2"))),
            listOf(session),"fixture-fingerprint")
        val scope=EmeraldScopeEvidence(listOf(EmeraldRosterStudent("student","اسم","general_hifz",null)),
            listOf("2026-12-01"),listOf("s"))
        val branding=EmeraldBranding("circle",null,null,null)
        val port=Port().apply {
            rows=listOf(row); reportRows=listOf(rec); rosterEvidence=scope; brandingEnabled=true; brand=branding; atomicResult=atomic
        }
        val reader=ReportStudioLiveReader(port)
        fun monthly()=reader.readReport(account,circle,"2026-12-01","2026-12-31",ReportTypeV2.MONTHLY)
        val legacy=monthly()
        val beforeChecks = port.profileReads
        port.staffSession = AuthorizedSession(UserRole.TEACHER, atomic)
        port.atomicFailure = true // no second atomic RPC
        assertEquals(legacy.rows, monthly().rows)
        assertEquals(2, port.profileReads - beforeChecks) // before branding and final
        port.onAtomic = { port.epoch++ }
        assertThrows(IllegalStateException::class.java) { monthly() }
        port.onAtomic = {}
        port.staffSession = AuthorizedSession(UserRole.GUARDIAN, atomic)
        assertThrows(IllegalStateException::class.java) { monthly() }
        port.staffSession = null
        port.atomicFailure = false
        port.core=CoreReportSnapshot("a".repeat(64),UserRole.TEACHER,atomic,scope,branding)
        val reads=port.reads;val profileReads=port.profileReads
        val draft=monthly()
        assertEquals(legacy.rows,draft.rows)
        assertEquals(legacy.atomicFingerprint,draft.atomicFingerprint)
        assertEquals(legacy.atomicActivityMetrics,draft.atomicActivityMetrics)
        assertEquals(legacy.emeraldScope,draft.emeraldScope)
        assertEquals(legacy.emeraldBranding,draft.emeraldBranding)
        assertEquals("a".repeat(64),draft.coreRevision)
        assertTrue(reader.revalidate(draft))
        assertEquals(reads,port.reads);assertEquals(profileReads,port.profileReads)
        assertEquals(1,port.coreChecks)
        port.revisionMatches=false
        assertFalse(reader.revalidate(draft))
        port.revisionMatches=true
        port.pending=1
        assertFalse(reader.revalidate(draft))
        assertEquals(2,port.coreChecks)
        port.pending=0;port.epoch++
        assertFalse(reader.revalidate(draft))
        assertEquals(2,port.coreChecks)
    }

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
    @Test fun staleLocalBindingRejectsBeforeRemoteProfileOrEvidenceReads() {
        for (change in listOf<(Port) -> Unit>({ it.epoch++ }, { it.pending = 1 }, { it.marker = "session-b" })) {
            val port = Port()
            val reader = ReportStudioLiveReader(port)
            val attendance = read(reader)
            val report = reader.readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.RECITATION_LOG)
            val reads = port.reads
            val profiles = port.profileReads
            change(port)
            assertFalse(reader.revalidate(attendance))
            assertFalse(reader.revalidate(report))
            assertEquals(reads, port.reads)
            assertEquals(profiles, port.profileReads)
        }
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

    @Test fun guardianWithoutChildIsRejectedBeforeRead() {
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

    @Test fun periodReportsKeepBothRecordedSourcesAndRejectRevocationBetweenReads() {
        for (type in listOf(ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.WEEKLY, ReportTypeV2.MONTHLY)) {
            val port = Port()
            val reader = ReportStudioLiveReader(port)
            fun readPeriod() = reader.readReport(account, circle, "2026-12-01", "2026-12-11", type)
            assertEquals(listOf("attendance", "recitation"), readPeriod().rows.map { it.sourceKind })
            port.onRead = { port.allowed = false }
            assertThrows(IllegalStateException::class.java) { readPeriod() }
            assertEquals(3, port.reads)
        }
    }

    @Test fun audienceIsFrozenAndRecheckedAgainstActiveRosterBeforeExport() {
        val one = "12345678-1234-1234-1234-123456789aaa"
        val two = "12345678-1234-1234-1234-123456789bbb"
        val port = Port()
        val roster = listOf(one, two).map { EmeraldRosterStudent(it, "اسم", "general_hifz", "فئة") }
        port.rosterEvidence = EmeraldScopeEvidence(roster, listOf("2026-12-01"), listOf("held"))
        port.rows = listOf(one,two).map { validRow.copy(studentId = it, sessionId = "held") }
        port.reportRows = listOf(one,two).map { port.reportRows.single().copy(studentId = it, sessionId = "held") }
        val reader = ReportStudioLiveReader(port)
        fun readGroup(ids: Set<String>, type: ReportTypeV2 = ReportTypeV2.SUMMARY_COMPACT) =
            reader.readReport(account, circle, "2026-12-01", "2026-12-11", type, audience = ids)
        assertThrows(IllegalArgumentException::class.java) { readGroup(setOf(one), ReportTypeV2.AWARDS) }
        assertThrows(IllegalArgumentException::class.java) { readGroup(setOf("")) }
        assertEquals(0, port.reads)
        val ids = mutableSetOf(one)
        val draft = readGroup(ids)
        ids.clear()
        assertEquals(setOf(one), draft.audience)
        assertEquals(listOf(one), draft.emeraldScope!!.students.map { it.id })
        assertEquals(listOf(one,one), draft.rows.map { it.studentId })
        assertTrue(reader.revalidate(draft))
        port.rosterEvidence = port.rosterEvidence!!.copy(students = roster.drop(1))
        assertFalse(reader.revalidate(draft))
        assertThrows(IllegalStateException::class.java) { readGroup(setOf(one, two)) }
        port.rosterEvidence = null
        assertThrows(IllegalStateException::class.java) { readGroup(setOf(one)) }
    }

    @Test fun recordedHistoryOutsideActiveRosterSurvivesWithoutExpandingExplicitAudience() {
        val one = "12345678-1234-1234-1234-123456789aaa"
        val historical = "12345678-1234-1234-1234-123456789bbb"
        val port = Port()
        port.rosterEvidence = EmeraldScopeEvidence(listOf(EmeraldRosterStudent(one,"اسم","general_hifz","فئة")),
            listOf("2026-12-01"),listOf("held"))
        port.rows = listOf(one,historical).map{validRow.copy(studentId=it,sessionId="held")}
        port.reportRows = listOf(one,historical).map{port.reportRows.single().copy(studentId=it,sessionId="held")}
        val reader = ReportStudioLiveReader(port)
        val broad = reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.SUMMARY_COMPACT)
        assertEquals(setOf(one,historical),broad.rows.map{it.studentId}.toSet())
        assertEquals(listOf(one),broad.emeraldScope!!.students.map{it.id})
        val selected = reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.SUMMARY_COMPACT,audience=setOf(one))
        assertEquals(setOf(one),selected.rows.map{it.studentId}.toSet())
    }

    @Test fun pickerReadsOnlyScopedRosterAndRechecksAccessBeforeReturningNames() {
        for (type in studentEvidenceFamilies - ReportTypeV2.GUARDIAN) {
            val port = Port().apply { atomicFailure = true }
            val reader = ReportStudioLiveReader(port)
            fun pick() = reader.studentChoices(account, circle, "2026-12-01", "2026-12-11", type, "tathbit", "review")
            assertEquals(mapOf("student" to "اسم"), pick())
            assertEquals(listOf("tathbit" to false), port.choicesRead)
            assertEquals(2, port.profileReads)
            assertEquals(2, port.scopeReads)
            assertEquals(0, port.reads + port.rosterReads + port.brandingReads + port.archiveReads)
            port.onChoices = { port.allowed = false }
            assertThrows(IllegalStateException::class.java) { pick() }
            assertThrows(IllegalStateException::class.java) { pick() }
            assertEquals(2, port.choicesRead.size)
        }
    }

    @Test fun singleStudentEvidenceBindsSelectionAndFiltersAcrossEveryRead() {
        val student = "12345678-1234-1234-1234-123456789aaa"
        for ((type, kinds) in mapOf(
            ReportTypeV2.INDIVIDUAL to listOf("attendance", "recitation", "behavior", "points"),
            ReportTypeV2.BEHAVIOR_INDIVIDUAL to listOf("behavior"),
            ReportTypeV2.STUDENT_TREND to listOf("attendance", "recitation"),
        )) {
            val port = Port()
            port.rows += validRow.copy(studentId = student)
            port.reportRows += port.reportRows.single().copy(studentId = student)
            val reader = ReportStudioLiveReader(port)
            assertThrows(IllegalArgumentException::class.java) {
                reader.readReport(account, circle, "2026-12-01", "2026-12-11", type)
            }
            assertEquals(0, port.reads)
            val choices = reader.studentChoices(account, circle, "2026-12-01", "2026-12-11", type, "tathbit", "review")
            assertEquals(setOf("student", student), choices.keys)
            val draft = reader.readReport(account, circle, "2026-12-01", "2026-12-11", type, student, "tathbit", "review")
            assertEquals(kinds, draft.rows.map { it.sourceKind })
            assertTrue(draft.rows.all { it.studentId == student })
            assertTrue(reader.revalidate(draft))
            assertEquals(setOf("tathbit" to "review"), port.filters.toSet())
            port.reportRows = emptyList()
            assertFalse(reader.revalidate(draft))
        }
    }

    @Test fun outcomesRevalidateAndGuardianCannotReadOtherFamiliesOrChildren() {
        val child = "12345678-1234-1234-1234-123456789aaa"
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        for (type in listOf(ReportTypeV2.COMPETITION, ReportTypeV2.LEADERS, ReportTypeV2.AWARDS,
            ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION)) {
            val draft = reader.readReport(account, circle, "2026-12-01", "2026-12-11", type)
            assertEquals(type, port.requested)
            assertTrue(reader.revalidate(draft))
        }
        port.role = UserRole.GUARDIAN
        port.allowed = false
        port.reportRows = listOf(port.reportRows.single().copy(studentId = child))
        fun guardian() = reader.readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.GUARDIAN, child)
        assertEquals(setOf(child), reader.studentChoices(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.GUARDIAN).keys)
        val draft = guardian()
        assertEquals("guardian", draft.rows.single().sourceKind)
        assertTrue(reader.revalidate(draft))
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.reportRows += port.reportRows.single().copy(studentId = "other")
        assertThrows(IllegalStateException::class.java) { guardian() }
        port.pending = 1
        assertFalse(reader.revalidate(draft))
    }

    @Test fun rejectCrossStudentRecordsFromScopedStaffQuery() {
        val child = "12345678-1234-1234-1234-123456789aaa"
        val port = Port()
        port.ignoreStudentFilter = true
        port.reportRows += port.reportRows.single().copy(studentId = child)
        val reader = ReportStudioLiveReader(port)
        assertThrows(IllegalStateException::class.java) {
            reader.readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.GUARDIAN, child)
        }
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
        port.rows=List(2500){validRow}
        port.reportRows=List(2501){LiveReportRow("student","اسم","2026-12-01","تسميع")}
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
        for(sheet in sheets.values.filter{it.contains("autoFilter ref=\"A2:C3\"")}){
            assertTrue(sheet.contains(mark))
            assertTrue(sheet.contains("autoFilter ref=\"A2:C3\""))
            assertTrue(sheet.contains("r=\"A3\""))
        }
        assertEquals(2,sheets.values.count{it.contains("autoFilter ref=\"A2:C3\"")})
        assertTrue(entries(d.bytes).getValue("word/document.xml").contains(mark))
        assertTrue(x.manifest.draftWatermarked&&d.manifest.draftWatermarked)
        assertTrue(x.manifest.includesAllRows&&d.manifest.includesAllRows)
        assertThrows(IllegalArgumentException::class.java){exporter.render(model.replace("unverified","verified"),com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2.XLSX)}
    }

    @Test fun attendanceConflictsUseRecitationLinksWithoutAddingAttendanceRows(){
        val port=Port()
        port.rows=listOf(validRow.copy(status="absent",sessionClosed=true,recordId="a1",sessionId="s1"))
        port.reportRows=listOf(LiveReportRow("student","اسم","2026-12-01","private-note","r1","s1"),
            LiveReportRow("other","other-name","2026-12-01","other-note","r2","s1"))
        val reader=ReportStudioLiveReader(port,{123L})
        val draft=reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.ATTENDANCE)
        assertEquals(1,draft.rows.size)
        assertEquals("attendance",draft.rows.single().sourceKind)
        assertEquals(listOf("r1"),draft.attendanceSupport!!.map{it.recordId})
        assertEquals("",draft.attendanceSupport!!.single().detail)
        assertEquals(RecordedCounts(0,1,1),recordedCounts(draft.rows+draft.attendanceSupport.orEmpty()))
        val model=com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2.build(draft,"الحضور والغياب","حلقة")
        assertTrue(model.contains("closed-conflicts"))
        assertFalse(model.contains("private-note")||model.contains("other-name")||model.contains("r1"))
        assertTrue(reader.revalidate(draft))
        port.reportRows=emptyList()
        assertFalse(reader.revalidate(draft))
        val clean=reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.ATTENDANCE)
        assertEquals(RecordedCounts(0,0,1),recordedCounts(clean.rows+clean.attendanceSupport.orEmpty()))
    }

    @Test fun attendanceCannotPublishIfPermissionRevokedBetweenEvidenceReads(){
        val port=Port()
        port.rows=listOf(validRow.copy(sessionClosed=true,recordId="a1",sessionId="s1"))
        port.onRead={if(port.reads==2)port.allowed=false}
        val reader=ReportStudioLiveReader(port)
        assertThrows(IllegalStateException::class.java){
            reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.ATTENDANCE)
        }
        assertEquals(2,port.reads)
    }

    @Test fun atomicReadSyntheticBenchmark() {
        val sessions = (1..8).map { AtomicSessionSourceV2.Session("s$it", "2026-12-0$it", "lesson", true) }
        val roster = (1..44).map { EmeraldRosterStudent("p$it", "طالب $it", "general_hifz", null) }
        val attendance = sessions.flatMap { session ->
            roster.map { AtomicSessionSourceV2.Attendance("${session.id}-${it.id}", session, it.id, it.name, "present") }
        }
        val evidence = AtomicSessionSourceV2.Evidence(attendance, emptyList(), sessions, "a".repeat(64))
        val scope = EmeraldScopeEvidence(roster, sessions.map { it.date }, sessions.map { it.id })
        val elapsed = mutableListOf<Long>()
        val calls = mutableSetOf<Int>()
        repeat(35) { trial ->
            var atomicReads = 0
            val port = Port().apply {
                atomicResult = evidence
                onAtomic = { atomicReads++ }
                brandingEnabled = true
                rosterEvidence = scope
            }
            val reader = ReportStudioLiveReader(port, { 123L })
            val start = System.nanoTime()
            val draft = reader.readReport(account, circle, "2026-12-01", "2026-12-31", ReportTypeV2.SUMMARY_COMPACT)
            val valid = reader.revalidate(draft)
            val nanos = System.nanoTime() - start
            assertTrue(valid)
            assertEquals(352, draft.rows.size)
            assertEquals(2, atomicReads)
            assertEquals(2, port.rosterReads)
            assertEquals(2, port.brandingReads)
            assertEquals(0, port.reads)
            assertEquals(port.profileReads, port.scopeReads)
            calls.add(port.profileReads)
            if (trial >= 5) elapsed.add(nanos)
        }
        elapsed.sort()
        println("Synthetic reader, no network, 30 trials after 5 warmups: profile=scope=${calls.single()}, medianNs=${(elapsed[14]+elapsed[15])/2}, p95Ns=${elapsed[28]}")
    }

    @Test fun atomicRosterSharesOnlyTheImmediatelyPrecedingAuthorizationBoundary() {
        val port = Port().apply {
            atomicResult = AtomicSessionSourceV2.Evidence(emptyList(), emptyList(), emptyList(), "a".repeat(64))
            rosterEvidence = EmeraldScopeEvidence(emptyList(), emptyList(), emptyList())
            brandingEnabled = true
        }
        val reader = ReportStudioLiveReader(port)
        fun summary() = reader.readReport(account, circle, "2026-12-01", "2026-12-31", ReportTypeV2.SUMMARY_COMPACT)
        val draft = summary()
        // Before source, after atomic/before roster, after roster/before branding, final.
        assertEquals(4, port.profileReads)
        assertEquals(4, port.scopeReads)
        assertTrue(reader.revalidate(draft))
        assertEquals(8, port.profileReads)
        assertEquals(8, port.scopeReads)
        port.onAtomic = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) { summary() }
        assertEquals(2, port.rosterReads)
        port.allowed = true
        port.onAtomic = {}
        port.onRoster = { port.epoch++ }
        assertThrows(IllegalStateException::class.java) { summary() }
        assertEquals(2, port.brandingReads)
    }

    @Test fun atomicRouteUsesOneEvidenceBundleAndRejectsChangedFingerprint(){
        val port=Port()
        val s=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Session("s1","2026-12-01","lesson",true)
        val a=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Attendance("a1",s,"student","اسم","absent")
        val r=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Recitation("r1",s,"student","اسم","hifz",emptyMap())
        port.atomicResult=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Evidence(listOf(a),listOf(r),listOf(s),"a".repeat(64))
        val reader=ReportStudioLiveReader(port,{123L})
        for(type in atomicSessionFamilies.filter{atomicFamily(it)=="session"&&it !in studentEvidenceFamilies}){
            val draft=reader.readReport(account,circle,"2026-12-01","2026-12-11",type)
            assertEquals("a".repeat(64),draft.atomicFingerprint)
            assertTrue(reader.revalidate(draft))
            if(type==ReportTypeV2.ATTENDANCE){
                assertEquals(RecordedCounts(0,1,1),recordedCounts(draft.rows+draft.attendanceSupport.orEmpty()))
            }
        }
        assertEquals(0,port.reads)
        val draft=reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.ATTENDANCE)
        port.atomicResult=port.atomicResult!!.copy(fingerprint="b".repeat(64))
        assertFalse(reader.revalidate(draft))
        port.atomicFailure=true
        assertThrows(IllegalStateException::class.java){reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.ATTENDANCE)}
        assertEquals(0,port.reads)
    }

    @Test fun extendedAtomicFamiliesUseTheirOwnProjectionWithoutRestFallback(){
        val s=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Session("s","2026-12-01","lesson",true)
        val r=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Recitation("r",s,"student","اسم","new_hifz",mapOf("points" to "12.5","programScore" to "80"))
        val b=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Behavior("b",s,"student","اسم","good","4")
        val evidence=com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2.Evidence(emptyList(),listOf(r),listOf(s),"a".repeat(64),listOf(b))
        assertEquals(listOf("recitation","behavior","points"),evidence.project(ReportTypeV2.INDIVIDUAL).map{it.sourceKind})
        assertTrue(evidence.project(ReportTypeV2.POINTS).single().detail.contains("12.5"))
        assertTrue(evidence.project(ReportTypeV2.LEADERS).single().detail.contains("المركز 1"))
        assertEquals("behavior",evidence.project(ReportTypeV2.BEHAVIOR_INDIVIDUAL).single().sourceKind)
        assertTrue(evidence.project(ReportTypeV2.PROGRAM).single().detail.contains("80"))
        assertEquals("course_completion",evidence.project(ReportTypeV2.COURSE_COMPLETION).single().sourceKind)
    }
    @Test fun reportDoesNotRepeatAuthorizationForAnUncalledSource() {
        for (type in listOf(ReportTypeV2.RECITATION_LOG, ReportTypeV2.PLANS)) {
            val port = Port()
            val reader = ReportStudioLiveReader(port)
            val draft = reader.readReport(account, circle, "2026-12-01", "2026-12-11", type)
            // Initial check, applicable source attempt, final check.
            // Plans additionally checks before the actual roster source attempt.
            val expected = if(type==ReportTypeV2.PLANS) 4 else 3
            assertEquals(expected, port.profileReads)
            assertEquals(expected, port.scopeReads)
            assertEquals(if(type==ReportTypeV2.PLANS) 1 else 0, port.rosterReads)
            assertEquals(0, port.archiveReads)
            assertTrue(reader.revalidate(draft))
            assertEquals(expected*2, port.profileReads)
            assertEquals(expected*2, port.scopeReads)
        }
    }

    @Test fun plansChecksEachNewSourceAndRevalidatesWithoutRedundantReads() {
        val port = Port()
        port.rosterEvidence = EmeraldScopeEvidence(
            listOf(EmeraldRosterStudent("student","اسم","general_hifz",null)),
            emptyList(),emptyList())
        val reader = ReportStudioLiveReader(port)
        val draft = reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.PLANS)
        assertEquals(5,port.profileReads)
        assertEquals(5,port.scopeReads)
        assertEquals(1,port.rosterReads)
        assertEquals(1,port.archiveReads)
        assertEquals(emptyList<EmeraldPlanArchive>(),draft.emeraldPlans)
        assertTrue(reader.revalidate(draft))
        assertEquals(10,port.profileReads)
        assertEquals(10,port.scopeReads)
        assertEquals(2,port.rosterReads)
        assertEquals(2,port.archiveReads)
    }

    @Test fun plansScopeRevokedDuringRosterReadPreventsArchiveRead() {
        val port = Port()
        port.rosterEvidence = EmeraldScopeEvidence(emptyList(),emptyList(),emptyList())
        port.onRoster = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) {
            ReportStudioLiveReader(port).readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.PLANS)
        }
        assertEquals(1,port.rosterReads)
        assertEquals(0,port.archiveReads)
    }

    @Test fun plansScopeRevokedDuringArchiveReadPreventsDraft() {
        val port = Port()
        port.rosterEvidence = EmeraldScopeEvidence(emptyList(),emptyList(),emptyList())
        port.onArchive = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) {
            ReportStudioLiveReader(port).readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.PLANS)
        }
        assertEquals(1,port.archiveReads)
    }

    @Test fun permissionRevokedByAtomicAttemptStillStopsBeforeFallback() {
        val port = Port()
        port.onAtomic = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) {
            ReportStudioLiveReader(port).readReport(account, circle, "2026-12-01", "2026-12-11", ReportTypeV2.RECITATION_LOG)
        }
        assertEquals(0, port.reads)
    }
    @Test fun orderedPagesAccept1750RowsAndRejectChangingEvidence() {
        val ids = (1..1750).map { it.toString().padStart(6, '0') }
        var calls = 0
        val result = ReportStudioReadCount.readOrderedPages<String>({ it }) { offset ->
            calls++
            val page = ids.drop(offset).take(1000)
            "${offset}-${offset+page.size-1}/1750" to page
        }
        assertEquals(ids, result)
        assertEquals(2, calls)
        assertThrows(IllegalStateException::class.java) {
            ReportStudioReadCount.readOrderedPages<String>({ it }) { offset ->
                val page = ids.drop(offset).take(1000)
                "${offset}-${offset+page.size-1}/${if(offset==0)1750 else 1751}" to page
            }
        }
        assertThrows(IllegalStateException::class.java) {
            ReportStudioReadCount.readOrderedPages<String>({ it }) { offset ->
                if(offset==0) "0-999/1750" to ids.take(1000)
                else "1000-1749/1750" to ids.drop(999).take(750)
            }
        }
        assertThrows(IllegalStateException::class.java) {
            ReportStudioReadCount.readOrderedPages<String>({ it }) { _ -> "0-999/5001" to ids.take(1000) }
        }
    }

    @Test fun orderedPagesKeepSingleRequestAtExactCapAndRejectUnknownCount() {
        val ids=(1..1000).map{it.toString().padStart(6,'0')}
        var calls=0
        val result=ReportStudioReadCount.readOrderedPages<String>({it}) { offset ->
            assertEquals(0,offset); calls++
            "0-999/1000" to ids
        }
        assertEquals(ids,result);assertEquals(1,calls)
        assertThrows(IllegalStateException::class.java) {
            ReportStudioReadCount.readOrderedPages<String>({it}) { "0-999/*" to ids }
        }
        assertThrows(IllegalStateException::class.java) {
            ReportStudioReadCount.readOrderedPages<String>({it}) { "0-499/1750" to ids.take(500) }
        }
        assertTrue(ReportStudioReadCount.readOrderedPages<String>({it}) { "*/0" to emptyList() }.isEmpty())
    }

    @Test fun combinedMonthBeyondOnePageCanBuildAndRevalidate() {
        val port=Port()
        port.rows=List(1106){i->validRow.copy(recordId="a"+i)}
        port.reportRows=List(588){i->LiveReportRow("student","اسم","2026-12-01","تسميع",recordId="r"+i)}
        val reader=ReportStudioLiveReader(port,{123L})
        val draft=reader.readReport(account,circle,"2026-12-01","2026-12-31",ReportTypeV2.SUMMARY_COMPACT)
        assertEquals(1694,draft.rows.size)
        assertTrue(reader.revalidate(draft))
        val model=com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2.build(draft,"الشامل","حلقة اختبار")
        assertTrue(model.contains("recorded-attendance")&&model.contains("recorded-recitation"))
    }

    @Test fun brandingIsRevalidatedAndPermissionRevocationStopsDraft() {
        val port=Port()
        port.brandingEnabled=true
        port.brand=EmeraldBranding("حلقة اختبار",null,null,null)
        val reader=ReportStudioLiveReader(port)
        val draft=reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.RECITATION_LOG)
        assertEquals(port.brand,draft.emeraldBranding)
        assertEquals(1,port.brandingReads)
        assertEquals(4,port.profileReads)
        assertTrue(reader.revalidate(draft))
        port.brand=port.brand?.copy(halaqaName="حلقة معدلة")
        assertFalse(reader.revalidate(draft))
        port.onBranding={port.allowed=false}
        assertThrows(IllegalStateException::class.java){
            reader.readReport(account,circle,"2026-12-01","2026-12-11",ReportTypeV2.RECITATION_LOG)
        }
    }
}

class ReportNetworkStatsTest {
    @Test fun debugSamplesAreBoundedAndUnrelatedCallsExcludedAfterFailure() {
        if (!com.mohammedsamir.halaqati.BuildConfig.DEBUG) return
        val stats = com.mohammedsamir.halaqati.data.ReportNetworkStats
        val read = com.mohammedsamir.halaqati.data.ReportNetworkStats.Stage.READ
        val picker = com.mohammedsamir.halaqati.data.ReportNetworkStats.Stage.PICKER
        assertNull(stats.requestStarted())
        repeat(260) { stats.measure(read) { Unit } }
        assertThrows(IllegalStateException::class.java) {
            stats.measure(picker) {
                repeat(2) {
                    val start = checkNotNull(stats.requestStarted())
                    stats.requestFinished(start)
                    stats.responseBytes(73L)
                }
                error("simulated denial")
            }
        }
        assertNull(stats.requestStarted())
        val samples = stats.snapshot()
        assertEquals(256, samples.size)
        with(samples.last()) {
            assertEquals(picker, stage)
            assertEquals(2, attempts)
            assertEquals(146L, bytes)
            assertTrue(networkNanos >= 0L)
            assertFalse(completed)
        }
    }
}
