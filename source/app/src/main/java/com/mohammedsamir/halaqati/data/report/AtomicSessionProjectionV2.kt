package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2

internal val atomicSessionFamilies=setOf(ReportTypeV2.SUMMARY_COMPACT,ReportTypeV2.SUMMARY_ANALYTIC,
    ReportTypeV2.WEEKLY,ReportTypeV2.MONTHLY,ReportTypeV2.STUDENT_TREND,
    ReportTypeV2.ATTENDANCE,ReportTypeV2.RECITATION_LOG,ReportTypeV2.RECITATION_MATRIX,
    ReportTypeV2.INDIVIDUAL,ReportTypeV2.BEHAVIOR_INDIVIDUAL,ReportTypeV2.BEHAVIOR_GROUP,
    ReportTypeV2.POINTS,ReportTypeV2.LEADERS,ReportTypeV2.PROGRAM,ReportTypeV2.COURSE_COMPLETION,ReportTypeV2.GUARDIAN)
internal fun atomicFamily(type:ReportTypeV2,guardian:Boolean=false)=when(type){
    ReportTypeV2.GUARDIAN->if(guardian)"guardian" else "guardian_staff"
    ReportTypeV2.INDIVIDUAL->"individual"
    ReportTypeV2.BEHAVIOR_GROUP,ReportTypeV2.BEHAVIOR_INDIVIDUAL->"behavior"
    ReportTypeV2.POINTS,ReportTypeV2.LEADERS->"points"
    ReportTypeV2.PROGRAM,ReportTypeV2.COURSE_COMPLETION->"program"
    else->"session"
}

internal fun AtomicSessionSourceV2.Evidence.attendanceRows()=attendance.map{
    LiveAttendanceRow(it.student,it.name,it.session.date,it.status,it.id,it.session.id,it.session.closed)
}
internal fun AtomicSessionSourceV2.Evidence.recitationRows()=recitations.map{r->
    val q=RecordedQuranRangeV2(r.activity,
            r.fields["startSurah"]?.toIntOrNull(),r.fields["startAyah"]?.toIntOrNull(),
            r.fields["endSurah"]?.toIntOrNull(),r.fields["endAyah"]?.toIntOrNull(),r.fields["pages"],r.fields["mistakes"],
            r.fields["prompts"],r.fields["points"],r.fields["quality"],r.evaluation,r.scoringVersion)
    LiveReportRow(r.student,r.name,r.session.date,
        ReportArabicV2.recitation(q,r.fields["startPage"],r.fields["endPage"]),r.id,r.session.id,"recitation",quranRange=q)
}
internal fun AtomicSessionSourceV2.Evidence.project(type:ReportTypeV2,guardian:Boolean=false):List<LiveReportRow>{
    require(type in atomicSessionFamilies)
    val a=attendanceRows()
    fun recitation()=recitationRows()
    fun attendanceRecords()=a.map{v->
        val label=ReportArabicV2.attendance(v.status)
        LiveReportRow(v.studentId,v.studentName,v.sessionDate,label,v.recordId,v.sessionId,"attendance",v.status.takeIf{v.sessionClosed},recordedAttendance=v.status)
    }
    fun behaviorRecords()=behavior.map{v->LiveReportRow(v.student,v.name,v.session.date,
        ReportArabicV2.behavior(v.behavior,v.score),v.id,v.session.id,
        if(type==ReportTypeV2.BEHAVIOR_GROUP) "record" else "behavior",behaviorState=v.behavior,behaviorScore=v.score)}
    fun pointRecords()=recitations.map{v->LiveReportRow(v.student,v.name,v.session.date,
        ReportArabicV2.points(v.activity,v.fields["points"]),
        v.id,v.session.id,if(type==ReportTypeV2.INDIVIDUAL)"points" else "record")}
    val rows=when(type){
        ReportTypeV2.RECITATION_MATRIX->buildRecordedMatrix(a,recitation())
        ReportTypeV2.RECITATION_LOG->recitation()
        ReportTypeV2.ATTENDANCE->attendanceRecords()
        ReportTypeV2.BEHAVIOR_GROUP,ReportTypeV2.BEHAVIOR_INDIVIDUAL->behaviorRecords()
        ReportTypeV2.INDIVIDUAL->attendanceRecords()+recitation()+behaviorRecords()+pointRecords()
        ReportTypeV2.GUARDIAN->if(guardian)(attendanceRecords()+recitation()).map{it.copy(sourceKind="guardian",closedAttendance=null)} else attendanceRecords()+recitation()+behaviorRecords()
        ReportTypeV2.POINTS->pointRecords()
        ReportTypeV2.LEADERS->recordedLeaders(pointRecords().mapIndexed{i,v->v to requireNotNull(recitations[i].fields["points"]).toBigDecimal()})
        ReportTypeV2.PROGRAM,ReportTypeV2.COURSE_COMPLETION->recitations.map{v->
            LiveReportRow(v.student,v.name,v.session.date,
                ReportArabicV2.program(v.activity,v.fields["programScore"],v.fields["points"]),
                v.id,v.session.id,type.wireName)
        }+a.map{v->LiveReportRow(v.studentId,v.studentName,v.sessionDate,"الحضور المسجل "+ReportArabicV2.attendance(v.status)+" · لا يثبت إتمام الدورة",
            "attendance:"+v.recordId,v.sessionId,type.wireName)}
        else->attendanceRecords()+recitation()
    }
    check(rows.size<=ReportStudioReadCount.MAX_REPORT_ROWS)
    return rows
}
