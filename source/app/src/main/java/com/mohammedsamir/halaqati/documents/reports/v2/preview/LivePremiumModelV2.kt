package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.data.report.ReportArabicV2
import com.mohammedsamir.halaqati.data.report.ReportRowOrder
import com.mohammedsamir.halaqati.data.report.MonthlyColumnV2
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.data.report.monthlyRangeFamilies
import com.mohammedsamir.halaqati.data.report.monthlyRangesV2
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.data.report.liveEvidenceFamilies
import com.mohammedsamir.halaqati.data.report.studentEvidenceFamilies
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.IsoFields

/** Diagnostic DocumentModel for actual RLS-visible records. Never a ReportSnapshot, export
 * receipt, official metric or proof of historical roster. No account token/ID enters the DOM. */
internal object LivePremiumModelV2 {
    const val WATERMARK = "مسودة سجلات مباشرة — غير معتمدة رسميًا"

    /** Created only by the canonical builder; not a permission receipt. Never serialized. */
    internal class Verified private constructor(val model:String,private val draft:LiveReportDraft,
        private val title:String,private val scope:String,private val columnsKey:String) {
        fun matches(candidate:LiveReportDraft,title:String,scope:String,columns:MonthlyColumnsV2,model:String):Boolean =
            draft===candidate && this.title==title && this.scope==scope &&
                columnsKey==columns.encode() && this.model==model
        companion object {
            fun create(draft:LiveReportDraft,title:String,scope:String,columns:MonthlyColumnsV2):Verified {
                val key=columns.encode()
                val model=LivePremiumModelV2.build(draft,title,scope,columns)
                check(key==columns.encode())
                return Verified(model,draft,title,scope,key)
            }
        }
    }
    private fun text(s: String): Map<String, Any?> {
        require(s.length <= 4000) { "TEXT_TOO_LONG" }
        return mapOf("kind" to "text", "value" to s)
    }
    private fun integer(n: Int) = mapOf("kind" to "integer", "value" to n)
    private fun column(id: String, label: String, context: Boolean = false) = mapOf(
        "id" to id, "label" to label, "kind" to "text", "unit" to null,
        "requiredContext" to context, "repeatOnHorizontalSplit" to context
    )
    internal val recitationFields=mapOf("activity" to "النشاط","start" to "بداية التسميع","end" to "نهاية التسميع",
        "pages" to "الصفحات","mistakes" to "الأخطاء","prompts" to "التلقين","evaluation" to "التقييم","points" to "النقاط")
    private val numericFields=setOf("pages","mistakes","prompts","points")

    private fun recitationCell(id:String,row:LiveReportRow):Map<String,Any?> {
        val missing=mapOf("kind" to "missing","reason" to "غير مسجل")
        val q=row.quranRange ?: return missing
        return when(id) {
            "activity" -> text(ReportArabicV2.activity(q.activity))
            "evaluation" -> q.evaluation?.let { text(ReportArabicV2.evaluation(it)) } ?: missing
            "start","end" -> (if(id=="start") q.start else q.end)?.let {
                text(com.mohammedsamir.halaqati.quran.QuranMetadata.surahName(it.surah)+" "+it.ayah)
            } ?: missing
            else -> {
                val raw=when(id) { "pages" -> q.pages; "mistakes" -> q.mistakes; "prompts" -> q.prompts; "points" -> q.points; else -> null }
                val n=raw?.toBigDecimalOrNull()?.takeIf { it.precision()<=40 && it.scale() in -20..20 } ?: return missing
                val v=n.stripTrailingZeros().toPlainString()
                mapOf("kind" to "decimal","value" to v,"display" to v,"unit" to null)
            }
        }
    }

    private fun table(id:String,title:String,rows:List<LiveReportRow>,nameLabel:String="الطالب",
                      dateLabel:String="تاريخ الجلسة",recitationSelection:List<String>?=null, chronological:Boolean=true):Map<String,Any?> {
        // Derive optional cells from recorded fields only. Do not parse the human-readable detail.
        // Sort records before the stable user-selected name/category ordering. Keep ranking tables intact.
        val ordered = if (!chronological) rows else rows.sortedWith(compareBy<LiveReportRow> { it.sessionDate }
            .thenBy { it.recordedAt })
        val extra=recitationSelection.orEmpty().filter { it in recitationFields }
        val columns=listOf(column("name",nameLabel,true),column("date",dateLabel,true),column("detail","التفاصيل"))+
            extra.map { column(it,recitationFields.getValue(it))+("kind" to if(it in numericFields) "decimal" else "text") }
        return mapOf("kind" to "table","id" to id,"title" to title,"columns" to columns,
            "rows" to ordered.mapIndexed { i,row ->
                val cells=linkedMapOf("name" to text(row.studentName),"date" to text(row.sessionDate),"detail" to text(row.detail))
                extra.forEach { cells[it]=recitationCell(it,row) }
                mapOf("id" to "$id-$i","cells" to cells)
            })
    }

    // Presentation only: actual records stay in the reader. No missing record is inferred to be absence.
    private fun compactRange(q: com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2): String {
        val start = q.start
        val end = q.end
        val names = com.mohammedsamir.halaqati.quran.QuranMetadata
        if (start == null || end == null) return "حدود غير متاحة"
        return if (start.surah == end.surah)
            names.surahName(start.surah) + " " + start.ayah + "–" + end.ayah
        else names.surahName(start.surah) + " " + start.ayah + "–" + names.surahName(end.surah) + " " + end.ayah
    }

    private fun dayDetails(raw: List<LiveReportRow>): String {
        val rows = raw.flatMap { if (it.matrixEntries.isEmpty()) listOf(it) else it.matrixEntries }
        if (rows.isEmpty()) return "—"
        val states = rows.mapNotNull { it.recordedAttendance }.distinct()
        val status = when {
            states.size > 1 -> "تعارض حضور"
            states.singleOrNull() == "absent" -> "غائب"
            states.singleOrNull() == "present" -> "حاضر"
            states.singleOrNull() == "late" -> "متأخر"
            states.singleOrNull() == "excused" -> "بعذر"
            else -> null
        }
        val typed = rows.filter { it.quranRange != null }
        val ranges = typed.groupBy { it.quranRange!!.activity }.map { (activity, events) ->
            val mark = when (activity) {
                "new_hifz" -> "ح"
                "sard" -> "س"
                "tathbit" -> "ث"
                "review_near" -> "مراجعة قريبة"
                "review_far" -> "مراجعة بعيدة"
                "tilawah" -> "تلاوة"
                "test" -> "اختبار"
                else -> ReportArabicV2.activity(activity)
            }
            val timesKnown = events.all { it.recordedAt != null }
            val sorted = if (timesKnown) events.sortedWith(compareBy<LiveReportRow> { it.recordedAt }.thenBy { it.recordId }) else events
            val complete = sorted.all { it.quranRange?.let { q -> q.start != null && q.end != null } == true }
            if (sorted.size > 1 && timesKnown && complete) {
                val first = sorted.first().quranRange!!
                val last = sorted.last().quranRange!!
                mark + " · " + compactRange(first.copy(endSurah = last.endSurah, endAyah = last.endAyah)) + " (" + sorted.size + " سجلات)"
            } else sorted.joinToString("\n") { mark + " · " + compactRange(it.quranRange!!) }
        }
        val unknown = rows.filter { it.recordedAttendance == null && it.quranRange == null }.map { it.detail }
        val pieces = ranges + unknown
        val attendanceText = status?.takeIf { it != "حاضر" || pieces.isEmpty() } ?: if(states.isEmpty()&&typed.isNotEmpty())"لا سجل حضور" else null
        return (listOfNotNull(attendanceText) + pieces).joinToString("\n").ifBlank { "—" }
    }

