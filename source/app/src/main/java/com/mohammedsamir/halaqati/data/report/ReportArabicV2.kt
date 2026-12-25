package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.quran.QuranMetadata

/** Presentation only. Keep wire values in the source evidence and typed columns. */
internal object ReportArabicV2 {
    private const val missing = "غير مسجل"
    val behaviors = linkedMapOf("normal" to "طبيعي", "good" to "جيد", "excellent" to "ممتاز",
        "needs_attention" to "يحتاج متابعة", "warning" to "تنبيه")

    fun activity(code: String) = when (code) {
        "new_hifz" -> "حفظ جديد"
        "hifz" -> "حفظ"
        "review" -> "مراجعة"
        "review_near" -> "مراجعة قريبة"
        "review_far" -> "مراجعة بعيدة"
        "sard" -> "سرد"
        "tathbit" -> "تثبيت"
        "tilawah" -> "تلاوة"
        "tajweed" -> "تجويد"
        "test" -> "اختبار"
        else -> "نشاط آخر"
    }

    fun evaluation(code: String?) = when (code) {
        "excellent" -> "ممتاز"
        "very_good" -> "جيد جدًا"
        "good" -> "جيد"
        "repeat" -> "إعادة"
        "not_rated" -> "غير مقيّم"
        null -> missing
        else -> "تقييم آخر"
    }

    fun attendance(code: String) = when (code) {
        "present" -> "حاضر"
        "absent" -> "غائب"
        "late" -> "متأخر"
        "excused" -> "بعذر"
        else -> error("INVALID_ATTENDANCE")
    }

    fun track(code: String?) = when (code) {
        "general_hifz", "hifz" -> "الحفظ والسرد"
        "tathbit" -> "التثبيت"
        else -> "مسار آخر أو غير محدد"
    }

    fun planStatus(code: String) = when (code) {
        "draft" -> "مسودة"
        "active" -> "نشطة"
        "paused" -> "متوقفة مؤقتًا"
        "completed" -> "مكتملة"
        "archived" -> "مؤرشفة"
        else -> "غير محددة"
    }

    fun version(code: String?): String {
        val digits = code?.uppercase()?.let {
            when {
                it.startsWith("TILAWAH_V") -> it.removePrefix("TILAWAH_V")
                it.startsWith("V") -> it.removePrefix("V")
                else -> it
            }
        }?.toIntOrNull() ?: return "إصدار غير معروف"
        return if (code?.startsWith("TILAWAH_", true) == true) "تلاوة، إصدار $digits" else "إصدار $digits"
    }

    fun number(raw: String?, suffix: String = ""): String {
        val n = raw?.toBigDecimalOrNull()?.takeIf { it.precision() <= 40 && it.scale() in -20..20 } ?: return missing
        return n.stripTrailingZeros().toPlainString() + suffix
    }

    fun recitation(q: RecordedQuranRangeV2, firstPage: String?, lastPage: String?): String {
        fun endpoint(surah: Int?, ayah: Int?): String {
            if (surah == null || surah !in 1..114) return missing
            val name = QuranMetadata.surahName(surah)
            return if (ayah != null && ayah in 1..QuranMetadata.maxAyah(surah)) "$name $ayah" else "$name (الآية غير محددة)"
        }
        return "${activity(q.activity)} · من ${endpoint(q.startSurah, q.startAyah)} إلى ${endpoint(q.endSurah, q.endAyah)}" +
            " · نطاق الصفحات: ${number(firstPage)}–${number(lastPage)} · الصفحات: ${number(q.pages)}" +
            " · الأخطاء: ${number(q.mistakes)} · التلقين: ${number(q.prompts)}" +
            " · التقييم: ${evaluation(q.evaluation)} · الجودة: ${number(q.quality, "%")}"
    }

    fun behavior(code: String?, score: String?) =
        "السلوك المسجل: ${if (code == null) missing else behaviors[code] ?: "سلوك آخر"} · الدرجة المسجلة: ${number(score)}"

    fun points(code: String, points: String?) =
        "نقاط التسميع المسجلة: ${number(points)} · النشاط: ${activity(code)} · لا تشمل النقاط الإضافية غير المنسوبة للحلقة"

    fun program(code: String, score: String?, points: String?) =
        "النشاط ${activity(code)} · التقييم ${number(score)} · النقاط ${number(points)} · لا يثبت إتمام الدورة"
}
