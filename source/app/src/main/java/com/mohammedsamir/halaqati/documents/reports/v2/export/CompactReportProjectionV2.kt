package com.mohammedsamir.halaqati.documents.reports.v2.export

import com.mohammedsamir.halaqati.domain.report.v2.*
import com.mohammedsamir.halaqati.reportspike.integration.OfficialCandidate

/**
 * First real app-source P4/P6 projection for summary_compact. This does not calculate
 * metrics or grant permission. It consumes a coordinator staging ticket; every result
 * remains watermarked and private. No UI or publication route is enabled by this class.
 */
internal object CompactReportProjectionV2 {
    const val DRAFT = "مسودة مرشحة — غير معتمدة للنشر"
    internal data class Staged(val modelJson:String,val modelHash:String,val table:ExportTableV2)
    private val labels = linkedMapOf(
        "roster_count" to "عدد الطلاب", "held_sessions" to "الجلسات المنعقدة", "held_sessions_count" to "الجلسات المنعقدة",
        "recitation_count" to "عدد التسميعات", "workload_pages" to "صفحات التسميع",
        "hifz_achievement_pages" to "إنجاز الحفظ", "sard_achievement_pages" to "إنجاز السرد",
        "review_pages" to "صفحات المراجعة", "tathbit_pages" to "صفحات التثبيت",
        "target_pages" to "الهدف", "achievement_percent" to "نسبة الإنجاز", "achievement_rate" to "نسبة الإنجاز",
        "remaining_pages" to "المتبقي", "surplus_pages" to "الفائض",
        "attendance_present" to "الحضور", "absent_unexcused" to "الغياب دون عذر", "excused" to "بعذر",
        "unrecorded" to "غير مرصود", "attended_no_recitation" to "حاضر دون تسميع",
        "attendance_rate" to "نسبة الحضور", "present_rate" to "نسبة الحضور",
        "expected_attendance_rate" to "الحضور من المتوقع", "recorded_attendance_rate" to "الحضور من المرصود",
        "quality_weighted" to "الجودة الموزونة", "recitation_points" to "نقاط التسميع",
        "bonus_points" to "النقاط الإضافية", "total_score" to "المجموع"
    )
    private fun obj(v:Any?):Map<*,*> = v as? Map<*,*> ?: error("EXPECTED_OBJECT")
    @Suppress("UNCHECKED_CAST")
    private fun map(v:Any?):Map<String,Any?> = obj(v).also{ require(it.keys.all { k->k is String }) } as Map<String,Any?>
    private fun text(v:String):Map<String,Any?> = mapOf("kind" to "text","value" to v)
    private fun missing(v:String):Map<String,Any?> = mapOf("kind" to "missing","reason" to v)
    private fun metric(raw:Any?):Map<String,Any?> {
        if(raw==null)return missing("not_available")
        val m=map(raw);val state=m["state"] as? String ?: error("METRIC_STATE")
        val unit=m["unit"] as? String ?: error("METRIC_UNIT")
        if(state !in setOf("known","estimated"))return missing((m["reasonCode"] as? String)?.takeIf{it.isNotBlank()}?:state)
        val value=m["value"] as? String ?: error("METRIC_VALUE")
        require(ReportDecimalRulesV2.canonicalDecimalRegex.matches(value))
        val hint=when(unit){"percent"->"percent";"pages"->"pages";else->"plain"}
        val display=value+if(state=="estimated")" (تقدير)" else ""
        return mapOf("kind" to "decimal","value" to value,"display" to display,"unit" to unit,"formatHint" to hint)
    }
    private fun column(id:String,label:String,kind:String="text",context:Boolean=false,unit:String?=null) =
        mapOf("id" to id,"label" to label,"kind" to kind,"unit" to unit,"requiredContext" to context,"repeatOnHorizontalSplit" to context)
    private fun checkMetrics(metrics:Map<String,Any?>) {
        require(metrics.keys.all { it in labels }){"UNREGISTERED_COMPACT_METRIC"}
    }

