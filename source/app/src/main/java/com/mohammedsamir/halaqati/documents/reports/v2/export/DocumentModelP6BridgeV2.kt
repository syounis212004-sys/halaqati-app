package com.mohammedsamir.halaqati.documents.reports.v2.export

import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser
import com.mohammedsamir.halaqati.documents.reports.v2.export.*

/** Shared typed P4 -> P6 conversion. Always private draft staging, never publication authority. */
internal object DocumentModelP6BridgeV2 {
    data class Plan(val table: ExportTableV2, val documentModelHash: String, val sectionIds: List<String>,
        val tableIds: List<String>, val official: Boolean = false, val csvFullDocument: Boolean = false)
    @Suppress("UNCHECKED_CAST")
    private fun Any?.obj(): Map<String, Any?> = (this as? Map<*, *>)?.let {
        require(it.keys.all { k -> k is String }); it as Map<String, Any?>
    } ?: error("EXPECTED_OBJECT")
    private fun Map<String, Any?>.s(k:String)=this[k] as? String ?: error("EXPECTED_STRING:$k")
    private fun Map<String, Any?>.b(k:String)=this[k] as? Boolean ?: error("EXPECTED_BOOLEAN:$k")
    private fun Map<String, Any?>.list(k:String)=(this[k] as? List<*>) ?: error("EXPECTED_LIST:$k")
    private fun id(s:String):String { require(s.isNotBlank() && s.length<=160 && s.none { it=='\n'||it=='\r'||it=='\u0000' }){"INVALID_ID"};return s }
    private fun unique(ids:List<String>) { require(ids.size==ids.toSet().size){"DUPLICATE_ID"} }
    private fun cell(raw:Any?):ExportCellV2 {
        val c=raw.obj()
        return when(c.s("kind")) {
            "text" -> ExportCellV2.TextCell(c.s("value"))
            "integer" -> {
                val n=c["value"]; require(n is Int||n is Long){"INVALID_INTEGER"}
                val v=(n as Number).toLong();require(v in -9007199254740991L..9007199254740991L)
                ExportCellV2.NumericCell.of(v)
            }
            "decimal" -> ExportCellV2.NumericCell.ofDecimal(c.s("value"),c.s("display"),c["unit"] as String?,
                (c["formatHint"] as? String)?.let { h -> NumericFormatHintV2.values().single { it.wireName==h } } ?: NumericFormatHintV2.PLAIN)
            "date" -> ExportCellV2.DateCell(c.s("iso"),c.s("display"),c.s("timezone"))
            "datetime" -> ExportCellV2.DateTimeCell(c.s("iso"),c.s("display"),c.s("timezone"))
            "range" -> ExportCellV2.RangeCell(c.s("start"),c.s("end"),c.s("display"))
            "boolean" -> ExportCellV2.BooleanCell(c.b("value"))
            "missing" -> ExportCellV2.MissingCell(c.s("reason"),"غير متاح ("+c.s("reason")+")")
            else -> error("UNSUPPORTED_CELL")
        }
    }
    private fun table(t:Map<String,Any?>):ExportSectionV2.TableSection {
        require(t.s("kind")=="table")
        val cols=t.list("columns").map { raw ->
            val c=raw.obj()
            val priority=(c["priority"] as? Number)?.toLong()?.also { require(it in 0..Int.MAX_VALUE.toLong()) }?.toInt()
            ExportColumnV2(id(c.s("id")),c.s("label"),c["unit"] as String?,c.b("requiredContext"),c.b("repeatOnHorizontalSplit"),c.s("kind"),c["align"] as String?,priority,c["groupId"] as String?)
        }
        require(cols.isNotEmpty()); unique(cols.map{it.id})
        val colIds=cols.map{it.id}.toSet()
        fun rows(raw:List<*>):List<ExportRowV2> = raw.map { item ->
            val r=item.obj();val cells=r["cells"].obj();require(cells.keys==colIds){"CELL_COVERAGE"}
            ExportRowV2.keyed(id(r.s("id")),cols.associate { it.id to cell(cells[it.id]) })
        }
        val rows=rows(t.list("rows"));val sums=rows((t["summaryRows"] as? List<*>)?:emptyList<Any>())
        unique((rows+sums).map{it.id})
        return ExportSectionV2.TableSection(id(t.s("id")),t.s("title"),cols,rows,sums)
    }
    fun adaptSynthetic(model:Map<String,Any?>, snapshot:Map<String,Any?>):Plan =
        adapt(model,snapshot,mode="synthetic")

