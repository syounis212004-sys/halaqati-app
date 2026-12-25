package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2
import com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticOfficeExportV2
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.*
import org.junit.Test
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.data.report.MonthlyColumnV2
import com.mohammedsamir.halaqati.data.report.ReportRowOrder
import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser

class LivePremiumModelV2Test {
    private val attendance = LiveReportRow(studentId = "private-student", studentName = "علي",
        sessionDate = "2025-12-31", detail = "حاضر", sourceKind = "attendance")
    private val recitation = attendance.copy(sessionDate = "2026-01-01", detail = "مراجعة", sourceKind = "recitation")
    private fun render(type: ReportTypeV2, rows: List<LiveReportRow>, student: String? = null, role: UserRole = UserRole.TEACHER): String {
        val draft = LiveReportDraft(accountId = "private-account", halaqaId = "private-circle", from = "2025-12-01",
            to = "2026-01-31", type = type, readAtMillis = 100L, rows = rows, binding = "private-token",
            role = role, mutationEpoch = 1L, studentId = student)
        return LivePremiumModelV2.build(draft, "سجل", "حلقة")
    }

    @Test fun canonicalModelProofBindsExactDraftAndSettings() {
        fun draft()=LiveReportDraft("a","b","2025-12-01","2026-01-31",ReportTypeV2.MONTHLY,
            100L,listOf(attendance,recitation),"fixture",UserRole.TEACHER,1L)
        val d=draft();val columns=MonthlyColumnsV2()
        val proof=LivePremiumModelV2.Verified.create(d,"شهري","حلقة",columns)
        assertEquals(LivePremiumModelV2.build(d,"شهري","حلقة",columns),proof.model)
        assertTrue(proof.matches(d,"شهري","حلقة",columns,proof.model))
        assertFalse(proof.matches(draft(),"شهري","حلقة",columns,proof.model))
        assertFalse(proof.matches(d,"شهري","غيرها",columns,proof.model))
        assertFalse(proof.matches(d,"عنوان آخر","حلقة",columns,proof.model))
        assertFalse(proof.matches(d,"شهري","حلقة",columns.copy(reverseSurahs=false),proof.model))
        assertFalse(proof.matches(d,"شهري","حلقة",columns,proof.model+" "))
    }

    @Test fun periodsFollowIsoWeeksAndCalendarMonthsWithoutLosingRecords() {
        val rows = listOf(recitation, attendance)
        val weekly = render(ReportTypeV2.WEEKLY, rows)
        assertTrue(weekly.contains("2026-W01"))
        val monthly = render(ReportTypeV2.MONTHLY, rows)
        assertTrue(monthly.contains("\"2025-12\"") && monthly.contains("\"2026-01\""))
        for (model in listOf(weekly, monthly, render(ReportTypeV2.SUMMARY_ANALYTIC, rows))) {
            assertFalse(model.contains("private-"))
            val plan = DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
            assertTrue(plan.table.provenance.requiresDraftWatermark)
            assertEquals(if(model==weekly)listOf("period-counts","recorded-attendance","recorded-recitation") else listOf("monthly-quran-range","period-counts","recorded-attendance","recorded-recitation"),plan.tableIds)
        }
    }

    @Test fun personalReportsRequireSelectedStudentAndMatchingEvidence() {
        for (type in listOf(ReportTypeV2.STUDENT_TREND, ReportTypeV2.INDIVIDUAL, ReportTypeV2.BEHAVIOR_INDIVIDUAL)) {
            val row = if (type == ReportTypeV2.BEHAVIOR_INDIVIDUAL) attendance.copy(sourceKind = "behavior") else attendance
            assertThrows(IllegalArgumentException::class.java) { render(type, listOf(row)) }
            assertThrows(IllegalArgumentException::class.java) { render(type, listOf(row), "different") }
            val model = render(type, listOf(row), row.studentId)
            assertFalse(model.contains("private-"))
            assertFalse(DocumentModelP6BridgeV2.adaptLiveDiagnostic(model).official)
        }
        assertThrows(IllegalArgumentException::class.java) {
            render(ReportTypeV2.WEEKLY, listOf(attendance.copy(sourceKind = "unknown")))
        }
    }

