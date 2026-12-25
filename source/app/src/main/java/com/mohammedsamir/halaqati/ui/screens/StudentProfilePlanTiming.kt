package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.data.TrackActivityPolicy
import com.mohammedsamir.halaqati.model.PlanRow
import com.mohammedsamir.halaqati.model.Student
import java.time.LocalDate

/**
 * Future plans belong in the profile preview, not today's due/late calculations.
 * This keeps the user's scheduled start date intact and never interprets a
 * duplicate archived month-roll plan as the current plan.
 */
internal object StudentProfilePlanTiming {
    fun nextUpcoming(plans: List<PlanRow>, student: Student, today: LocalDate, halaqaId: String? = student.halaqaId): PlanRow? {
        val tathbit = TrackActivityPolicy.isTathbit(student.track)
        return plans.asSequence()
            .filter { plan ->
                val start = runCatching { LocalDate.parse(plan.startDate) }.getOrNull()
                val end = runCatching { LocalDate.parse(plan.endDate) }.getOrNull()
                plan.status == "active" &&
                    start != null && start > today && end != null && end >= start &&
                    plan.halaqaId == halaqaId &&
                    (if (tathbit) plan.type == "tathbit" else plan.type != "tathbit") &&
                    when (plan.scopeType) {
                        "student" -> plan.studentId == student.id
                        "category" -> plan.categoryId != null && plan.categoryId == student.categoryId
                        "halaqa" -> true
                        else -> false
                    }
            }
            .sortedWith(
                compareBy<PlanRow> { it.startDate }
                    .thenByDescending { when (it.scopeType) { "student" -> 3; "category" -> 2; else -> 1 } }
            )
            .firstOrNull()
    }
}