    /** Do not use this output as authorization or as a complete family readiness assertion. */
    fun stage(ticket:OfficialCandidate):Staged {
        val s=ticket.snapshot
        require(s.reportType==ReportTypeV2.SUMMARY_COMPACT.wireName){"COMPACT_ONLY"}
        require(s.state=="fresh"&&s.consistency.state=="verified"&&s.consistency.method=="single_statement"&&
            !s.pendingLocalEdits&&s.warnings.none{it.severity=="blocking"}&&s.sources.any{it.required})
        require(ReportSemanticValidatorV2.validateSnapshot(s).valid){"INVALID_SNAPSHOT"}
        require(s.payload.keys==setOf("sessions")){"COMPACT_PAYLOAD_UNSUPPORTED"}
        checkMetrics(s.metrics)
        val rows=s.rows
        val rowMetrics=rows.map{map(it["metrics"]).also(::checkMetrics)}
        val metricIds=labels.keys.filter{id->rowMetrics.any{it.containsKey(id)}}
        val units=metricIds.associateWith { key ->
            rowMetrics.mapNotNull{it[key]?.let{m->map(m)["unit"] as? String}}.toSet().also{
                require(it.size==1){"MIXED_METRIC_UNITS"}
            }.single()
        }
        val rank=rows.any{it["rank"]!=null}
        val cols=mutableListOf(column("name","الطالب",context=true),column("category","الفئة",context=true),column("track","المسار",context=true))
        if(rank)cols.add(column("rank","الترتيب","integer",true))
        cols.addAll(metricIds.map{column(it,labels.getValue(it),"decimal",unit=units.getValue(it))})
        val tableRows=rows.mapIndexed{index,row->
            val identity=map(row["identity"])
            require(identity["kind"]=="student"){"UNSUPPORTED_COMPACT_IDENTITY"}
            val name=identity["label"] as? String ?: error("MISSING_IDENTITY")
            require(name.isNotBlank())
            val cells=linkedMapOf<String,Any?>("name" to text(name),
                "category" to ((identity["category"] as? String)?.let(::text)?:missing("unknown")),
                "track" to ((identity["track"] as? String)?.let(::text)?:missing("unknown")))
            if(rank)cells["rank"]=(row["rank"] as? Number)?.let{mapOf("kind" to "integer","value" to it.toLong())}?:missing("not_applicable")
            metricIds.forEach{cells[it]=metric(rowMetrics[index][it])}
            mapOf("id" to (row["rowKey"] as String),"cells" to cells)
        }
        val sessions=s.payload["sessions"] as? List<*> ?: error("MISSING_SESSIONS")
        val sessionCols=listOf(column("date","التاريخ","date",true),column("kind","نوع اللقاء"),column("held","منعقد","boolean"))
        val sessionRows=sessions.map{raw->
            val session=map(raw);val date=session["date"] as String
            mapOf("id" to (session["sessionKey"] as String),"cells" to mapOf(
                "date" to mapOf("kind" to "date","iso" to date,"display" to date,"timezone" to s.period.timezone),
                "kind" to text(session["type"] as String),"held" to mapOf("kind" to "boolean","value" to (session["held"] as Boolean))))
        }
        val period=mapOf("from" to s.period.from,"to" to s.period.to,"timezone" to s.period.timezone)
        val provenance=mapOf("period" to period,"scopeAlias" to "النطاق المحدد","snapshotState" to s.state,
            "consistencyState" to s.consistency.state,"pendingLocalEdits" to s.pendingLocalEdits,
            "warningCodes" to s.warnings.map{it.code},"generatedAtUtc" to s.createdAt,"displayTimezone" to s.period.timezone,
            "watermarkText" to DRAFT,"redactedFieldCodes" to emptyList<String>())
        val sections=mutableListOf<Map<String,Any?>>(
            mapOf("kind" to "notice","id" to "draft","severity" to "draft_watermark","code" to "STAGED_CANDIDATE_ONLY","message" to DRAFT),
            mapOf("kind" to "identity","id" to "context","title" to "بيانات التقرير","fields" to listOf(
                mapOf("label" to "أساس الترتيب","cell" to text(s.sortSpec.metricId)),
                mapOf("label" to "اتجاه الترتيب","cell" to text(s.sortSpec.direction)),
                mapOf("label" to "التعادل","cell" to text(s.sortSpec.tiePolicy)),
                mapOf("label" to "نوع قائمة الطلاب","cell" to text(s.rosterMode)))))
        val kpis=labels.keys.filter{it in s.metrics}.map{id->mapOf("id" to id,"label" to labels.getValue(id),"cell" to metric(s.metrics[id]))}
        if(kpis.isNotEmpty())sections.add(mapOf("kind" to "kpis","id" to "metrics","items" to kpis))
        sections.add(mapOf("kind" to "table","id" to "roster","title" to "أداء الطلاب","columns" to cols,"rows" to tableRows))
        sections.add(mapOf("kind" to "table","id" to "sessions","title" to "الجلسات","columns" to sessionCols,"rows" to sessionRows))
        // Preserve estimated or missing status explicitly in spreadsheets as well as document display.
        val metricStatusRows=(rows.flatMapIndexed{index,row->rowMetrics[index].entries.map{(id,raw)->Triple(row["rowKey"] as String,id,map(raw))}}+
            s.metrics.entries.map{(id,raw)->Triple("aggregate",id,map(raw))}).filter{(_,_,m)->m["state"]!="known"}
        if(metricStatusRows.isNotEmpty()){
            val statusCols=listOf(column("subject","النطاق",context=true),column("metric","المؤشر"),column("state","الحالة"),column("reason","السبب"))
            val names=rows.associate{it["rowKey"] as String to (map(it["identity"])["label"] as String)}
            val statusRows=metricStatusRows.mapIndexed{i,(rowKey,id,m)->mapOf("id" to "metric-state-"+i,"cells" to mapOf(
                "subject" to text(names[rowKey]?:"إجمالي التقرير"),"metric" to text(labels.getValue(id)),
                "state" to text(m["state"] as String),"reason" to ((m["reasonCode"] as? String)?.let(::text)?:missing("not_available"))))}
            sections.add(mapOf("kind" to "table","id" to "metric-states","title" to "حالات المقاييس غير المكتملة أو المقدرة","columns" to statusCols,"rows" to statusRows))
        }
        sections.add(mapOf("kind" to "signature","id" to "blank-signature","decorativeOnly" to true,"blankLines" to true,"labels" to listOf("المحفظ","المشرف")))
        val model=mapOf<String,Any?>("version" to "0.1","reportType" to s.reportType,"contentHash" to s.contentHash,
            "title" to "الشامل المختصر","locale" to "ar","direction" to "rtl","provenance" to provenance,"sections" to sections)
        val metadata=mapOf<String,Any?>("reportType" to s.reportType,"contentHash" to s.contentHash,"period" to period,"state" to s.state,
            "consistency" to mapOf("state" to s.consistency.state),"pendingLocalEdits" to s.pendingLocalEdits,
            "engineVersion" to s.engineVersion,"contractRevision" to s.contractRevision,"metricVersion" to s.metricVersion)
        val plan=DocumentModelP6BridgeV2.adaptCompactDraft(model,metadata)
        return Staged(ReportCanonicalHasherV2.canonicalizeJcs(model),plan.documentModelHash,plan.table)
    }
}
