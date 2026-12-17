package com.mohammedsamir.halaqati.data

import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates Protocol-3 (B2) delta sync with stale-callback generation protection
 * and automatic V2 fallback via RpcAvailability when rc_mobile_delta_v3 is dormant.
 */
internal class MobileDeltaSyncCoordinator {
    @Volatile private var v3MissingAt = 0L
    private val generation = AtomicLong(0L)
    private val readSequence = AtomicLong(0L)
    private val latestReads = java.util.concurrent.ConcurrentHashMap<String, Long>()

    data class ReadStamp(val generation: Long, val sequence: Long)

    // The repository serializes each dataset and uses the same profile lock for
    // publishing a stamp and validating it during projection writes.
    fun stamp(dataset: String, expectedGeneration: Long): ReadStamp {
        check(isCurrentGeneration(expectedGeneration)) { "Stale sync generation" }
        val sequence = readSequence.incrementAndGet()
        latestReads[dataset] = sequence
        return ReadStamp(expectedGeneration, sequence)
    }

    fun isCurrentRead(dataset: String, stamp: ReadStamp): Boolean =
        isCurrentGeneration(stamp.generation) && latestReads[dataset] == stamp.sequence

    sealed class Decision<out T> {
        data class Commit<T>(val result: MobileDeltaCursor.Result<T>, val protocol: Int) : Decision<T>()
        data class PreserveCache(val ceiling: Int?, val preserveOutbox: Boolean, val reason: String) : Decision<Nothing>()
        data object NotAuthorizedRevalidate : Decision<Nothing>()
        data object FallbackToV2 : Decision<Nothing>()
        data object StaleGeneration : Decision<Nothing>()
    }

    fun currentGeneration(): Long = generation.get()

    fun isCurrentGeneration(expected: Long): Boolean = generation.get() == expected

    fun invalidateGeneration(): Long = generation.incrementAndGet()

    fun shouldTryV3(nowMs: Long): Boolean = RpcAvailability.shouldTry(v3MissingAt, nowMs)

    fun reset() {
        v3MissingAt = 0L
        generation.incrementAndGet()
    }

    fun <T> runV3(
        startV3Cursor: String?,
        generation: Long,
        nowMs: () -> Long,
        isOwnerValid: () -> Boolean,
        base: () -> List<VersionedRow<T>>,
        isMissingRpc: (Throwable) -> Boolean,
        fetchPage: (String?) -> MobileDeltaCursor.Page<T>,
    ): Decision<T> {
        if (!isOwnerValid() || !isCurrentGeneration(generation)) return Decision.StaleGeneration
        if (!shouldTryV3(nowMs())) return Decision.FallbackToV2
        var receivedV3Page = false

        fun collect(cursor: String?): MobileDeltaCursor.Outcome<T> =
            MobileDeltaCursor.collectV3(cursor, base) { token ->
                if (!isOwnerValid() || !isCurrentGeneration(generation)) {
                    throw StaleSyncAbortException()
                }
                fetchPage(token).also { receivedV3Page = true }
            }

        return try {
            val first = collect(startV3Cursor)
            val resolved = if (first is MobileDeltaCursor.Outcome.RestartSnapshot && startV3Cursor != null) {
                collect(null)
            } else {
                first
            }
            if (!isOwnerValid() || !isCurrentGeneration(generation)) return Decision.StaleGeneration
            when (resolved) {
                is MobileDeltaCursor.Outcome.Success -> Decision.Commit(resolved.result, protocol = 3)
                is MobileDeltaCursor.Outcome.NotAuthorizedRevalidate -> Decision.NotAuthorizedRevalidate
                is MobileDeltaCursor.Outcome.OverflowPreserveCache ->
                    Decision.PreserveCache(resolved.ceiling, resolved.preserveOutbox, "overflow")
                is MobileDeltaCursor.Outcome.RestartSnapshot ->
                    Decision.PreserveCache(null, preserveOutbox = true, reason = "restart_snapshot_exhausted")
                is MobileDeltaCursor.Outcome.InvalidPage ->
                    Decision.PreserveCache(null, resolved.preserveOutbox, resolved.reason)
            }
        } catch (_: StaleSyncAbortException) {
            Decision.StaleGeneration
        } catch (t: Exception) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            if (!isOwnerValid() || !isCurrentGeneration(generation)) return Decision.StaleGeneration
            if (t is IllegalArgumentException || t is org.json.JSONException)
                return Decision.PreserveCache(null, true, "invalid_payload")
            if (t is SupabaseException && (t.status == 401 || t.status == 403 || t.sqlState == "42501"))
                return Decision.NotAuthorizedRevalidate
            if (t is java.io.IOException || t is SupabaseException &&
                (t.status == 408 || t.status == 429 || t.status >= 500) && !isMissingRpc(t))
                return Decision.PreserveCache(null, true, "transport_failure")
            if (!isMissingRpc(t)) throw t
            // A missing endpoint during an already-started chain cannot authorize downgrade.
            if (receivedV3Page) return Decision.PreserveCache(null, true, "rpc_disappeared_mid_chain")
            v3MissingAt = nowMs()
            Decision.FallbackToV2
        }
    }

    private class StaleSyncAbortException : RuntimeException()
}
