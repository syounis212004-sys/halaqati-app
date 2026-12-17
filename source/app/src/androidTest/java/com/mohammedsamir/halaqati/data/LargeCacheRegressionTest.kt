package com.mohammedsamir.halaqati.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class LargeCacheRegressionTest {
    @Test fun staleMarkerCannotBeClearedByAnOlderRemoteRefresh() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HalaqatiOfflineDatabase::class.java).build()
        try {
            val cache = LocalCache(db)
            val key = "mushaf:stale-session:test"
            cache.put("a", key, "old")
            cache.put("a", key, "new")
            cache.put("b", key, "other")
            cache.clearMarkerIfUnchanged("a", key, "old")
            assertEquals("new", cache.get("a", key))
            cache.clearMarkerIfUnchanged("a", key, "new")
            assertNull(cache.get("a", key))
            assertEquals("other", cache.get("b", key))
        } finally { db.close() }
    }

    @Test fun deltaCursorAndRowsCommitTogetherAndRollbackOnInvalidCount() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HalaqatiOfflineDatabase::class.java).build()
        try {
            val cache = LocalCache(db)
            val dataset = "plan_recitations"
            fun row(id: String) = VersionedRow(id, "a".repeat(32), JSONObject().put("id", id))
            cache.commitDeltaEntries("a", dataset, listOf(row("one")), emptySet(), "c1", "2026-12-01", "2026-12-31", 1, true)
            assertEquals("c1", cache.deltaCursor("a", dataset, "2026-12-01", "2026-12-31"))
            assertNull(cache.deltaCursor("a", dataset, "2026-11-01", "2026-12-31"))
            assertNull(cache.deltaCursor("b", dataset, "2026-12-01", "2026-12-31"))
            assertThrows(IllegalStateException::class.java) {
                cache.commitDeltaEntries("a", dataset, listOf(row("two")), setOf("one"), "bad", "2026-12-01", "2026-12-31", 2)
            }
            assertEquals("c1", cache.deltaCursor("a", dataset, "2026-12-01", "2026-12-31"))
            assertEquals(listOf("one"), cache.deltaEntries("a", dataset).map { JSONObject(it.jsonValue).getString("id") })
            cache.commitDeltaEntries("a", dataset, listOf(row("two")), setOf("one"), "c2", "2026-12-01", "2026-12-31", 1)
            assertEquals("c2", cache.deltaCursor("a", dataset, "2026-12-01", "2026-12-31"))
            cache.commitDeltaEntries("a", dataset, emptyList(), emptySet())
            assertNull(cache.deltaCursor("a", dataset, "2026-12-01", "2026-12-31"))
            assertEquals(listOf("two"), cache.deltaEntries("a", dataset).map { JSONObject(it.jsonValue).getString("id") })
        } finally { db.close() }
    }

    @Test fun planMemoPruningIsAccountScopedAndClearedOnSignOut() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HalaqatiOfflineDatabase::class.java).build()
        try {
            val cache = LocalCache(db)
            val prefix = PlanSnapshotCodec.PREFIX
            val first = PlanSnapshotCodec.key("student-1", "plan")
            val second = PlanSnapshotCodec.key("student-2", "plan")
            cache.commitPlanMemos("a", prefix, setOf(first, second), mapOf(first to "one", second to "two"))
            cache.commitPlanMemos("b", prefix, setOf(first), mapOf(first to "other"))
            cache.commitPlanMemos("a", prefix, setOf(second), emptyMap())
            assertNull(cache.get("a", first))
            assertEquals("two", cache.get("a", second))
            assertEquals("other", cache.get("b", first))
            cache.clearOwner("a")
            assertNull(cache.get("a", second))
            assertEquals("other", cache.get("b", first))
            assertTrue(cache.get("a", first) == null)
        } finally { db.close() }
    }

    @Test fun readsExistingOversizedRowsWithoutLosingUnicodeOrAccountScope() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HalaqatiOfflineDatabase::class.java).build()
        try {
            val cache = LocalCache(db)
            val payload = "{\"history\":\"" + "حفظ🙂abcd".repeat(350_000) + "\"}"
            val saved = Instant.parse("2026-12-01T12:00:00Z")
            cache.put("owner-a", "plans:recitations", payload, saved)
            assertEquals(payload, cache.get("owner-a", "plans:recitations"))
            assertEquals(saved.toEpochMilli(), db.cache().get("owner-a", "plans:recitations")?.savedAt)
            assertNull(cache.get("owner-b", "plans:recitations"))
            cache.put("owner-a", "plans:small", "{}", saved)
            assertEquals("{}", cache.get("owner-a", "plans:small"))
            assertEquals(saved.toEpochMilli(), cache.savedAt("owner-a", "plans:small"))
            assertNull(cache.savedAt("owner-b", "plans:small"))
            assertNull(cache.get("owner-a", "plans:small", java.time.Duration.ofMinutes(1), saved.plusSeconds(120)))
            val boundary = "🙂".repeat(65536)
            cache.put("owner-a", "plans:boundary", boundary, saved)
            assertEquals(boundary, cache.get("owner-a", "plans:boundary"))
            cache.put("owner-a", "plans:boundary", "{}", saved.plusSeconds(1))
            assertEquals("{}", cache.get("owner-a", "plans:boundary"))
            assertEquals(saved.plusSeconds(1).toEpochMilli(), cache.savedAt("owner-a", "plans:boundary"))
            cache.invalidate("owner-a", "plans:recitations")
            assertNull(cache.get("owner-a", "plans:recitations"))
            assertEquals("{}", cache.get("owner-a", "plans:small"))
        } finally {
            db.close()
        }
    }
}
