package com.mohammedsamir.halaqati.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SessionDutyObservationTest {
    private fun row(kind: String = "hifz", keys: List<String> = listOf("523:1", "523:2")) =
        JSONObject().put("student_id", "student").put("plan_id", "plan")
            .put("activity_key", "hifz").put("plan_updated_at", "2026-12-01T00:00:00Z")
            .put("duty", JSONObject().put("kind", kind).put("pages", 0.13).put("line_keys", JSONArray(keys)))

    private fun response(vararg rows: JSONObject) = JSONObject().put("version", 1)
        .put("session_id", "session").put("source", "observed_before_recitation")
        .put("rows", JSONArray(rows.toList()))

    @Test fun exactObservedDutyRetainsSparseLinesAndFraction() {
        val result = SessionDutyObservation.decode("session", response(row(keys = listOf("523:1", "525:2"))))
        assertEquals(1, result.size)
        assertEquals(listOf("523:1", "525:2"), result.single().lineKeys)
        assertEquals(0.13, result.single().pages, 0.0)
        assertEquals("student", result.single().studentId)
    }

    @Test fun malformedOrForeignEvidenceIsNotDisplayed() {
        assertTrue(SessionDutyObservation.decode("other", response(row())).isEmpty())
        assertTrue(SessionDutyObservation.decode("session", response(row("review"), row(keys = listOf("523:1", "523:1")))).isEmpty())
        assertTrue(SessionDutyObservation.decode("session", response()).isEmpty())
    }
}
