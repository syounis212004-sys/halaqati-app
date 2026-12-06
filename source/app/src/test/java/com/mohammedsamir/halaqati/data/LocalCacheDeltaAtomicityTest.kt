package com.mohammedsamir.halaqati.data

import android.app.Application
import androidx.room.Room
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalCacheDeltaAtomicityTest {
    private fun withDb(block: (LocalCache, OfflineQueue) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries().build()
        try { block(LocalCache(db), OfflineQueue(db)) } finally { db.close() }
    }

    private fun row(id: String, v: Char = 'a') =
        VersionedRow(id, v.toString().repeat(32), JSONObject().put("id", id).put("name", "row-$id"))

    @Test fun v2ToV3TransitionIsolatesCursorsAndPreservesOutboxAndReceipts() = withDb { cache, queue ->
        val owner = "teacher-1"
        queue.add(owner, "POST", "/recitation_entries", "{\"id\":\"pending-1\"}", "rec:pending-1")
        cache.storePlanAck(owner, "ack-1", JSONObject().put("id", "ack-1"))

        // Legacy V2 baseline
        cache.commitDeltaEntries(owner, "students", listOf(row("s1")), emptySet(), "v2-cur-1", null, null, 1, replaceAll = true, protocol = 2)
        assertEquals("v2-cur-1", cache.deltaCursor(owner, "students", null, null, protocol = 2))
        assertNull(cache.deltaCursor(owner, "students", null, null, protocol = 3))

        // Upgrade to V3 snapshot clears V2 cursor atomically and keeps Outbox & receipts untouched
        cache.commitDeltaEntries(owner, "students", listOf(row("s1"), row("s2")), emptySet(), "v3-cur-1", null, null, 2, replaceAll = true, protocol = 3)
        assertNull(cache.deltaCursor(owner, "students", null, null, protocol = 2))
        assertEquals("v3-cur-1", cache.deltaCursor(owner, "students", null, null, protocol = 3))
        assertTrue(cache.hasActiveDeltaCursor(owner, "students", null, null))
        assertEquals(1, queue.all(owner).size)
        assertEquals(1, cache.planAckEntries(owner).size)
    }

    @Test fun incompleteCursorTransactionRollsBackAtomicallyWithoutCorruptingCacheOrOutbox() = withDb { cache, queue ->
        val owner = "teacher-1"
        queue.add(owner, "POST", "/attendance_records", "{}", "att:1")
        cache.commitDeltaEntries(owner, "students", listOf(row("s1")), emptySet(), "v3-cur-1", null, null, 1, replaceAll = true, protocol = 3)

        // Claiming count=99 when only 2 rows exist must roll back the entire Room transaction.
        assertThrows(IllegalStateException::class.java) {
            cache.commitDeltaEntries(owner, "students", listOf(row("s2")), emptySet(), "v3-cur-bad", null, null, 99, replaceAll = false, protocol = 3)
        }
        assertEquals("v3-cur-1", cache.deltaCursor(owner, "students", null, null, protocol = 3))
        assertEquals(listOf("s1"), cache.deltaEntries(owner, "students").map { MobileDeltaJson.row(JSONObject(it.jsonValue)).id })
        assertEquals(1, queue.all(owner).size)
    }

    @Test fun jsonParserKeepsIntermediateB2PayloadForStaging() {
        val raw = JSONObject()
            .put("protocol", 3).put("dataset", "students")
            .put("fallback_required", false).put("commit_allowed", false)
            .put("status", "more").put("coverage", "incomplete").put("preserve_cache", true)
            .put("preserve_outbox", true).put("cached_read_allowed", false)
            .put("requires_verified_baseline", false).put("requires_scope_revalidation", true)
            .put("snapshot", true).put("has_more", true).put("cursor", "mid")
            .put("upserts", MobileDeltaJson.encode(listOf(row("s1")))).put("deletes", JSONArray())
        val page = MobileDeltaJson.cursorPage(raw, expectedDataset = "students")
        assertFalse(page.fallback)
        assertFalse(page.commitAllowed)
        assertTrue(page.more)
        assertEquals("mid", page.cursor)
        assertEquals(listOf("s1"), page.upserts.map { it.id })
        assertThrows(IllegalArgumentException::class.java) { MobileDeltaJson.cursorPage(raw, expectedDataset = "plans") }
    }

    @Test fun jsonParserExtractsCoverageAndPreserveOutboxFromB2Payload() {
        val raw = JSONObject()
            .put("protocol", 3)
            .put("commit_allowed", false)
            .put("fallback_required", true)
            .put("status", "overflow")
            .put("coverage", "incomplete")
            .put("ceiling", 1200)
            .put("preserve_cache", true)
            .put("preserve_outbox", true)
            .put("cached_read_allowed", false)
            .put("requires_scope_revalidation", true)
            .put("has_more", false)
            .put("upserts", JSONArray())
            .put("deletes", JSONArray())
        val page = MobileDeltaJson.cursorPage(raw)
        assertEquals(3, page.protocol)
        assertFalse(page.commitAllowed)
        assertEquals("overflow", page.status)
        assertEquals("incomplete", page.coverage)
        assertEquals(1200, page.ceiling)
        assertTrue(page.preserveCache)
        assertTrue(page.preserveOutbox)
        assertFalse(page.cachedReadAllowed)
        assertTrue(page.requiresScopeRevalidation)
    }
}
