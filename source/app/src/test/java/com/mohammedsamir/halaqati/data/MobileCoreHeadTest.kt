package com.mohammedsamir.halaqati.data

import org.junit.Assert.*
import org.junit.Test

class MobileCoreHeadTest {
    private val versions = MobileCoreHead.datasets.associateWith { "7" }
    @Test fun headRequiresFullScopeAndIsIndependentOfMapOrder() {
        val head = MobileCoreHead.token("scope-a", versions, false, "2026-12-03")
        assertNotNull(head)
        assertEquals(head, MobileCoreHead.token("scope-a", versions.toList().reversed().toMap(), false, "2026-12-03"))
        assertNotEquals(head, MobileCoreHead.token("scope-b", versions, false, "2026-12-03"))
        assertNotEquals(head, MobileCoreHead.token("scope-a", versions, false, "2026-12-04"))
        assertNull(MobileCoreHead.token("scope-a", versions - "events", false, "2026-12-03"))
        assertNull(MobileCoreHead.token("scope-a", versions, true, "2026-12-03"))
    }
    @Test fun headCannotSkipMissingOrChangedLocalSnapshot() {
        assertTrue(MobileCoreHead.canSkip("a", "a", "local", "local"))
        assertFalse(MobileCoreHead.canSkip("a", "a", null, null))
        assertFalse(MobileCoreHead.canSkip("a", "a", "local", "changed"))
        assertFalse(MobileCoreHead.canSkip(null, null, "local", "local"))
    }
    @Test fun activePrefixNeverClaimsAnIncompleteWindow() {
        assertTrue(MobileCoreHead.activePrefixCovered(199, 30))
        assertTrue(MobileCoreHead.activePrefixCovered(200, 100))
        assertFalse(MobileCoreHead.activePrefixCovered(200, 99))
    }
    @Test fun supportsProtocolTwoAndThreeOnly() {
        assertFalse(MobileCoreHead.isSupportedProtocol(1))
        assertTrue(MobileCoreHead.isSupportedProtocol(2))
        assertTrue(MobileCoreHead.isSupportedProtocol(3))
        assertFalse(MobileCoreHead.isSupportedProtocol(4))
    }
}
