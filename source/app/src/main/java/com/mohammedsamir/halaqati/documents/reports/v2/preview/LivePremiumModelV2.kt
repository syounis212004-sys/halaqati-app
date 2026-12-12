package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.data.report.liveEvidenceFamilies
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import java.time.Instant

/** Diagnostic DocumentModel for actual RLS-visible records. Never a ReportSnapshot, export
 * receipt, official metric or proof of historical roster. No account token/ID enters the DOM. */
internal object LivePremiumModelV2 {
    const val WATERMARK = "معاينة سجلات مباشرة — غير معتمدة للتصدير"
    private fun text(s: String): Map<String, Any?> {
        require(s.length <= 4000) { "TEXT_TOO_LONG" }
        return mapOf("kind" to "text", "value" to s)
    }
    private fun integer(n: Int) = mapOf("kind" to "integer", "value" to n)
    private fun column(id: String, label: String, context: Boolean = false) = mapOf(
        "id" to id, "label" to label, "kind" to "text", "unit" to null,
        "requiredContext" to context, "repeatOnHorizontalSplit" to context
    )
    private fun table(id: String, title: String, rows: List<LiveReportRow>, plan: Boolean = false): Map<String, Any?> = mapOf(
        "kind" to "table", "id" to id, "title" to title,
        "columns" to listOf(column("name", if (plan) "النطاق / الطالب" else "الطالب", true),
            column("date", if (plan) "بداية الخطة" else "تاريخ الجلسة", true), column("detail", "التفاصيل")),
        "rows" to rows.mapIndexed { i, row ->
            mapOf("id" to "$id-$i", "cells" to mapOf("name" to text(row.studentName),
                "date" to text(row.sessionDate), "detail" to text(row.detail)))
        }
    )

    fun build(draft: LiveReportDraft, title: String, scope: String): String {
        require(draft.type in liveEvidenceFamilies && draft.rows.size < 1000)
        require(title.isNotBlank() && title.length <= 160 && scope.isNotBlank() && scope.length <= 4000)
        val sections = mutableListOf<Map<String, Any?>>()
        val notice = when (draft.type) {
            ReportTypeV2.SUMMARY_COMPACT -> "يعرض الحضور والتسميع المسجلين فقط. ليست هذه قائمة الطلاب الكاملة أو لقطة متسقة؛ لا تُحسب نسب الحضور أو إنجاز الخطط من هذه السجلات."
            ReportTypeV2.PLANS -> "تعريفات الخطط الحالية المتقاطعة مع الفترة، وليست مقررًا يوميًا تاريخيًا أو إنجازًا."
            ReportTypeV2.POINTS -> "نقاط التسميع المسجلة فقط؛ لا تشمل النقاط الإضافية غير المنسوبة للحلقة."
            ReportTypeV2.RECITATION_MATRIX -> "تجميع للسجلات المرصودة لكل طالب ولقاء؛ لا يمثل العضوية التاريخية أو الحضور المتوقع."
            else -> "سجلات مرئية عبر الصلاحيات الحالية؛ لا تثبت اكتمال العضوية التاريخية أو اتساق كل المصادر."
        }
        sections.add(mapOf("kind" to "notice","id" to "diagnostic","severity" to "draft_watermark",
            "code" to "LIVE_DIAGNOSTIC_ONLY","message" to notice))
        if (draft.type == ReportTypeV2.SUMMARY_COMPACT) {
            require(draft.rows.all { it.sourceKind in setOf("attendance","recitation") })
            val attendance = draft.rows.filter { it.sourceKind == "attendance" }
            val recitations = draft.rows.filter { it.sourceKind == "recitation" }
            sections.add(mapOf("kind" to "kpis","id" to "recorded-counts","items" to listOf(
                mapOf("id" to "visible-students","label" to "طلاب لهم سجلات مرئية","cell" to integer(draft.rows.map { it.studentId }.filter { it.isNotBlank() }.distinct().size)),
                mapOf("id" to "attendance-records","label" to "سجلات الحضور","cell" to integer(attendance.size)),
                mapOf("id" to "recitation-records","label" to "سجلات التسميع","cell" to integer(recitations.size))
            )))
            sections.add(table("recorded-attendance","الحضور المسجل",attendance))
            sections.add(table("recorded-recitation","التسميع المسجل",recitations))
        } else {
            sections.add(mapOf("kind" to "kpis","id" to "recorded-counts","items" to listOf(
                mapOf("id" to "record-count","label" to "السجلات المرئية","cell" to integer(draft.rows.size))
            )))
            sections.add(table("records","السجلات المتاحة",draft.rows,draft.type == ReportTypeV2.PLANS))
        }
        if (draft.rows.isEmpty()) sections.add(mapOf("kind" to "notice","id" to "empty","severity" to "info",
            "code" to "EMPTY_VISIBLE_RECORDS","message" to "لا توجد سجلات مرئية مطابقة لهذا الطلب؛ لا يعني ذلك عدم وجود طلاب أو جلسات."))
        val model = mapOf<String,Any?>("version" to "0.1","reportType" to draft.type.wireName,
            "title" to title,"locale" to "ar","direction" to "rtl","provenance" to mapOf(
                "period" to mapOf("from" to draft.from,"to" to draft.to,"timezone" to "Asia/Gaza"),
                "scopeAlias" to scope,"snapshotState" to "partial","consistencyState" to "unverified",
                "pendingLocalEdits" to false,"warningCodes" to listOf("LIVE_DIAGNOSTIC_ONLY"),
                "generatedAtUtc" to Instant.ofEpochMilli(draft.readAtMillis).toString(),
                "displayTimezone" to "Asia/Gaza","watermarkText" to WATERMARK,"redactedFieldCodes" to emptyList<String>()),
            "sections" to sections)
        // The contentHash slot identifies the diagnostic presentation only, not a snapshot hash.
        val hash = ReportCanonicalHasherV2.sha256Hex("live-diagnostic-v1:" + ReportCanonicalHasherV2.canonicalizeJcs(model))
        return ReportCanonicalHasherV2.canonicalizeJcs(model + ("contentHash" to hash))
    }
}
