package com.mohammedsamir.halaqati.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class PlanSnapshotLoadGateTest {
    private val day = LocalDate.parse("2026-12-02")

    @Test fun concurrentForcedLoadsShareOneRefreshButLaterTapRefreshesAgain() {
        val clock = AtomicLong()
        val requested = CountDownLatch(1)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val fresh = AtomicBoolean(false)
        val gate = PlanSnapshotLoadGate {
            clock.incrementAndGet().also { if (it == 2L) requested.countDown() }
        }
        val pool = Executors.newFixedThreadPool(2)
        try {
            val first = pool.submit<Boolean> {
                gate.load("a", day, true, fresh::get) { force ->
                    entered.countDown()
                    assertTrue(release.await(5, TimeUnit.SECONDS))
                    fresh.set(true)
                    force
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val second = pool.submit<Boolean> { gate.load("a", day, true, fresh::get) { it } }
            assertTrue(requested.await(5, TimeUnit.SECONDS))
            release.countDown()
            assertTrue(first.get(5, TimeUnit.SECONDS))
            assertFalse(second.get(5, TimeUnit.SECONDS))
            assertTrue(gate.load("a", day, true, fresh::get) { it })
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun differentOwnerOrDayAndInvalidatedResultsRequireRefresh() {
        val ticks = AtomicLong()
        val gate = PlanSnapshotLoadGate(ticks::incrementAndGet)
        assertTrue(gate.load("a", day, true, { true }) { it })
        assertTrue(gate.load("b", day, true, { true }) { it })
        assertTrue(gate.load("b", day.plusDays(1), true, { true }) { it })
        assertTrue(gate.load("b", day.plusDays(1), true, { false }) { it })
        assertEquals(false, gate.load("b", day, false, { false }) { it })
    }
}
