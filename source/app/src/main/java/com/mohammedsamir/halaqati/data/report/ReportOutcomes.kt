package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

internal fun JSONObject.reportText(key: String) = (get(key) as String).also { check(it.isNotBlank()) }

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

internal fun recordedLeaders(entries: List<Pair<LiveReportRow, java.math.BigDecimal>>): List<LiveReportRow> {
    val totals = entries.groupBy { it.first.studentId }.values.map { group ->
        val latest = group.maxBy { it.first.sessionDate }.first
        check(group.all { it.first.studentName == latest.studentName })
        latest to group.sumOf { it.second }
    }.sortedWith(compareByDescending<Pair<LiveReportRow, java.math.BigDecimal>> { it.second }.thenBy { it.first.studentId })
    val ranks = recordedRanks(totals.map { it.second })
    return totals.mapIndexed { index, (row, total) ->
        row.copy(detail = "ترتيب الحلقة حسب نقاط التسميع المسجلة فقط · المركز ${ranks[index]} · النقاط ${total.stripTrailingZeros().toPlainString()} · التاريخ لآخر سجل",
            recordId = "leaders:${row.studentId}", sessionId = "", sourceKind = ReportTypeV2.LEADERS.wireName)
    }
}

internal fun awardRows(
    circle: String, start: LocalDate, end: LocalDate, tracks: List<String>,
    snapshot: (String, String) -> JSONObject,
): List<LiveReportRow> = buildList {
    val first = YearMonth.from(start)
    val last = YearMonth.from(end)
    require(last <= first.plusMonths(11))
    val seen = mutableSetOf<String>()
    for (month in generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }) {
        for (track in tracks) {
            val date = month.atDay(1).toString()
            val result = snapshot(date, track)
            check(result.reportText("halaqa_id") == circle && result.reportText("track") == track &&
                result.reportText("month") == date)
            if (result.reportText("status") != "approved") continue
            val run = result.getLong("run_id")
            for (row in result.getJSONArray("rows").objects()) {
                if (!(row.get("winner") as Boolean)) continue
                val id = row.reportText("student_id")
                val key = "$run:$id"
                check(seen.add(key))
                val rank = row.getInt("rank").also { check(it > 0) }
                add(LiveReportRow(studentId = id, studentName = row.reportText("name"),
                    sessionDate = maxOf(start, month.atDay(1)).toString(),
                    detail = "تكريم معتمد لشهر $month · المسار ${ReportArabicV2.track(track)} · المركز $rank",
                    recordId = key, sourceKind = ReportTypeV2.AWARDS.wireName))
                check(size < ReportStudioReadCount.REQUEST_LIMIT)
            }
        }
    }
}

internal fun competitionRows(
    circle: String, start: LocalDate, end: LocalDate, students: JSONArray, contests: JSONArray,
    results: (String) -> List<JSONObject>,
): List<LiveReportRow> = buildList {
    // The list RPC caps at 100 without a cursor. Refuse an ambiguous final page.
    check(contests.length() < 100)
    val roster = students.objects().map {
        check(it.reportText("halaqa_id") == circle && it.reportText("status") in setOf("active", "inactive", "suspended", "withdrawn"))
        it.reportText("id")
    }.toSet()
    val seen = mutableSetOf<String>()
    for (contest in contests.objects()) {
        if (contest.reportText("run_status") !in setOf("finalized", "archived")) continue
        val from = LocalDate.parse(contest.reportText("starts_on"))
        val to = LocalDate.parse(contest.reportText("ends_on"))
        check(to >= from)
        if (from > end || to < start) continue
        val contestId = contest.reportText("id")
        check(seen.add(contestId))
        for (row in results(contestId)) {
            val id = row.reportText("student_key")
            if (id !in roster) continue
            val rank = if (row.isNull("rank")) "غير مصنف" else row.getInt("rank").toString()
            val points = row.get("points") as Number
            add(LiveReportRow(studentId = id, studentName = row.reportText("name_snapshot"),
                sessionDate = minOf(to, end).toString(),
                detail = "${contest.reportText("name")} ($from – $to) · المركز العام $rank · النقاط ${ReportArabicV2.number(points.toString())} · طلاب الحلقة الأساسية المرئيون ضمن الصلاحيات الحالية",
                recordId = "$contestId:$id", sourceKind = ReportTypeV2.COMPETITION.wireName))
            check(size < ReportStudioReadCount.REQUEST_LIMIT)
        }
    }
}
