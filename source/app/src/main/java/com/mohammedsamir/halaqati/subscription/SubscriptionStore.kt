package com.mohammedsamir.halaqati.subscription

import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, owner-scoped in-memory read cache for Subscription V2.
 *
 * Design guarantees:
 * - Strictly keyed by authenticated `ownerId` so accounts never leak status to one another.
 * - Cleared immediately on logout (`clearOwner` / `clearAll`).
 * - Read-only snapshot storage: NEVER mutates entitlements optimistically. Only server-returned
 *   payloads from [SubscriptionApi] should be stored here.
 */
object SubscriptionStore {
    private val statusByOwner = ConcurrentHashMap<String, SubscriptionStatus>()
    private val historyByOwner = ConcurrentHashMap<String, CursorPage<SubscriptionRequest>>()
    private val pendingByOwner = ConcurrentHashMap<String, CursorPage<SubscriptionRequest>>()
    private val exemptionsByOwnerAndScope = ConcurrentHashMap<String, CursorPage<FeeExemption>>()

    private fun scopeKey(ownerId: String, scope: ExemptionScope?): String =
        "$ownerId:${scope?.wireValue ?: "all"}"

    fun getStatus(ownerId: String): SubscriptionStatus? {
        if (ownerId.isBlank()) return null
        return statusByOwner[ownerId]
    }

    fun putStatus(ownerId: String, status: SubscriptionStatus) {
        if (ownerId.isBlank()) return
        statusByOwner[ownerId] = status
    }

    fun getHistory(ownerId: String): CursorPage<SubscriptionRequest>? {
        if (ownerId.isBlank()) return null
        return historyByOwner[ownerId]
    }

    fun putHistory(ownerId: String, page: CursorPage<SubscriptionRequest>) {
        if (ownerId.isBlank()) return
        historyByOwner[ownerId] = page
    }

    fun getPending(ownerId: String): CursorPage<SubscriptionRequest>? {
        if (ownerId.isBlank()) return null
        return pendingByOwner[ownerId]
    }

    fun putPending(ownerId: String, page: CursorPage<SubscriptionRequest>) {
        if (ownerId.isBlank()) return
        pendingByOwner[ownerId] = page
    }

    fun getExemptions(ownerId: String, scope: ExemptionScope?): CursorPage<FeeExemption>? {
        if (ownerId.isBlank()) return null
        return exemptionsByOwnerAndScope[scopeKey(ownerId, scope)]
    }

    fun putExemptions(ownerId: String, scope: ExemptionScope?, page: CursorPage<FeeExemption>) {
        if (ownerId.isBlank()) return
        exemptionsByOwnerAndScope[scopeKey(ownerId, scope)] = page
    }

    fun invalidateOwner(ownerId: String) {
        if (ownerId.isBlank()) return
        statusByOwner.remove(ownerId)
        historyByOwner.remove(ownerId)
        pendingByOwner.remove(ownerId)
        val prefix = "$ownerId:"
        exemptionsByOwnerAndScope.keys.removeAll { it.startsWith(prefix) }
    }

    fun clearAll() {
        statusByOwner.clear()
        historyByOwner.clear()
        pendingByOwner.clear()
        exemptionsByOwnerAndScope.clear()
    }
}
