package com.mohammedsamir.halaqati.ui.navigation

import org.junit.Assert.*
import org.junit.Test

class NavigationContractDraftTest {
    @Test fun cancelledActionDoesNotLeakToNextRequest() {
        val guard = DraftExitGuard()
        guard.register("form", true, false)
        val events = mutableListOf<String>()
        guard.request { events.add("add") }
        guard.cancel()
        guard.request { events.add("student") }
        assertTrue(events.isEmpty())
        guard.confirm()
        guard.confirm()
        assertEquals(listOf("student"), events)
    }
    @Test fun saveStartingDuringConfirmationPreventsNavigation() {
        val guard = DraftExitGuard()
        guard.register("form", true, false)
        guard.request { fail("Navigation during save") }
        guard.register("form", true, true)
        guard.confirm()
        assertTrue(guard.savingNotice)
    }
}