    /** Only the internal compact projector generates this model from its candidate snapshot. */
    internal fun adaptCompactDraft(model:Map<String,Any?>, snapshot:Map<String,Any?>):Plan =
        adapt(model,snapshot,mode="compact")

    /** Self-hash binds the diagnostic presentation, not permission or official provenance. */
    internal fun adaptLiveDiagnostic(modelJson:String, visibleOnly:Boolean=false, raw:Boolean=false):Plan {
        require(modelJson.length<=8_000_000)
        val m=MinimalJsonParser(modelJson).parse().obj()
        require(ReportCanonicalHasherV2.canonicalizeJcs(m)==modelJson)
        val hash=ReportCanonicalHasherV2.sha256Hex("live-diagnostic-v1:"+ReportCanonicalHasherV2.canonicalizeJcs(m-"contentHash"))
        require(hash==m.s("contentHash")){"MODEL_HASH_MISMATCH"}
        val p=m["provenance"].obj()
        require(p.s("snapshotState")=="partial"&&p.s("consistencyState")=="unverified"&&!p.b("pendingLocalEdits"))
        if (m.s("reportType") == "guardian") {
            require(p.list("warningCodes") == listOf("LIVE_DIAGNOSTIC_ONLY", "SINGLE_CHILD_PREVIEW"))
            val sections = m.list("sections").map { it.obj() }
            require(sections.all { it.s("kind") in setOf("notice", "kpis", "table") })
            val tables = sections.filter { it.s("kind") == "table" }
            require(tables.map { it.s("id") } in listOf(
                listOf("recorded-guardian"),
                listOf("recorded-attendance", "recorded-recitation", "recorded-behavior")
            ))
            val names = mutableSetOf<String>()
            for (table in tables) {
                require(table["summaryRows"] == null)
                require(table.list("columns").map { it.obj().s("id") } == listOf("name", "date", "detail"))
                for (row in table.list("rows")) {
                    names.add(row.obj()["cells"].obj()["name"].obj().s("value"))
                }
            }
            require(names.size <= 1)
        } else require(p.list("warningCodes")==listOf("LIVE_DIAGNOSTIC_ONLY"))
        val source=mapOf("reportType" to m.s("reportType"),"contentHash" to hash,
            "state" to "partial","consistency" to mapOf("state" to "unverified"),"pendingLocalEdits" to false,
            "period" to p["period"].obj(),"engineVersion" to "v2.0",
            "contractRevision" to 2,"metricVersion" to "recorded-evidence-v1")
        require(!(visibleOnly && raw))
        val all = m.list("sections").map { it.obj() }
        unique(all.map { id(it.s("id")) })
        val selected = when {
            m.s("reportType") == "guardian" -> all
            raw -> {
                val records = all.filter {
                    val key = it.s("id")
                    it.s("kind") == "table" && (key == "records" || key.startsWith("recorded-") ||
                        key.startsWith("emerald-appendix-") || key == "emerald-badges")
                }
                if (records.isEmpty()) all else all.filter { it.s("kind") == "notice" || it in records }
            }
            visibleOnly && m["presentation"] != null -> {
                val byId = all.associateBy { it.s("id") }
                m["presentation"].obj().list("visible").map { byId.getValue(it as String) }
            }
            else -> all
        }
        return adapt(m,source,mode="diagnostic",selected=selected)
    }

