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
}
