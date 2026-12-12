package com.mohammedsamir.halaqati.data.report

import org.junit.Assert.*
import org.junit.Test

class ReportSessionScopeTest {
    @Test fun trackAndSessionMustBothMatch() {
        val scope = ReportSessionScope("general_hifz", "tajweed")
        assertTrue(scope.query.contains("students.track_code=in.(general_hifz,sard)"))
        assertTrue(scope.query.contains("sessions.session_type=eq.tajweed"))
        scope.checkRow("sard", "tajweed")
        assertThrows(IllegalStateException::class.java) { scope.checkRow("tathbit", "tajweed") }
        assertThrows(IllegalStateException::class.java) { scope.checkRow("general_hifz", "tilawah") }
    }

    @Test fun rejectsUnknownOrInjectedFilters() {
        assertThrows(IllegalArgumentException::class.java) { ReportSessionScope("all", "test&limit=1") }
        assertThrows(IllegalArgumentException::class.java) { ReportSessionScope("none", "all") }
        assertEquals("", ReportSessionScope("all", "all").query)
    }

    @Test fun childSelectionIsSentAndChecked() {
        val child = "00000000-0000-0000-0000-000000000001"
        val scope = ReportSessionScope("all", "all", child)
        assertEquals("&student_id=eq.$child", scope.query)
        scope.checkRow(null, null, child)
        assertThrows(IllegalStateException::class.java) { scope.checkRow(null, null, "other") }
    }

    @Test fun tiesShareRankAndSkipNextPosition() {
        assertEquals(listOf(1,1,3), recordedRanks(listOf(9.toBigDecimal(), "9.00".toBigDecimal(), 1.toBigDecimal())))
    }
}
