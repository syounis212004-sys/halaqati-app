package com.mohammedsamir.halaqati.documents.reports.v2.nativepdf

import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2
import com.mohammedsamir.halaqati.domain.report.v2.MinimalJsonParser

/**
 * Experimental projection from the existing canonical diagnostic model.
 * No new metrics, source reads, permissions, or publication. The P6 bridge validates
 * provenance/hash and cell coverage first. Unsupported content fails closed.
 * This is content projection, not proof of Emerald visual equivalence.
 */
internal object NativeReportPlanV2 {
    data class Column(val id: String, val label: String, val repeat: Boolean = false)
    data class Row(val id: String, val cells: List<String>, val summary: Boolean = false)
    data class Table(val id: String, val title: String, val columns: List<Column>, val rows: List<Row>)
    data class Plan(val title: String, val scope: String, val period: String, val watermark: String,
                    val contentHash: String, val family: String, val tables: List<Table>)
    data class Band(val indexes: List<Int>, val widths: List<Int>)

    @Suppress("UNCHECKED_CAST")
    private fun Any?.obj(): Map<String, Any?> {
        require(this is Map<*, *> && keys.all { it is String })
        return this as Map<String, Any?>
    }
    private fun Map<String, Any?>.s(key: String) = get(key) as? String ?: error("NATIVE_STRING:$key")
    private fun Map<String, Any?>.list(key: String) = get(key) as? List<*> ?: error("NATIVE_LIST:$key")
    private fun cell(raw: Any?): String {
        val c = raw.obj()
        val value = when (c.s("kind")) {
            "text" -> c.s("value")
            "integer" -> (c["value"] as Number).toLong().toString()
            "decimal", "date", "datetime", "range" -> c.s("display")
            "boolean" -> if (c["value"] == true) "نعم" else "لا"
            "missing" -> "غير متاح (" + c.s("reason") + ")"
            else -> error("NATIVE_UNSUPPORTED_CELL")
        }
        return value.also { require(it.length <= 4000) }
    }
    fun project(modelJson: String): Plan {
        val validated = DocumentModelP6BridgeV2.adaptLiveDiagnostic(modelJson)
        check(!validated.official && validated.table.provenance.requiresDraftWatermark)
        val model = MinimalJsonParser(modelJson).parse().obj()
        require(model.s("direction") == "rtl" && model.s("locale") == "ar")
        val family = model.s("reportType")
        val provenance = model["provenance"].obj()
        val period = provenance["period"].obj()
        val all = model.list("sections").map { it.obj() }
        val chosen = if (family == "guardian") all else {
            val presentation = model["presentation"]?.obj() ?: error("NATIVE_PRESENTATION_REQUIRED")
            val byId = all.associateBy { it.s("id") }
            val ids = presentation.list("visible").map { it as String }
            require(ids.size == ids.toSet().size)
            ids.map { byId.getValue(it) }
        }
        require(chosen.any { it.s("id") == "diagnostic" })
        val tables = chosen.map { section ->
            val id = section.s("id")
            when (section.s("kind")) {
                "table" -> {
                    val columns = section.list("columns").map { raw ->
                        val c = raw.obj()
                        Column(c.s("id"), c.s("label"), c["repeatOnHorizontalSplit"] == true || c["requiredContext"] == true)
                    }
                    require(columns.isNotEmpty() && columns.size <= 128)
                    fun rows(raw: List<*>, summary: Boolean) = raw.map { value ->
                        val row = value.obj()
                        val cells = row["cells"].obj()
                        require(cells.keys == columns.map { it.id }.toSet())
                        Row(row.s("id"), columns.map { cell(cells.getValue(it.id)) }, summary)
                    }
                    Table(id, section.s("title"), columns, rows(section.list("rows"), false) +
                        rows(section["summaryRows"] as? List<*> ?: emptyList<Any>(), true))
                }
                "notice" -> Table(id, "ملاحظات التقرير", listOf(Column("message", "البيان")),
                    listOf(Row(id, listOf(section.s("message")))))
                "kpis" -> Table(id, "المؤشرات", listOf(Column("label", "المؤشر"), Column("value", "القيمة")),
                    section.list("items").map { raw ->
                        val item = raw.obj()
                        // Deltas/severity require their own visual component rather than being silently dropped.
                        require(item["delta"] == null && item["severity"] in setOf(null, "info"))
                        Row(item.s("id"), listOf(item.s("label"), cell(item["cell"])))
                    })
                "identity" -> Table(id, section.s("title"), listOf(Column("label", "البيان"), Column("value", "القيمة")),
                    section.list("fields").mapIndexed { i, raw ->
                        val field = raw.obj()
                        Row("$id-$i", listOf(field.s("label"), cell(field["cell"])))
                    })
                else -> error("NATIVE_UNSUPPORTED_SECTION:" + section.s("kind"))
            }
        }
        require(tables.size <= 256 && tables.sumOf { it.rows.size } <= 20_000)
        require(tables.sumOf { it.rows.size.toLong() * it.columns.size } <= 150_000)
        return Plan(model.s("title"), provenance.s("scopeAlias"),
            period.s("from") + " — " + period.s("to"), provenance.s("watermarkText"),
            model.s("contentHash"), family, tables)
    }

    /** Every data column occurs exactly once; required context repeats on each horizontal band. */
    fun bands(columns: List<Column>, available: Int, minimum: Int): List<Band> {
        require(columns.isNotEmpty() && available >= minimum && minimum > 0)
        val capacity = available / minimum
        val context = columns.indices.filter { columns[it].repeat }
        val data = columns.indices.filterNot { it in context }
        val groups = if (columns.size <= capacity) listOf(columns.indices.toList()) else {
            require(context.size < capacity && data.isNotEmpty()) { "NATIVE_CONTEXT_TOO_WIDE" }
            data.chunked(capacity - context.size).map { (context + it).sorted() }
        }
        return groups.map { indexes ->
            val base = available / indexes.size
            Band(indexes, indexes.indices.map { base + if (it < available % indexes.size) 1 else 0 })
        }
    }
}