    private fun dateLabel(day: LocalDate): String {
        val days = listOf("اثن", "ثلا", "أرب", "خمي", "جمع", "سبت", "أحد")
        return days[day.dayOfWeek.value - 1] + " " + day.dayOfMonth.toString().padStart(2, '0') + "/" + day.monthValue.toString().padStart(2, '0')
    }


    private fun emeraldMatrixTables(draft:LiveReportDraft,config:MonthlyColumnsV2):List<Map<String,Any?>> {
        val scope=requireNotNull(draft.emeraldScope)
        val collator=java.text.Collator.getInstance(java.util.Locale("ar"))
        val roster=scope.students.sortedWith{a,b->collator.compare(a.name,b.name).let{if(it==0)a.id.compareTo(b.id)else it}}
        val days=scope.closedDates.distinct().sorted()
        val byStudent=draft.rows.groupBy{it.studentId}
        val matrix=draft.type==ReportTypeV2.RECITATION_MATRIX
        val out=mutableListOf<Map<String,Any?>>()
        fun col(id:String,label:String,context:Boolean=false,kind:String="text")=column(id,label,context)+("kind" to kind)
        fun att(rows:List<LiveReportRow>)=rows.flatMap{if(it.matrixEntries.isEmpty())listOf(it)else it.matrixEntries}.filter{it.recordedAttendance!=null}
        val allEvents=draft.rows.flatMap{if(it.matrixEntries.isEmpty())listOf(it)else it.matrixEntries}
        val kpi=listOf("الطلاب النشطون" to roster.size,"الجلسات المغلقة" to scope.closedDates.size,
            "سجلات الحضور" to att(draft.rows).size)+if(matrix)listOf("سجلات التسميع" to allEvents.count{it.quranRange!=null})else listOf("الغياب المسجل" to att(draft.rows).count{it.recordedAttendance=="absent"})
        out.add(mapOf("kind" to "kpis","id" to "emerald-matrix-kpis","items" to kpi.mapIndexed{i,p->mapOf("id" to "emerald-matrix-kpi-$i","label" to p.first,"cell" to integer(p.second))}))
        for((track,title) in listOf("general_hifz" to "الحفظ والسرد","tathbit" to "التثبيت","unknown" to "مسار آخر أو غير محدد")){
            val group=roster.withIndex().filter{(_,s)->if(track=="unknown")s.track !in setOf("general_hifz","tathbit")else s.track==track}
            if(group.isEmpty())continue
            if(!matrix){
                val id="emerald-attendance-$track"
                val columns=listOf(col("number","رقم",true,"integer"),col("name","اسم الطالب",true),col("category","الفئة",true),
                    col("present","حاضر",false,"integer"),col("absent","غياب",false,"integer"),col("late","متأخر",false,"integer"),col("excused","بعذر",false,"integer"),col("rate","الحضور %",false,"decimal"))
                out.add(mapOf("kind" to "table","id" to id,"title" to "إجماليات الحضور · "+title,"columns" to columns,
                    "rows" to group.map{(i,student)->
                        val rows=att(byStudent[student.id].orEmpty())
                        fun count(status:String)=rows.count{it.recordedAttendance==status}
                        val rate=if(rows.isEmpty())mapOf("kind" to "missing","reason" to "غير مثبت")else{
                            val p=java.math.BigDecimal(count("present")+count("late")).multiply(java.math.BigDecimal(100)).divide(java.math.BigDecimal(rows.size),2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                            mapOf("kind" to "decimal","value" to p,"display" to p,"unit" to null)
                        }
                        mapOf("id" to "$id-$i","cells" to mapOf("number" to integer(i+1),"name" to text(student.name),"category" to text(student.category?:"غير محددة"),
                            "present" to integer(count("present")),"absent" to integer(count("absent")),"late" to integer(count("late")),"excused" to integer(count("excused")),"rate" to rate))
                    }))
            }
            for((window,dates) in days.chunked(7).withIndex()){
                val id="emerald-matrix-$track-$window"
                val columns=listOf(col("number","رقم",true,"integer"),col("name","اسم الطالب",true),col("category","الفئة",true))+
                    dates.mapIndexed{i,d->col("day-$i",dateLabel(LocalDate.parse(d))+(if(scope.closedKinds[d]?.split(',')?.contains("lesson")==true)" · تربوية"else""))}
                val rows=group.map{(i,student)->
                    val events=byStudent[student.id].orEmpty().groupBy{it.sessionDate}
                    val cells=linkedMapOf<String,Any?>("number" to integer(i+1),"name" to text(student.name),"category" to text(student.category?:"غير محددة"))
                    dates.forEachIndexed{j,d->cells["day-$j"]=text(dayDetails(events[d].orEmpty()))}
                    mapOf("id" to "$id-$i","cells" to cells)
                }
                out.add(mapOf("kind" to "table","id" to id,"title" to (if(matrix)"مصفوفة التسميع · "else"مصفوفة الحضور · ")+title,
                    "columns" to columns,"rows" to rows))
            }
        }
        if(days.isEmpty())out.add(table("emerald-empty","لا توجد جلسات مغلقة مرئية",emptyList()))
        val raw=allEvents.filter{it.quranRange!=null}
        if(matrix){
            val recorded=raw.map{it.studentId}.toSet()
            val missing=roster.withIndex().filter{(_,s)->s.id !in recorded}
            if(missing.isNotEmpty())out.add(mapOf("kind" to "table","id" to "emerald-matrix-no-recitation","title" to "طلاب دون تسميع مسجل",
                "columns" to listOf(col("number","رقم",true,"integer"),col("name","اسم الطالب",true),col("category","الفئة")),
                "rows" to missing.map{(i,s)->mapOf("id" to "emerald-matrix-missing-$i","cells" to mapOf("number" to integer(i+1),"name" to text(s.name),"category" to text(s.category?:"غير محددة")))}))
            out.add(table("emerald-appendix-recitation","ملحق التسميعات الأصلية",raw,recitationSelection=config.tableColumns["emerald-appendix-recitation"]))
        }
        out.add(table("emerald-appendix-attendance","ملحق الحضور المسجل",att(draft.rows)))
        return out
    }

    private fun recordedMatrixTables(draft: LiveReportDraft, config:MonthlyColumnsV2): List<Map<String, Any?>> {
        if(draft.emeraldScope!=null)return emeraldMatrixTables(draft,config)
        val days = draft.rows.map { LocalDate.parse(it.sessionDate) }.distinct().sorted()
        if (days.isEmpty()) return listOf(table("records", "السجلات المتاحة", emptyList()))
        val collator = java.text.Collator.getInstance(java.util.Locale("ar"))
        val groups = draft.rows.groupBy { it.studentId }.entries.sortedWith { a, b ->
            val compare = collator.compare(a.value.first().studentName, b.value.first().studentName)
            if (compare != 0) compare else a.key.compareTo(b.key)
        }
        return days.chunked(7).mapIndexed { window, dates ->
            val id = if (window == 0) "records" else "records-window-" + window
            val cols = listOf(column("number", "رقم", true) + ("kind" to "integer"), column("name", "اسم الطالب", true)) +
                dates.mapIndexed { i, date -> column("day-" + i, dateLabel(date)) }
            val rows = groups.mapIndexed { i, entry ->
                val cells = linkedMapOf<String, Any?>("number" to integer(i + 1), "name" to text(entry.value.first().studentName))
                val byDate = entry.value.groupBy { it.sessionDate }
                dates.forEachIndexed { j, d -> cells["day-" + j] = text(dayDetails(byDate[d.toString()].orEmpty())) }
                mapOf("id" to id + "-row-" + i, "cells" to cells)
            }
            mapOf("kind" to "table", "id" to id, "title" to "مصفوفة السجلات المرصودة · " + dates.first() + " — " + dates.last(),
                "columns" to cols, "rows" to rows)
        }
    }

    private fun individualCalendar(draft: LiveReportDraft): List<Map<String, Any?>> {
        val first = LocalDate.parse(draft.from)
        val last = LocalDate.parse(draft.to)
        val distance = java.time.temporal.ChronoUnit.DAYS.between(first, last)
        // Existing diagnostic read cannot prove an empty session day; mark it unknown, not "no session".
        if (distance !in 0L..366L) return emptyList()
        val byDate = draft.rows.filter { it.sourceKind in setOf("attendance", "recitation") }.groupBy { it.sessionDate }
        val all = (0L..distance).map { first.plusDays(it) }
        return all.groupBy { YearMonth.from(it) }.entries.mapIndexed { monthIndex, (month, dates) ->
            val id = "student-calendar-" + monthIndex
            val headers = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
            val startOffset = dates.first().dayOfWeek.value % 7
            val padded = List<LocalDate?>(startOffset) { null } + dates
            val weeks = padded.chunked(7)
            val rows = weeks.mapIndexed { week, values ->
                val cells = headers.indices.associate { index ->
                    val date = values.getOrNull(index)
                    ("weekday-" + index) to text(if (date == null) "" else
                        date.dayOfMonth.toString() + "\n" + (if(draft.emeraldScope?.closedKinds?.get(date.toString())?.split(',')?.contains("lesson")==true)"جلسة تربوية\n"else"") + dayDetails(byDate[date.toString()].orEmpty()).let {
                            if (it == "—") { if(draft.emeraldScope!=null&&date.toString() !in draft.emeraldScope.closedDates) "لا توجد جلسة مغلقة" else "لا سجل مرئي" } else it
                        })
                }
                mapOf("id" to id + "-week-" + week, "cells" to cells)
            }
            mapOf("kind" to "table", "id" to id, "title" to "تقويم الحضور والتسميع · " + month,
                "columns" to headers.mapIndexed { i, label -> column("weekday-" + i, label) }, "rows" to rows)
        }
    }

    private fun periodCounts(draft: LiveReportDraft): Map<String, Any?> {
        val periods = draft.rows.groupBy { row ->
            val day = LocalDate.parse(row.sessionDate)
            when (draft.type) {
                ReportTypeV2.WEEKLY -> {
                    val week = day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR).toString().padStart(2, '0')
                    "${day.get(IsoFields.WEEK_BASED_YEAR)}-W$week"
                }
                ReportTypeV2.MONTHLY -> YearMonth.from(day).toString()
                else -> day.toString()
            }
        }.toSortedMap()
        return mapOf(
            "kind" to "table", "id" to "period-counts", "title" to "عدد السجلات المرئية حسب الفترة",
            "columns" to listOf(column("period", "الفترة", true),
                column("attendance", "سجلات الحضور") + ("kind" to "integer"),
                column("recitation", "سجلات التسميع") + ("kind" to "integer")),
            "rows" to periods.entries.mapIndexed { i, (period, rows) ->
                mapOf("id" to "period-$i", "cells" to mapOf(
                    "period" to text(period),
                    "attendance" to integer(rows.count { it.sourceKind == "attendance" }),
                    "recitation" to integer(rows.count { it.sourceKind == "recitation" })
                ))
            }
        )
    }