    @Test fun guardianExportsOnlyValidatedSingleChildDrafts() {
        val child = attendance.copy(sourceKind = "guardian")
        val type = ReportTypeV2.GUARDIAN
        val model = render(type, listOf(child), child.studentId, UserRole.GUARDIAN)
        assertTrue(model.contains("SINGLE_CHILD_PREVIEW"))
        assertTrue(render(type, emptyList(), child.studentId, UserRole.GUARDIAN).contains("EMPTY_VISIBLE_RECORDS"))
        assertFalse(model.contains("private-"))
        assertTrue(DocumentModelP6BridgeV2.adaptLiveDiagnostic(model).table.provenance.requiresDraftWatermark)
        for (format in listOf(ExportFormatV2.XLSX, ExportFormatV2.DOCX)) {
            val result = LiveDiagnosticOfficeExportV2.render(model, format)
            assertTrue(result.manifest.includesAllRows && result.manifest.draftWatermarked)
        }
        assertThrows(IllegalArgumentException::class.java) {
            render(type, listOf(child, child.copy(studentId = "other")), child.studentId, UserRole.GUARDIAN)
        }
        assertThrows(IllegalArgumentException::class.java) { render(type, listOf(attendance), child.studentId, UserRole.GUARDIAN) }
        assertTrue(render(type, listOf(attendance), child.studentId).contains("recorded-attendance"))
    }

    @Test fun outcomesAreWatermarkedAndRestrictedToTheirSource() {
        for (type in listOf(ReportTypeV2.LEADERS, ReportTypeV2.AWARDS, ReportTypeV2.PROGRAM,
                ReportTypeV2.COURSE_COMPLETION, ReportTypeV2.COMPETITION)) {
            val model = render(type, listOf(attendance.copy(sourceKind = type.wireName)))
            assertTrue(DocumentModelP6BridgeV2.adaptLiveDiagnostic(model).table.provenance.requiresDraftWatermark)
            assertThrows(IllegalArgumentException::class.java) { render(type, listOf(attendance)) }
        }
    }

    @Test fun recordedP2CountsUseClosedSessionsAndKeepUnknownObligationsOutOfAbsence() {
        val row = attendance.copy(sessionId = "one", closedAttendance = "late")
        val conflict = recitation.copy(sessionId = "two", recordId = "r2")
        val model = render(ReportTypeV2.SUMMARY_ANALYTIC, listOf(
            row, row.copy(sessionId = "two", sessionDate = conflict.sessionDate, closedAttendance = "absent"),
            conflict, attendance.copy(sessionId = "open"),
        ))
        val counts = com.mohammedsamir.halaqati.data.report.recordedCounts(listOf(row, row.copy(sessionId = "two", sessionDate = conflict.sessionDate, closedAttendance = "absent"), conflict, attendance))
        assertEquals(com.mohammedsamir.halaqati.data.report.RecordedCounts(1, 1, 2), counts)
        assertTrue(model.contains("closed-attended"))
        assertTrue(model.contains("closed-conflicts"))
        assertFalse(model.contains("expectedAttendanceRate"))
        assertFalse(render(ReportTypeV2.ATTENDANCE, listOf(attendance)).contains("closed-attended"))
    }

    @Test fun monthlyRangeUsesRealAyahsReverseSurahsAndSelectedColumns(){
        val h=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("new_hifz",114,1,114,6)
        val h2=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("new_hifz",113,1,113,5)
        val s=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("sard",112,1,112,4)
        val rows=listOf(recitation.copy(quranRange=h2),recitation.copy(quranRange=h),recitation.copy(quranRange=s))
        val draft=LiveReportDraft("a","b","2026-01-01","2026-01-31",ReportTypeV2.MONTHLY,100L,rows,"token",UserRole.TEACHER,1L)
        val config=com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(listOf(
            com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.SARD_END,
            com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.HIFZ_START,
            com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.HIFZ_END))
        val model=LivePremiumModelV2.build(draft,"شهري","حلقة",config)
        val plan=DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
        assertEquals(listOf("name","month","sard_end","hifz_start","hifz_end"),plan.table.columns.map{it.id})
        assertTrue(model.contains("سورة الناس، آية 1"))
        assertTrue(model.contains("سورة الفلق، آية 5"))
        assertTrue(model.contains("سورة الإخلاص، آية 4"))
        assertFalse(model.contains("\"id\":\"sard_start\""))
        val missing=LivePremiumModelV2.build(draft.copyForTest(rows+recitation.copy(quranRange=h.copy(endAyah=999))),"شهري","حلقة")
        assertTrue(missing.contains("غير مثبت"))
        assertFalse(missing.contains("آية 999"))
    }
    private fun LiveReportDraft.copyForTest(rows:List<LiveReportRow>)=
        LiveReportDraft(accountId,halaqaId,from,to,type,readAtMillis,rows,binding,role,mutationEpoch,studentId)

