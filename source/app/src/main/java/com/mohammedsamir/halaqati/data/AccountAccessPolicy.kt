package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole

/** A12: platform owner is protected by the database CHECK, not by a blanket ADMIN exemption. */
internal object AccountAccessPolicy {
    fun frozen(profile: Profile): Boolean = profile.frozen
    fun allowsOperational(profile: Profile): Boolean =
        profile.active && profile.approvalStatus == "approved" && !frozen(profile)

    /** Only these own-account RPCs are needed before a pending guardian/student links instantly. Server authorization remains mandatory. */
    fun allowsPendingGuardianLinkRpc(name: String, owner: String?, known: Profile?): Boolean =
        owner != null && known != null && known.id == owner &&
            known.approvalStatus == "pending" && !known.frozen &&
            ((name == "rc_request_guardian_link" && known.role == UserRole.GUARDIAN && known.requestedRole == UserRole.GUARDIAN) ||
                (name == "rc_request_student_link" && known.requestedRole == UserRole.STUDENT))

    /** Cached child data must never mask authorization denial or cancellation on a connected device. */
    fun temporaryGuardianReadFailure(error: Throwable): Boolean = when (error) {
        is SupabaseException -> error.status in 500..599 || error.status == 408 || error.status == 429
        is java.io.IOException -> true
        else -> false
    }

    fun guardianReadAccessDenied(error: Throwable): Boolean =
        error is SupabaseException && (error.status in setOf(401, 403) || error.sqlState == "42501" ||
            (error.sqlState == "P0001" && error.message.orEmpty() in setOf(
                "guardian access only", "student is not linked to this guardian", "student not found"
            )))

    /** Authentication/setup still needs the session; known revoked operational access must not expose caches. */
    fun visibleOwner(owner: String?, known: Profile?): String? =
        owner?.takeUnless { known != null && known.id == it &&
            !allowsOperational(known) }
}
