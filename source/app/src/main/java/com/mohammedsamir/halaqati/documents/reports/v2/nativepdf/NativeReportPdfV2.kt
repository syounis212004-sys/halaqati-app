package com.mohammedsamir.halaqati.documents.reports.v2.nativepdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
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
    data class Staged(val bytes: ByteArray, val pages: Int, val renderedCells: Long)
    private data class Row(val cells: List<StaticLayout>, val height: Int, val summary: Boolean)
    private data class Page(val title: String, val widths: List<Int>, val header: Row, val rows: List<Row>)
    suspend fun stage(context: Context, modelJson: String, style: LivePremiumStyle,
                      compact: Boolean, economic: Boolean, landscape: Boolean): Staged =
        withContext(Dispatchers.IO) {
            require(!style.cover && !style.pattern && !style.organizationLogos) { "NATIVE_DECORATION_NOT_IMPLEMENTED" }
            require(style == LivePremiumStyle.decode(style.encode())) { "NATIVE_STYLE_INVALID" }
            val job = coroutineContext
            job.ensureActive()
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
            val bodyTop = margin + 104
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
            val headerPaint = paint(bodySizePt, if (economic) Color.BLACK else Color.WHITE, true)
            val titlePaint = paint(17f, accent, true)
            val subtitlePaint = paint(11f, accent)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)
            fun layout(text: String, p: TextPaint, w: Int): StaticLayout {
                require(text.length <= 4000 && w > 0)
                return StaticLayout.Builder.obtain(text, 0, text.length, p, w)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(true).build()
            }
            fun measure(values: List<String>, widths: List<Int>, p: TextPaint, summary: Boolean = false): Row {
                require(values.size == widths.size)
                val cells = values.mapIndexed { i, text -> layout(text, p, widths[i] - 2 * pad) }
                return Row(cells, max(if (compact) 22 else 29, cells.maxOf { it.height } + 2 * pad), summary)
            }
            val pages = mutableListOf<Page>()
            var renderedCells = 0L
            for (table in plan.tables) {
                val bands = NativeReportPlanV2.bands(table.columns, available, if (compact) 68 else 84)
                for ((bandIndex, band) in bands.withIndex()) {
                    job.ensureActive()
                    val heading = table.title + if (bands.size > 1) " — ${bandIndex + 1}/${bands.size}" else ""
                    val headingLayout = layout(heading, subtitlePaint, available)
                    require(headingLayout.height <= 30) { "NATIVE_SECTION_TITLE_TOO_LONG" }
                    val header = measure(band.indexes.map { table.columns[it].label }, band.widths, headerPaint)
                    val capacity = bodyBottom - bodyTop - header.height
                    require(capacity > 0)
                    var used = 0
                    var current = mutableListOf<Row>()
                    fun flush() {
                        require(pages.size < 300) { "NATIVE_PAGE_LIMIT" }
                        pages.add(Page(heading, band.widths, header, current.toList()))
                        current = mutableListOf()
                        used = 0
                    }
                    if (table.rows.isEmpty()) {
                        val message = List(band.indexes.size) { i -> if (i == 0) "لا توجد سجلات مرئية" else "" }
                        val row = measure(message, band.widths, normal)
                        require(row.height <= capacity)
                        current.add(row)
                    } else for (row in table.rows) {
                        job.ensureActive()
                        val measured = measure(band.indexes.map { row.cells[it] }, band.widths, normal, row.summary)
                        require(measured.height <= capacity) { "NATIVE_ROW_TOO_TALL" }
                        if (used + measured.height > capacity) flush()
                        current.add(measured)
                        used += measured.height
                        renderedCells += band.indexes.size
                        require(renderedCells <= 150_000) { "NATIVE_CELL_LIMIT" }
                    }
                    flush()
                }
            }
            require(pages.isNotEmpty())
            // Explicitly measure fixed page text; never clip long scope/title/watermark.
            val title = layout(plan.title, titlePaint, available)
            val scope = layout((if (style.showHeader) "حلقاتي · " else "") + plan.scope + "  |  " + plan.period, normal, available)
            val watermark = layout(plan.watermark, subtitlePaint, available)
            require(title.height <= 30 && scope.height <= 27 && watermark.height <= 20)
            fun drawText(canvas: Canvas, text: StaticLayout, x: Float, y: Float) {
                canvas.save()
                canvas.translate(x, y)
                text.draw(canvas)
                canvas.restore()
            }
            fun drawRow(canvas: Canvas, row: Row, widths: List<Int>, y: Int, header: Boolean, index: Int) {
                var right = width - margin
                row.cells.forEachIndexed { i, cell ->
                    val left = right - widths[i]
                    fill.color = when {
                        header && !economic -> accent
                        economic -> Color.WHITE
                        row.summary -> Color.rgb(220, 238, 230)
                        style.table == "striped" && index % 2 == 0 -> Color.rgb(239, 246, 243)
                        else -> Color.WHITE
                    }
                    fill.style = Paint.Style.FILL
                    canvas.drawRect(left.toFloat(), y.toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
                    fill.color = if (economic) Color.DKGRAY else Color.rgb(186, 206, 198)
                    fill.strokeWidth = 0.6f
                    canvas.drawLine(left.toFloat(), (y + row.height).toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
                    if (style.table == "grid") {
                        canvas.drawLine(left.toFloat(), y.toFloat(), left.toFloat(), (y + row.height).toFloat(), fill)
                        if (i == 0) canvas.drawLine(right.toFloat(), y.toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
                    }
                    drawText(canvas, cell, left + pad.toFloat(), y + pad.toFloat())
                    right = left
                }
            }
            val file = File.createTempFile("native-draft-", ".pdf", context.cacheDir)
            try {
                val pdf = PdfDocument()
                try {
                    pages.forEachIndexed { index, spec ->
                        job.ensureActive()
                        val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, index + 1).create())
                        try {
                            val canvas = page.canvas
                            canvas.drawColor(Color.WHITE)
                            drawText(canvas, title, margin.toFloat(), margin.toFloat())
                            drawText(canvas, scope, margin.toFloat(), margin + 31f)
                            drawText(canvas, watermark, margin.toFloat(), margin + 58f)
                            drawText(canvas, layout(spec.title, subtitlePaint, available), margin.toFloat(), margin + 79f)
                            var y = bodyTop
                            drawRow(canvas, spec.header, spec.widths, y, true, 0)
                            y += spec.header.height
                            spec.rows.forEachIndexed { i, row ->
                                drawRow(canvas, row, spec.widths, y, false, i)
                                y += row.height
                            }
                            check(y <= bodyBottom)
                            val footer = (if (style.showFooter) "حلقاتي · " else "") +
                                "صفحة ${index + 1} / ${pages.size}"
                            drawText(canvas, layout(footer, subtitlePaint, available), margin.toFloat(), bodyBottom + 5f)
                        } finally { pdf.finishPage(page) }
                    }
                    file.outputStream().use { pdf.writeTo(it) }
                } finally { pdf.close() }
                job.ensureActive()
                check(file.length() in 100L..(32L * 1024 * 1024))
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val verifier = try { PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
                verifier.use {
                    check(it.pageCount == pages.size)
                    repeat(it.pageCount) { index ->
                        job.ensureActive()
                        it.openPage(index).use { page -> check(page.width == width && page.height == height) }
                    }
                }
                val bytes = file.readBytes()
                check(bytes.copyOfRange(0, 5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
                Staged(bytes, pages.size, renderedCells)
            } finally { file.delete() }
        }
}
