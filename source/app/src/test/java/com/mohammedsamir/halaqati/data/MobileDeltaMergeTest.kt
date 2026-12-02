package com.mohammedsamir.halaqati.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MobileDeltaMergeTest {
    private fun row(id: String, version: Char, value: Int) = VersionedRow(id, version.toString().repeat(32), value)
    @Test fun onlyChangedRowsAndDeletesAreApplied() {
        val old = listOf(row("a",'a',1), row("b",'b',2))
        assertEquals(old, MobileDeltaMerge.merge(old, emptyList(), emptySet(), 2))
        assertEquals(listOf(row("a",'c',3),row("c",'d',4)),
            MobileDeltaMerge.merge(old,listOf(row("a",'c',3),row("c",'d',4)),setOf("b"),2))
        assertEquals(old, listOf(row("a",'a',1),row("b",'b',2)))
    }
    @Test fun invalidOrTruncatedResponseNeverBecomesTheNewSnapshot() {
        val old = listOf(row("a",'a',1))
        assertThrows(IllegalArgumentException::class.java) { MobileDeltaMerge.merge(old,emptyList(),emptySet(),2) }
        assertThrows(IllegalArgumentException::class.java) { MobileDeltaMerge.merge(old,listOf(row("a",'c',2)),setOf("a"),1) }
        assertThrows(IllegalArgumentException::class.java) { MobileDeltaMerge.merge(old,emptyList(),setOf("unknown"),0) }
        assertThrows(IllegalArgumentException::class.java) { MobileDeltaMerge.merge(old,listOf(row("b",'x',2)),emptySet(),2) }
    }
}
