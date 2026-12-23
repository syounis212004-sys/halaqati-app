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

    @Test fun verifiedPlansReopenFromDiskWithoutNetworkAndContinueNextDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val dbName = "plan-display-cold-reopen-fixture.db"
        val prefsName = "plan-display-cold-reopen-fixture-auth"
        val owner = "teacher-offline-fixture"
        val circle = "circle-offline-fixture"
        val student = "student-offline-fixture"
        val plan = "plan-offline-fixture"
        val day = java.time.LocalDate.parse("2026-12-23")
        val marker = "plan-evidence:nov-dec-2026:v1"
        val halaqaQuery = "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200"
        val store = SecureSessionStore(context, prefsName)
        fun <T> withDatabase(block: (HalaqatiOfflineDatabase, HalaqatiRepository) -> T): T {
            val db = Room.databaseBuilder(context, HalaqatiOfflineDatabase::class.java, dbName).build()
            val cache = LocalCache(db)
            val repository = HalaqatiRepository(context, SupabaseApi(store), store, OfflineQueue(db), cache, db)
            return try { block(db, repository) } finally { db.close() }
        }
        context.deleteDatabase(dbName)
        try {
            store.save(com.mohammedsamir.halaqati.model.UserSession("fixture-token", "fixture-refresh", owner))
            withDatabase { db, repository ->
                assertFalse("CI must disable Wi-Fi and cellular", repository.online())
                val cache = repository.cache
                cache.put(owner, "profile:self", JSONObject().put("id", owner).put("role", "teacher")
                    .put("approval_status", "approved").put("active", true).put("onboarded", true).toString())
                val learner = JSONObject().put("id", student).put("full_name", "طالب تجريبي")
                    .put("halaqa_id", circle).put("track_code", "general_hifz")
                db.students().upsert(StudentLocalEntity(ownerUserId = owner, id = student, fullName = "طالب تجريبي",
                    halaqaId = circle, rawJson = learner.toString()))
                cache.put(owner, "students", JSONArray().put(learner).toString())
                val row = JSONObject().put("id", plan).put("halaqa_id", circle).put("student_id", student)
                    .put("scope_type", "student").put("plan_type", "hifz").put("title", "خطة تجريبية")
                    .put("status", "active").put("target_pages", 10).put("start_date", "2026-12-01")
                    .put("end_date", "2026-12-31").put("range_start_page", 580).put("range_end_page", 571)
                cache.put(owner, "plans", JSONArray().put(row).toString())
                cache.put(owner, "plans:phases", "[]")
                cache.put(owner, "plans:phase-states", "[]")
                cache.put(owner, "plans:events", "[]")
                cache.storeEvidenceWindow(owner, "plans:recitations", "[]", "plans:evidence-range:v1", "2026-06-01|2026-12-23")
                cache.put(owner, "table:halaqas:${halaqaQuery.hashCode()}", JSONArray().put(JSONObject()
                    .put("id", circle).put("name", "حلقة تجريبية").put("active", true)).toString())
                // A complete download writes this certificate last; missing evidence must not
                // manufacture a zero-progress assignment.
                cache.invalidate(owner, marker)
                assertNotNull(repository.cachedProfile())
                assertNull(repository.cachedPlanSnapshots(day))
                cache.put(owner, marker, "verified")
            }
            withDatabase { _, repository ->
                assertFalse(repository.online())
                assertNotNull(repository.cachedProfile())
                val downloaded = repository.planSnapshotsForDisplay(day)
                assertEquals(listOf(plan), downloaded.snapshots.map { it.plan.id })
                assertTrue(downloaded.unavailableStudentIds.isEmpty())
                val tomorrow = repository.planSnapshotsForDisplay(day.plusDays(1))
                assertEquals(listOf(plan), tomorrow.snapshots.map { it.plan.id })
                assertEquals(PlanEvidenceState.LocalContinuation, tomorrow.snapshots.single().evidenceState)
                assertEquals("2026-06-01|2026-12-23", repository.cache.get(owner, "plans:evidence-range:v1"))
            }
        } finally {
            store.clear()
            context.deleteSharedPreferences(prefsName)
            context.deleteDatabase(dbName)
        }
    }
}
