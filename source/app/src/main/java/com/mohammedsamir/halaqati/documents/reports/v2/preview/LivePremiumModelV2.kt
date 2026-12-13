package com.mohammedsamir.halaqati.documents.reports.v2.preview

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
    private fun text(s: String): Map<String, Any?> {
        require(s.length <= 4000) { "TEXT_TOO_LONG" }
        return mapOf("kind" to "text", "value" to s)
    }
    private fun integer(n: Int) = mapOf("kind" to "integer", "value" to n)
    private fun column(id: String, label: String, context: Boolean = false) = mapOf(
        "id" to id, "label" to label, "kind" to "text", "unit" to null,
        "requiredContext" to context, "repeatOnHorizontalSplit" to context
    )
    private fun table(id: String, title: String, rows: List<LiveReportRow>, nameLabel: String = "الطالب", dateLabel: String = "تاريخ الجلسة"): Map<String, Any?> = mapOf(
        "kind" to "table", "id" to id, "title" to title,
        "columns" to listOf(column("name", nameLabel, true),
            column("date", dateLabel, true), column("detail", "التفاصيل")),
        "rows" to rows.mapIndexed { i, row ->
            mapOf("id" to "$id-$i", "cells" to mapOf("name" to text(row.studentName),
                "date" to text(row.sessionDate), "detail" to text(row.detail)))
        }
    )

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
            else mapOf("kind" to "decimal","value" to m.value,"display" to (m.displayValue?:m.value),"unit" to null)
        val labels=mapOf("new_hifz" to "حفظ جديد","review_near" to "مراجعة قريبة","review_far" to "مراجعة بعيدة",
            "sard" to "سرد","tathbit" to "تثبيت","tilawah" to "تلاوة","test" to "اختبار")
        fun col(id:String,label:String,kind:String)=column(id,label)+( "kind" to kind )
        return mapOf("kind" to "table","id" to "closed-activity-metrics",
            "title" to "حجم العمل المسجل والجودة في اللقاءات المنتهية حسب النشاط وإصدار التقييم",
            "columns" to listOf(column("activity","النشاط / إصدار التقييم",true),
                col("samples","السجلات","integer"),col("pages","الصفحات المسجلة (تقريبية)","decimal"),
                col("pageSamples","سجلات بصفحات","integer"),col("quality","الجودة الموزونة %","decimal"),
                col("qualitySamples","سجلات مقيمة بوزن موجب","integer")),
            "rows" to rows.mapIndexed{i,r->mapOf("id" to "activity-metric-$i","cells" to mapOf(
                "activity" to text((labels[r.activity]?:r.activity)+" / "+(r.scoringVersion?:"غير معروف")),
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
                MonthlyColumnV2.ATTENDANCE->integer(r.attendance)
                MonthlyColumnV2.RECITATIONS->integer(r.recitations)
                MonthlyColumnV2.INCOMPLETE->integer(r.incomplete)
                else->{
                    val v=r.metrics[c]
                    if(v==null)mapOf("kind" to "missing","reason" to "غير مثبت")
                    else if(c.cellKind=="integer")integer(v.toInt())
                    else mapOf("kind" to "decimal","value" to v,"display" to com.mohammedsamir.halaqati.domain.report.v2.analytics.ReportAnalyticsV2.formatDisplay(v),"unit" to null)
                }
            }}
            mapOf("id" to "monthly-range-$i","cells" to cells)
        }
        return mapOf("kind" to "table","id" to "monthly-quran-range","title" to "حدود الحفظ والسرد الشهرية المرصودة",
            "columns" to cols,"rows" to rows)
    }

    fun build(draft: LiveReportDraft, title: String, scope: String, monthly:MonthlyColumnsV2=MonthlyColumnsV2()): String {
        require(draft.type in liveEvidenceFamilies && draft.rows.size < 1000)
        require(title.isNotBlank() && title.length <= 160 && scope.isNotBlank() && scope.length <= 4000)
        if (draft.type in studentEvidenceFamilies) {
            require(!draft.studentId.isNullOrBlank() && draft.rows.all { it.studentId == draft.studentId })
        }
        if (draft.type in setOf(ReportTypeV2.LEADERS, ReportTypeV2.AWARDS, ReportTypeV2.PROGRAM,
                ReportTypeV2.COURSE_COMPLETION, ReportTypeV2.COMPETITION)) {
            require(draft.rows.all { it.sourceKind == draft.type.wireName })
        }
        val sections = mutableListOf<Map<String, Any?>>()
        val notice = when (draft.type) {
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
            ReportTypeV2.COMPETITION -> "النتائج النهائية للمسابقات المتقاطعة مع الفترة لطلاب الحلقة الأساسيين حاليًا. لا تثبت العضوية التاريخية أو ترتيبًا خاصًا بالحلقة."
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
                UserRole.GUARDIAN -> listOf("guardian")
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
            for (source in sources) {
                sections.add(table("recorded-$source", labels.getValue(source), grouped[source].orEmpty()))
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
            sections.add(table("records", "السجلات المتاحة", draft.rows,
                nameLabel = if (draft.type == ReportTypeV2.PLANS) "النطاق / الطالب" else "الطالب",
                dateLabel = dateLabel))
        }
        draft.atomicActivityMetrics?.takeIf { it.isNotEmpty() }?.let { sections.add(activityMetrics(it)) }
        if (draft.rows.isEmpty()) sections.add(mapOf("kind" to "notice","id" to "empty","severity" to "info",
            "code" to "EMPTY_VISIBLE_RECORDS","message" to "لا توجد سجلات مرئية مطابقة لهذا الطلب؛ لا يعني ذلك عدم وجود طلاب أو جلسات."))
        val warningCodes = if (draft.type == ReportTypeV2.GUARDIAN)
            listOf("LIVE_DIAGNOSTIC_ONLY", "SINGLE_CHILD_PREVIEW") else listOf("LIVE_DIAGNOSTIC_ONLY")
        val model = mapOf<String,Any?>("version" to "0.1","reportType" to draft.type.wireName,
            "title" to title,"locale" to "ar","direction" to "rtl","provenance" to mapOf(
                "period" to mapOf("from" to draft.from,"to" to draft.to,"timezone" to "Asia/Gaza"),
                "scopeAlias" to scope,"snapshotState" to "partial","consistencyState" to "unverified",
                "pendingLocalEdits" to false,"warningCodes" to warningCodes,
                "generatedAtUtc" to Instant.ofEpochMilli(draft.readAtMillis).toString(),
                "displayTimezone" to "Asia/Gaza","watermarkText" to WATERMARK,"redactedFieldCodes" to emptyList<String>()),
            "sections" to sections)
        // The contentHash slot identifies the diagnostic presentation only, not a snapshot hash.
        val hash = ReportCanonicalHasherV2.sha256Hex("live-diagnostic-v1:" + ReportCanonicalHasherV2.canonicalizeJcs(model))
        return ReportCanonicalHasherV2.canonicalizeJcs(model + ("contentHash" to hash))
    }
}