    private fun activityMetrics(rows:List<com.mohammedsamir.halaqati.domain.report.v2.analytics.AtomicActivityMetricV2>):Map<String,Any?> {
        fun metric(m:com.mohammedsamir.halaqati.domain.report.v2.analytics.MetricValueV2?):Map<String,Any?> =
            if(m?.value==null)mapOf("kind" to "missing","reason" to "لا تتوفر عينة قابلة للحساب")
            else mapOf("kind" to "decimal","value" to m.value,"display" to ReportArabicV2.number(m.displayValue?:m.value),"unit" to null)
        fun col(id:String,label:String,kind:String)=column(id,label)+( "kind" to kind )
        return mapOf("kind" to "table","id" to "closed-activity-metrics",
            "title" to "حجم العمل المسجل والجودة في اللقاءات المنتهية حسب النشاط وإصدار التقييم",
            "columns" to listOf(column("activity","النشاط / إصدار التقييم",true),
                col("samples","السجلات","integer"),col("pages","الصفحات المسجلة (تقريبية)","decimal"),
                col("pageSamples","سجلات بصفحات","integer"),col("quality","الجودة الموزونة %","decimal"),
                col("qualitySamples","سجلات مقيمة بوزن موجب","integer")),
            "rows" to rows.mapIndexed{i,r->mapOf("id" to "activity-metric-$i","cells" to mapOf(
                "activity" to text(ReportArabicV2.activity(r.activity)+" / "+ReportArabicV2.version(r.scoringVersion)),
                "samples" to integer(r.observedCount),"pages" to metric(r.workload),
                "pageSamples" to integer(r.pageSampleCount),"quality" to metric(r.quality),
                "qualitySamples" to if(r.quality==null)mapOf("kind" to "missing","reason" to "مقياس غير مثبت")
                    else integer(r.quality.evaluatedCount?.toInt()?:0)
            ))})
    }

    private fun monthlyTable(draft:LiveReportDraft, config:MonthlyColumnsV2):Map<String,Any?> {
        val cols=listOf(column("name","الطالب",true),column("month","الشهر",true))+config.columns.map{c->
            column(c.name.lowercase(),c.label)+("kind" to c.cellKind)
        }
        fun endpoint(loc:com.mohammedsamir.halaqati.quran.QuranLocation?):Map<String,Any?> =
            if(loc==null)mapOf("kind" to "missing","reason" to "غير مثبت")
            else text("سورة "+com.mohammedsamir.halaqati.quran.QuranMetadata.surahName(loc.surah)+"، آية "+loc.ayah)
        val rows=monthlyRangesV2(draft.rows,config).mapIndexed{i,r->
            val cells=linkedMapOf<String,Any?>("name" to text(r.name),"month" to text(r.month))
            config.columns.forEach{c->cells[c.name.lowercase()]=when(c){
                MonthlyColumnV2.HIFZ_START->endpoint(r.hifzStart)
                MonthlyColumnV2.HIFZ_END->endpoint(r.hifzEnd)
                MonthlyColumnV2.SARD_START->endpoint(r.sardStart)
                MonthlyColumnV2.SARD_END->endpoint(r.sardEnd)
                MonthlyColumnV2.TATHBIT_START->endpoint(r.tathbitStart)
                MonthlyColumnV2.TATHBIT_END->endpoint(r.tathbitEnd)
                MonthlyColumnV2.ATTENDANCE->integer(r.attendance)
                MonthlyColumnV2.RECITATIONS->integer(r.recitations)
                MonthlyColumnV2.INCOMPLETE->integer(r.incomplete)
                else->{
                    val v=r.metrics[c]
                    if(v==null)mapOf("kind" to "missing","reason" to "غير مثبت")
                    else if(c.cellKind=="integer")integer(v.toInt())
                    else mapOf("kind" to "decimal","value" to v,"display" to ReportArabicV2.number(com.mohammedsamir.halaqati.domain.report.v2.analytics.ReportAnalyticsV2.formatDisplay(v)),"unit" to null)
                }
            }}
            mapOf("id" to "monthly-range-$i","cells" to cells)
        }
        return mapOf("kind" to "table","id" to "monthly-quran-range","title" to "حدود الحفظ والسرد والتثبيت الشهرية المرصودة",
            "columns" to cols,"rows" to rows)
    }


