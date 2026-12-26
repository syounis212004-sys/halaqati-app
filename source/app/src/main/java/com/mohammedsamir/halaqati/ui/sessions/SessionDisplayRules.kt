package com.mohammedsamir.halaqati.ui.sessions

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Pure presentation helpers for the Student Session screen (date normalization,
 * session status badges, two-track labels, and structured Quran range endpoints).
 */
object SessionDisplayRules {

    data class StructuredRange(
        val fromSurah: String,
        val fromAyah: Int,
        val toSurah: String,
        val toAyah: Int,
    )

    private val arabicMonths = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )

    private fun weekdayAr(day: DayOfWeek): String = when (day) {
        DayOfWeek.SATURDAY -> "السبت"
        DayOfWeek.SUNDAY -> "الأحد"
        DayOfWeek.MONDAY -> "الاثنين"
        DayOfWeek.TUESDAY -> "الثلاثاء"
        DayOfWeek.WEDNESDAY -> "الأربعاء"
        DayOfWeek.THURSDAY -> "الخميس"
        DayOfWeek.FRIDAY -> "الجمعة"
    }

    private fun parseDate(raw: String): LocalDate? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val isoPart = trimmed.substringBefore('T').substringBefore(' ')
        runCatching { LocalDate.parse(isoPart) }.getOrNull()?.let { return it }
        val parts = isoPart.split('-', '/')
        if (parts.size == 3) {
            val a = parts[0].toIntOrNull()
            val b = parts[1].toIntOrNull()
            val c = parts[2].toIntOrNull()
            if (a != null && b != null && c != null) {
                return runCatching {
                    if (a > 31) LocalDate.of(a, b, c) else LocalDate.of(c, b, a)
                }.getOrNull()
            }
        }
        return null
    }

    /** Formats ISO (YYYY-MM-DD) or legacy DD-MM-YYYY dates into unified Arabic text. */
    fun formatArabicSessionDate(raw: String, includeWeekday: Boolean = false): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val date = parseDate(trimmed) ?: return trimmed
        val month = arabicMonths.getOrElse(date.monthValue - 1) { date.monthValue.toString() }
        val base = "${date.dayOfMonth} $month ${date.year}"
        return if (includeWeekday) "${weekdayAr(date.dayOfWeek)}، $base" else base
    }

    /** Maps session status + archived flag to a localized label and semantic status kind. */
    fun sessionStatusBadge(status: String, archived: Boolean): Pair<String, String> = when {
        archived -> "مؤرشفة" to "neutral"
        status.equals("open", ignoreCase = true) || status == "مفتوحة" || status == "نشطة" -> "نشطة" to "success"
        status.equals("closed", ignoreCase = true) ||
            status.equals("ended", ignoreCase = true) ||
            status.equals("completed", ignoreCase = true) ||
            status == "منتهية" -> "منتهية" to "warning"
        else -> status.ifBlank { "نشطة" } to "neutral"
    }

    /** Enforces Halaqati's two-track product invariant (never invents a third track). */
    fun studentTrackLabel(track: String?): String {
        val normalized = track?.trim()?.lowercase().orEmpty()
        return if (normalized == "tathbit" || normalized == "تثبيت" || normalized.contains("تثبيت")) {
            "مسار التثبيت"
        } else {
            "مسار الحفظ العام"
        }
    }

    /** Builds structured From/To Quran endpoints when all four coordinates are valid. */
    fun structuredQuranRange(
        startSurah: Int?,
        startAyah: Int?,
        endSurah: Int?,
        endAyah: Int?,
        surahName: (Int) -> String,
    ): StructuredRange? {
        if (startSurah == null || startAyah == null || endSurah == null || endAyah == null) return null
        if (startSurah <= 0 || startAyah <= 0 || endSurah <= 0 || endAyah <= 0) return null
        return StructuredRange(
            fromSurah = surahName(startSurah),
            fromAyah = startAyah,
            toSurah = surahName(endSurah),
            toAyah = endAyah,
        )
    }
}
