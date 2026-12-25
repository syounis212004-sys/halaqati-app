package com.mohammedsamir.halaqati.data

import org.junit.Assert.*
import org.junit.Test

class MobileDeltaSyncCoordinatorTest {
    private val rowA = VersionedRow("a", "a".repeat(32), "A")

    @Test fun restartSnapshotRetriesOnceOnV3WithoutFallingBackToV2() {
        val coordinator = MobileDeltaSyncCoordinator()
        val gen = coordinator.currentGeneration()
        val cursorsSeen = mutableListOf<String?>()
        val decision = coordinator.runV3(
            startV3Cursor = "v3-stale",
            generation = gen,
            nowMs = { 1000L },
            isOwnerValid = { true },
            base = { error("Snapshot restart must not read stale base") },
            isMissingRpc = { false },
        ) { token ->
            cursorsSeen.add(token)
            if (token != null) {
                MobileDeltaCursor.Page(
                    null, false, true, false, null, emptyList(), emptySet(),
                    protocol = 3, commitAllowed = false, status = "restart_snapshot", preserveOutbox = true
                )
            } else {
                MobileDeltaCursor.Page(
                    "v3-fresh", true, false, false, 1, listOf(rowA), emptySet(),
                    protocol = 3, commitAllowed = true, status = "ready", coverage = "dataset", requiresVerifiedBaseline = false
                )
            }
        }
        assertEquals(listOf("v3-stale", null), cursorsSeen)
        assertTrue(decision is MobileDeltaSyncCoordinator.Decision.Commit)
        val commit = decision as MobileDeltaSyncCoordinator.Decision.Commit
        assertEquals(3, commit.protocol)
        assertEquals("v3-fresh", commit.result.cursor)
    }

    @Test fun staleGenerationAbortsBeforeCommit() {
        val coordinator = MobileDeltaSyncCoordinator()
        val gen = coordinator.currentGeneration()
        val decision = coordinator.runV3(
            startV3Cursor = null,
            generation = gen,
            nowMs = { 1000L },
            isOwnerValid = { true },
            base = { emptyList() },
            isMissingRpc = { false },
        ) {
            coordinator.invalidateGeneration()
            MobileDeltaCursor.Page(
                "v3-1", true, false, false, 1, listOf(rowA), emptySet(),
                protocol = 3, commitAllowed = true, status = "ready", coverage = "dataset"
            )
        }
        assertEquals(MobileDeltaSyncCoordinator.Decision.StaleGeneration, decision)
    }

    @Test fun overflowPreservesCacheAndOutboxWithoutV2Downgrade() {
        val coordinator = MobileDeltaSyncCoordinator()
        val decision = coordinator.runV3<String>(
            startV3Cursor = "v3-1",
            generation = coordinator.currentGeneration(),
            nowMs = { 1000L },
            isOwnerValid = { true },
            base = { error("Must not read base on overflow") },
            isMissingRpc = { false },
        ) {
            MobileDeltaCursor.Page(
                null, false, true, false, null, emptyList(), emptySet(),
                protocol = 3, commitAllowed = false, status = "overflow", coverage = "incomplete",
                ceiling = 500, preserveCache = true, preserveOutbox = true
            )
        }
        assertEquals(
            MobileDeltaSyncCoordinator.Decision.PreserveCache(500, preserveOutbox = true, reason = "overflow"),
            decision
        )
    }

    @Test fun notAuthorizedForcesScopeRevalidation() {
        val coordinator = MobileDeltaSyncCoordinator()
        val decision = coordinator.runV3<String>(
            startV3Cursor = null,
            generation = coordinator.currentGeneration(),
            nowMs = { 1000L },
            isOwnerValid = { true },
            base = { emptyList() },
            isMissingRpc = { false },
        ) {
            MobileDeltaCursor.Page(
                null, false, true, false, null, emptyList(), emptySet(),
                protocol = 3, commitAllowed = false, status = "not_authorized",
                cachedReadAllowed = false, requiresScopeRevalidation = true
            )
        }
        assertEquals(MobileDeltaSyncCoordinator.Decision.NotAuthorizedRevalidate, decision)
    }

    @Test fun staleProjectionCannotReplaceNewerDatasetAndOtherDatasetsRemainIndependent() {
        val coordinator = MobileDeltaSyncCoordinator()
        val generation = coordinator.currentGeneration()
        val old = coordinator.stamp("students", generation)
        val sessions = coordinator.stamp("sessions", generation)
        val fresh = coordinator.stamp("students", generation)
        assertFalse(coordinator.isCurrentRead("students", old))
        assertTrue(coordinator.isCurrentRead("students", fresh))
        assertTrue(coordinator.isCurrentRead("sessions", sessions))
        coordinator.invalidateGeneration()
        assertFalse(coordinator.isCurrentRead("students", fresh))
        assertFalse(coordinator.isCurrentRead("sessions", sessions))
    }

