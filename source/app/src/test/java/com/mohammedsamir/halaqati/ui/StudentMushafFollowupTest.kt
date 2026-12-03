package com.mohammedsamir.halaqati.ui

import android.app.Application
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import com.mohammedsamir.halaqati.ui.screens.decodeHistory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StudentMushafFollowupTest {
    @Test fun repeatedWordsDoNotModifyScoresAndLegacyCountersDoNotInventPositions() {
        val session = MushafEngine.Session(2)
        session.markWord("2:2:1", MushafEngine.MarkType.Mistake)
        val first = MushafMarkJson.encode(session.marksSnapshot(), null)
        val rows = JSONArray().put(JSONObject().put("activity_type","new_hifz").put("mushaf_marks",first)
            .put("sessions",JSONObject().put("session_date","2026-12-02")))
            .put(JSONObject().put("activity_type","sard").put("mushaf_marks",first)
                .put("sessions",JSONObject().put("session_date","2026-12-01")))
            .put(JSONObject().put("mistakes",5).put("teacher_note","private"))
        val projection = decodeHistory(rows)
        assertEquals(1,projection.marks.size)
        assertEquals(2,projection.counts["2:2:1"])
        assertEquals(2,projection.mistakes)
        assertEquals(0,projection.prompts)
        assertEquals(1,projection.unknown)
        assertFalse(projection.details.values.any { it.contains("private") })
    }
}