    /** Dedicated V4.3 visual projection. Only explicitly requested raw exports include unselected records. */
    private fun emeraldComprehensive(draft:LiveReportDraft,config:MonthlyColumnsV2):List<Map<String,Any?>> {
        val scope=draft.emeraldScope?:return emptyList()
        val collator=java.text.Collator.getInstance(java.util.Locale("ar"))
        val roster=scope.students.sortedWith { a,b ->
            val cmp=collator.compare(a.name,b.name)
            if(cmp!=0)cmp else a.id.compareTo(b.id)
        }
        val byStudent=draft.rows.groupBy{it.studentId}
        val missing=mapOf("kind" to "missing","reason" to "غير مثبت")
        fun numeric(n:java.math.BigDecimal)=mapOf("kind" to "decimal","value" to n.stripTrailingZeros().toPlainString(),
            "display" to n.setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(),"unit" to null)
        fun sum(rows:List<LiveReportRow>,field:(com.mohammedsamir.halaqati.data.report.RecordedQuranRangeV2)->String?):Map<String,Any?> {
            val values=rows.map{it.quranRange?.let(field)?.toBigDecimalOrNull()}
            return if(values.any{it==null})missing else numeric(values.filterNotNull().fold(java.math.BigDecimal.ZERO){a,b->a+b})
        }
        fun records(rows:List<LiveReportRow>,activity:String)=rows.filter{it.sourceKind=="recitation"&&it.quranRange?.activity==activity}
        fun endpoint(rows:List<LiveReportRow>,end:Boolean):Map<String,Any?> {
            if(rows.isEmpty())return missing
            val date=if(end)rows.maxOf{it.sessionDate}else rows.minOf{it.sessionDate}
            val boundary=rows.filter{it.sessionDate==date}
            val chosen=if(boundary.size==1)boundary.single() else if(boundary.all{it.recordedAt!=null}) {
                val sorted=boundary.sortedWith(compareBy<LiveReportRow>{it.recordedAt}.thenBy{it.recordId})
                if(end)sorted.last()else sorted.first()
            } else {
                val locations=boundary.map{if(end)it.quranRange?.end else it.quranRange?.start}
                if(locations.distinct().size!=1)return missing
                boundary.first()
            }
            val location=if(end)chosen.quranRange?.end else chosen.quranRange?.start
            return location?.let{text(com.mohammedsamir.halaqati.quran.QuranMetadata.surahName(it.surah)+" "+it.ayah)}?:missing
        }
        fun status(rows:List<LiveReportRow>,state:String)=rows.count{it.sourceKind=="attendance"&&it.recordedAttendance==state}
        fun rate(rows:List<LiveReportRow>):Map<String,Any?> {
            val a=rows.filter{it.sourceKind=="attendance"}
            if(a.isEmpty()||a.any{it.recordedAttendance==null})return missing
            val p=status(a,"present")+status(a,"late")
            return numeric(java.math.BigDecimal(p).multiply(java.math.BigDecimal(100)).divide(java.math.BigDecimal(a.size),2,java.math.RoundingMode.HALF_UP))
        }
        val rec=draft.rows.filter{it.sourceKind=="recitation"}
        val att=draft.rows.filter{it.sourceKind=="attendance"}
        val overview=mapOf("kind" to "kpis","id" to "emerald-overview","items" to listOf(
            "active" to ("الطلاب النشطون" to integer(roster.size)),
            "sessions" to ("الجلسات المغلقة" to integer(scope.closedDates.size)),
            "rate" to ("الحضور المسجل %" to rate(att)),
            "pages" to ("إجمالي الصفحات المسجلة" to sum(rec){it.pages}),
            "hifz" to ("صفحات الحفظ" to sum(records(rec,"new_hifz")){it.pages}),
            "sard" to ("صفحات السرد" to sum(records(rec,"sard")){it.pages}),
            "tathbit" to ("صفحات التثبيت" to sum(records(rec,"tathbit")){it.pages}),
            "absence" to ("الغياب المسجل" to integer(status(att,"absent")))
        ).map{(id,p)->mapOf("id" to "emerald-"+id,"label" to p.first,"cell" to p.second)})
        val sections=mutableListOf<Map<String,Any?>>(overview)
        fun col(id:String,label:String,kind:String="text",required:Boolean=false)=column(id,label,required)+("kind" to kind)
        val labels=mapOf("rate" to "الحضور %","absent" to "غياب","hifz_pages" to "حفظ / ص",
            "sard_pages" to "سرد / ص","tathbit_pages" to "تثبيت / ص","mistakes" to "أخطاء","recitations" to "التسميعات")
        val typed=setOf("rate","hifz_pages","sard_pages","tathbit_pages","total_pages","mistakes")
        val ints=setOf("absent","present","late","excused","attendance","recitations","incomplete")
        val ordered=roster.withIndex().toList()
        for((track,title) in listOf("general_hifz" to "طلاب الحفظ والسرد","tathbit" to "طلاب مسار التثبيت","unknown" to "طلاب بمسار آخر أو غير محدد")){
            val group=ordered.filter{(_,s)->if(track=="unknown")s.track !in setOf("general_hifz","tathbit") else s.track==track}
            if(group.isEmpty())continue
            val available=config.trackChoices(track)
            val chosen=config.trackFields(track).map { id -> id to (labels[id] ?: available.getValue(id)) }
            val needsMetrics=chosen.any { (id,_) -> id in setOf("hifz_quality","sard_quality","review_pages","tilawah_pages","test_pages") }
            val tableId="emerald-"+track
            val cols=listOf(col("number","رقم","integer",true),col("name","اسم الطالب",required=true),col("category","الفئة",required=true))+
                chosen.map{(id,label)->col(id,label,when{ id in ints->"integer";id.endsWith("_start")||id.endsWith("_end")->"text";id in typed->"decimal";else->MonthlyColumnV2.entries.firstOrNull{it.name.lowercase()==id}?.cellKind?:"text"})}
            val tableRows=group.map{(index,student)->
                val rows=byStudent[student.id].orEmpty()
                val recRows=rows.filter{it.sourceKind=="recitation"}
                val cells=linkedMapOf<String,Any?>("number" to integer(index+1),"name" to text(student.name),"category" to text(student.category?:"غير محددة"))
                val metricRows=if(needsMetrics) monthlyRangesV2(rows,config) else emptyList()
                chosen.forEach{(id,_)->
                    val activity=when{ id.startsWith("hifz_")->"new_hifz";id.startsWith("sard_")->"sard";id.startsWith("tathbit_")->"tathbit";else->null}
                    val relevant=if(activity==null)recRows else records(recRows,activity)
                    cells[id]=when{
                        id=="rate"->rate(rows)
                        id in setOf("absent","present","late","excused")->integer(status(rows,id))
                        id=="attendance"->integer(rows.count{it.sourceKind=="attendance"})
                        id=="recitations"->integer(recRows.size)
                        id.endsWith("_start")->endpoint(relevant,false)
                        id.endsWith("_end")->endpoint(relevant,true)
                        id in setOf("hifz_pages","sard_pages","tathbit_pages","total_pages")->sum(relevant){it.pages}
                        id=="mistakes"->sum(recRows){it.mistakes}
                        id=="prompts"->sum(recRows){it.prompts}
                        id=="points"->sum(recRows){it.points}
                        id=="incomplete"->integer(recRows.count{it.quranRange?.let{q->q.start==null||q.end==null}!=false})
                        else->{
                            val column=MonthlyColumnV2.entries.firstOrNull{it.name.lowercase()==id}
                            val v=column?.let{metricRows.singleOrNull()?.metrics?.get(it)}?.toBigDecimalOrNull()
                            if(v==null)missing else numeric(v)
                        }
                    }
                }
                mapOf("id" to "$tableId-$index","cells" to cells)
            }
            sections.add(mapOf("kind" to "table","id" to tableId,"title" to title,"columns" to cols,"rows" to tableRows))
        }
        val noRec=ordered.filter{(_,s)->byStudent[s.id].orEmpty().none{it.sourceKind=="recitation"}}
        if(noRec.isNotEmpty())sections.add(mapOf("kind" to "table","id" to "emerald-no-recitation","title" to "طلاب دون تسميع مسجل",
            "columns" to listOf(col("number","رقم","integer",true),col("name","اسم الطالب",required=true),col("category","الفئة"),col("rate","الحضور %","decimal")),
            "rows" to noRec.map{(i,s)->mapOf("id" to "emerald-no-recitation-$i","cells" to mapOf("number" to integer(i+1),"name" to text(s.name),"category" to text(s.category?:"غير محددة"),"rate" to rate(byStudent[s.id].orEmpty()))) }))
        val start=LocalDate.parse(draft.from)
        val finish=LocalDate.parse(draft.to)
        val bins=rec.groupBy{java.time.temporal.ChronoUnit.DAYS.between(start,LocalDate.parse(it.sessionDate))/7}.toSortedMap()
        val chartId="emerald-weekly"
        sections.add(mapOf("kind" to "table","id" to chartId,"title" to "الإنجاز الأسبوعي المسجل",
            "columns" to listOf(col("week","الفترة",required=true),col("hifz","الحفظ","decimal"),col("sard","السرد","decimal"),col("tathbit","التثبيت","decimal")),
            "rows" to bins.entries.mapIndexed{i,(week,weekRows)->
                val first=start.plusDays(week*7);val last=minOf(finish,first.plusDays(6))
                mapOf("id" to "$chartId-$i","cells" to mapOf("week" to text(first.toString()+" — "+last.toString()),
                    "hifz" to sum(records(weekRows,"new_hifz")){it.pages},
                    "sard" to sum(records(weekRows,"sard")){it.pages},
                    "tathbit" to sum(records(weekRows,"tathbit")){it.pages}))
            }))
        sections.add(mapOf("kind" to "table","id" to "emerald-categories","title" to "الفئات الطلابية الحالية",
            "columns" to listOf(col("category","الفئة",required=true),col("count","الطلاب","integer")),
            "rows" to roster.groupingBy{it.category?:"غير محددة"}.eachCount().toSortedMap().entries.mapIndexed{i,(name,count)->
                mapOf("id" to "emerald-category-$i","cells" to mapOf("category" to text(name),"count" to integer(count)))
            }))
        val items=listOf("present" to ("حاضر" to status(att,"present")),"late" to ("متأخر" to status(att,"late")),
            "absent" to ("غائب" to status(att,"absent")),"excused" to ("بعذر" to status(att,"excused")))
        sections.add(mapOf("kind" to "kpis","id" to "emerald-final","items" to items.map{(id,p)->mapOf("id" to "emerald-final-"+id,"label" to p.first,"cell" to integer(p.second))}))
        val currentRosterIds=roster.mapTo(hashSetOf()){it.id}
        val historical=draft.rows.filter{it.studentId !in currentRosterIds}
        if(historical.isNotEmpty()) sections.add(table("emerald-historical-records","السجلات المرئية خارج قائمة الطلاب النشطين الحالية",historical))
        sections.add(mapOf("kind" to "notice","id" to "emerald-basis","severity" to "info","code" to "MONTHLY_RECORDED_RANGE",
            "message" to "الجداول الحالية للطلاب النشطين، وسجلات الطلاب خارج القائمة تظهر منفصلة؛ الجلسات المغلقة في الفترة. نسبة الحضور من السجلات الموجودة؛ غير المسجل ليس غيابًا. الحدود أول وآخر تسميع زمني مثبت لكل نشاط؛ النطاق لا يثبت الاتصال. المصادر غير ذرية ولا تثبت العضوية التاريخية. للسجلات التفصيلية اختر إرفاقها أو تصدير البيانات الخام."))
        return sections
    }


