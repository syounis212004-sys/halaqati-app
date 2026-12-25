package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2 as Type
import com.mohammedsamir.halaqati.ui.screens.NativeReportExport.Table
import org.json.JSONArray
import org.json.JSONObject
import java.time.YearMonth

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
private fun JSONObject.day() = getJSONObject("sessions").getString("session_date")
private fun JSONObject.student() = getJSONObject("students").getString("full_name")
private fun JSONObject.value(key: String) = if (isNull(key)) "—" else getString(key)

internal fun studioPeriods(details: List<JSONObject>, monthly: Boolean): Table {
    val grouped = details.groupBy { it.getString("student_id") to it.day().take(if (monthly) 7 else 10) }
    val ordered = grouped.values.sortedBy { it.first().day() }
    val rows = ordered.map { entries ->
        val first = entries.first()
        listOf(first.student(), first.day().take(if (monthly) 7 else 10), entries.size.toString(),
            entries.sumOf { it.optDouble("pages_count", 0.0) }.toString(),
            entries.sumOf { it.optInt("mistakes") }.toString(), entries.sumOf { it.optInt("prompts") }.toString())
    }
    return Table(listOf("الطالب", if (monthly) "الشهر" else "اليوم", "التسميعات", "الصفحات", "الأخطاء", "النقرات"), rows, ordered.map { it.first().getString("student_id") })
}

