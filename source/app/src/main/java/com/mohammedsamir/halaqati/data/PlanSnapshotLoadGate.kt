package com.mohammedsamir.halaqati.data

import java.time.LocalDate

/** One plan load at a time. A concurrent explicit refresh may share a completed
 * explicit refresh, but a later manual refresh must never be suppressed. */
internal class PlanSnapshotLoadGate(private val nanoTime: () -> Long = System::nanoTime) {
    private val lock = Any()
    private data class Completion(val owner: String, val day: LocalDate, val at: Long)
    private var lastForced: Completion? = null

    fun <T> load(owner: String, day: LocalDate, force: Boolean, fresh: () -> Boolean, compute: (Boolean) -> T): T {
        val requested = nanoTime()
        return synchronized(lock) {
            val prior = lastForced
            val coalesced = force && prior != null && prior.owner == owner && prior.day == day &&
                prior.at > requested && fresh()
            val effectiveForce = force && !coalesced
            val result = compute(effectiveForce)
            if (effectiveForce && fresh()) lastForced = Completion(owner, day, nanoTime())
            result
        }
    }
}