    private fun emeraldPlanSections(draft:LiveReportDraft):List<Map<String,Any?>> {
        val scope=draft.emeraldScope?:return emptyList()
        val archives=draft.emeraldPlans?:return emptyList()
        val students=scope.students.sortedWith{a,b->java.text.Collator.getInstance(java.util.Locale("ar")).compare(a.name,b.name).let{if(it==0)a.id.compareTo(b.id)else it}}
        val missing=mapOf("kind" to "missing","reason" to "لا يوجد قياس أرشيفي")
        fun dec(raw:String?):Map<String,Any?> {
            val v=raw?.toBigDecimalOrNull()?.takeIf{it.signum()>=0}?:return missing
            return mapOf("kind" to "decimal","value" to v.stripTrailingZeros().toPlainString(),"display" to v.setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(),"unit" to null)
        }
        fun rate(done:String?,target:String?):Map<String,Any?> {
            val d=done?.toBigDecimalOrNull()?:return missing
            val t=target?.toBigDecimalOrNull()?.takeIf{it.signum()>0}?:return missing
            return dec(d.multiply(java.math.BigDecimal(100)).divide(t,2,java.math.RoundingMode.HALF_UP).toPlainString())
        }
        fun archivePlanLabel(code: String): String = when (code.trim()) {
            "general_hifz" -> "الحفظ والسرد"
            "hifz" -> "الحفظ"
            "sard" -> "السرد"
            "tathbit" -> "التثبيت"
            else -> "نوع خطة غير محدد"
        }
        val byStudent=archives.groupBy{it.studentId}
        val out=mutableListOf<Map<String,Any?>>()
        val items=listOf("الطلاب النشطون" to students.size,"طلاب لهم أرشيف" to byStudent.size,"السجلات المؤرشفة" to archives.size,"طلاب دون أرشيف مرئي" to students.count{it.id !in byStudent})
        out.add(mapOf("kind" to "kpis","id" to "emerald-plan-kpis","items" to items.mapIndexed{i,p->mapOf("id" to "emerald-plan-kpi-$i","label" to p.first,"cell" to integer(p.second))}))
        for((track,label) in listOf("general_hifz" to "الحفظ والسرد","tathbit" to "التثبيت","unknown" to "مسار آخر")){
            val group=students.withIndex().filter{(_,s)->if(track=="unknown")s.track !in setOf("general_hifz","tathbit")else s.track==track}
            if(group.isEmpty())continue
            val id="emerald-plan-$track"
            val cols=listOf(column("number","رقم",true)+("kind" to "integer"),column("name","اسم الطالب",true),column("category","الفئة",true),column("month","شهر الأرشيف",true),
                column("plan","الخطة"),column("target","هدف الخطة المؤرشفة")+("kind" to "decimal"),column("done","المنجز المسجل")+("kind" to "decimal"),column("rate","الإنجاز %")+("kind" to "decimal"))+
                if(track=="general_hifz")listOf(column("sard_target","هدف السرد")+("kind" to "decimal"),column("sard_done","سرد منجز")+("kind" to "decimal"),column("sard_rate","السرد %")+("kind" to "decimal"))else emptyList()
            val rows=group.flatMap{(index,student)->
                val plans:List<com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive?> = byStudent[student.id]?.sortedWith(compareBy<com.mohammedsamir.halaqati.data.report.EmeraldPlanArchive>{it.month}.thenBy{it.title})?:listOf(null)
                plans.mapIndexed{j,p->
                    val cells=linkedMapOf<String,Any?>("number" to integer(index+1),"name" to text(student.name),"category" to text(student.category?:"غير محددة"),
                        "month" to (p?.let{text(it.month.take(7))}?:missing),"plan" to (p?.let{text(it.title+" · "+archivePlanLabel(it.planType))}?:missing),
                        "target" to dec(p?.target),"done" to dec(p?.done),"rate" to rate(p?.done,p?.target))
                    if(track=="general_hifz"){cells["sard_target"]=dec(p?.sardTarget);cells["sard_done"]=dec(p?.sardDone);cells["sard_rate"]=rate(p?.sardDone,p?.sardTarget)}
                    mapOf("id" to "$id-$index-$j","cells" to cells)
                }
            }
            out.add(mapOf("kind" to "table","id" to id,"title" to "أرشيف الخطط · "+label,"columns" to cols,"rows" to rows))
        }
        out.add(mapOf("kind" to "notice","id" to "emerald-plan-basis","severity" to "info","code" to "PLAN_ARCHIVE_BASIS","message" to "القيم من الأرشيف الشهري المسجل للفترات المتقاطعة مع الطلب؛ ليست إعادة حساب للخطة اليومية. عدم وجود أرشيف لا يعني عدم وجود خطة أو صفر إنجاز. تعريفات الخطط الحالية تبقى في الملحق."))
        return out
    }