internal data class StudioRequest(
    val account: String, val type: Type, val circles: Set<String>, val start: String, val end: String,
    val track: String, val session: String, val program: Boolean
) {
    fun load(repo: HalaqatiRepository): Table {
        require(circles.isNotEmpty() && start <= end)
        val reader = ReportStudioLiveReader(repo)
        return reader.checkedRead(account, circles, start, end) {
            val circle = circles.singleOrNull() ?: "all"
            fun details() = repo.reportRecitations(start, end, track, circle, session, scopedHalaqaIds = circles)
                .objects().filter { it.getJSONObject("sessions").getString("halaqa_id") in circles }
            fun summary() = repo.reportSummary(start, end, track, circle, session, scopedHalaqaIds = circles).objects()
            when (type) {
                Type.MONTHLY, Type.STUDENT_TREND -> studioPeriods(details(), type == Type.MONTHLY)
                Type.RECITATION_LOG, Type.INDIVIDUAL -> details().sortedBy { it.day() }.let { records ->
                    NativeReportExport.table(records, true).copy(studentIds = records.map { it.getString("student_id") })
                }
                Type.SUMMARY_ANALYTIC -> {
                    val metrics = details().groupBy { it.getString("student_id") }
                    val rows = summary().map { row ->
                        val records = metrics[row.getString("student_id")].orEmpty()
                        listOf(row.value("student_name"), row.value("present"), row.value("absent"),
                            records.size.toString(), records.sumOf { it.optDouble("pages_count",0.0) }.toString(),
                            records.sumOf { it.optInt("mistakes") }.toString(), row.value("points"))
                    }
                    Table(listOf("الطالب","الحضور","الغياب","التسميعات","الصفحات","الأخطاء","النقاط"), rows)
                }
                Type.BEHAVIOR_GROUP, Type.BEHAVIOR_INDIVIDUAL -> {
                    val notes = repo.reportNotes(start,end,track,circle,session, scopedHalaqaIds = circles).objects()
                        .filter { it.getJSONObject("sessions").getString("halaqa_id") in circles }
                    val ordered = notes.sortedBy { it.day() }
                    Table(listOf("الطالب","التاريخ","السلوك","الدرجة","المشاركة"), ordered.map {
                        listOf(it.student(),it.day(),it.value("behavior"),it.value("behavior_score"),it.value("participation"))
                    }, ordered.map { it.getString("student_id") })
                }
                Type.PLANS -> Table(listOf("الطالب أو الحلقة","بداية الخطة","التفاصيل"), circles.flatMap { id ->
                    val draft = reader.readReport(account,id,start,end,type)
                    check(reader.revalidate(draft))
                    draft.rows.map { listOf(it.studentName,it.sessionDate,it.detail) }
                })
                Type.AWARDS -> {
                    val months = generateSequence(YearMonth.parse(start.take(7))) { it.plusMonths(1) }
                        .takeWhile { it <= YearMonth.parse(end.take(7)) }.toList()
                    val category = if (program) "program" else if (track == "all") "general_hifz" else track
                    val winners = circles.flatMap { id -> months.flatMap { month ->
                        val snapshot = repo.awardV2Snapshot("$month-01",id,category)
                        check(snapshot.optString("halaqa_id") == id && snapshot.optString("track") == category &&
                            snapshot.optString("month").take(7) == month.toString())
                        snapshot.getJSONArray("rows").objects().filter { it.optBoolean("winner") }.map {
                            listOf(it.value("name"),month.toString(),it.value("rank"))
                        }
                    } }
                    Table(listOf("المكرّم","الشهر","المركز"),winners)
                }
                Type.COMPETITION -> {
                    val roster = circles.flatMap { repo.studentsForHalaqa(it, includeInactive = true) }.map { it.id }.toSet()
                    val results = repo.contestV2List().filter {
                        it.optString("run_status") in setOf("finalized","archived") &&
                            it.getString("starts_on") <= end && it.getString("ends_on") >= start
                    }.flatMap { contest ->
                        repo.contestV2Results(contest.getString("id")).filter { it.getString("student_key") in roster }.map {
                            listOf(contest.getString("name"), it.value("name_snapshot"),it.value("rank"),it.value("points"))
                        }
                    }
                    Table(listOf("المسابقة","الطالب","المركز","النقاط"),results)
                }
                Type.COURSE_COMPLETION, Type.PROGRAM -> {
                    require(program)
                    val scores = repo.programRankingRange(start,end,circles).objects()
                    Table(listOf("الطالب","أيام الحضور","التقييمات","الدرجة","النقاط"),scores.map {
                        listOf(it.value("student_name"),it.value("present"),it.value("recitations"),it.value("score"),it.value("points"))
                    })
                }
                Type.LEADERS, Type.POINTS -> NativeReportExport.table(summary().sortedByDescending { it.optDouble("points",0.0) },false,program)
                Type.WEEKLY -> NativeReportExport.weeklyTable(details())
                Type.GUARDIAN, Type.SUMMARY_COMPACT -> NativeReportExport.table(summary(),false,program)
                else -> error("Use native document renderer")
            }
        }
    }
}

internal fun Table.studioHtml(style: NativeReportStyle, subtitle: String): String {
    fun escape(text: String) = android.text.TextUtils.htmlEncode(text)
    val ink = "#%06x".format(style.primaryColor and 0xffffff)
    return buildString {
        append("<html dir='rtl'><meta charset='utf-8'><style>@font-face{font-family:Cairo;src:url('file:///android_asset/documents/cairo.ttf')}body{font: ${14*style.fontScale}px Cairo,sans-serif;color:#17352b;background:white}h2{color:$ink}table{border-collapse:collapse;width:100%}th{background:$ink;color:white}td,th{padding:6px;border:1px solid #ddd;overflow-wrap:anywhere}tr{break-inside:avoid}thead{display:table-header-group}</style><body>")
        append("<h2>${escape(style.title)}</h2><p>${escape(subtitle)}</p><table><thead><tr>")
        headers.forEach { append("<th>${escape(it)}</th>") }
        append("</tr></thead><tbody>")
        rows.forEach { row ->
            append("<tr>")
            row.forEach { append("<td>${escape(it)}</td>") }
            append("</tr>")
        }
        append("</tbody></table><p>${escape(style.footer)}</p><script>window.__HALAQATI_READY__=true</script></body></html>")
    }
}
