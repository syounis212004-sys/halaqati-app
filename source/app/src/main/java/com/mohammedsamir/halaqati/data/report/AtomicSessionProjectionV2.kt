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
    fun value(key:String)=r.fields[key]?:"غير مسجل"
    LiveReportRow(r.student,r.name,r.session.date,
        "النشاط: ${r.activity} · من سورة/آية ${value("startSurah")}/${value("startAyah")} إلى ${value("endSurah")}/${value("endAyah")} · نطاق صفحات: ${value("startPage")}–${value("endPage")} · صفحات: ${value("pages")} · أخطاء: ${value("mistakes")} · تلقين: ${value("prompts")} · الجودة: ${value("quality")}",
        r.id,r.session.id,"recitation",quranRange=RecordedQuranRangeV2(r.activity,
            r.fields["startSurah"]?.toIntOrNull(),r.fields["startAyah"]?.toIntOrNull(),
            r.fields["endSurah"]?.toIntOrNull(),r.fields["endAyah"]?.toIntOrNull(),r.fields["pages"],r.fields["mistakes"],
            r.fields["prompts"],r.fields["points"],r.fields["quality"],r.evaluation,r.scoringVersion))
}
internal fun AtomicSessionSourceV2.Evidence.project(type:ReportTypeV2,guardian:Boolean=false):List<LiveReportRow>{
    require(type in atomicSessionFamilies)
    val a=attendanceRows()
    val r=recitationRows()
    val ar=a.map{v->
        val label=when(v.status){"present"->"حاضر";"absent"->"غائب";"late"->"متأخر";"excused"->"بعذر";else->error("INVALID_ATTENDANCE")}
        LiveReportRow(v.studentId,v.studentName,v.sessionDate,label,v.recordId,v.sessionId,"attendance",v.status.takeIf{v.sessionClosed},recordedAttendance=v.status)
    }
    val br=behavior.map{v->LiveReportRow(v.student,v.name,v.session.date,
        "السلوك المسجل: "+(v.behavior?:"غير مسجل")+" · الدرجة المسجلة: "+(v.score?:"غير مسجل"),v.id,v.session.id,
        if(type==ReportTypeV2.BEHAVIOR_GROUP) "record" else "behavior",behaviorState=v.behavior,behaviorScore=v.score)}
    val points=recitations.map{v->LiveReportRow(v.student,v.name,v.session.date,
        "نقاط التسميع المسجلة: "+(v.fields["points"]?:"غير مسجل")+" · النشاط: "+v.activity+" · لا تشمل النقاط الإضافية غير المنسوبة للحلقة",
        v.id,v.session.id,if(type==ReportTypeV2.INDIVIDUAL)"points" else "record")}
    val rows=when(type){
        ReportTypeV2.RECITATION_MATRIX->buildRecordedMatrix(a,r)
        ReportTypeV2.RECITATION_LOG->r
        ReportTypeV2.ATTENDANCE->ar
        ReportTypeV2.BEHAVIOR_GROUP,ReportTypeV2.BEHAVIOR_INDIVIDUAL->br
        ReportTypeV2.INDIVIDUAL->ar+r+br+points
        ReportTypeV2.GUARDIAN->if(guardian)(ar+r).map{it.copy(sourceKind="guardian",closedAttendance=null)} else ar+r+br
        ReportTypeV2.POINTS->points
        ReportTypeV2.LEADERS->recordedLeaders(points.mapIndexed{i,v->v to requireNotNull(recitations[i].fields["points"]).toBigDecimal()})
        ReportTypeV2.PROGRAM,ReportTypeV2.COURSE_COMPLETION->recitations.map{v->
            LiveReportRow(v.student,v.name,v.session.date,
                "النشاط "+v.activity+" · التقييم "+(v.fields["programScore"]?:"غير مسجل")+" · النقاط "+(v.fields["points"]?:"غير مسجل")+" · لا يثبت إتمام الدورة",
                v.id,v.session.id,type.wireName)
        }+a.map{v->LiveReportRow(v.studentId,v.studentName,v.sessionDate,"الحضور المسجل "+v.status+" · لا يثبت إتمام الدورة",
            "attendance:"+v.recordId,v.sessionId,type.wireName)}
        else->ar+r
    }
    check(rows.size<=ReportStudioReadCount.MAX_REPORT_ROWS)
    return rows
}
