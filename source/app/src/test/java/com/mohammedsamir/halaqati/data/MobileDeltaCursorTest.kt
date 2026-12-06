package com.mohammedsamir.halaqati.data

import org.junit.Assert.*
import org.junit.Test

class MobileDeltaCursorTest {
    private val a = VersionedRow("a", "a".repeat(32), 1)
    private val b = VersionedRow("b", "b".repeat(32), 2)
    private val c = VersionedRow("c", "c".repeat(32), 3)

    @Test fun pagedDeltaIsMergedOnlyAfterTheFinalPage() {
        var reads = 0
        val result = MobileDeltaCursor.collect("old", { reads++; listOf(a, b) }) { token ->
            assertEquals(0, reads)
            if (token == "old") MobileDeltaCursor.Page("mid", false, false, true, null, listOf(c), emptySet())
            else MobileDeltaCursor.Page("new", false, false, false, 2, emptyList(), setOf("a"))
        }!!
        assertEquals(listOf(b, c), result.rows)
        assertEquals("new", result.cursor)
        assertEquals(1, reads)
    }

    @Test fun fallbackAndFailedPagesNeverLoadOrCommitTheBase() {
        assertNull(MobileDeltaCursor.collect<Int>("old", { error("Must not read") }) {
            MobileDeltaCursor.Page(null, false, true, false, null, emptyList(), emptySet())
        })
        assertThrows(IllegalStateException::class.java) {
            MobileDeltaCursor.collect<Int>("old", { error("Must not read") }) {
                if (it == "old") MobileDeltaCursor.Page("mid", false, false, true, null, listOf(c), emptySet())
                else error("Connection lost")
            }
        }
    }

