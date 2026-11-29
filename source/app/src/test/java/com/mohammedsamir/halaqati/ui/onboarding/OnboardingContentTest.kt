package com.mohammedsamir.halaqati.ui.onboarding

import org.junit.Assert.*
import org.junit.Test

class OnboardingContentTest {
    @Test fun roleSelectionComesAfterSixChapters() {
        assertEquals(7, pagesForRole(-1).size)
        assertEquals("اكتشف حلقاتي من منظورك", pagesForRole(-1).last().title)
    }
    @Test fun everySupportedRoleHasItsOwnEndingAndTwoToFourPages() {
        for (role in 0..4) {
            val pages = pagesForRole(role)
            assertEquals("اكتشف حلقاتي من منظورك", pages[6].title)
            assertTrue(pages.size - 8 in 2..4)
            assertEquals("ابدأ رحلتك مع حلقاتي", pages.last().title)
        }
        assertFalse(pagesForRole(1).drop(7).any { it.title.contains("الخطط") || it.title.contains("الشهادات") })
    }
}