    @Test fun explicitSelectionMatchingDefaultsIsNotReplacedByPreset() {
        val old="reverse|"+MonthlyColumnV2.defaults.joinToString(","){it.name}
        val defaults=MonthlyColumnsV2.decode(old)
        assertFalse(defaults.explicit)
        assertTrue("rate" in defaults.trackFields("general_hifz"))
        val explicit=defaults.copy(explicit=true)
        assertEquals(MonthlyColumnV2.defaults.map{it.name.lowercase()}, explicit.trackFields("general_hifz"))
        assertEquals(listOf("attendance","recitations","incomplete"),explicit.trackFields("tathbit"))
        val custom=explicit.copy(tableColumns=mapOf("emerald-tathbit" to listOf("tathbit_end","mistakes")),
            order=ReportRowOrder.CATEGORY,hiddenSections=setOf("period-counts"),hiddenKpis=setOf("attended"),
            includeDetails=true,templates=mapOf("قالب | : ; +" to explicit.encode()))
        assertEquals(custom,MonthlyColumnsV2.decode(custom.encode()))
        assertEquals(listOf("tathbit_end","mistakes"),custom.trackFields("tathbit"))
        assertEquals(explicit.trackFields("general_hifz"),custom.trackFields("general_hifz"))
        assertTrue(runCatching { custom.copy(tableColumns=mapOf("records" to listOf("detail","detail"))) }.isFailure)
    }

    @Test fun columnPreferencesRoundTripAndRecoverMalformedValues(){
        val config=com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(
            listOf(com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.SARD_END,
                com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.HIFZ_START),false)
        assertEquals(config,com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2.decode(config.encode()))
        for(raw in listOf(null,"unknown|BAD","reverse|HIFZ_START,HIFZ_START","forward|")){
            assertEquals(com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(),
                com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2.decode(raw))
        }
    }

    @Test fun optionalMonthlyMetricsAreTypedAndDoNotInventMissingPointsOrQuality(){
        val range=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2("new_hifz",114,1,114,6,
            pages="2.5",mistakes="2",prompts="1",points="12.5",quality="90",evaluation="good",scoringVersion="v4")
        val rows=listOf(recitation.copy(quranRange=range),recitation.copy(quranRange=range.copy(pages="0.5",quality="30",points=null)),
            attendance.copy(sessionDate=recitation.sessionDate,recordedAttendance="present"))
        val columns=listOf("HIFZ_PAGES","HIFZ_QUALITY","POINTS","PRESENT","ABSENT").map{com.mohammedsamir.halaqati.data.report.MonthlyColumnV2.valueOf(it)}
        val draft=LiveReportDraft("a","b","2026-01-01","2026-01-31",ReportTypeV2.MONTHLY,100L,rows,"token",UserRole.TEACHER,1L)
        val config=com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(columns)
        val values=com.mohammedsamir.halaqati.data.report.monthlyRangesV2(rows,config).single().metrics
        assertEquals("3",values[columns[0]])
        assertEquals("80",values[columns[1]])
        assertNull(values[columns[2]])
        assertEquals("1",values[columns[3]])
        assertEquals("0",values[columns[4]])
        val model=LivePremiumModelV2.build(draft,"شهري","حلقة",config)
        val plan=DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
        assertEquals(listOf("name","month","hifz_pages","hifz_quality","points","present","absent"),plan.table.columns.map{it.id})
    }
    @Test fun emeraldMatrixSplitsSevenDatesAndRepeatsIdentity() {
        val rows = (1..8).map { day ->
            attendance.copy(sessionDate = "2026-01-" + day.toString().padStart(2, '0'),
                recordId = "a-$day", recordedAttendance = "absent")
        }
        val model = render(ReportTypeV2.RECITATION_MATRIX, rows)
        val plan = DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
        assertEquals(listOf("records", "records-window-1"), plan.tableIds)
        assertEquals(listOf("number", "name") + (0..6).map { "day-$it" }, plan.table.columns.map { it.id })
        assertTrue(model.contains("غائب"))
        assertFalse(model.contains("private-student"))
    }