    private fun emeraldEducationSections(draft:LiveReportDraft):List<Map<String,Any?>> {
        val scope=draft.emeraldScope?:return emptyList()
        val states=ReportArabicV2.behaviors
        val roster=scope.students.sortedBy{it.name}
        val byStudent=draft.rows.groupBy{it.studentId}
        val items=states.map{(key,label)->Triple(key,label,draft.rows.count{it.behaviorState==key})}
        val out=mutableListOf<Map<String,Any?>>()
        out.add(mapOf("kind" to "kpis","id" to "emerald-education-kpis","items" to items.map{(key,label,n)->mapOf("id" to "emerald-behavior-"+key,"label" to label,"cell" to integer(n))}))
        val id="emerald-education-summary"
        val cols=listOf(column("number","رقم",true)+("kind" to "integer"),column("name","اسم الطالب",true),column("category","الفئة",true))+
            states.map{(k,l)->column(k,l)+("kind" to "integer")}+listOf(column("unknown","غير مسجل")+("kind" to "integer"))
        val rows=roster.mapIndexed{i,student->
            val records=byStudent[student.id].orEmpty()
            val cells=linkedMapOf<String,Any?>("number" to integer(i+1),"name" to text(student.name),"category" to text(student.category?:"غير محددة"))
            states.keys.forEach{k->cells[k]=integer(records.count{it.behaviorState==k})}
            cells["unknown"]=integer(records.count{it.behaviorState !in states.keys})
            mapOf("id" to "$id-$i","cells" to cells)
        }
        out.add(mapOf("kind" to "table","id" to id,"title" to "كشف التقييمات التربوية المسجلة","columns" to cols,"rows" to rows))
        out.add(table("emerald-education-notes","ملاحظات تربوية مسجلة",draft.rows.mapNotNull{r->r.teacherNote?.let{r.copy(detail=it)}}))
        val rosterIds=roster.mapTo(hashSetOf()){it.id}
        val historical=draft.rows.filter{it.studentId !in rosterIds}
        if(historical.isNotEmpty())out.add(table("emerald-education-historical","تقييمات مسجلة خارج القائمة النشطة الحالية",historical))
        out.add(mapOf("kind" to "notice","id" to "emerald-education-basis","severity" to "info","code" to "RECORDED_BEHAVIOR","message" to "الأعداد للسلوكيات المرصودة فقط؛ غياب تقييم أو تعليق لا يعني صفر أداء. لا نحول الدرجة المسجلة إلى نسبة دون مقياس مثبت."))
        return out
    }

    private fun emeraldBadgeSections(draft:LiveReportDraft):List<Map<String,Any?>> {
        val scope=draft.emeraldScope?:return emptyList()
        val badges=draft.emeraldBadges?:return emptyList()
        val students=scope.students.associateBy{it.id}
        val id="emerald-badges"
        return listOf(mapOf("kind" to "kpis","id" to "emerald-award-kpis","items" to listOf(
            mapOf("id" to "emerald-badge-count","label" to "الشارات المسجلة","cell" to integer(badges.size)),
            mapOf("id" to "emerald-badge-students","label" to "طلاب حصلوا على شارات","cell" to integer(badges.map{it.studentId}.distinct().size)),
            mapOf("id" to "emerald-award-count","label" to "نتائج التكريم المعتمدة المرئية","cell" to integer(draft.rows.size)))),
            mapOf("kind" to "table","id" to id,"title" to "الشارات المكتسبة المسجلة",
                "columns" to listOf(column("number","رقم",true)+("kind" to "integer"),column("name","اسم الطالب",true),column("category","الفئة"),column("badge","الشارة"),column("month","الشهر")),
                "rows" to badges.mapIndexed{i,b->val s=students.getValue(b.studentId);mapOf("id" to "$id-$i","cells" to mapOf("number" to integer(i+1),"name" to text(s.name),"category" to text(s.category?:"غير محددة"),"badge" to text(b.title),"month" to text(b.month.take(7))))}),
            mapOf("kind" to "notice","id" to "emerald-award-basis","severity" to "info","code" to "AWARDS_BASIS","message" to "الشارات أحداث مكتسبة مرئية وليست ترتيبًا شهريًا. التكريم المعتمد من المصدر الرسمي الحالي؛ لا يُستنتج فائز من بيانات غير معتمدة."))
    }

    /** Keep row IDs stable across presentation changes. Repeated plan rows share a student number. */
    @Suppress("UNCHECKED_CAST")
    private fun configureTable(section:Map<String,Any?>, config:MonthlyColumnsV2):Map<String,Any?> {
        if (section["kind"]!="table") return section
        val id=section.getValue("id") as String
        val columns=section.getValue("columns") as List<Map<String,Any?>>
        val byId=columns.associateBy { it.getValue("id") as String }
        require(byId.size==columns.size) { "DUPLICATE_COLUMN" }
        val selection=config.tableColumns[id]
        val numbered="number" in byId
        val sort=config.order!=ReportRowOrder.SOURCE && "name" in byId
        if(!numbered && !sort && selection==null) return section
        val visible=if(selection==null) columns else {
            fun fixedColumn(c:Map<String,Any?>)=c["requiredContext"]==true && c["id"]!="date"
            val fixed=columns.filter(::fixedColumn)
            fixed + selection.map { byId.getValue(it) }.filterNot(::fixedColumn)
        }
        val keys=visible.map { it["id"] as String }.toSet()
        require(keys.isNotEmpty() && keys.size==visible.size)
        fun cells(row:Map<String,Any?>)=row.getValue("cells") as Map<String,Map<String,Any?>>
        val rows=section.getValue("rows") as List<Map<String,Any?>>
        val ordered=if(!sort) rows else {
            val collator=java.text.Collator.getInstance(java.util.Locale("ar"))
            fun compare(a:Map<String,Any?>,b:Map<String,Any?>,key:String)=
                collator.compare(cells(a)[key]?.get("value").toString(),cells(b)[key]?.get("value").toString())
            rows.sortedWith { a,b ->
                val category=if(config.order==ReportRowOrder.CATEGORY) compare(a,b,"category") else 0
                if(category!=0) category else if(config.order==ReportRowOrder.NAME_DESC) compare(b,a,"name") else compare(a,b,"name")
            }
        }
        val numbers=mutableMapOf<Any?,Int>()
        val projected=ordered.map { row ->
            val original=cells(row)
            val filtered=if(selection!=null) original.filterKeys { it in keys } else original
            if(numbered) {
                val previous=original.getValue("number").getValue("value")
                val number=numbers.getOrPut(previous) { numbers.size+1 }
                if (previous==number && selection==null) row
                else row + ("cells" to (filtered + ("number" to integer(number))))
            } else if(selection!=null) row + ("cells" to filtered) else row
        }
        return section + mapOf("columns" to visible,"rows" to projected)
    }

