package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.domain.report.v2.AtomicSessionSourceV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2

internal val atomicSessionFamilies=setOf(ReportTypeV2.SUMMARY_COMPACT,ReportTypeV2.SUMMARY_ANALYTIC,
    ReportTypeV2.WEEKLY,ReportTypeV2.MONTHLY,ReportTypeV2.STUDENT_TREND,
    ReportTypeV2.ATTENDANCE,ReportTypeV2.RECITATION_LOG,ReportTypeV2.RECITATION_MATRIX)

internal fun AtomicSessionSourceV2.Evidence.attendanceRows()=attendance.map{
    LiveAttendanceRow(it.student,it.name,it.session.date,it.status,it.id,it.session.id,it.session.closed)
}
internal fun AtomicSessionSourceV2.Evidence.recitationRows()=recitations.map{r->
    fun value(key:String)=r.fields[key]?:"غير مسجل"
    LiveReportRow(r.student,r.name,r.session.date,
        "النشاط: ${r.activity} · من سورة/آية ${value("startSurah")}/${value("startAyah")} إلى ${value("endSurah")}/${value("endAyah")} · نطاق صفحات: ${value("startPage")}–${value("endPage")} · صفحات: ${value("pages")} · أخطاء: ${value("mistakes")} · تلقين: ${value("prompts")} · الجودة: ${value("quality")}",
        r.id,r.session.id,"recitation",quranRange=RecordedQuranRangeV2(r.activity,
            r.fields["startSurah"]?.toIntOrNull(),r.fields["startAyah"]?.toIntOrNull(),
            r.fields["endSurah"]?.toIntOrNull(),r.fields["endAyah"]?.toIntOrNull()))
}
internal fun AtomicSessionSourceV2.Evidence.project(type:ReportTypeV2):List<LiveReportRow>{
    require(type in atomicSessionFamilies)
    val a=attendanceRows()
    val r=recitationRows()
    val rows=when(type){
        ReportTypeV2.RECITATION_MATRIX->buildRecordedMatrix(a,r)
        ReportTypeV2.RECITATION_LOG->r
        else->a.map{v->
            val label=when(v.status){"present"->"حاضر";"absent"->"غائب";"late"->"متأخر";"excused"->"بعذر";else->error("INVALID_ATTENDANCE")}
            LiveReportRow(v.studentId,v.studentName,v.sessionDate,label,v.recordId,v.sessionId,"attendance",v.status.takeIf{v.sessionClosed})
        }+if(type==ReportTypeV2.ATTENDANCE)emptyList()else r
    }
    check(rows.size<ReportStudioReadCount.REQUEST_LIMIT)
    return rows
}
