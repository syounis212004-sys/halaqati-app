package com.mohammedsamir.halaqati.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSnapshotStoreTest {
    @After
    fun tearDown() {
        AccountSnapshotStore.clearAll()
    }

    @Test
    fun ownerIsolationPreventsCrossAccountLeakage() {
        AccountSnapshotStore.put("owner-a", "home_summary", "alpha", ttlMs = 60_000L, nowMs = 1_000L)
        AccountSnapshotStore.put("owner-b", "home_summary", "beta", ttlMs = 60_000L, nowMs = 1_000L)

        assertEquals("alpha", AccountSnapshotStore.get<String>("owner-a", "home_summary"))
        assertEquals("beta", AccountSnapshotStore.get<String>("owner-b", "home_summary"))
        assertNull(AccountSnapshotStore.get<String>("owner-c", "home_summary"))
        assertNull(AccountSnapshotStore.get<String>("", "home_summary"))
        assertNull(AccountSnapshotStore.get<String>("owner-a", ""))
    }

    @Test
    fun ttlStalenessTransitionsAtBoundary() {
        val savedAt = 10_000L
        val ttl = 30_000L
        AccountSnapshotStore.put("owner-a", "stats", 42, ttlMs = ttl, nowMs = savedAt)

        assertFalse(AccountSnapshotStore.isStale("owner-a", "stats", nowMs = savedAt))
        assertFalse(AccountSnapshotStore.isStale("owner-a", "stats", nowMs = savedAt + ttl - 1L))
        assertTrue(AccountSnapshotStore.isStale("owner-a", "stats", nowMs = savedAt + ttl))
        assertTrue(AccountSnapshotStore.isStale("owner-a", "stats", nowMs = savedAt + ttl + 5_000L))
        assertTrue(AccountSnapshotStore.isStale("owner-a", "missing", nowMs = savedAt))
    }

    @Test
    fun zeroTtlIsAlwaysStale() {
        AccountSnapshotStore.put("owner-a", "instant", "v", ttlMs = 0L, nowMs = 1_000L)
        assertTrue(AccountSnapshotStore.isStale("owner-a", "instant", nowMs = 1_000L))
    }

    @Test
    fun clearOwnerRemovesOnlyTargetOwner() {
        AccountSnapshotStore.put("owner-a", "k1", "a1")
        AccountSnapshotStore.put("owner-a", "k2", "a2")
        AccountSnapshotStore.put("owner-b", "k1", "b1")

        AccountSnapshotStore.clearOwner("owner-a")

        assertNull(AccountSnapshotStore.get<String>("owner-a", "k1"))
        assertNull(AccountSnapshotStore.get<String>("owner-a", "k2"))
        assertEquals("b1", AccountSnapshotStore.get<String>("owner-b", "k1"))
    }

    @Test
    fun clearAllRemovesAllOwners() {
        AccountSnapshotStore.put("owner-a", "k1", "a1")
        AccountSnapshotStore.put("owner-b", "k1", "b1")

        AccountSnapshotStore.clearAll()

        assertNull(AccountSnapshotStore.get<String>("owner-a", "k1"))
        assertNull(AccountSnapshotStore.get<String>("owner-b", "k1"))
    }

    @Test
    fun jsonHelpersUseProvidedPersistenceLambdasAndRespectScope() {
        val backing = mutableMapOf<String, String>()

        AccountSnapshotStore.putJson("owner-a", "student_home_summary", """{"name":"Ali"}""") { owner, cacheKey, payload ->
            backing["$owner|$cacheKey"] = payload
        }
        AccountSnapshotStore.putJson("", "student_home_summary", """{"name":"Ignored"}""") { owner, cacheKey, payload ->
            backing["$owner|$cacheKey"] = payload
        }

        val loadedA = AccountSnapshotStore.getJson("owner-a", "student_home_summary") { owner, cacheKey ->
            backing["$owner|$cacheKey"]
        }
        val loadedB = AccountSnapshotStore.getJson("owner-b", "student_home_summary") { owner, cacheKey ->
            backing["$owner|$cacheKey"]
        }

        assertEquals("""{"name":"Ali"}""", loadedA)
        assertNull(loadedB)
        assertEquals(1, backing.size)
    }
}
