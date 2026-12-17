package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2

/** A live, unapproved presentation projection. Never represents a P6 export receipt. */
internal data class StudioPremiumRow(val studentName: String, val sessionDate: String, val detail: String)

internal object StudioPremiumDraftHtml {
    private fun escape(value: String): String = buildString(value.length) {
        for (character in value) append(when (character) {
            '&' -> "&amp;"
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            '\'' -> "&#39;"
            else -> character.toString()
        })
    }

    /** CSS is bundled, not supplied by the database. All report text stays in text nodes. */
    fun build(title: String, scope: String, from: String, to: String, rows: List<StudioPremiumRow>,
              compact: Boolean = false, economic: Boolean = false, type: ReportTypeV2? = null): String = buildString {
        append("<!doctype html><html lang='ar' dir='rtl'><head><meta charset='utf-8'>")
        append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
        append("<meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; style-src 'self' file:; font-src 'self' file:; img-src 'none'; script-src 'none'\">")
        append("<link rel='stylesheet' href='tokens.css'><link rel='stylesheet' href='components.css'>")
        append("<link rel='stylesheet' href='live-preview.css'></head><body><article class='rpt-document")
        if (compact) append(" rpt-density-compact")
        if (economic) append(" rpt-economy")
        append("'><header class='rpt-mast'><div class='rpt-mast__copy'><h1 class='rpt-mast__title'>")
        append(escape(title))
        append("</h1><p class='rpt-mast__subtitle'>حلقاتي · معاينة مباشرة غير معتمدة</p></div></header>")
        append("<aside class='rpt-warning' role='note'><span class='rpt-warning__title'>غير معتمد</span> لا يمثل لقطة رسمية مكتملة؛ التصدير والأرشفة غير متاحين.</aside>")
        when (type) {
            ReportTypeV2.PLANS -> append("<p>تعريفات الخطط الحالية؛ ليست مقررًا يوميًا أو سجلّ إنجاز.</p>")
            ReportTypeV2.POINTS -> append("<p>نقاط التسميع المسجلة فقط؛ لا تشمل النقاط الإضافية غير المنسوبة للحلقة.</p>")
            else -> Unit
        }
        append("<dl class='rpt-context'><div class='rpt-context__item'><dt>النطاق</dt><dd>")
        append(escape(scope))
        append("</dd></div><div class='rpt-context__item'><dt>الفترة</dt><dd>")
        append(escape(from)); append(" — "); append(escape(to))
        append("</dd></div><div class='rpt-context__item'><dt>السجلات المتاحة</dt><dd>")
        append(rows.size)
        append("</dd></div></dl>")
        if (rows.isEmpty()) append("<p>لا توجد سجلات متاحة في هذه الفترة.</p>")
        else {
            append("<div class='rpt-table-wrap'><table class='rpt-table'><thead><tr><th scope='col'>${if (type == ReportTypeV2.PLANS) "النطاق / الطالب" else "الطالب"}</th><th scope='col'>${if (type == ReportTypeV2.PLANS) "بداية الخطة" else "تاريخ الجلسة"}</th><th scope='col'>التفاصيل</th></tr></thead><tbody>")
            for (row in rows) {
                append("<tr><td>"); append(escape(row.studentName))
                append("</td><td>"); append(escape(row.sessionDate))
                append("</td><td>"); append(escape(row.detail)); append("</td></tr>")
            }
            append("</tbody></table></div>")
        }
        append("<footer class='rpt-footer'><strong>حلقاتي</strong><span>معاينة غير معتمدة</span></footer></article></body></html>")
    }
}
