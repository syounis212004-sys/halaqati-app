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

    @Test fun onlyOwnUnfrozenPendingGuardianCanUseRestrictedLinkRequest() {
        val pending = profile(UserRole.GUARDIAN, active = false, status = "pending")
            .copy(requestedRole = UserRole.GUARDIAN)
        val link = "rc_request_guardian_link"
        assertNull(AccountAccessPolicy.visibleOwner(pending.id, pending))
        assertTrue(AccountAccessPolicy.allowsPendingGuardianLinkRpc(link, pending.id, pending))
        for (rpc in listOf("guardian_children", "rc_review_request", "rc_pending_requests", "rc_unlink_guardian", "rc_complete_signup")) {
            assertFalse(AccountAccessPolicy.allowsPendingGuardianLinkRpc(rpc, pending.id, pending))
        }
        listOf(
            pending.copy(frozen = true),
            pending.copy(approvalStatus = "rejected"),
            pending.copy(approvalStatus = "approved", active = true),
            pending.copy(role = UserRole.TEACHER),
            pending.copy(requestedRole = UserRole.TEACHER),
        ).forEach { assertFalse(AccountAccessPolicy.allowsPendingGuardianLinkRpc(link, pending.id, it)) }
        assertFalse(AccountAccessPolicy.allowsPendingGuardianLinkRpc(link, "account-b", pending))
        assertFalse(AccountAccessPolicy.allowsPendingGuardianLinkRpc(link, null, pending))
        assertFalse(AccountAccessPolicy.allowsPendingGuardianLinkRpc(link, pending.id, null))
    }

    @Test fun onlyTemporaryGuardianFailuresCanReverifyLinkThenUseCache() {
        listOf(
            SupabaseException("not allowed", 403, "42501"),
            SupabaseException("student is not linked", 400, "P0001"),
            SupabaseException("revoked", 401),
            java.util.concurrent.CancellationException("account switched"),
            IllegalStateException("wrong child")
        ).forEach { assertFalse(AccountAccessPolicy.temporaryGuardianReadFailure(it)) }
        assertTrue(AccountAccessPolicy.guardianReadAccessDenied(SupabaseException("not allowed", 403, "42501")))
        assertTrue(AccountAccessPolicy.guardianReadAccessDenied(SupabaseException("student is not linked to this guardian", 400, "P0001")))
        assertFalse(AccountAccessPolicy.guardianReadAccessDenied(SupabaseException("invalid date range", 400, "P0001")))
        listOf(
            SupabaseException("unavailable", 503), SupabaseException("rate limited", 429),
            java.io.IOException("network interrupted")
        ).forEach { assertTrue(AccountAccessPolicy.temporaryGuardianReadFailure(it)) }
    }

    @Test fun staleOtherAccountDenialDoesNotCrossAccountBoundary() {
        assertEquals("account-b", AccountAccessPolicy.visibleOwner("account-b", profile(UserRole.ADMIN, frozen = true)))
        assertNull(AccountAccessPolicy.visibleOwner(null, profile(UserRole.ADMIN)))
    }
}
