package com.mohammedsamir.halaqati.data

import android.app.Application
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MushafRetryRulesTest {
    private fun row(m: JSONObject) = JSONObject().put("selection_data", JSONObject().put(MushafMarkJson.KEY, m))
    @Test fun sameRevisionWithDifferentContentIsNotAnIdenticalRetry() {
        val first = MushafMarkJson.encode(emptyList(), null)
        val changed = JSONObject(first.toString()).put("marks", org.json.JSONArray().put(JSONObject()
            .put("id", "2:1:1").put("type", "Mistake").put("kind", "Word").put("page", 2).put("span", 1)))
        assertNotNull(MushafRetryRules.refusal(row(changed), row(first), "POST"))
    }
    @Test fun malformedBaseRevisionNeverBecomesNewInsert() {
        val invalid = MushafMarkJson.encode(emptyList(), null).put("base_revision", "")
        assertNotNull(MushafRetryRules.refusal(row(invalid), null, "POST"))
    }
    @Test fun blockedRevisionedAndInvalidRecitationsAreExcludedFromBulkRetry() {
        assertTrue(MushafRetryRules.requiresIndividualReview(row(MushafMarkJson.encode(emptyList(), null)).toString(), null))
        assertTrue(MushafRetryRules.requiresIndividualReview("{\"selection_data\":{\"tilawah_assessment\":{\"version\":2}}}", null))
        assertTrue(MushafRetryRules.requiresIndividualReview("{}", "server [PT409]"))
        assertTrue(MushafRetryRules.requiresIndividualReview("{}", "server [22023]"))
        assertFalse(MushafRetryRules.requiresIndividualReview("{}", "temporary network failure"))
    }
    @Test fun retryCannotMoveAnExistingRecordAcrossSessionOrStudent() {
        val first = MushafMarkJson.encode(emptyList(), null)
        val next = MushafMarkJson.encode(emptyList(), first)
        val local = row(next).put("session_id", "session-1").put("student_id", "student-1")
        val remote = row(first).put("session_id", "session-2").put("student_id", "student-1")
        assertNotNull(MushafRetryRules.refusal(local, remote, "POST"))
    }
    @Test fun retryNeverRebasesOrDeletes() {
        val first = MushafMarkJson.encode(emptyList(), null)
        val edit = MushafMarkJson.encode(emptyList(), first)
        val newer = MushafMarkJson.encode(emptyList(), edit)
        val queued = row(edit)
        val before = queued.toString()
        assertNull(MushafRetryRules.refusal(queued, row(first), "POST"))
        assertNull(MushafRetryRules.refusal(queued, row(edit), "POST"))
        assertNotNull(MushafRetryRules.refusal(queued, row(newer), "POST"))
        assertNotNull(MushafRetryRules.refusal(queued, null, "POST"))
        assertNotNull(MushafRetryRules.refusal(row(first), null, "POST"))
        assertNotNull(MushafRetryRules.refusal(row(first), null, "PATCH"))
        assertEquals(before, queued.toString())
    }
}
