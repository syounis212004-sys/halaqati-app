package com.mohammedsamir.halaqati.data

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.util.LruCache
import androidx.room.Room
import com.mohammedsamir.halaqati.model.UserSession
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * Regression tests for P0/P1 latency optimizations:
 * 1. Byte-weighted LruCache tableRawMemo reuses cached JSON offline, isolates accounts,
 *    and evicts cleanly on invalidation without leaking across owners.
 * 2. studentsMemo (via localStudentsCached) reuses immutable Student lists for the same
 *    owner/epoch and clears immediately on local upsert or mutation.
 * 3. cachedRawEntry serves Smart Plan cache keys via tableRawMemo and reacts to savedAt changes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileLockAndTableMemoTest {
    private val ownerA = "fixture-owner-memo-a"
    private val ownerB = "fixture-owner-memo-b"

    private fun field(target: Any, name: String) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }

    private fun withRepo(block: (HalaqatiRepository, SecureSessionStore, LocalCache, HalaqatiOfflineDatabase) -> Unit) {
        val ctx = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(ctx, HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val allocatorClass = Class.forName("sun.misc.Unsafe")
            val allocator = allocatorClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            val store = allocatorClass.getMethod("allocateInstance", Class::class.java)
                .invoke(allocator, SecureSessionStore::class.java) as SecureSessionStore
            field(store, "prefs").set(store, ctx.getSharedPreferences("memo-p0-" + UUID.randomUUID(), Context.MODE_PRIVATE))
            store.save(UserSession(accessToken = "fixture", refreshToken = "fixture", userId = ownerA, email = "a@example.invalid"))
            val cache = LocalCache(db)
            val queue = OfflineQueue(db)
            val repo = HalaqatiRepository(ctx, SupabaseApi(store), store, queue, cache, db)
            shadowOf(ctx.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
            assertFalse("Fixture must be offline", repo.online())
            field(repo, "lastScheduleSyncAt").setLong(repo, System.currentTimeMillis())
            block(repo, store, cache, db)
        } finally {
            db.close()
        }
    }

    @Test
    fun tableRawMemoCachesReadsIsolatesAccountsAndInvalidatesCleanly() = withRepo { repo, store, cache, _ ->
        val query = "select=id,name&order=name.asc&limit=200"
        val key = "table:halaqas:${query.hashCode()}"
        val payloadA = JSONArray().put(JSONObject().put("id", "h-a").put("name", "حلقة أ"))
        cache.put(ownerA, key, payloadA.toString())

        val firstA = repo.table("halaqas", query, forceRefresh = false)
        assertEquals("h-a", firstA.getJSONObject(0).getString("id"))

        @Suppress("UNCHECKED_CAST")
        val memoCache = field(repo, "tableRawMemo").get(repo) as LruCache<String, Any>
        assertNotNull("Expected tableRawMemo LRU entry for ownerA", memoCache.get("$ownerA|$key"))

        // Second read hits memo and returns identical data.
        val secondA = repo.table("halaqas", query, forceRefresh = false)
        assertEquals("حلقة أ", secondA.getJSONObject(0).getString("name"))

        // Switch account: ownerB must NEVER see ownerA's memoized halaqa.
        store.save(UserSession(accessToken = "fixture-b", refreshToken = "fixture-b", userId = ownerB, email = "b@example.invalid"))
        val rowsB = repo.table("halaqas", query, forceRefresh = false)
        assertEquals(0, rowsB.length())

        // Revoking ownerA removes ownerA's memo entry.
        repo.clearRevokedOwner(ownerA)
        assertNull("Revoked owner memo must be cleared", memoCache.get("$ownerA|$key"))
    }

    @Test
    fun studentsMemoReusesImmutableListAndClearsOnLocalUpsert() = withRepo { repo, _, _, db ->
        db.students().upsert(
            StudentLocalEntity(
                ownerUserId = ownerA,
                id = "st-1",
                fullName = "طالب أول",
                halaqaId = "h-1",
                rawJson = """{"id":"st-1","full_name":"طالب أول","halaqa_id":"h-1","status":"active"}""",
            ),
        )
        val first = repo.students(forceRefresh = false)
        val second = repo.students(forceRefresh = false)
        assertEquals(1, first.size)
        assertSame("Repeated students() read should reuse immutable memo", first, second)

        val upsert = repo.javaClass.getDeclaredMethod(
            "upsertStudentLocal",
            String::class.java,
            JSONObject::class.java,
            Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        upsert.invoke(
            repo,
            ownerA,
            JSONObject().put("id", "st-2").put("full_name", "طالب ثان").put("halaqa_id", "h-1").put("status", "active"),
            false,
        )
        val afterUpsert = repo.students(forceRefresh = false)
        assertEquals(2, afterUpsert.size)
        assertNotNull(field(repo, "studentsMemo").get(repo))

        repo.clearRevokedOwner("other-non-active")
        assertNotNull(field(repo, "studentsMemo").get(repo))
        repo.javaClass.getDeclaredMethod("signalLocalMutation").apply { isAccessible = true }.invoke(repo)
        assertNull(field(repo, "studentsMemo").get(repo))
    }

    @Test
    fun cachedRawEntryServesSmartPlanKeysAndReflectsDiskUpdates() = withRepo { repo, _, cache, _ ->
        val cachedRaw = repo.javaClass.getDeclaredMethod(
            "cachedRawEntry",
            String::class.java,
            String::class.java,
            java.time.Duration::class.java,
        ).apply { isAccessible = true }
        cache.put(ownerA, "plans:phases", """[{"id":"p-1"}]""")
        @Suppress("UNCHECKED_CAST")
        val first = cachedRaw.invoke(repo, ownerA, "plans:phases", null) as? Pair<Long, String>
        assertEquals("""[{"id":"p-1"}]""", first?.second)

        @Suppress("UNCHECKED_CAST")
        val memoCache = field(repo, "tableRawMemo").get(repo) as LruCache<String, Any>
        assertNotNull("Expected Smart Plan phases key in LRU memo", memoCache.get("$ownerA|plans:phases"))
        assertTrue(memoCache.size() > 0)

        // Advance savedAt deterministically to verify memo refreshes when disk timestamp changes.
        val oldSavedAt = cache.savedAt(ownerA, "plans:phases")!!
        cache.put(ownerA, "plans:phases", """[{"id":"p-2"}]""")
        if (cache.savedAt(ownerA, "plans:phases") == oldSavedAt) {
            field(cache, "db").get(cache).let { db ->
                (db as HalaqatiOfflineDatabase).openHelper.writableDatabase.execSQL(
                    "UPDATE cache_entries SET savedAt = ? WHERE ownerUserId = ? AND cacheKey = ?",
                    arrayOf<Any>(oldSavedAt + 1L, ownerA, "plans:phases"),
                )
            }
        }
        @Suppress("UNCHECKED_CAST")
        val updated = cachedRaw.invoke(repo, ownerA, "plans:phases", null) as? Pair<Long, String>
        assertEquals("""[{"id":"p-2"}]""", updated?.second)
    }
}
