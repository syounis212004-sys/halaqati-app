package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.plans.HifzSpanRules
import com.mohammedsamir.halaqati.plans.PlanRangeRebaseRules
import java.time.YearMonth

/** Structured recorded endpoints; never parse translated display text or infer ayahs from pages. */
data class RecordedQuranRangeV2(
    val activity:String,val startSurah:Int?,val startAyah:Int?,val endSurah:Int?,val endAyah:Int?,
) {
    private fun location(s:Int?,a:Int?):QuranLocation? =
        if(s!=null&&a!=null&&s in 1..114&&a in 1..QuranMetadata.maxAyah(s)) QuranLocation(s,a) else null
    val start get()=location(startSurah,startAyah)
    val end get()=location(endSurah,endAyah)
}

internal enum class MonthlyColumnV2(val label:String) {
    HIFZ_START("بداية الحفظ"), HIFZ_END("نهاية الحفظ"),
    SARD_START("بداية السرد"), SARD_END("نهاية السرد"),
    ATTENDANCE("سجلات الحضور"), RECITATIONS("سجلات التسميع"),
    INCOMPLETE("سجلات دون حدود مكتملة");
}
internal data class MonthlyColumnsV2(
    val columns:List<MonthlyColumnV2> = MonthlyColumnV2.entries.toList(),
    val reverseSurahs:Boolean=true,
) {
    init {require(columns.isNotEmpty()&&columns.distinct().size==columns.size)}
    fun encode():String=(if(reverseSurahs)"reverse" else "forward")+"|"+columns.joinToString(","){it.name}
    companion object {
        fun decode(raw:String?):MonthlyColumnsV2 = runCatching {
            val parts=requireNotNull(raw).split('|')
            require(parts.size==2&&parts[0] in setOf("reverse","forward"))
            MonthlyColumnsV2(parts[1].split(',').map{MonthlyColumnV2.valueOf(it)},parts[0]=="reverse")
        }.getOrDefault(MonthlyColumnsV2())
    }
}
internal val monthlyRangeFamilies=setOf(com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.MONTHLY,
    com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.SUMMARY_COMPACT,
    com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.SUMMARY_ANALYTIC)

internal data class MonthlyRangeRowV2(val name:String,val month:String,val hifzStart:QuranLocation?,
    val hifzEnd:QuranLocation?,val sardStart:QuranLocation?,val sardEnd:QuranLocation?,
    val attendance:Int,val recitations:Int,val incomplete:Int)

internal fun monthlyRangesV2(rows:List<LiveReportRow>,config:MonthlyColumnsV2):List<MonthlyRangeRowV2> {
    val route=if(config.reverseSurahs)HifzSpanRules.DEFAULT_ROUTE else "forward"
    fun pos(loc:QuranLocation)=PlanRangeRebaseRules.position(loc,route)
    fun range(entries:List<RecordedQuranRangeV2>):Pair<QuranLocation?,QuranLocation?> {
        // Use the same route extrema as HifzSpanRules, but do not claim a complete
        // span when a record has missing/invalid or reversed endpoints.
        if(entries.any{it.start==null||it.end==null||pos(it.start!!)>pos(it.end!!)})return null to null
        return entries.mapNotNull{it.start}.minByOrNull(::pos) to entries.mapNotNull{it.end}.maxByOrNull(::pos)
    }
    return rows.filter{it.studentId.isNotBlank()&&it.sourceKind in setOf("attendance","recitation")}
        .groupBy{it.studentId to YearMonth.from(java.time.LocalDate.parse(it.sessionDate)).toString()}
        .map{(key,records)->
            val name=records.first().studentName
            require(records.all{it.studentName==name})
            val rec=records.filter{it.sourceKind=="recitation"}
            val unknown=rec.count{it.quranRange==null}
            val spans=rec.mapNotNull{it.quranRange}
            val h=if(unknown>0)null to null else range(spans.filter{it.activity=="new_hifz"})
            val s=if(unknown>0)null to null else range(spans.filter{it.activity=="sard"})
            MonthlyRangeRowV2(name,key.second,h.first,h.second,s.first,s.second,
                records.count{it.sourceKind=="attendance"},rec.size,unknown+spans.count{
                    it.activity in setOf("new_hifz","sard")&&(it.start==null||it.end==null||pos(it.start!!)>pos(it.end!!))
                })
        }.sortedWith(compareBy<MonthlyRangeRowV2>{it.month}.thenBy{it.name})
}
