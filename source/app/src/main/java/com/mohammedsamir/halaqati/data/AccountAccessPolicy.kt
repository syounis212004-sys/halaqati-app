package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.model.Profile

/** A12: platform owner is protected by the database CHECK, not by a blanket ADMIN exemption. */
internal object AccountAccessPolicy {
    fun frozen(profile: Profile): Boolean = profile.frozen
    fun allowsOperational(profile: Profile): Boolean =
        profile.active && profile.approvalStatus == "approved" && !frozen(profile)

    /** Authentication/setup still needs the session; known revoked operational access must not expose caches. */
    fun visibleOwner(owner: String?, known: Profile?): String? =
        owner?.takeUnless { known != null && known.id == it &&
            !allowsOperational(known) }
}
