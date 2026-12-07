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
        assertNull(MushafRetryRules.refusal(row(first), null, "POST"))
        assertNotNull(MushafRetryRules.refusal(row(first), null, "PATCH"))
        assertEquals(before, queued.toString())
    }
}
