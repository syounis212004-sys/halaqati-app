package com.mohammedsamir.halaqati.ui.screens

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.mohammedsamir.halaqati.R
import org.json.JSONObject

internal object AwardsV2Export {
    fun table(snapshot: JSONObject, rows: List<JSONObject>): NativeReportExport.Table {
        val metrics = awardMetricLabels.keys.toList()
        val header = listOf("الشهر","المسار","النسخة","الحالة","الطالب","الفئة","الأهلية","المركز","الدرجة") + metrics.map { awardMetricLabels.getValue(it) + "٪" } + listOf("المكرم","مستحق شهادة")
        val data = rows.map { row ->
            val grade = row.optJSONObject("grade") ?: JSONObject()
            val observed = row.optJSONObject("metrics") ?: JSONObject()
            listOf(snapshot.optString("month"),snapshot.optString("track"),snapshot.optString("run_id"),snapshot.optString("status"),row.optString("name"),row.optString("category_name").takeUnless { it == "null" }.orEmpty(),
                awardV2State(grade.optString("state")),if (row.isNull("rank")) "—" else row.optString("rank"),awardNum(grade.optDouble("score"))) +
                metrics.map { awardNum(observed.optDouble(it)) } + listOf(if (row.optBoolean("winner")) "نعم" else "لا",if (row.optBoolean("certificate")) "نعم" else "لا")
        }
        return NativeReportExport.Table(header,data)
    }
    fun pdf(context: Context, uri: Uri, table: NativeReportExport.Table, title: String) {
        val doc = PdfDocument()
        val width = 595
        val height = 842
        val margin = 32
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; color = 0xFF17211D.toInt(); typeface = ResourcesCompat.getFont(context,R.font.cairo) }
        val heading = TextPaint(body).apply { textSize = 19f; color = 0xFF0D3B2F.toInt() }
        var number = 0
        var page: PdfDocument.Page? = null
        var y = margin.toFloat()
        fun makeLayout(text: String, paint: TextPaint) = StaticLayout.Builder.obtain(text,0,text.length,paint,width-2*margin).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        fun draw(layout: StaticLayout) {
            val canvas = requireNotNull(page).canvas
            canvas.save()
            canvas.translate(margin.toFloat(),y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + 7
        }
        fun nextPage() {
            page?.let { doc.finishPage(it) }
            page = doc.startPage(PdfDocument.PageInfo.Builder(width,height,++number).create())
            y = margin.toFloat()
            draw(makeLayout(title,heading))
            draw(makeLayout("صفحة $number",body))
        }
        try {
            nextPage()
            table.rows.forEach { row ->
                val text = table.headers.zip(row).joinToString(" · ") { (k,v) -> "$k: $v" }
                val layout = makeLayout(text,body)
                if (y + layout.height > height-margin) nextPage()
                draw(layout)
            }
            page?.let { doc.finishPage(it) }; page = null
            context.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) } ?: error("تعذر فتح ملف PDF")
        } finally {
            page?.let { doc.finishPage(it) }
            doc.close()
        }
    }
}
