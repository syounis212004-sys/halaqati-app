package com.mohammedsamir.halaqati.data

import android.app.Application
import androidx.room.Room
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SessionCacheConcurrencyTest {
    private fun withDb(block: (LocalCache, OfflineQueue) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries().build()
        try { block(LocalCache(db), OfflineQueue(db)) } finally { db.close() }
    }

    @Test fun concurrentLocalUpdatesKeepBothRowsAndRejectEarlierServerSnapshot() = withDb { cache, _ ->
        val key = "session:attendance:s"
        cache.put("a", key, "[]")
        val remote = cache.remoteToken("a", key, "attendance:s:")
        assertNotNull(remote)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val futures = listOf("student-a", "student-b").map { id ->
                executor.submit {
                    check(start.await(5, TimeUnit.SECONDS))
                    cache.update("a", key) { old -> JSONArray(old ?: "[]").put(id).toString() }
                }
            }
            start.countDown()
            futures.forEach { it.get(10, TimeUnit.SECONDS) }
            assertFalse(cache.putRemoteIfUnchanged(remote, "[]"))
            val rows = JSONArray(cache.get("a", key))
            assertEquals(setOf("student-a", "student-b"), (0 until rows.length()).map { rows.getString(it) }.toSet())
        } finally { executor.shutdownNow() }
    }

    @Test fun pendingAtEitherEndBlocksRemoteReplacementEvenIfUploadFinishesDuringFetch() = withDb { cache, queue ->
        val key = "session:attendance:s"
        val prefix = "attendance:s:"
        cache.put("a", key, "[1]")
        val before = cache.remoteToken("a", key, prefix)
        queue.add("a", "POST", "/fixture", "{}", "attendance:s:student")
        assertFalse(cache.putRemoteIfUnchanged(before, "[]"))
        val pending = cache.remoteToken("a", key, prefix)
        assertNull(pending)
        queue.done(queue.all("a").single().id, "a")
        assertFalse(cache.putRemoteIfUnchanged(pending, "[]"))
        assertEquals("[1]", cache.get("a", key))
        queue.add("b", "POST", "/fixture", "{}", "attendance:s:student")
        assertTrue(cache.putRemoteIfUnchanged(cache.remoteToken("a", key, prefix), "[2]"))
        assertNull(cache.get("b", key))
    }

    @Test fun remoteSnapshotCannotResurrectInvalidatedSession() = withDb { cache, _ ->
        val key = "session:notes:s"
        cache.put("a", key, "[1]")
        val token = cache.remoteToken("a", key, "note:s:")
        cache.invalidate("a", key)
        assertFalse(cache.putRemoteIfUnchanged(token, "[1]"))
        assertNull(cache.get("a", key))
    }
}
