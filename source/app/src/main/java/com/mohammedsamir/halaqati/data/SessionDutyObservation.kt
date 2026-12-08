package com.mohammedsamir.halaqati.data

import org.json.JSONObject
import kotlin.math.abs

/** Historical observation, not a reconstructed plan or a scoring input. */
data class SessionDutyObservation(
    val studentId: String, val planId: String, val activity: String,
    val pages: Double, val lineKeys: List<String>,
) {
    companion object {
        private val lineKey = Regex("[1-9][0-9]{0,2}:([1-9]|1[0-5])")
        fun valid(activity: String, kind: String, pages: Double, keys: List<String>): Boolean =
            activity in setOf("hifz", "review", "sard", "tathbit") && activity == kind &&
                pages.isFinite() && pages > 0 && pages <= 604 && keys.size in 1..9060 &&
                abs(pages - keys.size / 15.0) <= 0.01 && keys.distinct().size == keys.size &&
                keys.all { lineKey.matches(it) && it.substringBefore(':').toInt() in 1..604 }

        /** A failed/malformed response is not proof of an empty historical record. */
        fun decodeConfirmed(sessionId: String, sessionDate: String, response: JSONObject): List<SessionDutyObservation> {
            require(response.optInt("version") == 1 && response.optString("session_id") == sessionId &&
                response.optString("session_date") == sessionDate &&
                response.optString("source") == "observed_before_recitation") { "Invalid duty observation envelope" }
            val rows = requireNotNull(response.optJSONArray("rows")) { "Missing duty observation rows" }
            val result = decode(sessionId, sessionDate, response)
            require(result.size == rows.length()) { "Invalid duty observation rows" }
            require(result.distinctBy { Triple(it.studentId, it.planId, it.activity) }.size == result.size) {
                "Duplicate duty observation rows"
            }
            return result
        }

        fun decodeLocal(sessionId: String, sessionDate: String, response: JSONObject): List<SessionDutyObservation> =
            decodeSource(sessionId, sessionDate, response, "local_before_recitation")

        fun decode(sessionId: String, sessionDate: String, response: JSONObject): List<SessionDutyObservation> =
            decodeSource(sessionId, sessionDate, response, "observed_before_recitation")

        private fun decodeSource(sessionId: String, sessionDate: String, response: JSONObject, source: String): List<SessionDutyObservation> {
            if (response.optInt("version") != 1 || response.optString("session_id") != sessionId || response.optString("session_date") != sessionDate ||
                response.optString("source") != source) return emptyList()
            val rows = response.optJSONArray("rows") ?: return emptyList()
            return (0 until rows.length()).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val duty = row.optJSONObject("duty") ?: return@mapNotNull null
                val keys = duty.optJSONArray("line_keys") ?: return@mapNotNull null
                val lines = (0 until keys.length()).map { keys.opt(it) as? String ?: return@mapNotNull null }
                val student = row.optString("student_id")
                val plan = row.optString("plan_id")
                val activity = row.optString("activity_key")
                val pages = duty.optDouble("pages")
                if (student.isBlank() || plan.isBlank() || !valid(activity, duty.optString("kind"), pages, lines))
                    return@mapNotNull null
                SessionDutyObservation(student, plan, activity, pages, lines)
            }
        }
    }
}
