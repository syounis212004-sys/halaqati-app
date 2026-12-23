package com.mohammedsamir.halaqati.ui.guardian

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A guardian keeps seeing his child's mistakes and prompts for the latest recitation day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class GuardianMistakesTest {
    private fun json(mistakes: Int, prompts: Int) = JSONObject(
        """{"student":{"full_name":"طالب","track":"hifz"},"today":{},"month":{},
           "last_day":{"date":"2026-11-24","is_today":true,"mistakes":$mistakes,"prompts":$prompts,"quality":94.5}}""",
    )

    @Test fun childMistakesAndPromptsOfTheLastDayAreParsed() {
        val o = GuardianOverview.parse(json(2, 1))
        assertNotNull(o?.lastDay)
        assertEquals(2, o!!.lastDay!!.mistakes); assertEquals(1, o.lastDay!!.prompts); assertEquals(94.5, o.lastDay!!.quality!!, 0.001)
    }

    @Test fun missingLastDayIsNotAnError() {
        val o = GuardianOverview.parse(JSONObject("""{"student":{"full_name":"طالب"},"today":{},"month":{}}"""))
        assertNotNull(o); assertEquals(null, o!!.lastDay)
    }

    @Test fun attendanceIsIndependentOfOlderRecitationAndTodaysWard() {
        val data = json(8, 9).put("ward", JSONObject().put("text","سرد"))
            .put("last_actual", JSONObject("""{"date":"2026-12-01","activity":"new_hifz","pages":2,
                "start_page":10,"end_page":11,"mistakes":0.75,"prompts":2,"quality":86}"""))
        for ((status, recited, label) in listOf(
            Triple("present",true,"حضر وسمّع"), Triple("late",false,"حضر ولم يسمّع"),
            Triple("absent",false,"غائب"), Triple("excused",false,"غائب بعذر"),
            Triple("",false,"لم يُسجّل الحضور بعد")
        )) {
            data.put("last_session", JSONObject().put("date","2026-12-03").put("attendance",status).put("recited",recited))
            val overview = checkNotNull(GuardianOverview.parse(data))
            assertEquals("$label · 2026-12-03",overview.lastSession)
            val actual = checkNotNull(overview.lastActual)
            assertEquals("2026-12-01",actual.date)
            assertEquals("حفظ",actual.activityLabel)
            assertEquals("ص 10–11",actual.pageRange)
            assertEquals(0.75,checkNotNull(actual.mistakes),0.001)
            assertEquals(2.0,checkNotNull(actual.prompts),0.001)
        }
        data.put("last_actual",JSONObject.NULL).put("last_session",JSONObject.NULL)
        val empty = checkNotNull(GuardianOverview.parse(data))
        assertEquals(null,empty.lastActual)
        assertEquals(null,empty.lastSession)
    }
}
