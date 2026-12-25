package com.mohammedsamir.halaqati.data

import java.time.LocalDate

/** A pending deactivation is safe locally; never promise activation before current server acknowledgement. */
internal object StudentLifecycleRules {
    const val RPC = "rc_student_status_change_v1"
    const val PATH = "/rest/v1/rpc/$RPC"
    const val PREFIX = "student-status:"
    val nonActiveStatuses = setOf("inactive", "suspended", "withdrawn")

    fun projectStatus(confirmed: String, pending: String?): String =
        if (pending != null && pending in nonActiveStatuses) pending else confirmed

    fun rosterVisible(status: String, historical: Boolean, hasEvidence: Boolean): Boolean =
        status == "active" || (historical && hasEvidence)

    fun reportVisible(status: String, hasRecordedEvidence: Boolean): Boolean =
        status == "active" || hasRecordedEvidence

    fun matchesStatus(status: String, filter: String, directSearch: Boolean): Boolean =
        filter == "all" || status == filter || (directSearch && filter == "active" && status in nonActiveStatuses)

    fun canResume(status: String, marker: String?, end: String, type: String, track: String,
                  sameScope: Boolean, legacy: Boolean, frozen: Boolean, today: LocalDate): Boolean =
        status == "paused" && !marker.isNullOrBlank() && sameScope && !legacy && !frozen &&
            runCatching { LocalDate.parse(end) >= today }.getOrDefault(false) &&
            type in TrackActivityPolicy.allowedPlanTypes(track)
}
