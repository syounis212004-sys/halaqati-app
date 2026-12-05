package com.mohammedsamir.halaqati.data

/** Only known unrelated writes may bypass a core projection's transaction guard.
 * Raw plan recitations are published separately with durable ack + outbox overlays.
 * The student table already merges dirty rows transactionally.
 */
internal object CoreWriteScopeRules {
    private val unrelated = setOf("attendance_records", "student_daily_notes", "student_points",
        "student_education_scores", "notifications")
    private val plans = setOf("smart_plans", "smart_plan_phases", "smart_plan_phase_states", "smart_plan_events")
    private val membership = setOf("students", "student_halaqa_memberships", "student_categories", "halaqas")
    fun blocks(dataset: String, entityTable: String?, path: String): Boolean {
        val table = entityTable?.takeIf { it.isNotBlank() }
            ?: path.removePrefix("/rest/v1/").substringBefore('?')
        if (table in unrelated || table == "rpc/rc_save_education_score_v12" ||
            (table == PrayerCompetitionSync.ENTITY && path == PrayerCompetitionSync.RECORD_PATH)) return false
        if (dataset == "students" || dataset == "plan_recitations") return false
        return when (table) {
            "recitation_entries" -> dataset in plans || dataset in setOf("plans", "phases", "states", "events", "dashboard_recitations")
            "sessions" -> dataset in setOf("sessions", "plans", "phases", "states", "events", "dashboard_recitations")
            in plans -> dataset in setOf("plans", "phases", "states", "events")
            in membership -> dataset in setOf("sessions", "plans", "phases", "states", "events", "halaqas_summary", "categories_summary", "memberships", "dashboard_recitations")
            else -> true // new/unknown RPCs may modify several datasets
        }
    }
}
