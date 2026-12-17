package com.mohammedsamir.halaqati.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mohammedsamir.halaqati.model.UserSession
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayerCompetitionRoomDeviceTest {
    @Test fun overviewRefreshReplacesCompleteSnapshotAndPurgesDeniedScopeWithoutDroppingDraft() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val prefs = "competition-v2-overview-fixture-auth"
        val owner = "00000000-0000-0000-0000-000000000001"
        val other = "00000000-0000-0000-0000-000000000002"
        val contest = "30000000-0000-0000-0000-000000000001"
        val store = SecureSessionStore(context, prefs)
        val db = Room.inMemoryDatabaseBuilder(context, HalaqatiOfflineDatabase::class.java).build()
        val cache = LocalCache(db)
        val queue = OfflineQueue(db)
        val repo = HalaqatiRepository(context, SupabaseApi(store), store, queue, cache, db)
        fun page(offset: Int, count: Int) = JSONObject().put("available", true)
            .put("offset", offset).put("participant_count", count).put("rows", JSONArray())
        try {
            store.save(UserSession("synthetic-a", "refresh-a", owner))
            cache.put(owner, "contest-v2:enabled", "true")
            cache.put(owner, "contest-v2:list", JSONArray().put(JSONObject().put("id", contest)).toString())
            cache.put(owner, "contest-v2:draft", JSONObject().put("p_op_id", contest).toString())
            queue.add(owner, "POST", PrayerCompetitionSync.RECORD_PATH, "{}",
                dedupe = "contest-v2-op:$contest:fixture")
            for (offset in listOf(0, 100)) cache.put(owner, "contest-v2-overview:$contest:$offset", page(offset, 110).toString())
            val retained = repo.refreshContestV2Overview(contest, 0, owner) {
                throw java.net.SocketTimeoutException("fixture")
            }
            assertTrue(retained.getBoolean("offline_snapshot"))
            assertEquals(110, retained.getInt("participant_count"))
            assertTrue(repo.contestV2OverviewCached(contest, 100).getBoolean("available"))
            assertTrue(runCatching {
                repo.refreshContestV2Overview(contest, 0, owner) { JSONObject().put("available", true) }
            }.isFailure)
            assertTrue(repo.contestV2OverviewCached(contest, 100).getBoolean("available"))
            val fresh = repo.refreshContestV2Overview(contest, 0, owner) { page(0, 2) }
            assertFalse(fresh.getBoolean("offline_snapshot"))
            assertEquals(2, repo.contestV2OverviewCached(contest, 0).getInt("participant_count"))
            assertFalse(repo.contestV2OverviewCached(contest, 100).getBoolean("available"))
            assertEquals(1, repo.contestV2ListCached().size)
            store.save(UserSession("synthetic-b", "refresh-b", other))
            assertTrue(repo.contestV2ListCached().isEmpty())
            assertFalse(repo.contestV2OverviewCached(contest, 0).getBoolean("available"))
            store.save(UserSession("synthetic-a", "refresh-a", owner))
            assertTrue(runCatching {
                repo.refreshContestV2Overview(contest, 0, owner) { throw SupabaseException("revoked", 403) }
            }.exceptionOrNull() is SupabaseException)
            assertFalse(repo.contestV2OverviewCached(contest, 0).getBoolean("available"))
            assertTrue(repo.contestV2ListCached().isEmpty())
            assertEquals(contest, repo.contestV2Draft()?.getString("p_op_id"))
            assertEquals(1, queue.size(owner))
            val submitted = JSONObject().put("p_op_id", contest).put("_submitted", true).put("p_meta", "exact payload")
            cache.put(owner, "contest-v2:draft", submitted.toString())
            repo.contestV2SaveDraft(JSONObject().put("p_op_id", contest).put("p_meta", "stale editor"))
            assertEquals("exact payload", repo.contestV2Draft()?.getString("p_meta"))
            assertTrue(repo.contestV2Draft()?.getBoolean("_submitted") == true)
            assertTrue(runCatching { repo.contestV2SaveDraft(JSONObject().put("p_op_id", other)) }.isFailure)
        } finally {
            db.close()
            store.clear()
            context.deleteSharedPreferences(prefs)
        }
    }

    @Test fun durableProposalSurvivesReopenAndIsolatedAccount() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val dbName = "competition-v2-fixture.db"
        val preferences = "competition-v2-fixture-auth"
        val owner = "00000000-0000-0000-0000-000000000001"
        val other = "00000000-0000-0000-0000-000000000002"
        val contest = "30000000-0000-0000-0000-000000000001"
        val student = "40000000-0000-0000-0000-000000000001"
        val day = "2026-12-05"
        val dataset = PrayerCompetitionSync.dataset(contest, day)
        context.deleteDatabase(dbName)
        val store = SecureSessionStore(context, preferences)
        var db = Room.databaseBuilder(context, HalaqatiOfflineDatabase::class.java, dbName).build()
        fun repo() = HalaqatiRepository(context, SupabaseApi(store), store, OfflineQueue(db), LocalCache(db), db)
        try {
            store.clear()
            store.save(UserSession("synthetic-a", "refresh-a", owner))
            val cache = LocalCache(db)
            cache.put(owner, "contest-v2:enabled", "true")
            val overview = JSONObject().put("available", true).put("mode", "live")
                .put("participant_count", 1).put("rows", JSONArray().put(JSONObject().put("student_key",student)))
            cache.put(owner, "contest-v2-overview:$contest:0", overview.toString())
            assertEquals(1, repo().contestV2OverviewCached(contest,0).optInt("participant_count"))
            store.save(UserSession("synthetic-b", "refresh-b", other))
            assertFalse(repo().contestV2OverviewCached(contest,0).optBoolean("available"))
            store.save(UserSession("synthetic-a", "refresh-a", owner))
            val cell = JSONObject().put("student_id", student).put("prayer", "fajr")
                .put("status", "unrecorded").put("fact_revision", 0).put("override_revision", 0)
            val row = JSONObject().put("id", student).put("rows", JSONArray().put(cell))
            cache.commitDeltaEntries(owner, dataset, listOf(VersionedRow(student, "a".repeat(32), row)),
                emptySet(), "cursor-a", day, day, 1, true)
            val op = repo().contestV2QueueRecord(contest, day, student, "fajr", "fact", "outside_mosque", null, 0)
            val pending = repo().contestV2Daily(contest, day, refresh = false).single()
            assertEquals("unrecorded", pending.getString("status"))
            assertEquals(op, pending.getJSONArray("local_proposals").getJSONObject(0).getString("p_op"))
            assertTrue(runCatching { repo().contestV2QueueRecord(contest, day, student, "fajr", "fact", "not_prayed", null, 0) }.isFailure)
            assertEquals(1, OfflineQueue(db).size(owner))
            db.close()
            db = Room.databaseBuilder(context, HalaqatiOfflineDatabase::class.java, dbName).build()
            assertEquals(op, JSONObject(OfflineQueue(db).all(owner).single().body!!).getString("p_op"))
            assertEquals("cursor-a", LocalCache(db).deltaCursor(owner, dataset, day, day))
            store.save(UserSession("synthetic-b", "refresh-b", other))
            assertTrue(repo().contestV2Daily(contest, day, refresh = false).isEmpty())
            assertEquals(0, OfflineQueue(db).size(other))
            store.save(UserSession("synthetic-a", "refresh-a", owner))
            assertEquals(op, repo().contestV2Daily(contest, day, refresh = false).single()
                .getJSONArray("local_proposals").getJSONObject(0).getString("p_op"))
            assertFalse(CoreWriteScopeRules.blocks("plans", PrayerCompetitionSync.ENTITY, PrayerCompetitionSync.RECORD_PATH))

            // An invalid second item must roll back an otherwise valid first item.
            val batchDay = "2026-12-06"
            val batchDataset = PrayerCompetitionSync.dataset(contest, batchDay)
            fun cellFor(prayer: String, rev: Int = 0) = JSONObject()
                .put("student_id", student).put("prayer", prayer).put("status", "unrecorded")
                .put("fact_revision", rev).put("override_revision", 0)
            val batchRow = JSONObject().put("id", student)
                .put("rows", JSONArray().put(cellFor("fajr")).put(cellFor("dhuhr")))
            LocalCache(db).commitDeltaEntries(owner, batchDataset,
                listOf(VersionedRow(student, "b".repeat(32), batchRow)),
                emptySet(), "cursor-b", batchDay, batchDay, 1, true)
            assertTrue(runCatching {
                repo().contestV2QueueBatch(contest, batchDay, listOf(cellFor("fajr"), cellFor("dhuhr", 99)),
                    "fact", "outside_mosque", null)
            }.isFailure)
            assertEquals(1, OfflineQueue(db).size(owner))
            assertEquals(2, repo().contestV2QueueBatch(contest, batchDay,
                listOf(cellFor("fajr"), cellFor("dhuhr")), "fact", "outside_mosque", null))
            assertEquals(3, OfflineQueue(db).size(owner))

        } finally {
            db.close()
            store.clear()
            context.deleteSharedPreferences(preferences)
            context.deleteDatabase(dbName)
        }
    }
}
