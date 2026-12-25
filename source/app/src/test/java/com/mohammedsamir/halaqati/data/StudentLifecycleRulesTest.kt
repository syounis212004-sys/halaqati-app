package com.mohammedsamir.halaqati.data

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class StudentLifecycleRulesTest {
    @Test fun pendingDeactivationExcludesStudentButPendingActivationDoesNotInventServerState() {
        for (status in listOf("inactive", "suspended", "withdrawn")) {
            assertEquals(status, StudentLifecycleRules.projectStatus("active", status))
            assertEquals(status, StudentLifecycleRules.projectStatus(status, "active"))
            assertFalse(StudentLifecycleRules.rosterVisible(status, historical = false, hasEvidence = true))
            assertTrue(StudentLifecycleRules.rosterVisible(status, historical = true, hasEvidence = true))
            assertFalse(StudentLifecycleRules.rosterVisible(status, historical = true, hasEvidence = false))
            assertTrue(StudentLifecycleRules.matchesStatus(status, "active", directSearch = true))
            assertTrue(StudentLifecycleRules.reportVisible(status, hasRecordedEvidence = true))
            assertFalse(StudentLifecycleRules.reportVisible(status, hasRecordedEvidence = false))
        }
        assertEquals("active", StudentLifecycleRules.projectStatus("active", null))
    }

    @Test fun onlyProvenUnexpiredCompatiblePausesCanBeResumed() {
        val today = LocalDate.parse("2026-12-25")
        fun eligible(status: String = "paused", marker: String? = "2026-12-20T00:00:00Z",
                     end: String = "2026-12-30", type: String = "hifz", track: String = "general_hifz",
                     sameScope: Boolean = true, legacy: Boolean = false, frozen: Boolean = false) =
            StudentLifecycleRules.canResume(status, marker, end, type, track, sameScope, legacy, frozen, today)
        assertTrue(eligible())
        assertTrue(eligible(type = "tathbit", track = "tathbit"))
        assertFalse(eligible(marker = null))
        assertFalse(eligible(end = "2026-12-24"))
        assertFalse(eligible(end = "null"))
        assertFalse(eligible(status = "archived"))
        assertFalse(eligible(status = "completed"))
        assertFalse(eligible(type = "hifz", track = "tathbit"))
        assertFalse(eligible(sameScope = false))
        assertFalse(eligible(legacy = true))
        assertFalse(eligible(frozen = true))
    }
}