    @Test fun emeraldCalendarDoesNotInventNoSessionOrAbsence() {
        val model = render(ReportTypeV2.INDIVIDUAL,
            listOf(attendance.copy(recordedAttendance = "present"), recitation),
            attendance.studentId)
        assertTrue(model.contains("student-calendar-0"))
        assertTrue(model.contains("student-calendar-1"))
        assertTrue(model.contains("لا سجل مرئي"))
        assertFalse(model.contains("لا توجد جلسة"))
        assertFalse(model.contains("private-student"))
    }

    @Test fun emeraldComprehensiveSeparatesTracksIncludesNoRecitationAndPreservesSourceTables() {
        val students=(1..44).map { n -> com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("s$n","طالب اختبار "+n.toString().padStart(2,'0'),if(n>41)"tathbit" else "general_hifz","الرواد") }
        val dates=(1..27).map{"2026-11-"+it.toString().padStart(2,'0')}
        val scope=com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(students,dates,dates.map{"session-$it"})
        val records=students.flatMap{s->
            dates.take(25).mapIndexed{i,d->LiveReportRow(s.id,s.name,d,"حاضر","a-${s.id}-$i","session-$d","attendance",recordedAttendance="present")}
        }+students.take(42).flatMap{s->
            dates.take(14).mapIndexed{i,d->LiveReportRow(s.id,s.name,d,"تسميع","r-${s.id}-$i","session-$d","recitation",
                quranRange=com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2(if(s.track=="tathbit")"tathbit" else "new_hifz",114,1,114,6,pages="1",mistakes="0"))}
        }
        val draft=LiveReportDraft("account","circle","2026-11-01","2026-11-30",ReportTypeV2.SUMMARY_COMPACT,123L,records,"token",UserRole.TEACHER,1L,emeraldScope=scope)
        val model=LivePremiumModelV2.build(draft,"التقرير الشامل","حلقة اختبار")
        val plan=DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
        assertTrue(plan.tableIds.containsAll(listOf("recorded-attendance","recorded-recitation","emerald-general_hifz","emerald-tathbit","emerald-no-recitation")))
        assertTrue(model.contains("emerald-overview")&&model.contains("emerald-final"))
        assertTrue(model.contains("طالب اختبار 44"))
        val config=MonthlyColumnsV2(tableColumns=mapOf("emerald-tathbit" to listOf("mistakes","tathbit_end")),
            order=ReportRowOrder.NAME_DESC)
        val edited=LivePremiumModelV2.build(draft,"التقرير الشامل","حلقة اختبار",config)
        DocumentModelP6BridgeV2.adaptLiveDiagnostic(edited)
        val sections=(MinimalJsonParser(edited).parse() as Map<*,*>)["sections"] as List<*>
        val fixed=sections.filterIsInstance<Map<*,*>>().single { it["id"]=="emerald-tathbit" }
        val ids=(fixed["columns"] as List<*>).map { (it as Map<*,*>)["id"] }
        assertEquals(listOf("number","name","category","mistakes","tathbit_end"),ids)
        val projected=(fixed["rows"] as List<*>).map { (it as Map<*,*>)["cells"] as Map<*,*> }
        assertTrue(projected.all { it.keys==ids.toSet() })
        assertEquals(listOf("1","2","3"),projected.map { (it["number"] as Map<*,*>)["value"].toString() })
        assertEquals("طالب اختبار 44",(projected.first()["name"] as Map<*,*>)["value"])
        assertFalse(model.contains("session-2026"))
        assertTrue(model.contains("family-v43"))
        for(format in listOf(ExportFormatV2.XLSX,ExportFormatV2.DOCX)){
            val output=LiveDiagnosticOfficeExportV2.render(model,format)
            assertTrue(output.manifest.includesAllRows&&output.manifest.draftWatermarked)
        }
    }

