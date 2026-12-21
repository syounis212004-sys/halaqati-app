package com.mohammedsamir.halaqati.data

import androidx.room.Room
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanOfflineColdReopenDeviceTest {
    @Test fun planAndPendingRecitationSurviveColdReopenAndProtectAgainstStaleRefresh() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val dbName = "plan-pr136-cold-reopen-fixture.db"
        val prefsName = "plan-pr136-cold-reopen-fixture-auth"
        val owner = "synthetic-plan-owner"
        val other = "synthetic-other-owner"
        val planId = "synthetic-plan-id"
        val recitationId = "synthetic-recitation-id"
        val local = JSONObject().put("id", planId).put("halaqa_id", "synthetic-circle")
            .put("student_id", "synthetic-student").put("plan_type", "tathbit")
            .put("status", "active").put("start_date", "2026-12-20").put("end_date", "2027-03-01")
            .put("settings", JSONObject().put("enabled_activities", JSONArray().put("tathbit")))
        val stale = JSONObject(local.toString()).put("end_date", "2026-12-31")
        val refreshed = JSONObject(local.toString()).put("end_date", "2027-03-08")
        val body = JSONObject().put("id", recitationId).put("plan_id", planId)
            .put("activity_type", "tathbit").put("pages_count", 3).toString()
        fun <T> withDatabase(block: (HalaqatiOfflineDatabase) -> T): T {
            val db = Room.databaseBuilder(context, HalaqatiOfflineDatabase::class.java, dbName).build()
            return try {
                block(db)
            } finally {
                db.close()
            }
        }

        context.deleteDatabase(dbName)
        val store = SecureSessionStore(context, prefsName)
        try {
            val key = MushafMarkJson.draftKey("session","student","new_hifz",null)
            val review = MushafMarkJson.draftKey("session","student","review_near",null)
            val edit = MushafMarkJson.draftKey("session","student","new_hifz",recitationId)
            withDatabase { db ->
                val cache = LocalCache(db)
                cache.put(owner,key,"draft")
                cache.put(owner,review,"review")
                cache.put(owner,edit,"edit")
                assertEquals(0,OfflineQueue(db).size(owner))
            }
            val originalId = withDatabase { db ->
                val cache = LocalCache(db)
                assertEquals("draft",cache.get(owner,key))
                assertNull(cache.get(other,key))
                assertEquals(0,OfflineQueue(db).size(owner))
                cache.put(owner, "plans", JSONArray().put(local).toString())
                cache.put(other, "plans", JSONArray().toString())
                val queue = OfflineQueue(db)
                queue.add(owner, "POST", "/rest/v1/recitation_entries", body, "fixture-recitation",
                    baseUpdatedAt = "2026-12-20T08:00:00Z",
                    entityTable = "recitation_entries", entityId = recitationId)
                check(queue.size(owner) == 1)
                cache.invalidate(owner,key)
                assertNull(cache.get(owner,key))
                assertEquals("review",cache.get(owner,review))
                assertEquals("edit",cache.get(owner,edit))
                queue.all(owner).single().id
            }

            withDatabase { db ->
                val cache = LocalCache(db)
                val queue = OfflineQueue(db)
                val repo = HalaqatiRepository(context, SupabaseApi(store), store, queue, cache, db)
                val plan = repo.cachedPlans(owner)?.single()
                assertNotNull(plan)
                assertEquals(planId, plan?.id)
                assertEquals("2026-12-20", plan?.startDate)
                assertEquals("2027-03-01", plan?.endDate)
                assertEquals("tathbit", plan?.type)
                assertTrue(repo.cachedPlans(other).orEmpty().isEmpty())
                assertTrue(queue.all(other).isEmpty())
                assertNull(queue.item(originalId, other))

                val pending = queue.all(owner).single()
                assertEquals(originalId, pending.id)
                assertEquals(body, pending.body)
                assertEquals("2026-12-20T08:00:00Z", pending.baseUpdatedAt)
                assertEquals(recitationId, pending.entityId)

                // Model a reconnect response arriving while the original mutation is still pending.
                try {
                    cache.putCoreProjection(owner, "plans", JSONArray().put(stale).toString(),
                        requireClean = true, dataset = "plans")
                    fail("Stale remote response must not overwrite a plan with pending local work")
                } catch (_: IllegalStateException) {
                    assertEquals("2027-03-01", repo.cachedPlans(owner)?.single()?.endDate)
                }
                queue.done(originalId, other)
                assertEquals(1, queue.size(owner))
                queue.done(originalId, owner)
                assertFalse(cache.hasBlockingCoreWrites(owner, "plans"))
                assertTrue(cache.putCoreProjection(owner, "plans", JSONArray().put(refreshed).toString(),
                    requireClean = true, dataset = "plans"))
            }

            withDatabase { db ->
                val cache = LocalCache(db)
                assertEquals("2027-03-08", JSONArray(cache.get(owner, "plans")!!).getJSONObject(0).getString("end_date"))
                assertEquals("[]", cache.get(other, "plans"))
                assertEquals(0, OfflineQueue(db).size(owner))
            }
        } finally {
            store.clear()
            context.deleteSharedPreferences(prefsName)
            context.deleteDatabase(dbName)
        }
    }
}
