package com.mohammedsamir.halaqati.ui.onboarding

import com.mohammedsamir.halaqati.ui.navigation.RoleNavigationPolicy
import org.junit.Assert.*
import org.junit.Test

class OnboardingContentTest {
    @Test fun generalJourneyHasSixChaptersThenRoleSelection() {
        val pages = pagesForRole(-1)
        assertEquals(7, pages.size)
        assertEquals(listOf(0, 5, 1, 2, 9, 7, 6), pages.map { it.scene })
        assertEquals("التسميع والتلاوة والتجويد", pages[MUSHAF_INTRO_PAGE].title)
        assertEquals("اكتشف حلقاتي من منظورك", pages[ROLE_PICKER_PAGE].title)
    }

    @Test fun allRolesHaveThreeChaptersAndNoProtectedDestinationOutsideTheirPolicy() {
        for (role in roles.indices) {
            val pages = pagesForRole(role)
            assertEquals(11, pages.size)
            assertEquals("ابدأ رحلتك مع حلقاتي", pages.last().title)
            pages.subList(7, 10).forEach { page ->
                assertTrue(page.title.startsWith(roles[role]))
                assertTrue(page.destinations.isNotEmpty())
                page.destinations.forEach { destination ->
                    assertTrue("${roles[role]} cannot open ${destination.route}", RoleNavigationPolicy.canOpen(roleTypes[role], destination))
                }
            }
        }
        assertFalse(pagesForRole(1).drop(7).any { it.title.contains("الخطط") || it.title.contains("الشهادات") })
        assertEquals(pagesForRole(-1), pagesForRole(99))
        assertEquals(8 + roles.size * 3, storyboardPages.size)
        storyboardPages.forEachIndexed { index, page ->
            val (role, chapter) = previewRoute(index)
            assertEquals(page, pagesForRole(role)[chapter])
        }
    }
}
