package com.mohammedsamir.halaqati.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingRoleIconsTest {
    @Test fun roleIconsMatchRolesCountAndCoverRoleOrder() {
        assertEquals("roleIcons must match roles.size to avoid IndexOutOfBoundsException", roles.size, roleIcons.size)
        assertEquals("roleDescriptions must match roles.size", roles.size, roleDescriptions.size)
        assertEquals("roleTypes must match roles.size", roles.size, roleTypes.size)
        roleOrder.forEach { index ->
            assertTrue("roleOrder index $index is out of bounds for roleIcons", index in roleIcons.indices)
            assertTrue("roleOrder index $index is out of bounds for roles", index in roles.indices)
            assertTrue("roleOrder index $index is out of bounds for roleDescriptions", index in roleDescriptions.indices)
        }
    }

    @Test fun pagesForRoleNeverThrowsAndGeneralPagesUseUniqueScenes() {
        for (role in -1..roles.lastIndex) {
            val pages = pagesForRole(role)
            assertTrue("pagesForRole($role) must not be empty", pages.isNotEmpty())
        }
        pagesForRole(-1).forEach { page ->
            assertNull("General page '${page.title}' should render its own scene, not GuidedEntry", guideForPage(page, -1))
        }
    }
}
