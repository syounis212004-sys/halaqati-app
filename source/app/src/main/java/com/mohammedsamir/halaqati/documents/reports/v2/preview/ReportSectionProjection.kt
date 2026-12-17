package com.mohammedsamir.halaqati.documents.reports.v2.preview

import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2

// An allow-list keeps persisted settings from removing provenance, guardian or required tables.
private val optionalSections = setOf(
    "emerald-no-recitation", "emerald-matrix-no-recitation", "emerald-student-notes",
    "emerald-education-notes", "emerald-weekly", "emerald-categories", "period-counts",
    "closed-sessions", "recorded-counts", "emerald-student-profile", "emerald-final",
)

internal fun projectReportSections(
    sections: List<Map<String,Any?>>, config: MonthlyColumnsV2,
): List<Map<String,Any?>> = sections.mapNotNull { section ->
    val id = section["id"] as String
    when {
        id in optionalSections && id in config.hiddenSections -> null
        section["kind"] != "kpis" || config.hiddenKpis.isEmpty() -> section
        else -> {
            val items = (section["items"] as List<*>).filterNot {
                ((it as Map<*,*>)["id"] as String) in config.hiddenKpis
            }
            if (items.isEmpty()) null else section + ("items" to items)
        }
    }
}

// Keep source rows in the hashed model. Only the signed-in user's explicit raw export exposes
// these rows outside the selected presentation. Both renderers consume the same ordered ids.
internal fun reportPresentation(
    sections: List<Map<String,Any?>>, config: MonthlyColumnsV2,
): Map<String,Any> {
    val ids = sections.map { it["id"] as String }.toSet()
    val compact = "emerald-basis" in ids
    val specialized = ("emerald-plan-basis" in ids || "emerald-education-basis" in ids) &&
        sections.any { it["kind"] == "table" && (it["id"] as String).startsWith("emerald-") }
    val calendar = ids.any { it.startsWith("student-calendar-") }
    val details = setOf("recorded-attendance", "recorded-recitation")
    val visible = sections.filter { section ->
        val id = section["id"] as String
        when {
            compact -> id.startsWith("emerald-") || id in setOf("diagnostic", "empty") ||
                (config.showMonthlyTable && id in setOf("monthly-quran-range","monthly-range-basis")) ||
                (config.includeDetails && id in details)
            config.includeDetails -> true
            id.startsWith("emerald-appendix-") -> false
            specialized && section["kind"] == "table" && !id.startsWith("emerald-") -> false
            calendar && id in details -> false
            else -> true
        }
    }.toMutableList()
    // A scope with no participating students still needs an empty, typed table for Office.
    if (visible.none { it["kind"] == "table" }) {
        sections.firstOrNull { it["kind"] == "table" && (it["rows"] as List<*>).isEmpty() }?.let { visible.add(it) }
    }
    val hiddenCharts = listOf("chart-attendance","chart-pages","chart-behavior").filter { it in config.hiddenSections }
    return mapOf("visible" to visible.map { it["id"] as String }, "hiddenCharts" to hiddenCharts)
}