    @Test fun missingRpcAfterStagingNeverDowngrades() {
        val coordinator = MobileDeltaSyncCoordinator()
        val decision = coordinator.runV3<String>(null, coordinator.currentGeneration(), { 1000L }, { true },
            { emptyList() }, { it is NoSuchMethodException }) { token ->
            if (token == null) MobileDeltaCursor.Page("mid", true, false, true, null, listOf(rowA), emptySet(),
                protocol = 3, commitAllowed = false, status = "more", coverage = "incomplete")
            else throw NoSuchMethodException("PGRST202")
        }
        assertEquals(MobileDeltaSyncCoordinator.Decision.PreserveCache(null, true, "rpc_disappeared_mid_chain"), decision)
    }

    @Test fun transportFailureAtAnyPagePreservesVerifiedRowsAndOutbox() {
        for (midChain in listOf(false, true)) {
            val coordinator = MobileDeltaSyncCoordinator()
            val decision = coordinator.runV3<String>(null, coordinator.currentGeneration(), { 1000L }, { true },
                { error("failed reads must not merge") }, { false }) { token ->
                if (midChain && token == null) MobileDeltaCursor.Page("mid", true, false, true, null, listOf(rowA), emptySet(),
                    protocol = 3, commitAllowed = false, status = "more", coverage = "incomplete")
                else throw java.net.SocketTimeoutException("network")
            }
            assertEquals(MobileDeltaSyncCoordinator.Decision.PreserveCache(null, true, "transport_failure"), decision)
            assertTrue(coordinator.shouldTryV3(1000L))
        }
    }

    @Test fun httpRetryableFailuresPreserveCacheAndPermissionFailuresRevalidate() {
        for (status in listOf(408, 429, 500, 503, 401, 403)) {
            val coordinator = MobileDeltaSyncCoordinator()
            val result = coordinator.runV3<String>(null, coordinator.currentGeneration(), { 1000L }, { true },
                { error("failed reads must not merge") }, { false }) { throw SupabaseException("HTTP", status) }
            if (status == 401 || status == 403) {
                assertEquals(MobileDeltaSyncCoordinator.Decision.NotAuthorizedRevalidate, result)
            } else {
                assertEquals(MobileDeltaSyncCoordinator.Decision.PreserveCache(null, true, "transport_failure"), result)
            }
        }
    }

    @Test fun realCancellationStillPropagates() {
        val coordinator = MobileDeltaSyncCoordinator()
        val cancelled = kotlinx.coroutines.CancellationException("cancelled")
        try {
            coordinator.runV3<String>(null, coordinator.currentGeneration(), { 1000L }, { true },
                { emptyList() }, { false }) { throw cancelled }
            fail("Cancellation must propagate")
        } catch (e: kotlinx.coroutines.CancellationException) {
            assertSame(cancelled, e)
        }
    }

    @Test fun missingV3RpcFallsBackToV2AndRemembersCooldown() {
        val coordinator = MobileDeltaSyncCoordinator()
        var now = 10_000L
        var calls = 0
        val first = coordinator.runV3<String>(
            startV3Cursor = null,
            generation = coordinator.currentGeneration(),
            nowMs = { now },
            isOwnerValid = { true },
            base = { emptyList() },
            isMissingRpc = { it is NoSuchMethodException },
        ) {
            calls++
            throw NoSuchMethodException("PGRST202")
        }
        assertEquals(MobileDeltaSyncCoordinator.Decision.FallbackToV2, first)
        assertFalse(coordinator.shouldTryV3(now + 1000L))
        assertEquals(1, calls)

        // Second call within cooldown skips network and goes straight to V2.
        val second = coordinator.runV3<String>(
            startV3Cursor = null,
            generation = coordinator.currentGeneration(),
            nowMs = { now + 1000L },
            isOwnerValid = { true },
            base = { emptyList() },
            isMissingRpc = { false },
        ) {
            calls++
            error("Should not hit V3 during cooldown")
        }
        assertEquals(MobileDeltaSyncCoordinator.Decision.FallbackToV2, second)
        assertEquals(1, calls)

        // After 6h cooldown, V3 is tried again.
        now += RpcAvailability.REMEMBER_MISSING_MS
        assertTrue(coordinator.shouldTryV3(now))
    }
}
