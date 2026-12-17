package com.mohammedsamir.halaqati.reports.experiment

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Test-source-only proof: synthetic Arabic table, not a production renderer or an
 * authorization boundary. No WebView, network, student records, or publication.
 */
private class NativeSyntheticPdf(private val context: Context) {
    data class Result(val pages: Int, val rows: Int, val elapsedMs: Long)
    private val cairo = Typeface.createFromAsset(context.assets, "documents/cairo.ttf")
    private val width = 595
    private val height = 842
    private val margin = 32
    private val bodyTop = 110
    private val bodyBottom = 775
    private val columns = intArrayOf(135, 110, 286)
    private val labels = listOf("الطالب التجريبي", "التاريخ", "نطاق التسميع")
    private val emerald = Color.rgb(15, 95, 78)
    private val dark = Color.rgb(29, 48, 43)
    private val pale = Color.rgb(234, 244, 240)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val normal = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = cairo; textSize = 12f; color = dark
    }
    private val heading = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = cairo; textSize = 12f; color = Color.WHITE
    }
    private val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = cairo; textSize = 19f; color = emerald
    }
    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout {
        require(text.length <= 4000 && width > 0)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(true)
            .build()
    }
    private data class Row(val cells: List<StaticLayout>, val height: Int)
    private fun measure(values: List<String>, paint: TextPaint): Row {
        require(values.size == columns.size)
        val cells = values.mapIndexed { i, value -> layout(value, paint, columns[i] - 16) }
        return Row(cells, maxOf(32, (cells.maxOf { it.height }) + 12))
    }
    private fun text(canvas: Canvas, value: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        value.draw(canvas)
        canvas.restore()
    }
    private fun drawRow(canvas: Canvas, row: Row, y: Int, color: Int) {
        var right = width - margin
        row.cells.forEachIndexed { i, cell ->
            val left = right - columns[i]
            fill.color = color
            canvas.drawRect(left.toFloat(), y.toFloat(), right.toFloat(), (y + row.height).toFloat(), fill)
            fill.color = Color.rgb(204, 220, 213)
            canvas.drawLine(left.toFloat(), (y + row.height).toFloat(),
                right.toFloat(), (y + row.height).toFloat(), fill)
            text(canvas, cell, left + 8f, y + 6f)
            right = left
        }
    }
    fun render(file: File, rowCount: Int): Result {
        require(rowCount in 1..1000)
        val start = SystemClock.elapsedRealtime()
        val header = measure(labels, heading)
        val rows = (1..rowCount).map { i ->
            measure(listOf("طالب تجريبي $i", "2026-12-15",
                if (i % 4 == 0) "البقرة ١–١٠\nمراجعة: آل عمران ١–٢٠" else "البقرة ١–١٠"), normal)
        }
        val pages = mutableListOf<MutableList<Row>>()
        var used = 0
        val capacity = bodyBottom - bodyTop - header.height
        rows.forEach { row ->
            require(row.height <= capacity) { "ROW_EXCEEDS_PAGE" }
            if (pages.isEmpty() || used + row.height > capacity) {
                pages.add(mutableListOf())
                used = 0
            }
            pages.last().add(row)
            used += row.height
        }
        check(pages.size in 1..100)
        check(pages.sumOf { it.size } == rowCount)
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, pageRows ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, index + 1).create())
                try {
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    text(canvas, layout("تجربة التقرير الشهري", title, width - 2 * margin), margin.toFloat(), 30f)
                    text(canvas, layout("عينة اصطناعية — غير معتمدة رسميًا", normal, width - 2 * margin), margin.toFloat(), 65f)
                    var y = bodyTop
                    drawRow(canvas, header, y, emerald)
                    y += header.height
                    pageRows.forEachIndexed { rowIndex, row ->
                        drawRow(canvas, row, y, if (rowIndex % 2 == 0) pale else Color.WHITE)
                        y += row.height
                    }
                    check(y <= bodyBottom)
                    text(canvas, layout("صفحة ${index + 1} / ${pages.size} — عينة اصطناعية",
                        normal, width - 2 * margin), margin.toFloat(), 793f)
                } finally {
                    pdf.finishPage(page)
                }
            }
            file.outputStream().use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        return Result(pages.size, rowCount, SystemClock.elapsedRealtime() - start)
    }
}

@RunWith(AndroidJUnit4::class)
class NativeSyntheticPdfExperimentTest {
    @Test
    fun syntheticArabicTableProducesReadableA4Pages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val renderer = NativeSyntheticPdf(context)
        listOf(20, 120, 1000).forEach { count ->
            val file = File.createTempFile("synthetic-native-", ".pdf", context.cacheDir)
            try {
                val result = renderer.render(file, count)
                assertEquals(count, result.rows)
                assertTrue(result.pages > 0)
                if (count >= 120) assertTrue(result.pages > 1)
                assertTrue(file.length() in 100L..(32L * 1024 * 1024))
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdf = try { PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
                pdf.use {
                    assertEquals(result.pages, it.pageCount)
                    repeat(it.pageCount) { index ->
                        it.openPage(index).use { page ->
                            assertEquals(595, page.width)
                            assertEquals(842, page.height)
                        }
                    }
                }
                Log.i("NativeReportExperiment", "rows=$count pages=${result.pages} renderMs=${result.elapsedMs} bytes=${file.length()}")
            } finally {
                file.delete()
            }
        }
    }
}