    @Test fun emeraldKeepsHistoricalRecordsSeparateFromActiveRoster() {
        val scope=com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(
            listOf(com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("active","طالب نشط","general_hifz",null)),
            listOf("2026-11-01"),listOf("session"))
        val records=listOf(LiveReportRow("former","طالب سابق","2026-11-01","حاضر","a","session","attendance",recordedAttendance="present"))
        val draft=LiveReportDraft("account","circle","2026-11-01","2026-11-30",ReportTypeV2.SUMMARY_COMPACT,123L,records,"token",UserRole.TEACHER,1L,emeraldScope=scope)
        val model=LivePremiumModelV2.build(draft,"التقرير","حلقة اختبار")
        val adapted=DocumentModelP6BridgeV2.adaptLiveDiagnostic(model)
        assertTrue("emerald-historical-records" in adapted.tableIds)
        assertTrue(model.contains("طالب سابق"))
    }

    @Test fun emeraldScopedFamiliesKeepMissingArchiveAndMissingAttendanceDistinct() {
        val students=listOf(
            com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("s1","طالب 1","general_hifz","الرواد"),
            com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent("s2","طالب 2","tathbit",null))
        val scope=com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(students,listOf("2026-11-01","2026-11-03"),listOf("session1","session3"),mapOf("2026-11-03" to "lesson"))
        val a=LiveReportRow("s1","طالب 1","2026-11-01","غائب","a1","session1","attendance",recordedAttendance="absent")
        fun draft(type:ReportTypeV2,rows:List<LiveReportRow>,student:String?=null)=LiveReportDraft("a","b","2026-11-01","2026-11-30",type,123L,rows,"token",UserRole.TEACHER,1L,student,emeraldScope=scope)
        val matrix=LivePremiumModelV2.build(draft(ReportTypeV2.RECITATION_MATRIX,listOf(a)),"تسميع","حلقة")
        assertTrue(matrix.contains("emerald-matrix-general_hifz-0")&&matrix.contains("emerald-matrix-tathbit-0")&&matrix.contains("تربوية"))
        assertTrue(matrix.contains("طالب 2")&&matrix.contains("غائب"))
        assertTrue(DocumentModelP6BridgeV2.adaptLiveDiagnostic(matrix).tableIds.contains("emerald-appendix-attendance"))
        val archive=com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive("s1","2026-11-01","hifz","خطة", "20","25","30","15")
        val plan=LiveReportDraft("a","b","2026-11-01","2026-11-30",ReportTypeV2.PLANS,123L,emptyList(),"token",UserRole.TEACHER,1L,emeraldScope=scope,emeraldPlans=listOf(archive))
        val p=LivePremiumModelV2.build(plan,"خطط","حلقة")
        assertTrue(p.contains("125")&&p.contains("لا يوجد قياس أرشيفي"))
        assertTrue(DocumentModelP6BridgeV2.adaptLiveDiagnostic(p).tableIds.containsAll(listOf("emerald-plan-general_hifz","emerald-plan-tathbit")))
        val behavior=a.copy(sourceKind="record",behaviorState="excellent",teacherNote="ملاحظة مسجلة")
        val edu=LivePremiumModelV2.build(draft(ReportTypeV2.BEHAVIOR_GROUP,listOf(behavior)),"تربوي","حلقة")
        assertTrue(edu.contains("emerald-behavior-excellent")&&edu.contains("ملاحظة مسجلة"))
        assertTrue(DocumentModelP6BridgeV2.adaptLiveDiagnostic(edu).tableIds.contains("emerald-education-summary"))
        val badge=com.mohammedsamir.halaqati.data.report.EmeraldBadge("s1","consistency","استمرارية","2026-11-01")
        val awards=LiveReportDraft("a","b","2026-11-01","2026-11-30",ReportTypeV2.AWARDS,123L,emptyList(),"token",UserRole.TEACHER,1L,emeraldScope=scope,emeraldBadges=listOf(badge))
        val awardModel=LivePremiumModelV2.build(awards,"تكريم","حلقة")
        assertTrue(awardModel.contains("استمرارية")&&awardModel.contains("emerald-badges"))
        assertFalse(DocumentModelP6BridgeV2.adaptLiveDiagnostic(awardModel).official)
    }
}
