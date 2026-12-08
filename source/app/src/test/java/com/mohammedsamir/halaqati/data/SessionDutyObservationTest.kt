package com.mohammedsamir.halaqati.data

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SessionDutyObservationTest {
    private fun row(kind: String = "hifz", keys: List<String> = listOf("523:1", "523:2")) =
        JSONObject().put("student_id", "student").put("plan_id", "plan")
            .put("activity_key", "hifz").put("plan_updated_at", "2026-12-01T00:00:00Z")
            .put("duty", JSONObject().put("kind", kind).put("pages", 0.13).put("line_keys", JSONArray(keys)))

    private fun response(vararg rows: JSONObject) = JSONObject().put("version", 1)
        .put("session_id", "session").put("session_date", "2026-12-07").put("source", "observed_before_recitation")
        .put("rows", JSONArray(rows.toList()))

    @Test fun exactObservedDutyRetainsSparseLinesAndFraction() {
        val result = SessionDutyObservation.decode("session", "2026-12-07", response(row(keys = listOf("523:1", "525:2"))))
        assertEquals(1, result.size)
        assertEquals(listOf("523:1", "525:2"), result.single().lineKeys)
        assertEquals(0.13, result.single().pages, 0.0)
        assertEquals("student", result.single().studentId)
    }

    @Test fun strictReadDistinguishesEmptyFromInvalidEvidence() {
        assertTrue(SessionDutyObservation.decodeConfirmed("session", "2026-12-07", response()).isEmpty())
        assertEquals(1, SessionDutyObservation.decodeConfirmed("session", "2026-12-07", response(row())).size)
        fun rejects(value: JSONObject) {
            try {
                SessionDutyObservation.decodeConfirmed("session", "2026-12-07", value)
                fail("Invalid evidence must not be interpreted as an empty observation")
            } catch (_: IllegalArgumentException) { }
        }
        rejects(response().put("source", "reconstructed"))
        rejects(response().put("session_id", "different"))
        rejects(response().put("rows", JSONObject.NULL))
        rejects(response(row("review")))
        rejects(response(row(), row()))
    }

    @Test fun localEvidenceCannotBeDecodedAsServerConfirmed() {
        val local = response(row()).put("source", "local_before_recitation")
        assertEquals(1, SessionDutyObservation.decodeLocal("session", "2026-12-07", local).size)
        assertTrue(SessionDutyObservation.decode("session", "2026-12-07", local).isEmpty())
        assertTrue(SessionDutyObservation.decodeLocal("session", "2026-12-08", local).isEmpty())
        assertTrue(SessionDutyObservation.decodeLocal("session", "2026-12-07", response(row())).isEmpty())
    }

    @Test fun malformedOrForeignEvidenceIsNotDisplayed() {
        assertTrue(SessionDutyObservation.decode("session", "2026-12-06", response(row())).isEmpty())
        assertTrue(SessionDutyObservation.decode("other", "2026-12-07", response(row())).isEmpty())
        assertTrue(SessionDutyObservation.decode("session", "2026-12-07", response(row("review"), row(keys = listOf("523:1", "523:1")))).isEmpty())
        assertTrue(SessionDutyObservation.decode("session", "2026-12-07", response()).isEmpty())
    }
}