    @Test fun rejectsTruncatedOrNonProgressingPages() {
        assertThrows(IllegalArgumentException::class.java) {
            MobileDeltaCursor.collect<Int>("old", { listOf(a) }) {
                MobileDeltaCursor.Page("old", false, false, true, null, emptyList(), emptySet())
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            MobileDeltaCursor.collect<Int>(null, { error("Bootstrap must not read old rows") }) {
                MobileDeltaCursor.Page("new", true, false, false, 2, listOf(a), emptySet())
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            MobileDeltaCursor.collect<Int>("old", { listOf(a) }) {
                if (it == "old") MobileDeltaCursor.Page("mid", false, false, true, null, listOf(b), emptySet())
                else MobileDeltaCursor.Page("new", false, false, false, 1, emptyList(), setOf("b"))
            }
        }
    }

    @Test fun unchangedCursorIsAllowedOnlyForAnEmptyFinalDelta() {
        val unchanged = MobileDeltaCursor.collect<Int>("old", { listOf(a) }) {
            MobileDeltaCursor.Page("old", false, false, false, 1, emptyList(), emptySet())
        }
        assertEquals("old", unchanged?.cursor)
        assertThrows(IllegalArgumentException::class.java) {
            MobileDeltaCursor.collect<Int>("old", { listOf(a) }) {
                MobileDeltaCursor.Page("old", false, false, false, 2, listOf(b), emptySet())
            }
        }
    }

    @Test fun bootstrapReplacesPreviousWindowWithoutReadingIt() {
        val result = MobileDeltaCursor.collect<Int>(null, { error("Bootstrap must not read old rows") }) {
            MobileDeltaCursor.Page("new", true, false, false, 1, listOf(a), emptySet())
        }!!
        assertTrue(result.snapshot)
        assertEquals(listOf(a), result.rows)
    }

    @Test fun v3HandlesOverflowRestartNotAuthorizedAndVerifiedSnapshot() {
        val overflow = MobileDeltaCursor.collectV3<Int>("c1", { error("Overflow must preserve cache") }) {
            MobileDeltaCursor.Page(
                cursor = null, snapshot = false, fallback = true, more = false, count = null,
                upserts = emptyList(), deletes = emptySet(), protocol = 3, commitAllowed = false,
                status = "overflow", coverage = "incomplete", ceiling = 500, preserveCache = true, preserveOutbox = true
            )
        }
        assertEquals(MobileDeltaCursor.Outcome.OverflowPreserveCache(500, preserveOutbox = true), overflow)

        val restart = MobileDeltaCursor.collectV3<Int>("c1", { error("Restart must not read base") }) {
            MobileDeltaCursor.Page(
                cursor = null, snapshot = false, fallback = true, more = false, count = null,
                upserts = emptyList(), deletes = emptySet(), protocol = 3, commitAllowed = false,
                status = "restart_snapshot", preserveCache = true, preserveOutbox = true
            )
        }
        assertEquals(MobileDeltaCursor.Outcome.RestartSnapshot, restart)

        val denied = MobileDeltaCursor.collectV3<Int>("c1", { error("Denied must not read base") }) {
            MobileDeltaCursor.Page(
                cursor = null, snapshot = false, fallback = true, more = false, count = null,
                upserts = emptyList(), deletes = emptySet(), protocol = 3, commitAllowed = false,
                status = "not_authorized", cachedReadAllowed = false, requiresScopeRevalidation = true
            )
        }
        assertEquals(MobileDeltaCursor.Outcome.NotAuthorizedRevalidate, denied)

        val ok = MobileDeltaCursor.collectV3<Int>(null, { error("Snapshot must not read old rows") }) {
            MobileDeltaCursor.Page(
                cursor = "v3-1", snapshot = true, fallback = false, more = false, count = 1,
                upserts = listOf(a), deletes = emptySet(), protocol = 3, commitAllowed = true,
                status = "ready", coverage = "dataset", requiresVerifiedBaseline = false
            )
        }
        assertTrue(ok is MobileDeltaCursor.Outcome.Success)
        assertEquals("v3-1", (ok as MobileDeltaCursor.Outcome.Success).result.cursor)
    }

    @Test fun v3StagesServerMorePagesUntilReadyAndRejectsTruncatedChain() {
        val seen = mutableListOf<String?>()
        val outcome = MobileDeltaCursor.collectV3<Int>(null, { error("Snapshot must not load old rows") }) { token ->
            seen.add(token)
            if (token == null) MobileDeltaCursor.Page("mid", true, false, true, null, listOf(a), emptySet(),
                protocol = 3, commitAllowed = false, status = "more", coverage = "incomplete")
            else MobileDeltaCursor.Page("end", true, false, false, 2, listOf(b), emptySet(),
                protocol = 3, commitAllowed = true, status = "ready", coverage = "dataset")
        }
        assertEquals(listOf(null, "mid"), seen)
        assertEquals(listOf(a, b), (outcome as MobileDeltaCursor.Outcome.Success).result.rows)
        val truncated = MobileDeltaCursor.collectV3<Int>(null, { emptyList() }) {
            MobileDeltaCursor.Page("end", true, false, false, 2, listOf(a), emptySet(),
                protocol = 3, commitAllowed = true, status = "ready", coverage = "dataset")
        }
        assertEquals(MobileDeltaCursor.Outcome.InvalidPage("count_or_merge_mismatch"), truncated)
    }

    @Test fun v3RejectsIncompleteCoverageWrongProtocolOrMissingBaselineFlag() {
        val incomplete = MobileDeltaCursor.collectV3<Int>(null, { emptyList() }) {
            MobileDeltaCursor.Page(
                "v3-1", true, false, false, 1, listOf(a), emptySet(),
                protocol = 3, commitAllowed = true, status = "ready", coverage = "incomplete", preserveOutbox = true
            )
        }
        assertEquals(MobileDeltaCursor.Outcome.InvalidPage("incomplete_coverage", preserveOutbox = true), incomplete)

        val wrongProto = MobileDeltaCursor.collectV3<Int>(null, { emptyList() }) {
            MobileDeltaCursor.Page("c", true, false, false, 1, listOf(a), emptySet(), protocol = 2, commitAllowed = true)
        }
        assertTrue(wrongProto is MobileDeltaCursor.Outcome.InvalidPage)

        val missingBaseline = MobileDeltaCursor.collectV3<Int>("v3-1", { listOf(a) }) {
            MobileDeltaCursor.Page(
                "v3-2", false, false, false, 1, emptyList(), emptySet(),
                protocol = 3, commitAllowed = true, status = "ready", coverage = "dataset", requiresVerifiedBaseline = false
            )
        }
        assertEquals(MobileDeltaCursor.Outcome.InvalidPage("missing_baseline_flag", preserveOutbox = true), missingBaseline)
    }
}
