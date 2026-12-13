package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.plans.HifzSpanRules
import com.mohammedsamir.halaqati.plans.PlanRangeRebaseRules
import java.time.YearMonth

/** Structured recorded endpoints; never parse translated display text or infer ayahs from pages. */
data class RecordedQuranRangeV2(
    val activity:String,val startSurah:Int?,val startAyah:Int?,val endSurah:Int?,val endAyah:Int?,
    val pages:String?=null,val mistakes:String?=null,val prompts:String?=null,val points:String?=null,
    val quality:String?=null,val evaluation:String?=null,val scoringVersion:String?=null,
) {
    private fun location(s:Int?,a:Int?):QuranLocation? =
        if(s!=null&&a!=null&&s in 1..114&&a in 1..QuranMetadata.maxAyah(s)) QuranLocation(s,a) else null
    val start get()=location(startSurah,startAyah)
    val end get()=location(endSurah,endAyah)
}

internal enum class MonthlyColumnV2(val label:String,val cellKind:String="text") {
    HIFZ_START("بداية الحفظ"), HIFZ_END("نهاية الحفظ"),
    SARD_START("بداية السرد"), SARD_END("نهاية السرد"),
    ATTENDANCE("سجلات الحضور","integer"), RECITATIONS("سجلات التسميع","integer"),
    INCOMPLETE("سجلات دون حدود مكتملة","integer"),
    HIFZ_PAGES("صفحات الحفظ المسجلة","decimal"), SARD_PAGES("صفحات السرد المسجلة","decimal"),
    REVIEW_PAGES("صفحات المراجعة المسجلة","decimal"), TATHBIT_PAGES("صفحات التثبيت المسجلة","decimal"),
    TILAWAH_PAGES("صفحات التلاوة المسجلة","decimal"), TEST_PAGES("صفحات الاختبار المسجلة","decimal"),
    TOTAL_PAGES("إجمالي الصفحات المسجلة","decimal"), MISTAKES("الأخطاء المسجلة","decimal"),
    PROMPTS("التلقين المسجل","decimal"), POINTS("نقاط التسميع المسجلة","decimal"),
    PRESENT("الحضور المسجل","integer"), ABSENT("الغياب المسجل","integer"),
    LATE("التأخر المسجل","integer"), EXCUSED("الغياب بعذر المسجل","integer"),
    HIFZ_QUALITY("جودة الحفظ الموزونة %","decimal"), SARD_QUALITY("جودة السرد الموزونة %","decimal");
    companion object { val defaults=entries.take(7) }
}
internal data class MonthlyColumnsV2(
    val columns:List<MonthlyColumnV2> = MonthlyColumnV2.defaults,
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
    val attendance:Int,val recitations:Int,val incomplete:Int,val metrics:Map<MonthlyColumnV2,String?>)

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
            val attendanceRows=records.filter{it.sourceKind=="attendance"}
            val metrics=mutableMapOf<MonthlyColumnV2,String?>()
            fun decimal(raw:String?):java.math.BigDecimal?=raw?.toBigDecimalOrNull()?.takeIf{it.precision()<=40&&it.scale()<=20}
            fun sum(group:List<RecordedQuranRangeV2>,field:(RecordedQuranRangeV2)->String?,nonnegative:Boolean=true):String? {
                if(unknown>0||group.isEmpty())return null
                val values=group.map{decimal(field(it))}
                if(values.any{it==null||nonnegative&&it.signum()<0})return null
                return com.mohammedsamir.halaqati.domain.report.v2.analytics.ReportAnalyticsV2.formatCanonical(values.filterNotNull().fold(java.math.BigDecimal.ZERO){a,b->a.add(b)})
            }
            val groups=mapOf(MonthlyColumnV2.HIFZ_PAGES to setOf("new_hifz"),MonthlyColumnV2.SARD_PAGES to setOf("sard"),
                MonthlyColumnV2.REVIEW_PAGES to setOf("review_near","review_far"),MonthlyColumnV2.TATHBIT_PAGES to setOf("tathbit"),
                MonthlyColumnV2.TILAWAH_PAGES to setOf("tilawah"),MonthlyColumnV2.TEST_PAGES to setOf("test"))
            for((column,activities) in groups)metrics[column]=sum(spans.filter{it.activity in activities},{it.pages})
            metrics[MonthlyColumnV2.TOTAL_PAGES]=sum(spans,{it.pages})
            metrics[MonthlyColumnV2.MISTAKES]=sum(spans,{it.mistakes})
            metrics[MonthlyColumnV2.PROMPTS]=sum(spans,{it.prompts})
            metrics[MonthlyColumnV2.POINTS]=sum(spans,{it.points},false)
            for((column,status) in mapOf(MonthlyColumnV2.PRESENT to "present",MonthlyColumnV2.ABSENT to "absent",
                MonthlyColumnV2.LATE to "late",MonthlyColumnV2.EXCUSED to "excused")){
                metrics[column]=if(attendanceRows.any{it.recordedAttendance==null})null else attendanceRows.count{it.recordedAttendance==status}.toString()
            }
            fun quality(activity:String):String? {
                if(unknown>0)return null
                val group=spans.filter{it.activity==activity}
                if(group.isEmpty()||group.map{it.scoringVersion}.distinct().size!=1||group.first().scoringVersion.isNullOrBlank())return null
                val observations=group.map{r->
                    val weight=decimal(r.pages)?.takeIf{it.signum()>=0}?:return null
                    val score=if(r.evaluation in setOf("excellent","very_good","good","repeat"))decimal(r.quality) else null
                    if(score!=null&&(score.signum()<0||score>java.math.BigDecimal(100)))return null
                    com.mohammedsamir.halaqati.domain.report.v2.analytics.QualityObservationV2(
                        weight.toPlainString(),score?.toPlainString())
                }
                return com.mohammedsamir.halaqati.domain.report.v2.analytics.ReportAnalyticsV2.computeWeightedQuality(observations).value
            }
            metrics[MonthlyColumnV2.HIFZ_QUALITY]=quality("new_hifz")
            metrics[MonthlyColumnV2.SARD_QUALITY]=quality("sard")
            MonthlyRangeRowV2(name,key.second,h.first,h.second,s.first,s.second,
                attendanceRows.size,rec.size,unknown+spans.count{
                    it.activity in setOf("new_hifz","sard")&&(it.start==null||it.end==null||pos(it.start!!)>pos(it.end!!))
                },metrics.toMap())
        }.sortedWith(compareBy<MonthlyRangeRowV2>{it.month}.thenBy{it.name})
}
