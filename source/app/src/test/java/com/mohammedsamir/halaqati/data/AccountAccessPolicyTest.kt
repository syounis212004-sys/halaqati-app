package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.*
import org.junit.Test

class AccountAccessPolicyTest {
    private fun profile(role: UserRole, frozen: Boolean = false, active: Boolean = true, status: String = "approved") =
        Profile(id = "account-a", fullName = "synthetic", role = role, approvalStatus = status, active = active, frozen = frozen)

    @Test fun everyRoleIncludingOrdinaryAdminIsBlockedWhenFrozen() {
        UserRole.entries.forEach { role ->
            val p = profile(role, frozen = true)
            assertTrue(AccountAccessPolicy.frozen(p))
            assertFalse(AccountAccessPolicy.allowsOperational(p))
            assertNull(AccountAccessPolicy.visibleOwner("account-a", p))
        }
    }

    @Test fun activeApprovedOwnerAndStaffRemainUsableOffline() {
        listOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER).forEach { role ->
            val p = profile(role)
            assertTrue(AccountAccessPolicy.allowsOperational(p))
            assertEquals("account-a", AccountAccessPolicy.visibleOwner("account-a", p))
        }
    }

    @Test fun pendingInactiveAndRejectedProfilesDoNotExposeOperationalCache() {
        listOf(profile(UserRole.ADMIN, active = false), profile(UserRole.TEACHER, status = "pending"),
            profile(UserRole.TEACHER, status = "rejected")).forEach {
            assertFalse(AccountAccessPolicy.allowsOperational(it))
            assertNull(AccountAccessPolicy.visibleOwner("account-a", it))
        }
    }

    @Test fun staleOtherAccountDenialDoesNotCrossAccountBoundary() {
        assertEquals("account-b", AccountAccessPolicy.visibleOwner("account-b", profile(UserRole.ADMIN, frozen = true)))
        assertNull(AccountAccessPolicy.visibleOwner(null, profile(UserRole.ADMIN)))
    }
}