    private fun adapt(model:Map<String,Any?>, snapshot:Map<String,Any?>, mode:String, selected:List<Map<String,Any?>>?=null):Plan {
        val family=model.s("reportType")
        require(model.s("version")=="0.1"&&(family!="guardian" || mode=="diagnostic")){"GUARDIAN_OR_UNSUPPORTED_MODEL"}
        require(snapshot.s("reportType")==family&&snapshot.s("contentHash")==model.s("contentHash")){"SOURCE_MISMATCH"}
        val p=model["provenance"].obj(); val period=p["period"].obj()
        require(p.s("watermarkText").isNotBlank()){"DRAFT_MARKER_REQUIRED"}
        when(mode){
            "synthetic" -> require(p.s("scopeAlias")=="عينة اصطناعية"){"SYNTHETIC_ONLY"}
            "compact" -> require(family=="summary_compact"&&p.s("scopeAlias")=="النطاق المحدد"&&p.s("watermarkText")==CompactReportProjectionV2.DRAFT){"COMPACT_DRAFT_ONLY"}
            "diagnostic" -> require(
                family in setOf(
                    "summary_compact", "summary_analytic", "recitation_matrix", "recitation_log",
                    "weekly", "monthly", "plans", "individual", "student_trend", "attendance",
                    "behavior_individual", "behavior_group", "points", "leaders", "awards",
                    "program", "course_completion", "competition", "guardian"
                ) && p.s("watermarkText") == "مسودة سجلات مباشرة — غير معتمدة رسميًا" &&
                    p.s("snapshotState") == "partial" && p.s("consistencyState") == "unverified"
            ) { "LIVE_DIAGNOSTIC_ONLY" }
            else -> error("UNSUPPORTED_CONVERSION_MODE")
        }
        require(p.s("snapshotState")==snapshot.s("state")&&p.s("consistencyState")==snapshot["consistency"].obj().s("state")&&p.b("pendingLocalEdits")==snapshot.b("pendingLocalEdits")&&period==snapshot["period"].obj()){"SOURCE_PROVENANCE_MISMATCH"}
        val sections=selected ?: model.list("sections").map{it.obj()};unique(sections.map{id(it.s("id"))})
        val marker=when(mode){"synthetic"->"SYNTHETIC_ONLY";"compact"->"STAGED_CANDIDATE_ONLY";else->"LIVE_DIAGNOSTIC_ONLY"}
        require(sections.any { it["kind"]=="notice"&&it["code"]==marker }){"DRAFT_MARKER"}
        val tables=mutableListOf<ExportSectionV2.TableSection>();val extras=mutableListOf<ExportSectionV2>();val kpis=mutableListOf<ExportKpiV2>();val signatures=mutableListOf<String>()
        for(s in sections) when(s.s("kind")) {
            "table" -> { val t=table(s);tables.add(t);extras.add(t) }
            "chart" -> { val t=table(s["fallbackTable"].obj());tables.add(t);extras.add(t) }
            "identity" -> extras.add(ExportSectionV2.IdentitySection(id(s.s("id")),s.s("title"),s.list("fields").map { f -> val v=f.obj();ExportSectionV2.IdentityFieldV2(v.s("label"),cell(v["cell"])) }))
            "notice" -> extras.add(ExportSectionV2.NoticeSection(id(s.s("id")),s.s("severity"),s.s("code"),s.s("message")))
            "kpis" -> for(raw in s.list("items")) {val k=raw.obj();kpis.add(ExportKpiV2(id(k.s("id")),k.s("label"),cell(k["cell"]),delta=k["delta"]?.let{cell(it)},severity=k["severity"] as? String? ?: "info"))}
            "signature" -> {require(s.b("decorativeOnly")&&s.b("blankLines")){"SIGNATURE_POLICY"};signatures.addAll(s.list("labels").map{it as String})}
            else -> error("UNSUPPORTED_SECTION")
        }
        unique(tables.map{it.id});unique(extras.map{it.id});unique(kpis.map{it.id})
        val primary=tables.firstOrNull() ?: error("P6_REQUIRES_PRIMARY_TABLE")
        val prov=ExportProvenanceV2(reportType=family,scopeAlias=p.s("scopeAlias"),periodFrom=period.s("from"),periodTo=period.s("to"),
            timezone=period.s("timezone"),displayTimezone=p.s("displayTimezone"),engineVersion=snapshot.s("engineVersion"),
            contractRevision=(snapshot["contractRevision"] as Number).toInt(),metricVersion=snapshot.s("metricVersion"),contentHash=model.s("contentHash"),
            snapshotState=p.s("snapshotState"),consistencyState=p.s("consistencyState"),pendingLocalEdits=p.b("pendingLocalEdits"),asOf=p.s("generatedAtUtc"),
            warningCodes=p.list("warningCodes").map{it as String},watermarkText=p.s("watermarkText"),redactedFieldCodes=p.list("redactedFieldCodes").map{it as String},locale=model.s("locale"),direction=model.s("direction"))
        val payload=ExportTableV2(id=primary.id,title=if(mode=="diagnostic")model.s("title")+" — "+primary.title else model.s("title"),columns=primary.columns,rows=primary.rows,summaryRows=primary.summaryRows,provenance=prov,
            kpis=kpis.toList(),additionalSections=extras.filterNot{it===primary},signatureLabels=signatures.toList())
        return Plan(payload,ReportCanonicalHasherV2.sha256Hex(ReportCanonicalHasherV2.canonicalizeJcs(model)),sections.map{it.s("id")},tables.map{it.id})
    }
}
