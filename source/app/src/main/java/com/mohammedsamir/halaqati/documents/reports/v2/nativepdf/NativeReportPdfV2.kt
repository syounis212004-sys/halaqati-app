package com.mohammedsamir.halaqati.documents.reports.v2.nativepdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.Path
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Base64
import com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Isolated native staging candidate. Not called by production UI or export.
 * No network, WebView, persistence, or publication. A private file is removed
 * on every exit. Rejects unsupported decorative options instead of losing them.
 */
internal object NativeReportPdfV2 {
    data class Staged(val bytes: ByteArray, val pages: Int, val renderedCells: Long, val measureMs: Long = 0, val writeMs: Long = 0, val verifyMs: Long = 0,
                      val sharedCategoryCells: Long = 0, val sharedWeekCells: Long = 0)
    private data class KpiTile(val label: StaticLayout, val value: StaticLayout, val highlighted: Boolean)
    private data class RingSlice(val label: StaticLayout, val value: StaticLayout, val share: Double, val color: Int)
    private data class Ring(val total: StaticLayout, val inside: Boolean, val slices: List<RingSlice>)
    private data class WeekMark(val label: StaticLayout, val value: StaticLayout, val ratio: Double?, val series: List<Double>?)
    private data class WeekPlot(val points: List<WeekMark>, val legend: List<StaticLayout>, val trend: Boolean)
    private data class CategoryBar(val label: StaticLayout, val value: StaticLayout, val ratio: Double?, val color: Int)
    private data class Row(val cells: List<StaticLayout>, val height: Int, val summary: Boolean, val chartRatio: Double? = null, val counted: Boolean = true, val rateMeters: Map<Int, Double> = emptyMap(), val categoryChips: Map<Int, Int> = emptyMap(), val kpis: List<KpiTile> = emptyList(), val ring: Ring? = null, val week: WeekPlot? = null, val category: CategoryBar? = null, val notice: StaticLayout? = null)
    private data class Page(val title: String, val widths: List<Int>, val header: Row?, val rows: List<Row>,
                            val kind: NativeReportPlanV2.Layout, val placement: NativeReportPlanV2.Placement)
    private data class Strip(val fragments: List<Page>, val paneWidth: Int, val height: Int)
    suspend fun stage(context: Context, modelJson: String, style: LivePremiumStyle,
                      compact: Boolean, economic: Boolean, landscape: Boolean): Staged =
        withContext(Dispatchers.IO) {
            require(style == LivePremiumStyle.decode(style.encode())) { "NATIVE_STYLE_INVALID" }
            val job = coroutineContext
            job.ensureActive()
            val started = android.os.SystemClock.elapsedRealtime()
            val plan = NativeReportPlanV2.project(modelJson)
            val shortLong = when (style.paper) {
                "A4" -> 595 to 842
                "A3" -> 842 to 1191
                "Letter" -> 612 to 792
                else -> error("NATIVE_PAPER")
            }
            val (width, height) = if (landscape) shortLong.second to shortLong.first else shortLong
            val margin = when (style.margins) { "narrow" -> 23; "balanced" -> 26; "wide" -> 40; else -> error("NATIVE_MARGIN") }
            val available = width - 2 * margin
            val bodyBottom = height - margin - 26
            val pad = if (compact) 4 else 7
            val accent = if (economic) Color.BLACK else Color.parseColor(style.accent)
            val cairo = Typeface.createFromAsset(context.assets, "documents/cairo.ttf")
            fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = if (bold) Typeface.create(cairo, Typeface.BOLD) else cairo
                textSize = size
                this.color = color
            }
            // Existing StyleConfig defines font size in CSS px (96 dpi); PDF uses points (72 dpi).
            val bodySizePt = style.fontSize.toFloat() * 0.75f
            val normal = paint(bodySizePt, Color.rgb(30, 39, 36), style.bold)
            val headerPaint = paint(bodySizePt, if (economic) Color.rgb(34, 34, 34) else Color.rgb(22, 76, 56), true)
            val titlePaint = paint(17f, accent, true)
            val subtitlePaint = paint(11f, accent)
            val kpiLabelPaint = paint(maxOf(7.5f, bodySizePt * .86f),
                if (economic) Color.DKGRAY else 0xff386650.toInt(), true)
            val kpiValuePaint = paint(maxOf(17.25f, bodySizePt * 1.5f), accent, true)
            val kpiGap = 6
            val kpiPad = 8
            val kpiIcon = 15
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)
            // Vector sheet palette from Emerald; no per-page raster asset.
            val sheetPaint = if (economic) null else Paint().apply {
                shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(0xffccebdd.toInt(), 0xfff4faf6.toInt(), 0xffdeefe5.toInt()),
                    floatArrayOf(0f, .46f, 1f), Shader.TileMode.CLAMP)
            }
            fun drawSheet(canvas: Canvas) {
                val background = sheetPaint
                if (background == null) canvas.drawColor(Color.WHITE)
                else canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), background)
            }
            val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            data class LayoutKey(val text: String, val paint: TextPaint, val width: Int)
            // Render-local bounded cache: repeated labels, dates and short Arabic cells.
            val layouts = object : LinkedHashMap<LayoutKey, StaticLayout>(512, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LayoutKey, StaticLayout>?): Boolean = size > 512
            }
            fun layout(text: String, p: TextPaint, w: Int): StaticLayout {
                require(text.length <= 4000 && w > 0)
                val key = if (text.length <= 96) LayoutKey(text, p, w) else null
                key?.let { layouts[it] }?.let { return it }
                val result = StaticLayout.Builder.obtain(text, 0, text.length, p, w)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(true).build()
                if (key != null) layouts[key] = result
                return result
            }
            fun measure(values: List<String>, widths: List<Int>, p: TextPaint, summary: Boolean = false, chartRatio: Double? = null, counted: Boolean = true, rateMeters: Map<Int, Double> = emptyMap(), categoryChips: Map<Int, Int> = emptyMap()): Row {
                require(values.size == widths.size)
                val cells = values.mapIndexed { i, text -> layout(text, p, widths[i] - 2 * pad) }
                return Row(cells, max(if (compact) 22 else 29, cells.maxOf { it.height } + 2 * pad + (if (chartRatio != null || rateMeters.isNotEmpty()) 7 else 0)), summary, chartRatio, counted, rateMeters, categoryChips)
            }
            // Measure actual header content before pagination so longer Arabic names and
            // report titles neither overlap nor force an artificial fixed-height rejection.
            val title = layout(plan.title, titlePaint, available)
            val scope = layout((if (style.showHeader) "حلقاتي · " else "") + plan.scope + "  |  " + plan.period, normal, available)
            val watermark = layout(plan.watermark, subtitlePaint, available)
            val brandText = if (style.showHeader || style.cover) plan.brands.map { it.name }.distinct().joinToString(" · ") else ""
            val brandLayout = layout(brandText, normal, available - 100)
            val titleY = margin
            val scopeY = titleY + title.height + 4
            val watermarkY = scopeY + scope.height + 4
            val brandY = watermarkY + watermark.height + 4
            val brandHeight = if (style.showHeader && (brandText.isNotBlank() || (style.organizationLogos && plan.brands.any { it.dataUri != null }))) maxOf(30, brandLayout.height) + 4 else 0
            val bodyTop = brandY + brandHeight + 8
            require(bodyBottom - bodyTop >= 100) { "NATIVE_HEADER_TOO_TALL" }
            val pages = mutableListOf<Page>()
            var measuredCells = 0L
            var expectedCells = 0L
            var drawnCells = 0L
            var sharedCategoryCells = 0L
            var sharedWeekCells = 0L
            val ringWidth = 128
            val ringLegendWidth = minOf(173, available - ringWidth - 26)
            val categoryLabelWidth = minOf(180, available / 3)
            val categoryValueWidth = 46
            val categoryColors = if (economic)
                intArrayOf(0xff353535.toInt(), 0xff646464.toInt(), 0xff8d8d8d.toInt(), 0xffaaaaaa.toInt(), 0xffbcbcbc.toInt())
            else intArrayOf(0xff11825d.toInt(), 0xff507eab.toInt(), 0xff9270a5.toInt(), 0xffbd414a.toInt(), 0xffd4ad64.toInt())
            val ringValueWidth = 54
            val summaryFlow = NativeReportPlanV2.hasSummaryFlow(plan)
            val pairedWidth = (available - 10) / 2
            val pairedCharts = summaryFlow && landscape && pairedWidth >= ringWidth + ringLegendWidth + 26 &&
                plan.tables.any { it.id == "chart-attendance" } && plan.tables.any { it.id == "chart-pages" } &&
                plan.tables.any { table -> table.id == "chart-weekly" && table.rows.size in 1..6 &&
                    table.rows.all { it.cells[0].length <= 25 && it.cells[1].length <= 10 } }
            val completeCategoryChart = if (summaryFlow) plan.tables.firstOrNull { it.id == "chart-categories" } else null
            val notices = if (summaryFlow) plan.tables.filter { it.layout == NativeReportPlanV2.Layout.NOTICE } else emptyList()
            if (notices.isNotEmpty()) {
                val noticeTitle = "ملاحظات التقرير"
                val usable = bodyBottom - bodyTop - layout(noticeTitle, subtitlePaint, available).height - 10
                val rows = notices.flatMap { table ->
                    table.rows.map { row ->
                        job.ensureActive()
                        val body = layout(row.cells.single(), normal, available - 16)
                        val h = body.height + 5
                        require(h <= usable) { "NATIVE_NOTICE_TOO_TALL" }
                        expectedCells++
                        measuredCells++
                        Row(emptyList(), h, summary = false, notice = body)
                    }
                }
                require(expectedCells <= 150_000)
                var stack = mutableListOf<Row>()
                var occupied = 0
                fun appendNotices() {
                    if (stack.isEmpty()) return
                    require(pages.size < 300)
                    pages.add(Page(noticeTitle, emptyList(), null, stack.toList(), NativeReportPlanV2.Layout.NOTICE,
                        NativeReportPlanV2.Placement(NativeReportPlanV2.Flow.OVERVIEW, 3)))
                    stack = mutableListOf()
                    occupied = 0
                }
                for (row in rows) {
                    if (occupied + row.height > usable) appendNotices()
                    stack.add(row)
                    occupied += row.height
                }
                appendNotices()
            }
            for (table in plan.tables) {
                if (summaryFlow && table.layout == NativeReportPlanV2.Layout.NOTICE) continue
                if (completeCategoryChart != null && NativeReportPlanV2.categoryChartCarriesAllCells(table, completeCategoryChart)) {
                    sharedCategoryCells = table.rows.size.toLong() * table.columns.size
                    continue
                }
                val placement = NativeReportPlanV2.placement(summaryFlow, table)
                if (table.id == "chart-categories" && table.layout == NativeReportPlanV2.Layout.CHART) {
                    val room = bodyBottom - bodyTop - layout(table.title, subtitlePaint, available).height - 10
                    var lines = mutableListOf<Row>()
                    var used = 0
                    for ((index, entry) in table.rows.withIndex()) {
                        job.ensureActive()
                        check(entry.cells.size == 2)
                        val label = layout(entry.cells[0], normal, categoryLabelWidth)
                        val value = layout(entry.cells[1], headerPaint, categoryValueWidth)
                        val lineHeight = maxOf(34, maxOf(label.height, value.height) + 12)
                        require(lineHeight <= room) { "NATIVE_CATEGORY_TOO_TALL" }
                        if (used + lineHeight > room) {
                            require(pages.size < 300) { "NATIVE_PAGE_LIMIT" }
                            pages.add(Page(table.title, emptyList(), null, lines, table.layout, placement))
                            lines = mutableListOf()
                            used = 0
                        }
                        lines.add(Row(emptyList(), lineHeight, summary = false,
                            category = CategoryBar(label, value, entry.chartRatio, categoryColors[index % categoryColors.size])))
                        used += lineHeight
                        expectedCells += 2
                        measuredCells += 2
                        require(expectedCells <= 150_000) { "NATIVE_CELL_LIMIT" }
                    }
                    require(pages.size < 300) { "NATIVE_PAGE_LIMIT" }
                    pages.add(Page(table.title, emptyList(), null, lines, table.layout, placement))
                    continue
                }
                if (table.id == "chart-weekly" && table.layout == NativeReportPlanV2.Layout.CHART) {
                    val columns = if (landscape) 12 else 8
                    val period = Regex("""\d{4}-\d{2}-(\d{2})\s+—\s+\d{4}-\d{2}-(\d{2})""")
                    val weekLegend = listOf("حفظ", "سرد", "تثبيت").map { layout(it, kpiLabelPaint, 48) }
                    val fullRangeTable = plan.tables.firstOrNull { it.id == "emerald-weekly" }
                    var plotsShowAllTotals = summaryFlow && fullRangeTable != null &&
                        fullRangeTable.columns.firstOrNull()?.id == "week" &&
                        fullRangeTable.rows.filterNot { it.summary }.map { it.id to it.cells.firstOrNull() } ==
                            table.rows.map { it.id to it.cells.firstOrNull() }
                    for (chunk in table.rows.chunked(columns)) {
                        job.ensureActive()
                        val tickWidth = ((if (pairedCharts) pairedWidth else available) - 40) / chunk.size - 6
                        val points = chunk.map { r ->
                            val label = period.matchEntire(r.cells[0])?.let { "${it.groupValues[1]}–${it.groupValues[2]}" } ?: r.cells[0]
                            WeekMark(layout(label, kpiLabelPaint, tickWidth), layout(r.cells[1], kpiLabelPaint, tickWidth),
                                r.chartRatio, r.chartSeries)
                        }
                        plotsShowAllTotals = plotsShowAllTotals && points.all { it.ratio != null && it.value.lineCount == 1 }
                        val minHeight = 143 + points.maxOf { it.label.height } + weekLegend.maxOf { it.height }
                        for (trend in listOf(false, true)) {
                            val heading = if (trend) "اتجاه الإنجاز الأسبوعي" else "الإنجاز المسجل حسب الأسبوع"
                            require(pages.size < 300 && minHeight + layout(heading, subtitlePaint, available).height + 10 <= bodyBottom - bodyTop) {
                                "NATIVE_WEEK_CHART_TOO_TALL"
                            }
                            pages.add(Page(heading, emptyList(), null,
                                listOf(Row(emptyList(), minHeight, summary = false, counted = false,
                                    week = WeekPlot(points, weekLegend, trend))), table.layout,
                                NativeReportPlanV2.placement(summaryFlow, table, trend)))
                        }
                    }
                    // Canonical full ranges remain in the source table. Skip only the derived
                    // duplicate when every total is printed as a chart label.
                    if (plotsShowAllTotals) {
                        sharedWeekCells = table.rows.size.toLong() * table.columns.size
                        continue
                    }
                }
                if ((table.id == "chart-attendance" || table.id == "chart-pages") && table.layout == NativeReportPlanV2.Layout.CHART) {
                    val amounts = table.rows.map { checkNotNull(it.chartAmount) }
                    val total = amounts.fold(java.math.BigDecimal.ZERO) { sum, v -> sum.add(v) }
                    val colors = when {
                        economic -> intArrayOf(0xff272727.toInt(), 0xff545454.toInt(), 0xff797979.toInt(), 0xffaaaaaa.toInt())
                        table.id == "chart-attendance" -> intArrayOf(0xff11825d.toInt(), 0xffb94049.toInt(), 0xffd4ad64.toInt(), 0xff9aaea1.toInt())
                        else -> intArrayOf(0xff11825d.toInt(), 0xff507eab.toInt(), 0xff9270a5.toInt())
                    }
                    val slices = table.rows.mapIndexed { index, row ->
                        RingSlice(
                            layout(row.cells[0], normal, ringLegendWidth - ringValueWidth - 18),
                            layout(row.cells[1], headerPaint, ringValueWidth),
                            if (total.signum() == 0) 0.0
                            else amounts[index].divide(total, 12, java.math.RoundingMode.HALF_UP).toDouble(),
                            colors[index],
                        )
                    }
                    val formattedTotal = total.setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                    val centeredTotal = layout(formattedTotal, kpiLabelPaint, 72)
                    val inside = centeredTotal.lineCount == 1
                    val measuredTotal = if (inside) centeredTotal else layout("المجموع: $formattedTotal", headerPaint, available - 24)
                    val blockHeight = maxOf(126, slices.sumOf { maxOf(it.label.height, it.value.height) + 6 } + 24) +
                        (if (inside) 0 else measuredTotal.height + 10)
                    val capacity = bodyBottom - bodyTop - layout(table.title, subtitlePaint, available).height - 10
                    require(blockHeight <= capacity) { "NATIVE_RING_TOO_TALL" }
                    expectedCells += slices.size.toLong() * 2
                    measuredCells += slices.size.toLong() * 2
                    require(expectedCells <= 150_000 && pages.size < 300)
                    val circle = Ring(measuredTotal, inside, slices)
                    pages.add(Page(table.title, emptyList(), null,
                        listOf(Row(emptyList(), blockHeight, summary = false, ring = circle)), table.layout, placement))
                    continue
                }
                if (table.layout == NativeReportPlanV2.Layout.KPI && table.rows.isNotEmpty()) {
                    val span = if (landscape) 4 else 2
                    val widthPerTile = (available - (span - 1) * kpiGap) / span
                    val widths = List(span) { widthPerTile }
                    val capacity = bodyBottom - bodyTop - layout(table.title, subtitlePaint, available).height - 10
                    val expectedKpiCells = table.rows.size.toLong() * 2
                    expectedCells += expectedKpiCells
                    require(expectedCells <= 150_000) { "NATIVE_CELL_LIMIT" }
                    var pack = mutableListOf<Row>()
                    var packedHeight = 0
                    for ((index, group) in table.rows.chunked(span).withIndex()) {
                        job.ensureActive()
                        val cards = group.mapIndexed { column, row ->
                            require(row.cells.size == 2)
                            KpiTile(
                                layout(row.cells[0], kpiLabelPaint, widthPerTile - 2 * kpiPad - kpiIcon - 4),
                                layout(row.cells[1], kpiValuePaint, widthPerTile - 2 * kpiPad),
                                highlighted = index == 0 && column == 0,
                            )
                        }
                        val tileHeight = maxOf(54, cards.maxOf {
                            2 * kpiPad + maxOf(it.label.height, kpiIcon) + 3 + it.value.height
                        })
                        val rowHeight = tileHeight + kpiGap
                        require(rowHeight <= capacity) { "NATIVE_KPI_ROW_TOO_TALL" }
                        if (packedHeight + rowHeight > capacity) {
                            require(pages.size < 300) { "NATIVE_PAGE_LIMIT" }
                            pages.add(Page(table.title, widths, null, pack, table.layout, placement))
                            pack = mutableListOf()
                            packedHeight = 0
                        }
                        pack.add(Row(emptyList(), rowHeight, summary = false, kpis = cards))
                        packedHeight += rowHeight
                        measuredCells += cards.size.toLong() * 2
                    }
                    require(pages.size < 300) { "NATIVE_PAGE_LIMIT" }
                    pages.add(Page(table.title, widths, null, pack, table.layout, placement))
                    continue
                }
                val bands = NativeReportPlanV2.reportBands(plan.family, table, available, compact, landscape)
                for ((bandIndex, band) in bands.withIndex()) {
                    job.ensureActive()
                    val heading = table.title + (if (table.layout == NativeReportPlanV2.Layout.CHART_DATA) " · بيانات الرسم" else "") + if (bands.size > 1) " — ${bandIndex + 1}/${bands.size}" else ""
                    val headingLayout = layout(heading, subtitlePaint, available)
                    require(headingLayout.height < bodyBottom - bodyTop - 40) { "NATIVE_SECTION_TITLE_TOO_LONG" }
                    val header = measure(band.indexes.map { table.columns[it].label }, band.widths, headerPaint, counted = false)
                    expectedCells += table.rows.size.toLong() * band.indexes.size
                    require(expectedCells <= 150_000) { "NATIVE_CELL_LIMIT" }
                    val capacity = bodyBottom - bodyTop - header.height - headingLayout.height - 10
                    require(capacity > 0)
                    var used = 0
                    var current = mutableListOf<Row>()
                    fun flush() {
                        require(pages.size < 300) { "NATIVE_PAGE_LIMIT" }
                        pages.add(Page(heading, band.widths, header, current.toList(), table.layout, placement))
                        current = mutableListOf()
                        used = 0
                    }
                    if (table.rows.isEmpty()) {
                        val message = List(band.indexes.size) { i -> if (i == 0) "لا توجد سجلات مرئية" else "" }
                        val row = measure(message, band.widths, normal, counted = false)
                        require(row.height <= capacity)
                        current.add(row)
                    } else for (row in table.rows) {
                        job.ensureActive()
                        val bandMeters = if (row.rateMeters.isEmpty()) emptyMap() else band.indexes
                            .mapIndexedNotNull { local, absolute -> row.rateMeters[absolute]?.let { local to it } }.toMap()
                        val bandChips = if (row.categoryChips.isEmpty()) emptyMap() else band.indexes
                            .mapIndexedNotNull { local, absolute -> row.categoryChips[absolute]?.let { local to it } }.toMap()
                        val rowLayout = measure(band.indexes.map { row.cells[it] }, band.widths, normal,
                            row.summary, row.chartRatio, rateMeters = bandMeters, categoryChips = bandChips)
                        // Match the Emerald calendar's 19 mm day tiles, without clipping wrapped content.
                        val measured = if (table.layout == NativeReportPlanV2.Layout.CALENDAR && rowLayout.height < 54)
                            rowLayout.copy(height = 54) else rowLayout
                        require(measured.height <= capacity) { "NATIVE_ROW_TOO_TALL" }
                        if (used + measured.height > capacity) flush()
                        current.add(measured)
                        used += measured.height
                        measuredCells += band.indexes.size
                    }
                    flush()
                }
            }
            require(pages.isNotEmpty() && measuredCells == expectedCells) { "NATIVE_MEASURED_CELL_COVERAGE" }
            // Pack complete measured fragments in sequence. Each fragment repeats its own
            // header; no split inside a measured row, and no section is skipped.
            val sheets = mutableListOf<MutableList<Strip>>()
            var remaining = 0
            fun fragmentHeight(fragment: Page, width: Int): Int =
                layout(fragment.title, subtitlePaint, width).height + 10 +
                    (fragment.header?.height ?: 0) + fragment.rows.sumOf { it.height }
            val ordered = pages.sortedWith(compareBy<Page> { it.placement.flow.ordinal }.thenBy { it.placement.order })
            var previousFlow: NativeReportPlanV2.Flow? = null
            var index = 0
            while (index < ordered.size) {
                val first = ordered[index++]
                val following = ordered.getOrNull(index)
                val group = if (pairedCharts && first.rows.singleOrNull()?.ring?.inside == true &&
                    following != null && following.placement.flow == first.placement.flow &&
                    following.rows.singleOrNull()?.week != null) {
                    index++
                    listOf(first, following)
                } else listOf(first)
                val paneWidth = if (group.size == 2) pairedWidth else available
                val h = group.maxOf { fragmentHeight(it, paneWidth) }
                require(h <= bodyBottom - bodyTop)
                val flow = first.placement.flow
                val nextDetail = ordered.getOrNull(index)
                // If a short overview note spills, place it just before records on their
                // next sheet rather than printing a nearly empty notes-only sheet.
                val flowsWithDetails = flow == NativeReportPlanV2.Flow.OVERVIEW &&
                    first.kind == NativeReportPlanV2.Layout.NOTICE && h > remaining &&
                    nextDetail != null && nextDetail.placement.flow == NativeReportPlanV2.Flow.DETAIL &&
                    h + fragmentHeight(nextDetail, available) <= bodyBottom - bodyTop
                val sheetFlow = if (flowsWithDetails) NativeReportPlanV2.Flow.DETAIL else flow
                if (sheets.isEmpty() || h > remaining || sheetFlow != previousFlow) {
                    sheets.add(mutableListOf())
                    remaining = bodyBottom - bodyTop
                }
                sheets.last().add(Strip(group, paneWidth, h))
                remaining -= h
                previousFlow = sheetFlow
            }
            val logos = mutableListOf<Bitmap>()
            fun drawText(canvas: Canvas, text: StaticLayout, x: Float, y: Float) {
                canvas.save()
                canvas.translate(x, y)
                text.draw(canvas)
                canvas.restore()
            }
            fun drawWeek(canvas: Canvas, plot: WeekPlot, y: Int, rowHeight: Int, left: Float, right: Float) {
                val top = y.toFloat()
                val bottom = top + rowHeight - 4f
                fill.style = Paint.Style.FILL
                fill.color = if (economic) Color.WHITE else 0xfff4faf6.toInt()
                canvas.drawRoundRect(left, top, right, bottom, 9f, 9f, fill)
                val x0 = left + 20f
                val x1 = right - 20f
                val plotStart = top + 24f
                val plotEnd = top + 117f
                val plotHeight = plotEnd - plotStart
                val spacing = (x1 - x0) / plot.points.size
                fill.color = if (economic) Color.GRAY else 0xffc9dfd1.toInt()
                fill.strokeWidth = 1.1f
                for (step in 0..4) {
                    val lineY = plotStart + plotHeight * step / 4
                    canvas.drawLine(x0, lineY, x1, lineY, fill)
                }
                val colors = if (economic) intArrayOf(0xff353535.toInt(), 0xff646464.toInt(), 0xffa8a8a8.toInt())
                    else intArrayOf(0xff11825d.toInt(), 0xff507eab.toInt(), 0xff9270a5.toInt())
                fun centered(text: StaticLayout, x: Float, yText: Float) {
                    if (text.lineCount == 1) {
                        val mid = (text.getLineRight(0) + text.getLineLeft(0)) / 2f
                        drawText(canvas, text, x - mid, yText)
                    } else drawText(canvas, text, x - text.width / 2f, yText)
                }
                var previous: Pair<Float, Float>? = null
                for ((index, point) in plot.points.withIndex()) {
                    val x = x0 + spacing * (index + .5f)
                    centered(point.label, x, plotEnd + 5f)
                    val ratio = point.ratio
                    if (ratio == null) {
                        previous = null
                        continue
                    }
                    val tip = plotEnd - (plotHeight * ratio.coerceIn(0.0, 1.0)).toFloat()
                    if (plot.trend) {
                        fill.color = colors[0]
                        fill.strokeWidth = 1.7f
                        previous?.let { canvas.drawLine(it.first, it.second, x, tip, fill) }
                        canvas.drawCircle(x, tip, 2.8f, fill)
                        previous = x to tip
                    } else {
                        val half = minOf(13f, spacing * .35f)
                        var lower = plotEnd
                        checkNotNull(point.series).forEachIndexed { series, portion ->
                            val upper = maxOf(plotStart, lower - (plotHeight * portion).toFloat())
                            if (upper < lower) {
                                fill.color = colors[series]
                                canvas.drawRect(x - half, upper, x + half, lower, fill)
                            }
                            lower = upper
                        }
                    }
                    if (point.value.lineCount == 1) {
                        centered(point.value, x, maxOf(top + 2f, tip - point.value.height - 3f))
                    }
                }
                val legendTop = plotEnd + 10f + plot.points.maxOf { it.label.height }
                plot.legend.forEachIndexed { index, label ->
                    val x = right - 24f - index * 68f
                    fill.color = colors[index]
                    canvas.drawRoundRect(x - 9f, legendTop + 3f, x, legendTop + 12f, 2f, 2f, fill)
                    drawText(canvas, label, x - 62f, legendTop)
                }
            }

            fun drawCategory(canvas: Canvas, bar: CategoryBar, y: Int, height: Int) {
                val right = width - margin.toFloat()
                val left = margin.toFloat()
                val center = y + height / 2f
                fill.style = Paint.Style.FILL
                fill.color = if (economic) Color.WHITE else 0xfff4faf6.toInt()
                canvas.drawRoundRect(left, y + 1f, right, y + height - 1f, 6f, 6f, fill)
                val labelX = right - categoryLabelWidth - 20f
                val valueX = labelX - categoryValueWidth - 8f
                fill.color = bar.color
                canvas.drawRoundRect(right - 16f, center - 4f, right - 8f, center + 4f, 2f, 2f, fill)
                drawText(canvas, bar.label, labelX, center - bar.label.height / 2f)
                drawText(canvas, bar.value, valueX, center - bar.value.height / 2f)
                val amount = bar.ratio
                if (amount != null) {
                    val x0 = left + 12f
                    val x1 = valueX - 8f
                    fill.color = if (economic) Color.LTGRAY else 0xffdce9df.toInt()
                    canvas.drawRoundRect(x0, center - 6f, x1, center + 6f, 4f, 4f, fill)
                    if (amount > 0.0) {
                        fill.color = bar.color
                        val length = (amount.coerceAtMost(1.0) * (x1 - x0)).toFloat()
                        canvas.drawRoundRect(x1 - length, center - 4.8f, x1, center + 4.8f, 4f, 4f, fill)
                    }
                }
                drawnCells += 2
            }

            fun drawRing(canvas: Canvas, ring: Ring, y: Int, rowHeight: Int, left: Float, right: Float) {
                val top = y.toFloat()
                val bottom = (y + rowHeight - 4).toFloat()
                fill.style = Paint.Style.FILL
                fill.color = if (economic) Color.WHITE else 0xfff4faf6.toInt()
                canvas.drawRoundRect(left, top, right, bottom, 9f, 9f, fill)
                fill.style = Paint.Style.STROKE
                fill.color = if (economic) Color.GRAY else 0xffb5d7c3.toInt()
                fill.strokeWidth = .8f
                canvas.drawRoundRect(left, top, right, bottom, 9f, 9f, fill)
                val groupLeft = left + (right - left - ringWidth - ringLegendWidth) / 2f
                val cx = groupLeft + ringLegendWidth + ringWidth / 2f
                val graphicBottom = bottom - (if (ring.inside) 0 else ring.total.height + 10)
                val cy = (top + graphicBottom) / 2f
                val r = 42f
                val oval = RectF(cx - r, cy - r, cx + r, cy + r)
                fill.color = if (economic) Color.LTGRAY else 0xffd5e5db.toInt()
                fill.strokeWidth = 16f
                canvas.drawOval(oval, fill)
                var start = -90f
                for (slice in ring.slices) {
                    val sweep = (slice.share * 360.0).toFloat().coerceIn(0f, (270f - start).coerceAtLeast(0f))
                    if (sweep > 0f) {
                        fill.color = slice.color
                        canvas.drawArc(oval, start, sweep, false, fill)
                        start += sweep
                    }
                }
                fill.style = Paint.Style.FILL
                if (ring.inside) {
                    val lineMiddle = (ring.total.getLineLeft(0) + ring.total.getLineRight(0)) / 2f
                    drawText(canvas, ring.total, cx - lineMiddle, cy - ring.total.height / 2f)
                } else drawText(canvas, ring.total, left + 12f, graphicBottom + 4f)
                val legendLeft = groupLeft
                val legendRight = legendLeft + ringLegendWidth
                val entriesHeight = ring.slices.sumOf { maxOf(it.label.height, it.value.height) + 6 }
                var entryY = (top + graphicBottom - entriesHeight) / 2f
                for (slice in ring.slices) {
                    fill.color = slice.color
                    canvas.drawRoundRect(legendRight - 9f, entryY + 3f, legendRight, entryY + 12f, 2f, 2f, fill)
                    drawText(canvas, slice.label, legendLeft + ringValueWidth.toFloat(), entryY)
                    drawText(canvas, slice.value, legendLeft, entryY)
                    entryY += maxOf(slice.label.height, slice.value.height) + 6
                    drawnCells += 2
                }
            }

            fun drawKpis(canvas: Canvas, row: Row, widths: List<Int>, y: Int) {
                var right = (width - margin).toFloat()
                val top = y.toFloat()
                val bottom = (y + row.height - kpiGap).toFloat()
                for ((column, kpi) in row.kpis.withIndex()) {
                    val left = right - widths[column]
                    fill.style = Paint.Style.FILL
                    fill.color = Color.WHITE
                    if (!economic) {
                        val colors = if (kpi.highlighted)
                            intArrayOf(0xfff1fcf5.toInt(), 0xffb8e4cd.toInt(), 0xffa2d7bb.toInt())
                        else intArrayOf(0xfffbfefa.toInt(), 0xffe4f4e9.toInt(), 0xffcbe9d8.toInt())
                        fill.shader = LinearGradient(left, top, right, bottom, colors, null, Shader.TileMode.CLAMP)
                    }
                    canvas.drawRoundRect(left, top, right, bottom, 10f, 10f, fill)
                    fill.shader = null
                    fill.style = Paint.Style.STROKE
                    fill.color = if (economic) Color.GRAY else 0xffb5d7c3.toInt()
                    fill.strokeWidth = 1.2f
                    canvas.drawRoundRect(left, top, right, bottom, 10f, 10f, fill)

                    val iconX = left + kpiPad.toFloat()
                    val iconY = top + kpiPad.toFloat()
                    if (!economic) {
                        fill.style = Paint.Style.FILL
                        fill.color = 0xffe2f4e8.toInt()
                        canvas.drawRoundRect(iconX, iconY, iconX + kpiIcon, iconY + kpiIcon, 4f, 4f, fill)
                    }
                    fill.style = Paint.Style.STROKE
                    fill.color = if (economic) Color.DKGRAY else 0xff247357.toInt()
                    fill.strokeWidth = .8f
                    val book = android.graphics.Path().apply {
                        moveTo(iconX + 7.5f, iconY + 5f)
                        quadTo(iconX + 5f, iconY + 3.6f, iconX + 2.6f, iconY + 4.4f)
                        lineTo(iconX + 2.6f, iconY + 11.2f)
                        quadTo(iconX + 5.5f, iconY + 10.6f, iconX + 7.5f, iconY + 12f)
                        quadTo(iconX + 9.5f, iconY + 10.6f, iconX + 12.4f, iconY + 11.2f)
                        lineTo(iconX + 12.4f, iconY + 4.4f)
                        quadTo(iconX + 10f, iconY + 3.6f, iconX + 7.5f, iconY + 5f)
                        lineTo(iconX + 7.5f, iconY + 12f)
                    }
                    canvas.drawPath(book, fill)
                    fill.style = Paint.Style.FILL
                    drawText(canvas, kpi.label, iconX + kpiIcon + 4f, iconY)
                    drawText(canvas, kpi.value, iconX, bottom - kpiPad - kpi.value.height)
                    drawnCells += 2
                    right = left - kpiGap
                }
            }

            fun drawRow(canvas: Canvas, row: Row, widths: List<Int>, y: Int, header: Boolean, index: Int, kind: NativeReportPlanV2.Layout) {
                var right = width - margin
                row.cells.forEachIndexed { i, cell ->
                    val left = right - widths[i]
                    fill.color = when {
                        header -> if (economic) Color.rgb(238, 238, 238) else Color.rgb(211, 234, 221)
                        economic -> Color.WHITE
                        row.summary -> Color.rgb(220, 238, 230)
                        kind == NativeReportPlanV2.Layout.NOTICE -> Color.rgb(246, 248, 247)
                        kind == NativeReportPlanV2.Layout.KPI && i == 1 -> Color.rgb(220, 238, 230)
                        kind == NativeReportPlanV2.Layout.IDENTITY && i == 0 -> Color.rgb(230, 239, 235)
                        kind == NativeReportPlanV2.Layout.AWARD && index % 2 == 0 -> Color.rgb(247, 241, 224)
                        kind == NativeReportPlanV2.Layout.RANKING && i == 0 -> Color.rgb(228, 239, 233)
                        kind == NativeReportPlanV2.Layout.PLAN && i == 0 -> Color.rgb(233, 242, 249)
                        style.table == "striped" && index % 2 == 0 -> Color.rgb(234, 245, 237)
                        else -> Color.WHITE
                    }
                    fill.style = Paint.Style.FILL
                    if (!header && kind == NativeReportPlanV2.Layout.CALENDAR && row.counted) {
                        // Off-month blank slots have neither a tile nor a border. Count them
                        // normally below so projection and pagination checks remain unchanged.
                        if (cell.text.isNotEmpty()) {
                            val tile = RectF(left + 2f, y + 2f, right - 2f, y + row.height - 2f)
                            canvas.drawRoundRect(tile, 7f, 7f, fill)
                            fill.color = if (economic) Color.DKGRAY else 0xffc2dece.toInt()
                            fill.strokeWidth = 1.2f
                            fill.style = Paint.Style.STROKE
                            canvas.drawRoundRect(tile, 7f, 7f, fill)
                            fill.style = Paint.Style.FILL
                        }
                    } else {
                        if (!header && kind in setOf(NativeReportPlanV2.Layout.KPI, NativeReportPlanV2.Layout.IDENTITY, NativeReportPlanV2.Layout.AWARD)) {
                            canvas.drawRoundRect(RectF(left + 1f, y + 1f, right - 1f, y + row.height - 1f), 5f, 5f, fill)
                        } else canvas.drawRect(left.toFloat(), y.toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
                        fill.color = if (economic) Color.DKGRAY else Color.rgb(207, 229, 215)
                        fill.strokeWidth = 0.6f
                        canvas.drawLine(left.toFloat(), (y + row.height).toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
                        if (style.table == "grid" || kind == NativeReportPlanV2.Layout.CALENDAR || kind == NativeReportPlanV2.Layout.MATRIX) {
                            canvas.drawLine(left.toFloat(), y.toFloat(), left.toFloat(), (y + row.height).toFloat(), fill)
                            if (i == 0) canvas.drawLine(right.toFloat(), y.toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
                        }
                    }
                    if (!header && !economic) row.categoryChips[i]?.let { category ->
                        var inkLeft = cell.width.toFloat()
                        var inkRight = 0f
                        for (line in 0 until cell.lineCount) {
                            inkLeft = minOf(inkLeft, cell.getLineLeft(line))
                            inkRight = maxOf(inkRight, cell.getLineRight(line))
                        }
                        if (inkRight > inkLeft) {
                            val origin = left + pad.toFloat()
                            fill.color = when (category) {
                                0 -> 0xffe5f0d4.toInt()
                                1 -> 0xffdceaf8.toInt()
                                2 -> 0xfff8e9d0.toInt()
                                else -> 0xffdceee3.toInt()
                            }
                            canvas.drawRoundRect(maxOf(left + 1f, origin + inkLeft - 3f),
                                y + pad - 1f, minOf(right - 1f, origin + inkRight + 3f),
                                y + pad + cell.height + 1f, 5f, 5f, fill)
                        }
                    }
                    drawText(canvas, cell, left + pad.toFloat(), y + pad.toFloat())
                    if (!header && row.counted) drawnCells++
                    if (!header) row.rateMeters[i]?.let { value ->
                        val xRight = right - pad.toFloat()
                        val xLeft = left + pad.toFloat()
                        val bottom = (y + row.height - 3).toFloat()
                        val top = bottom - 4f
                        fill.color = if (economic) Color.LTGRAY else 0xffd6e6db.toInt()
                        canvas.drawRoundRect(xLeft, top, xRight, bottom, 2f, 2f, fill)
                        val length = ((xRight - xLeft) * (value.coerceIn(0.0, 100.0) / 100.0)).toFloat()
                        if (length > 0f) {
                            fill.color = when {
                                economic -> Color.DKGRAY
                                value < 60.0 -> 0xffb94049.toInt()
                                else -> 0xff118258.toInt()
                            }
                            canvas.drawRoundRect(xRight - length, top, xRight, bottom, 2f, 2f, fill)
                        }
                    }
                    if (!header && kind == NativeReportPlanV2.Layout.SIGNATURE && i == 1) {
                        fill.color = if (economic) Color.DKGRAY else accent
                        canvas.drawLine(left + pad.toFloat(), (y + row.height - 6).toFloat(),
                            right - pad.toFloat(), (y + row.height - 6).toFloat(), fill)
                    }
                    if (kind == NativeReportPlanV2.Layout.CHART && i == 1 && !header) {
                        row.chartRatio?.let { ratio ->
                            require(ratio.isFinite() && ratio in 0.0..1.0)
                            fill.color = accent
                            val barRight = right - pad.toFloat()
                            val barLeft = barRight - ((widths[i] - 2 * pad) * ratio).toFloat()
                            canvas.drawRect(barLeft, (y + row.height - 8).toFloat(), barRight, (y + row.height - 3).toFloat(), fill)
                        }
                    }
                    right = left
                }
            }
            fun ornament(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
                if (!style.pattern || economic) return
                fill.color = Color.rgb(181, 215, 197)
                fill.style = Paint.Style.STROKE
                fill.strokeWidth = 0.7f
                for (ratio in listOf(1f, 0.78f, 0.56f)) {
                    val path = Path()
                    repeat(16) { i ->
                        val angle = i * Math.PI / 8 - Math.PI / 2
                        val r = radius * ratio * if (i % 2 == 0) 1f else 0.76f
                        val x = cx + (r * kotlin.math.cos(angle)).toFloat()
                        val y = cy + (r * kotlin.math.sin(angle)).toFloat()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    canvas.drawPath(path, fill)
                }
                fill.style = Paint.Style.FILL
            }
            fun branding(canvas: Canvas, y: Float) {
                if (brandText.isNotBlank()) drawText(canvas, brandLayout, margin + 100f, y)
                logos.forEachIndexed { i, logo ->
                    val factor = minOf(42f / logo.width, 30f / logo.height)
                    val left = margin + i * 48f
                    canvas.drawBitmap(logo, null, RectF(left, y, left + logo.width * factor, y + logo.height * factor), imagePaint)
                }
            }
            val totalPages = sheets.size + if (style.cover) 1 else 0
            require(totalPages in 1..300)
            fun footer(canvas: Canvas, pageNumber: Int) {
                fill.color = if (economic) Color.GRAY else 0xffabd0ba.toInt()
                canvas.drawLine(margin.toFloat(), bodyBottom + 2f, (width - margin).toFloat(), bodyBottom + 2f, fill)
                // Draw the numeric counter alone, LTR, so RTL cannot reverse n / total.
                val counter = pageNumber.toString().padStart(2, '0') + " / " + totalPages.toString().padStart(2, '0')
                canvas.drawText(counter, margin.toFloat(), bodyBottom + 6f - subtitlePaint.fontMetrics.ascent,
                    subtitlePaint)
                if (style.showFooter) {
                    drawText(canvas, layout("حلقاتي", subtitlePaint, available), margin.toFloat(), bodyBottom + 5f)
                }
            }
            val measureMs = android.os.SystemClock.elapsedRealtime() - started
            val writeStart = android.os.SystemClock.elapsedRealtime()
            val file = File.createTempFile("native-draft-", ".pdf", context.cacheDir)
            try {
                if (style.organizationLogos && (style.showHeader || style.cover)) {
                    plan.brands.forEach { brand ->
                        job.ensureActive()
                        brand.dataUri?.let { decodeLogo(it) }?.let { logos.add(it) }
                    }
                }
                val pdf = PdfDocument()
                try {
                    if (style.cover) {
                        val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
                        try {
                            val canvas = page.canvas
                            drawSheet(canvas)
                            val inset = 16f
                            val frameTop = margin + if (style.showHeader) 48f else 4f
                            val frameBottom = bodyBottom - watermark.height - 5f
                            val frame = RectF(margin.toFloat(), frameTop, (width - margin).toFloat(), frameBottom)
                            val border = if (economic) Color.GRAY else 0xffabd0ba.toInt()
                            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.WHITE
                                if (!economic) shader = LinearGradient(frame.left, frame.top, frame.right, frame.bottom,
                                    intArrayOf(0xffd8f0e3.toInt(), 0xfff5fbf7.toInt(), 0xffc3e5d0.toInt()),
                                    floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
                            }
                            canvas.drawRoundRect(frame, 11f, 11f, framePaint)
                            fill.color = border
                            fill.style = Paint.Style.STROKE
                            fill.strokeWidth = .75f
                            canvas.drawRoundRect(frame, 11f, 11f, fill)
                            fill.style = Paint.Style.FILL
                            if (style.showHeader) {
                                drawText(canvas, layout("EMERALD LIQUID GLASS / V4.3", subtitlePaint, available),
                                    frame.left, margin + 5f)
                            }
                            val headerY = frameTop + inset
                            ornament(canvas, frame.left + 75f, headerY + 83f, 54f)
                            branding(canvas, headerY)
                            val contentWidth = available - 2 * inset.toInt()
                            val labelPaint = paint(7.5f, if (economic) Color.DKGRAY else 0xff426e56.toInt())
                            val valuePaint = paint(9.75f, if (economic) Color.BLACK else 0xff1e2724.toInt(), true)
                            val meta = listOf("النطاق" to plan.scope, "الفترة" to plan.period,
                                "حالة التقرير" to "مسودة · غير معتمدة", "الإصدار" to "Emerald V4.3")
                            val gap = 9
                            val columnWidth = (contentWidth - 2 * gap - gap) / 2
                            val metadata = meta.map { (label, value) ->
                                layout(label, labelPaint, columnWidth) to layout(value, valuePaint, columnWidth)
                            }
                            val rowHeights = metadata.chunked(2).map { row ->
                                row.maxOf { (label, value) -> label.height + value.height + 3 }
                            }
                            val metaBottom = frameBottom - inset
                            val metaTop = metaBottom - rowHeights.sum() - 3 * gap
                            val x = frame.left + inset
                            val metaRight = frame.right - inset
                            fill.color = if (economic) Color.WHITE else 0xfff7fcf8.toInt()
                            canvas.drawRoundRect(x, metaTop, metaRight, metaBottom, 8f, 8f, fill)
                            fill.color = border
                            fill.style = Paint.Style.STROKE
                            canvas.drawRoundRect(x, metaTop, metaRight, metaBottom, 8f, 8f, fill)
                            fill.style = Paint.Style.FILL
                            var rowY = metaTop + gap
                            metadata.chunked(2).forEachIndexed { rowIndex, row ->
                                row.forEachIndexed { column, (label, value) ->
                                    val colX = if (column == 0) metaRight - gap - columnWidth else x + gap
                                    drawText(canvas, label, colX, rowY)
                                    // Headings and single-line values use the same RTL edge, even for Latin text.
                                    val valueX = if (value.lineCount == 1) colX + columnWidth - value.getLineRight(0) else colX
                                    drawText(canvas, value, valueX, rowY + label.height + 3f)
                                }
                                rowY += rowHeights[rowIndex] + gap
                            }
                            val blocks = listOf(layout("حلقاتي · التقارير التعليمية", subtitlePaint, contentWidth),
                                layout(plan.title, paint(28.5f, accent, true), contentWidth),
                                layout(plan.scope, paint(12f, accent), contentWidth))
                            val textHeight = blocks.sumOf { it.height } + 3 * 4
                            val minStart = headerY + maxOf(30, brandLayout.height) + 14f
                            val maxStart = metaTop - textHeight - 10f
                            require(maxStart >= minStart) { "NATIVE_COVER_OVERFLOW" }
                            var top = ((minStart + maxStart) / 2).coerceIn(minStart, maxStart)
                            fill.color = border
                            canvas.drawLine(x, top - 6f, metaRight, top - 6f, fill)
                            blocks.forEach { block ->
                                drawText(canvas, block, x, top)
                                top += block.height + 4f
                            }
                            drawText(canvas, watermark, frame.left, frameBottom + 3f)
                            footer(canvas, 1)
                        } finally { pdf.finishPage(page) }
                    }
                    sheets.forEachIndexed { index, fragments ->
                        job.ensureActive()
                        val number = index + 1 + if (style.cover) 1 else 0
                        val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, number).create())
                        try {
                            val canvas = page.canvas
                            drawSheet(canvas)
                            drawText(canvas, title, margin.toFloat(), titleY.toFloat())
                            drawText(canvas, scope, margin.toFloat(), scopeY.toFloat())
                            drawText(canvas, watermark, margin.toFloat(), watermarkY.toFloat())
                            if (style.showHeader) branding(canvas, brandY.toFloat())
                            // Keep the optional ornament outside the measured text region.
                            ornament(canvas, margin / 2f, titleY + 9f, 6f)
                            var y = bodyTop
                            for (strip in fragments) {
                                job.ensureActive()
                                strip.fragments.forEachIndexed { column, spec ->
                                    val right = width - margin - column * (strip.paneWidth + 10)
                                    val left = right - strip.paneWidth
                                    var cursor = y
                                    val label = layout(spec.title, subtitlePaint, strip.paneWidth)
                                    drawText(canvas, label, left.toFloat(), cursor.toFloat())
                                    cursor += label.height + 4
                                    spec.header?.let { header ->
                                        drawRow(canvas, header, spec.widths, cursor, true, 0, spec.kind)
                                        cursor += header.height
                                    }
                                    spec.rows.forEachIndexed { i, row ->
                                        if (row.notice != null) {
                                            fill.style = Paint.Style.FILL
                                            fill.color = if (economic) Color.WHITE else 0xfff4faf6.toInt()
                                            canvas.drawRoundRect(left.toFloat(), cursor.toFloat(), right.toFloat(),
                                                (cursor + row.height - 1).toFloat(), 3f, 3f, fill)
                                            drawText(canvas, row.notice, left + 8f, cursor + 2f)
                                            drawnCells++
                                        } else if (row.category != null) drawCategory(canvas, row.category, cursor, row.height)
                                        else if (row.week != null) drawWeek(canvas, row.week, cursor, row.height, left.toFloat(), right.toFloat())
                                        else if (row.ring != null) drawRing(canvas, row.ring, cursor, row.height, left.toFloat(), right.toFloat())
                                        else if (row.kpis.isNotEmpty()) drawKpis(canvas, row, spec.widths, cursor)
                                        else drawRow(canvas, row, spec.widths, cursor, false, i, spec.kind)
                                        cursor += row.height
                                    }
                                    check(cursor + 6 <= y + strip.height)
                                }
                                y += strip.height
                            }
                            check(y <= bodyBottom)
                            footer(canvas, number)
                        } finally { pdf.finishPage(page) }
                    }
                    check(drawnCells == expectedCells) { "NATIVE_DRAWN_CELL_COVERAGE" }
                    file.outputStream().use { pdf.writeTo(it) }
                } finally { pdf.close() }
                val writeMs = android.os.SystemClock.elapsedRealtime() - writeStart
                val verifyStart = android.os.SystemClock.elapsedRealtime()
                job.ensureActive()
                check(file.length() in 100L..(32L * 1024 * 1024))
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val verifier = try { PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
                verifier.use {
                    check(it.pageCount == totalPages)
                    repeat(it.pageCount) { index ->
                        job.ensureActive()
                        it.openPage(index).use { page -> check(page.width == width && page.height == height) }
                    }
                }
                val bytes = file.readBytes()
                check(bytes.copyOfRange(0, 5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
                val minimumProjectedCells = plan.tables.sumOf { it.rows.size.toLong() * it.columns.size }
                check(drawnCells + sharedCategoryCells + sharedWeekCells >= minimumProjectedCells) {
                    "NATIVE_PROJECTED_CELL_COVERAGE"
                }
                Staged(bytes, totalPages, drawnCells, measureMs, writeMs, android.os.SystemClock.elapsedRealtime() - verifyStart,
                    sharedCategoryCells = sharedCategoryCells, sharedWeekCells = sharedWeekCells)
            } finally {
                logos.forEach { it.recycle() }
                file.delete()
            }
        }

    /** Same bounded inline image format as existing renderer; no network or arbitrary files. */
    private fun decodeLogo(uri: String): Bitmap? {
        if (uri.length > 300_000 || !Regex("^data:image/(jpeg|png);base64,[A-Za-z0-9+/]+={0,2}$").matches(uri)) return null
        val bytes = try { Base64.decode(uri.substringAfter(','), Base64.DEFAULT) } catch (_: IllegalArgumentException) { return null }
        val png = bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        val jpeg = bytes.size >= 3 && bytes[0] == (-1).toByte() && bytes[1] == (-40).toByte() && bytes[2] == (-1).toByte()
        if (uri.startsWith("data:image/png;") && !png || uri.startsWith("data:image/jpeg;") && !jpeg) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..2048 || bounds.outWidth.toLong() * bounds.outHeight > 2_000_000L) return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}
