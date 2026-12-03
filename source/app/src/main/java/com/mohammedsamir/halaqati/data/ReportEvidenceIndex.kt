package com.mohammedsamir.halaqati.data

import java.time.LocalDate

/** Preserve input order and the legacy tagged/untagged rules while parsing each date only once. */
internal class ReportEvidenceIndex<T>(
    rows: List<T>,
    student: (T) -> String,
    activity: (T) -> String,
    phase: (T) -> String,
    plan: (T) -> String,
    date: (T) -> String?,
) {
    private data class Evidence<T>(val row: T, val activity: String, val phase: String, val plan: String, val date: LocalDate)
    private val byStudent = rows.mapNotNull { row ->
        val day = date(row)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
        student(row) to Evidence(row, activity(row), phase(row), plan(row), day)
    }.groupBy({ it.first }, { it.second })

    fun matching(student: String, phase: String, plan: String, sard: Boolean, start: LocalDate, end: LocalDate, tagged: Boolean): List<T> =
        byStudent[student].orEmpty().filter {
            (if (sard) it.activity == "sard" else it.activity == "new_hifz" || it.activity == "hifz") &&
                it.date in start..end &&
                (if (tagged) it.phase == phase && (it.plan.isBlank() || it.plan == plan) else it.phase.isBlank())
        }.map { it.row }
}
