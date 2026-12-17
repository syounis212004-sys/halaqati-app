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
    data class Row(val id: String, val cells: List<String>, val summary: Boolean = false, val chartRatio: Double? = null, val rateMeters: Map<Int, Double> = emptyMap(), val categoryChips: Map<Int, Int> = emptyMap(), val chartAmount: java.math.BigDecimal? = null, val chartSeries: List<Double>? = null)
    data class Table(val id: String, val title: String, val columns: List<Column>, val rows: List<Row>, val layout: Layout = Layout.TABLE)
    enum class Layout { TABLE, NOTICE, KPI, IDENTITY, CALENDAR, MATRIX, RANKING, PLAN, AWARD, CHART_DATA, CHART, SIGNATURE }
    data class Brand(val name: String, val dataUri: String?)
    data class Plan(val title: String, val scope: String, val period: String, val watermark: String,
                    val contentHash: String, val family: String, val tables: List<Table>, val brands: List<Brand> = emptyList())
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
            "decimal" -> c.s("display") + ((c["unit"] as? String)?.takeIf { it.isNotBlank() }?.let { " " + it } ?: "")
            "date", "datetime", "range" -> c.s("display")
            "boolean" -> if (c["value"] == true) "نعم" else "لا"
            "missing" -> "غير متاح (" + c.s("reason") + ")"
            else -> error("NATIVE_UNSUPPORTED_CELL")
        }
        return value.also { require(it.length <= 4000) }
    }
    internal fun tableCell(columnId: String, raw: Any?): String {
        val original = cell(raw)
        if (columnId != "rate" && columnId != "sard_rate") return original
        val value = raw.obj()
        return when (value.s("kind")) {
            "integer" -> "$original%"
            "decimal" -> {
                val display = value.s("display")
                val unit = (value["unit"] as? String)?.trim().orEmpty()
                when {
                    display.endsWith('%') || display.endsWith('٪') -> display
                    unit.isEmpty() || unit == "%" -> "$display%"
                    unit == "٪" -> "$display٪"
                    else -> original
                }
            }
            else -> original
        }
    }

    internal fun categoryChip(label: String): Int = when {
        label.contains("سنابل") -> 0
        label.contains("رواد") -> 1
        label.contains("براعم") -> 2
        else -> 3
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
                "table", "chart" -> {
                    val actual = if (section.s("kind") == "chart") section["fallbackTable"].obj() else section
                    val columns = actual.list("columns").map { raw ->
                        val c = raw.obj()
                        Column(c.s("id"), c.s("label"), c["repeatOnHorizontalSplit"] == true || c["requiredContext"] == true)
                    }
                    require(columns.isNotEmpty() && columns.size <= 128)
                    fun rows(raw: List<*>, summary: Boolean) = raw.map { value ->
                        val row = value.obj()
                        val cells = row["cells"].obj()
                        require(cells.keys == columns.map { it.id }.toSet())
                        val meters = columns.mapIndexedNotNull { index, column ->
                            if (column.id != "rate" && column.id != "sard_rate") return@mapIndexedNotNull null
                            val raw = cells.getValue(column.id).obj()
                            if (raw.s("kind") !in setOf("integer", "decimal")) return@mapIndexedNotNull null
                            raw["value"]?.toString()?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { index to it }
                        }.toMap()
                        val text = columns.map { tableCell(it.id, cells.getValue(it.id)) }
                        val chips = columns.mapIndexedNotNull { index, column ->
                            if (column.id == "category" && cells.getValue(column.id).obj().s("kind") == "text")
                                index to categoryChip(text[index]) else null
                        }.toMap()
                        Row(row.s("id"), text, summary, rateMeters = meters, categoryChips = chips)
                    }
                    Table(id, actual.s("title"), columns, rows(actual["summaryRows"] as? List<*> ?: emptyList<Any>(), true) +
                        rows(actual.list("rows"), false),
                        if (section.s("kind") == "chart") Layout.CHART_DATA else layoutFor(family, id))
                }
                "notice" -> Table(id, "ملاحظات التقرير", listOf(Column("message", "البيان")),
                    listOf(Row(id, listOf(section.s("message")))), Layout.NOTICE)
                "kpis" -> Table(id, "المؤشرات", listOf(Column("label", "المؤشر"), Column("value", "القيمة")),
                    section.list("items").map { raw ->
                        val item = raw.obj()
                        val severity = (item["severity"] as? String)?.takeUnless { it == "info" }
                        val label = item.s("label") + (severity?.let { " · " + severityLabel(it) } ?: "")
                        val value = cell(item["cell"]) + (item["delta"]?.let { "\nالتغير: " + cell(it) } ?: "")
                        Row(item.s("id"), listOf(label, value))
                    }, Layout.KPI)
                "identity" -> Table(id, section.s("title"), listOf(Column("label", "البيان"), Column("value", "القيمة")),
                    section.list("fields").mapIndexed { i, raw ->
                        val field = raw.obj()
                        Row("$id-$i", listOf(field.s("label"), cell(field["cell"])))
                    }, Layout.IDENTITY)
                "signature" -> {
                    require(section["decorativeOnly"] == true && section["blankLines"] == true)
                    Table(id, "خانات التوقيع", listOf(Column("label", "الصفة"), Column("signature", "التوقيع")),
                        section.list("labels").mapIndexed { i, label ->
                            Row("$id-$i", listOf(label as String, ""))
                        }, Layout.SIGNATURE)
                }
                else -> error("NATIVE_UNSUPPORTED_SECTION:" + section.s("kind"))
            }
        }
        val withCharts = tables + derivedCharts(model, chosen)
        require(withCharts.size <= 256 && withCharts.sumOf { it.rows.size } <= 20_000)
        require(withCharts.sumOf { it.rows.size.toLong() * it.columns.size } <= 150_000)
        return Plan(model.s("title"), provenance.s("scopeAlias"),
            period.s("from") + " — " + period.s("to"), provenance.s("watermarkText"),
            model.s("contentHash"), family, withCharts, brands(model, family))
    }

    /** Additional visualizations only from explicitly visible, comparable recorded KPIs.
     * Missing metrics are not converted to zero; chart preferences remain authoritative. */
    private fun derivedCharts(model: Map<String, Any?>, chosen: List<Map<String, Any?>>): List<Table> {
        if (model.s("reportType") == "guardian") return emptyList()
        val hidden = ((model["presentation"]?.obj()?.get("hiddenCharts")) as? List<*>)?.toSet().orEmpty()
        fun chart(key: String, title: String, source: String, ids: List<String>): Table? {
            if (key in hidden) return null
            val section = chosen.firstOrNull { it.s("id") == source && it.s("kind") == "kpis" } ?: return null
            val items = section.list("items").map { it.obj() }.associateBy { it.s("id") }
            val ordered = ids.map { items[it] ?: return null }
            val values = ordered.map { item ->
                val c = item["cell"].obj()
                if (c.s("kind") !in setOf("integer", "decimal")) return null
                c["value"].toString().toBigDecimalOrNull()
                    ?.takeIf { it.signum() >= 0 && it.toDouble().isFinite() } ?: return null
            }
            val maximum = values.maxOrNull()?.max(java.math.BigDecimal.ONE) ?: return null
            return Table(key, title, listOf(Column("label", "المؤشر"), Column("value", "القيمة المسجلة")),
                ordered.mapIndexed { index, item ->
                    Row(item.s("id"), listOf(item.s("label"), cell(item["cell"])),
                        chartRatio = values[index].divide(maximum, 12, java.math.RoundingMode.HALF_UP).toDouble(),
                        chartAmount = values[index])
                }, Layout.CHART)
        }
        fun tableChart(key: String, title: String, source: String, labelKey: String, valueKeys: List<String>): Table? {
            if (key in hidden) return null
            val section = chosen.firstOrNull { it.s("id") == source && it.s("kind") == "table" } ?: return null
            val rows = section.list("rows").map { it.obj() }
            if (rows.isEmpty() || rows.size > 366) return null
            val samples = rows.map sample@{ row ->
                val cells = row["cells"].obj()
                val numbers = valueKeys.map { k ->
                    val c = cells[k]?.obj() ?: return null
                    if (c.s("kind") !in setOf("integer", "decimal")) return@sample null
                    c["value"].toString().toBigDecimalOrNull()?.takeIf { it.signum() >= 0 } ?: return@sample null
                }
                numbers
            }
            val totals = samples.map { parts -> parts?.fold(java.math.BigDecimal.ZERO) { sum, value -> sum.add(value) } }
            val maximum = totals.filterNotNull().maxOrNull()?.max(java.math.BigDecimal.ONE) ?: return null
            return Table(key, title, listOf(Column("label", "الفترة / الفئة"), Column("value", "القيمة المسجلة")),
                rows.mapIndexed { index, row ->
                    val cells = row["cells"].obj()
                    val value = totals[index]
                    Row(row.s("id"), listOf(cell(cells[labelKey]), value?.stripTrailingZeros()?.toPlainString() ?: "غير متاح"),
                        chartRatio = value?.divide(maximum, 8, java.math.RoundingMode.HALF_UP)?.toDouble(),
                        chartSeries = if (key == "chart-weekly") samples[index]?.map {
                            it.divide(maximum, 8, java.math.RoundingMode.HALF_UP).toDouble()
                        } else null)
                }, Layout.CHART)
        }
        return listOfNotNull(
            tableChart("chart-weekly", "اتجاه الإنجاز الأسبوعي المسجل", "emerald-weekly", "week", listOf("hifz", "sard", "tathbit")),
            tableChart("chart-categories", "الفئات الطلابية الحالية", "emerald-categories", "category", listOf("count")),
            chart("chart-behavior", "توزيع الحالات التربوية المسجلة", "emerald-education-kpis", listOf(
                "emerald-behavior-normal", "emerald-behavior-good", "emerald-behavior-excellent",
                "emerald-behavior-needs_attention", "emerald-behavior-warning")),
            chart("chart-attendance", "توزيع الحضور المسجل", "emerald-final", listOf(
                "emerald-final-present", "emerald-final-absent", "emerald-final-late", "emerald-final-excused")),
            chart("chart-pages", "الصفحات المسجلة حسب النشاط", "emerald-overview", listOf(
                "emerald-hifz", "emerald-sard", "emerald-tathbit"))
        )
    }

    private fun severityLabel(value: String): String = when (value) {
        "warning" -> "تنبيه"
        "error", "critical", "danger" -> "تحذير"
        "success", "positive" -> "إيجابي"
        "negative" -> "سلبي"
        else -> value
    }

    private fun brands(model: Map<String, Any?>, family: String): List<Brand> {
        if (family == "guardian") return emptyList()
        val branding = model["emeraldBranding"]?.obj() ?: return emptyList()
        return listOf("halaqa", "center").mapNotNull { key ->
            val name = branding[key + "Name"] as? String ?: return@mapNotNull null
            require(name.length <= 300)
            Brand(name, branding[key + "Logo"] as? String)
        }
    }

    private fun layoutFor(family: String, id: String): Layout = when {
        id.startsWith("student-calendar-") -> Layout.CALENDAR
        family in setOf("attendance", "recitation_matrix") && (id.startsWith("records") || id.startsWith("emerald-matrix-") || id.startsWith("emerald-attendance-")) -> Layout.MATRIX
        id.contains("badge") || family == "awards" -> Layout.AWARD
        family in setOf("leaders", "competition") -> Layout.RANKING
        family == "plans" || id.startsWith("emerald-plan") -> Layout.PLAN
        else -> Layout.TABLE
    }

    internal enum class Flow { ORIGINAL, OVERVIEW, DETAIL, FINAL }
    internal data class Placement(val flow: Flow, val order: Int)
    internal fun hasSummaryFlow(plan: Plan): Boolean =
        plan.family in setOf("summary_compact", "summary_analytic", "weekly", "monthly") &&
            plan.tables.any { it.id == "emerald-overview" || it.id == "emerald-basis" }

    /** Keep the canonical table unless each visible value also appears in the chart legend. */
    internal fun categoryChartCarriesAllCells(source: Table, chart: Table): Boolean =
        source.id == "emerald-categories" && source.layout == Layout.TABLE &&
            source.columns.map { it.id } == listOf("category", "count") &&
            chart.id == "chart-categories" && chart.layout == Layout.CHART &&
            source.rows.isNotEmpty() && source.rows.size == chart.rows.size &&
            source.rows.zip(chart.rows).all { (raw, drawn) ->
                raw.id == drawn.id && !raw.summary && raw.cells.size == 2 && raw.cells == drawn.cells
            }

    /** Visual sequence only; never changes what canonical content is visible. */
    internal fun placement(summary: Boolean, table: Table, weekTrend: Boolean? = null): Placement {
        if (!summary) return Placement(Flow.ORIGINAL, 0)
        return when {
            table.id == "emerald-overview" -> Placement(Flow.OVERVIEW, 0)
            table.id == "chart-attendance" -> Placement(Flow.OVERVIEW, 1)
            table.id == "chart-weekly" && weekTrend == false -> Placement(Flow.OVERVIEW, 2)
            table.layout == Layout.NOTICE -> Placement(Flow.OVERVIEW, 3)
            table.id == "emerald-final" -> Placement(Flow.FINAL, 0)
            table.id == "chart-pages" -> Placement(Flow.FINAL, 1)
            table.id == "chart-weekly" && weekTrend == true -> Placement(Flow.FINAL, 2)
            table.id == "chart-categories" -> Placement(Flow.FINAL, 3)
            else -> Placement(Flow.DETAIL, 0)
        }
    }

    /**
     * The four comprehensive Emerald families share two student tables. Their current
     * print layout shows up to 12 columns in landscape or 7 in portrait. Use a smaller
     * landscape minimum only here; long cells still wrap and use measured row heights.
     */
    internal fun reportBands(family: String, table: Table, available: Int, compact: Boolean, landscape: Boolean): List<Band> {
        if (family in setOf("summary_compact", "summary_analytic", "weekly", "monthly") &&
            table.id in setOf("emerald-general_hifz", "emerald-tathbit") && table.layout == Layout.TABLE) {
            return bands(table.columns, available, if (landscape) 52 else 68, if (landscape) 12 else 7)
        }
        val minimum = if (table.layout == Layout.CALENDAR || table.layout == Layout.MATRIX || compact) 68 else 84
        return bands(table.columns, available, minimum)
    }

    /** Every data column occurs exactly once; required context repeats on each horizontal band. */
    fun bands(columns: List<Column>, available: Int, minimum: Int, maxColumns: Int = Int.MAX_VALUE): List<Band> {
        require(columns.isNotEmpty() && available >= minimum && minimum > 0 && maxColumns > 0)
        val capacity = minOf(available / minimum, maxColumns)
        val context = columns.indices.filter { columns[it].repeat }
        val data = columns.indices.filterNot { it in context }
        val groups = if (columns.size <= capacity) listOf(columns.indices.toList()) else {
            require(context.size < capacity && data.isNotEmpty()) { "NATIVE_CONTEXT_TOO_WIDE" }
            data.chunked(capacity - context.size).map { (context + it).sorted() }
        }
        return groups.map { indexes ->
            // Preserve a readable minimum while giving text-rich fields more room than serials.
            val weights = indexes.map { i ->
                when (columns[i].id) {
                    "number", "rank" -> 1
                    "name", "detail", "plan", "badge", "message", "label" -> 4
                    else -> 2
                }
            }
            val extra = available - minimum * indexes.size
            val total = weights.sum()
            val widths = weights.map { minimum + extra * it / total }.toMutableList()
            var rest = available - widths.sum()
            var i = 0
            while (rest > 0) { widths[i % widths.size]++; i++; rest-- }
            Band(indexes, widths)
        }
    }
}