    fun build(draft: LiveReportDraft, title: String, scope: String, monthly:MonthlyColumnsV2=MonthlyColumnsV2()): String {
        require(draft.type in liveEvidenceFamilies && draft.rows.size <= com.mohammedsamir.halaqati.data.report.ReportStudioReadCount.MAX_REPORT_ROWS)
        require(title.isNotBlank() && title.length <= 160 && scope.isNotBlank() && scope.length <= 4000)
        if (draft.type in studentEvidenceFamilies) {
            require(!draft.studentId.isNullOrBlank() && draft.rows.all { it.studentId == draft.studentId })
        }
        if (draft.type in setOf(ReportTypeV2.LEADERS, ReportTypeV2.AWARDS, ReportTypeV2.PROGRAM,
                ReportTypeV2.COURSE_COMPLETION, ReportTypeV2.COMPETITION)) {
            require(draft.rows.all { it.sourceKind == draft.type.wireName })
        }
        val sections = mutableListOf<Map<String, Any?>>()
        val notice = if(draft.emeraldScope!=null&&draft.type in com.mohammedsamir.halaqati.data.report.emeraldComprehensiveTypes)
            "يعرض القائمة النشطة الحالية والسجلات التاريخية المرئية منفصلة ضمن الجلسات المغلقة في الفترة. نسبة الحضور من الحالات المسجلة فقط، لا من حضور متوقع تاريخيًا. لا يثبت اكتمال العضوية التاريخية أو إنجاز الخطط."
        else when (draft.type) {
            ReportTypeV2.SUMMARY_COMPACT -> "يعرض الحضور والتسميع المسجلين فقط. ليست هذه قائمة الطلاب الكاملة أو لقطة متسقة؛ لا تُحسب نسب الحضور أو إنجاز الخطط من هذه السجلات."
            ReportTypeV2.GUARDIAN -> "معاينة لولي الأمر تخص الطالب المحدد فقط. تعرض السجلات المرئية دون ترتيب أو مقارنة مع طلاب آخرين."
            ReportTypeV2.WEEKLY -> "أسابيع تبدأ يوم الاثنين. الأعداد للسجلات المرئية ضمن الفترة المختارة فقط، وليست نسبًا للحضور أو الإنجاز."
            ReportTypeV2.MONTHLY -> "الأعداد للشهور الميلادية ضمن الفترة المختارة فقط. لا يُستنتج منها اكتمال الحضور أو إنجاز الخطة."
            ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.STUDENT_TREND -> "الأعداد اليومية للسجلات المرئية فقط. لا تمثل تقييمًا للإنجاز أو نسبة حضور، ولا تُعرض أيام بلا سجلات."
            ReportTypeV2.INDIVIDUAL -> "سجلات الطالب المرئية فقط. النقاط تخص التسميع ولا تشمل الإضافات غير المنسوبة للحلقة."
            ReportTypeV2.BEHAVIOR_INDIVIDUAL -> "التقييمات التربوية المسجلة للطالب المحدد فقط، وليست تقييمًا نهائيًا."
            ReportTypeV2.LEADERS -> "الترتيب حسب نقاط التسميع المرصودة في الحلقة فقط، مع تساوي المراكز عند تساوي النقاط."
            ReportTypeV2.AWARDS -> "الفائزون المعتمدون في الأشهر المتقاطعة مع الفترة المختارة."
            ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION -> "الحضور والتقييمات المسجلة للبرنامج فقط. لا تثبت إكمال الدورة أو استحقاق شهادة."
            ReportTypeV2.COMPETITION -> "النتائج النهائية للمسابقات المتقاطعة مع الفترة لطلاب الحلقة الأساسيين المرئيين ضمن الصلاحيات الحالية؛ لا تثبت العضوية التاريخية أو ترتيبًا خاصًا بالحلقة."
            ReportTypeV2.PLANS -> "تعريفات الخطط الحالية المتقاطعة مع الفترة، وليست مقررًا يوميًا تاريخيًا أو إنجازًا."
            ReportTypeV2.POINTS -> "نقاط التسميع المسجلة فقط؛ لا تشمل النقاط الإضافية غير المنسوبة للحلقة."
            ReportTypeV2.RECITATION_MATRIX -> "تجميع للسجلات المرصودة لكل طالب ولقاء؛ لا يمثل العضوية التاريخية أو الحضور المتوقع."
            else -> "سجلات مرئية عبر الصلاحيات الحالية؛ لا تثبت اكتمال العضوية التاريخية أو اتساق كل المصادر."
        }
        val sourceNote=if(draft.atomicFingerprint==null)"" else
            if(draft.type in com.mohammedsamir.halaqati.data.report.atomicSpecialFamilies)
                " قرئت مصادر التقرير ضمن استعلام واحد؛ لا يثبت ذلك اكتمال العضوية التاريخية أو اعتماد المستند."
            else " قرئت سجلات الجلسات في استعلام واحد؛ العضوية التاريخية غير مثبتة، وفلتر المسار يعتمد الحالة الحالية المرئية. مجموع الصفحات المرصودة ليس إنجازًا فريدًا للخطة؛ الجودة للسجلات المقيمة ذات الوزن الموجب فقط وبإصدار تقييم متجانس."
        sections.add(mapOf("kind" to "notice","id" to "diagnostic","severity" to "draft_watermark",
            "code" to "LIVE_DIAGNOSTIC_ONLY","message" to notice+sourceNote))
        if (draft.type != ReportTypeV2.GUARDIAN &&
            (draft.type != ReportTypeV2.ATTENDANCE || draft.attendanceSupport != null)) {
            require(draft.attendanceSupport == null || draft.type == ReportTypeV2.ATTENDANCE)
            com.mohammedsamir.halaqati.data.report.recordedCounts(draft.rows + draft.attendanceSupport.orEmpty())?.let { observed ->
                sections.add(mapOf("kind" to "kpis", "id" to "closed-sessions", "items" to listOf(
                    mapOf("id" to "closed-recorded", "label" to "حالات الحضور والغياب في اللقاءات المنتهية", "cell" to integer(observed.recorded)),
                    mapOf("id" to "closed-attended", "label" to "حاضر أو متأخر دون تعارض مرصود", "cell" to integer(observed.attended)),
                    mapOf("id" to "closed-conflicts", "label" to "تعارضات السجلات المرصودة", "cell" to integer(observed.conflicts)),
                )))
            }
        }
        if(draft.type in monthlyRangeFamilies) {
            sections.add(mapOf("kind" to "notice","id" to "monthly-range-basis","severity" to "info",
                "code" to "MONTHLY_RECORDED_RANGE","message" to
                ("الحدود للسجلات المرئية ضمن الشهر والفترة المحددة، وليست بداية أو نهاية خطة معتمدة. "+
                (if(monthly.reverseSurahs)"المسار: السور تنازليًا والآيات تصاعديًا." else "المسار: السور والآيات تصاعديًا.")+
                " لا يُستنتج موضع قرآني من عدد الصفحات. النطاق لا يثبت اتصال الحفظ أو اجتيازه. الصفحات الإضافية مجاميع مسجلة وليست إنجاز الخطة، والنقاط من التسميع فقط.")))
            sections.add(monthlyTable(draft,monthly))
        }
        val sources = when (draft.type) {
            ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.WEEKLY,
            ReportTypeV2.MONTHLY, ReportTypeV2.STUDENT_TREND -> listOf("attendance", "recitation")
            ReportTypeV2.GUARDIAN -> when (draft.role) {
                UserRole.GUARDIAN, UserRole.STUDENT -> listOf("guardian")
                UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER -> listOf("attendance", "recitation", "behavior")
                else -> throw IllegalArgumentException("GUARDIAN_PREVIEW_DENIED")
            }
            ReportTypeV2.INDIVIDUAL -> listOf("attendance", "recitation", "behavior", "points")
            ReportTypeV2.BEHAVIOR_INDIVIDUAL -> listOf("behavior")
            else -> emptyList()
        }
        if (sources.isNotEmpty()) {
            val labels = mapOf("guardian" to "متابعة الطالب", "attendance" to "الحضور المسجل", "recitation" to "التسميع المسجل",
                "behavior" to "التقييمات التربوية", "points" to "نقاط التسميع")
            val grouped = draft.rows.groupBy { it.sourceKind }
            fun recordedTable(source:String)=table("recorded-$source",labels.getValue(source),grouped[source].orEmpty(),
                recitationSelection=if(source=="recitation" && draft.type!=ReportTypeV2.GUARDIAN)
                    monthly.tableColumns["recorded-recitation"] else null)
            require(grouped.keys.all { it in sources })
            val counts = sources.map { source ->
                mapOf("id" to "$source-records", "label" to "عدد سجلات " + labels.getValue(source),
                    "cell" to integer(grouped[source].orEmpty().size))
            }.toMutableList()
            if (draft.type in setOf(ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC)) {
                counts.add(0, mapOf("id" to "visible-students", "label" to "طلاب لهم سجلات مرئية",
                    "cell" to integer(draft.rows.map { it.studentId }.filter { it.isNotBlank() }.distinct().size)))
            }
            sections.add(mapOf("kind" to "kpis", "id" to "recorded-counts", "items" to counts))
            if (draft.type in setOf(ReportTypeV2.SUMMARY_ANALYTIC, ReportTypeV2.STUDENT_TREND,
                    ReportTypeV2.WEEKLY, ReportTypeV2.MONTHLY)) sections.add(periodCounts(draft))
            if (draft.type == ReportTypeV2.INDIVIDUAL) {
                val calendar = individualCalendar(draft)
                sections.addAll(calendar)
                for (source in sources.filter { it !in setOf("attendance", "recitation") }) {
                    sections.add(recordedTable(source))
                }
                // Keep full recorded rows in the canonical model if a requested range
                // exceeds the bounded calendar; don't truncate data or silently invent coverage.
                if (calendar.isEmpty()||draft.emeraldScope!=null) {
                    for (source in listOf("attendance", "recitation")) sections.add(recordedTable(source))
                }
                draft.emeraldScope?.students?.singleOrNull()?.let { student ->
                    sections.add(mapOf("kind" to "identity","id" to "emerald-student-profile","title" to "بطاقة الطالب","fields" to listOf(
                        mapOf("label" to "الطالب","cell" to text(student.name)),
                        mapOf("label" to "الفئة","cell" to text(student.category?:"غير محددة")),
                        mapOf("label" to "المسار","cell" to text(ReportArabicV2.track(student.track))))))
                    val notes=grouped["recitation"].orEmpty().mapNotNull{r->r.teacherNote?.let{r.copy(detail=it)}}
                    sections.add(table("emerald-student-notes","ملاحظات المحفّظ المسجلة",notes))
                }
            } else {
                for (source in sources) sections.add(recordedTable(source))
            }
        } else {
            sections.add(mapOf("kind" to "kpis","id" to "recorded-counts","items" to listOf(
                mapOf("id" to "record-count","label" to "السجلات المرئية","cell" to integer(draft.rows.size))
            )))
            val dateLabel = when (draft.type) {
                ReportTypeV2.PLANS -> "بداية الخطة"
                ReportTypeV2.LEADERS -> "الفترة"
                ReportTypeV2.AWARDS -> "الشهر"
                ReportTypeV2.COMPETITION -> "تاريخ المسابقة"
                ReportTypeV2.PROGRAM, ReportTypeV2.COURSE_COMPLETION -> "التاريخ"
                else -> "تاريخ الجلسة"
            }
            if (draft.type in setOf(ReportTypeV2.RECITATION_MATRIX, ReportTypeV2.ATTENDANCE)) {
                sections.addAll(recordedMatrixTables(draft,monthly))
            } else {
                sections.add(table("records", "السجلات المتاحة", draft.rows,
                    nameLabel = if (draft.type == ReportTypeV2.PLANS) "النطاق / الطالب" else "الطالب",
                    dateLabel = dateLabel,chronological=draft.type!=ReportTypeV2.LEADERS,recitationSelection=if(draft.type==ReportTypeV2.RECITATION_LOG) monthly.tableColumns["records"] else null))
            }
        }
        draft.atomicActivityMetrics?.takeIf { it.isNotEmpty() }?.let { sections.add(activityMetrics(it)) }
        if (draft.rows.isEmpty()) sections.add(mapOf("kind" to "notice","id" to "empty","severity" to "info",
            "code" to "EMPTY_VISIBLE_RECORDS","message" to "لا توجد سجلات مرئية مطابقة لهذا الطلب؛ لا يعني ذلك عدم وجود طلاب أو جلسات."))
        if(draft.type in com.mohammedsamir.halaqati.data.report.emeraldComprehensiveTypes) sections.addAll(emeraldComprehensive(draft,monthly))
        if(draft.type==ReportTypeV2.PLANS)sections.addAll(emeraldPlanSections(draft))
        if(draft.type in setOf(ReportTypeV2.BEHAVIOR_GROUP,ReportTypeV2.BEHAVIOR_INDIVIDUAL))sections.addAll(emeraldEducationSections(draft))
        if(draft.type==ReportTypeV2.AWARDS)sections.addAll(emeraldBadgeSections(draft))
        val warningCodes = if (draft.type == ReportTypeV2.GUARDIAN)
            listOf("LIVE_DIAGNOSTIC_ONLY", "SINGLE_CHILD_PREVIEW") else listOf("LIVE_DIAGNOSTIC_ONLY")
        val branding=draft.emeraldBranding?.takeIf{draft.type!=ReportTypeV2.GUARDIAN&&draft.role!=UserRole.GUARDIAN&&draft.role!=UserRole.STUDENT}
        val projectedSections=projectReportSections(sections,monthly).map { configureTable(it,monthly) }
        val model = mapOf<String,Any?>("version" to "0.1","reportType" to draft.type.wireName,"emeraldLayout" to "family-v43",
            "title" to title,"locale" to "ar","direction" to "rtl","provenance" to mapOf(
                "period" to mapOf("from" to draft.from,"to" to draft.to,"timezone" to "Asia/Gaza"),
                "scopeAlias" to scope,"snapshotState" to "partial","consistencyState" to "unverified",
                "pendingLocalEdits" to false,"warningCodes" to warningCodes,
                "generatedAtUtc" to Instant.ofEpochMilli(draft.readAtMillis).toString(),
                "displayTimezone" to "Asia/Gaza","watermarkText" to WATERMARK,"redactedFieldCodes" to emptyList<String>()),
            "emeraldBranding" to branding?.let{mapOf("halaqaName" to it.halaqaName,"halaqaLogo" to it.halaqaLogo,"centerName" to it.centerName,"centerLogo" to it.centerLogo)},
            "presentation" to reportPresentation(projectedSections,monthly),
            "sections" to projectedSections)
        // The contentHash slot identifies the diagnostic presentation only, not a snapshot hash.
        return liveDiagnosticJson(model)
    }
}
