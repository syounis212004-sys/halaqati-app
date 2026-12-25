package com.mohammedsamir.halaqati.data.report

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReportOutcomesTest {
    private val day = LocalDate.parse("2026-08-09")

    @Test fun excludesUnapprovedAwardsAndRejectsScopeDrift() {
        val result = JSONObject("""{"month":"2026-08-01","track":"tathbit","halaqa_id":"circle","status":"draft","run_id":12,
            "rows":[{"winner":true,"student_id":"student","name":"اسم","rank":2},{"winner":false}]}""")
        fun read() = awardRows("circle", day, day, listOf("tathbit")) { _, _ -> result }
        assertTrue(read().isEmpty())
        result.put("status", "approved")
        assertEquals("student", read().single().studentId)
        result.put("halaqa_id", "other")
        assertThrows(IllegalStateException::class.java) { read() }
    }

    @Test fun competitionExcludesForeignStudentsAndRejectsTruncatedList() {
        val roster = JSONArray("""[{"id":"mine","halaqa_id":"circle","status":"active"},{"id":"withdrawn","halaqa_id":"circle","status":"withdrawn"}]""")
        val contests = JSONArray("""[{"id":"event","name":"مسابقة","run_status":"finalized","starts_on":"2026-08-01","ends_on":"2026-08-31"}]""")
        fun read() = competitionRows("circle", day, day, roster, contests) {
            listOf(JSONObject("""{"student_key":"other"}"""),
                JSONObject("""{"student_key":"mine","points":4,"rank":1,"name_snapshot":"اسم"}"""),
                JSONObject("""{"student_key":"withdrawn","points":3,"rank":2,"name_snapshot":"سجل سابق"}"""))
        }
        assertEquals(setOf("mine","withdrawn"), read().map { it.studentId }.toSet())
        repeat(99) { contests.put(JSONObject()) }
        assertThrows(IllegalStateException::class.java) { read() }
    }
}
