package com.mohammedsamir.halaqati.ui.screens

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.mohammedsamir.halaqati.plans.SmartPlanEngine

/** Pure display rules; never derive the next phase from the calculated active-phase plan. */
internal object PlanPhaseCardDisplay {
    fun dateLabel(start: String, end: String, startOverride: String?, endOverride: String?): String {
        // A JSON null in a student override may arrive as the string "null".
        // Match the planner: ignore unparseable overrides, never invent a base date.
        val from = parseDate(startOverride) ?: parseDate(start)
        val until = parseDate(endOverride) ?: parseDate(end)
        if (from == null || until == null || until < from) return "تواريخ غير متاحة"
        val format = DateTimeFormatter.ofPattern(if (from.year == until.year) "dd/MM" else "dd/MM/uuuu", Locale.ROOT)
        // LTR isolates protect numeric dates inside an RTL sentence.
        return "من \u2066${from.format(format)}\u2069 إلى \u2066${until.format(format)}\u2069"
    }

    private fun parseDate(value: String?): LocalDate? =
        value?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun targetPages(target: Double?, targetOverride: Double?, goalMode: String, units: Double?, carry: Double?): Double? {
        val base = targetOverride?.takeIf { it > 0 } ?: target?.takeIf { it > 0 }
            ?: units?.takeIf { goalMode == "juz" && it > 0 }?.times(20.0)
        val extra = (carry ?: 0.0).coerceAtLeast(0.0)
        return if (base != null || extra > .001) SmartPlanEngine.round((base ?: 0.0) + extra) else null
    }
}
