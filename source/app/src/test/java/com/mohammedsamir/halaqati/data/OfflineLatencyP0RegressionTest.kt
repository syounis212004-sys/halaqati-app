package com.mohammedsamir.halaqati.data

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.room.Room
import com.mohammedsamir.halaqati.model.UserSession
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.UUID

/**
 * Regression tests for P0 offline/online latency fixes:
 * 1. Session-scoped OutboxDao queries isolate by owner and session prefix.
 * 2. LocalContinuation projections are cached in memory and PlanSnapshotCodec disk memos
 *    without upgrading server coverage or writing last-known server progress.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OfflineLatencyP0RegressionTest {
    private val owner = "fixture-owner-latency"
    private val today = LocalDate.parse("2026-12-06")

    private fun field(target: Any, name: String) =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }

    private fun withRepo(block: (HalaqatiRepository, LocalCache, OfflineQueue, HalaqatiOfflineDatabase) -> Unit) {
        val ctx = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(ctx, HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val allocatorClass = Class.forName("sun.misc.Unsafe")
            val allocator = allocatorClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            val store = allocatorClass.getMethod("allocateInstance", Class::class.java)
                .invoke(allocator, SecureSessionStore::class.java) as SecureSessionStore
            field(store, "prefs").set(store, ctx.getSharedPreferences("latency-p0-" + UUID.randomUUID(), Context.MODE_PRIVATE))
            store.save(UserSession(accessToken = "fixture", refreshToken = "fixture", userId = owner, email = "fixture@example.invalid"))
            val cache = LocalCache(db)
            val queue = OfflineQueue(db)
            val repo = HalaqatiRepository(ctx, SupabaseApi(store), store, queue, cache, db)
            shadowOf(ctx.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)
            assertEquals(owner, repo.currentUserId())
            assertFalse("Fixture must be offline", repo.online())
            field(repo, "lastScheduleSyncAt").setLong(repo, System.currentTimeMillis())
            block(repo, cache, queue, db)
        } finally {
            db.close()
        }
    }

    @Test
    fun sessionSnapshotReturnsOnlyTargetSessionForOwner() {
        val ctx = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(ctx, HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val queue = OfflineQueue(db)
            val targetSession = "sess-target"
            val otherSession = "sess-other"

            // Populate noise across other sessions and another account.
            for (i in 1..60) {
                queue.add(owner, "POST", "/rest/v1/attendance_records", """{"student_id":"s-$i"}""", dedupe = "attendance:$otherSession:s-$i")
                queue.add("other-owner", "POST", "/rest/v1/attendance_records", """{"student_id":"s-$i"}""", dedupe = "attendance:$targetSession:s-$i")
            }
            queue.add(owner, "POST", "/rest/v1/students", """{"id":"s-1"}""", dedupe = "student:s-1")

            // Target session operations across all 4 prefixes + blocked/conflict ordering.
            queue.add(owner, "POST", "/rest/v1/attendance_records", """{"student_id":"st-1"}""", dedupe = "attendance:$targetSession:st-1")
            queue.add(owner, "POST", "/rest/v1/student_daily_notes", """{"student_id":"st-2"}""", dedupe = "note:$targetSession:st-2")
            queue.add(owner, "POST", "/rest/v1/recitation_entries", """{"student_id":"st-3"}""", dedupe = "recitation:$targetSession:st-3:r1")
            queue.add(owner, "POST", "/rest/v1/student_education_logs", """{"student_id":"st-4"}""", dedupe = "education:$targetSession:st-4")
            val attId = db.outbox().byDedupe(owner, "attendance:$targetSession:st-1")!!.id
            val noteId = db.outbox().byDedupe(owner, "note:$targetSession:st-2")!!.id
            val recId = db.outbox().byDedupe(owner, "recitation:$targetSession:st-3:r1")!!.id
            val eduId = db.outbox().byDedupe(owner, "education:$targetSession:st-4")!!.id
            queue.markBlocked(noteId, owner, "blocked")
            queue.markConflict(recId, owner, "conflict", "{}")

            val items = queue.sessionSnapshot(owner, targetSession)
            assertEquals(4, items.size)
            assertEquals(listOf(recId, noteId, attId, eduId), items.map { it.id })
            assertTrue(items.all { it.dedupe.orEmpty().contains(":$targetSession:") })
            assertTrue(queue.sessionSnapshot("", targetSession).isEmpty())
            assertTrue(queue.sessionSnapshot(owner, "").isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun localContinuationIsMemoizedInMemoryAndDiskWithoutUpgradingEvidenceState() = withRepo { repo, cache, _, db ->
        for (i in 1..3) {
            db.students().upsert(
                StudentLocalEntity(
                    ownerUserId = owner,
                    id = "student-$i",
                    fullName = "طالب $i",
                    halaqaId = "fixture-halaqa",
                    rawJson = """{"id":"student-$i","full_name":"طالب $i","halaqa_id":"fixture-halaqa","status":"active"}""",
                )
            )
        }
        val plans = JSONArray().apply {
            for (i in 1..3) {
                put(
                    JSONObject()
                        .put("id", "plan-$i")
                        .put("student_id", "student-$i")
                        .put("halaqa_id", "fixture-halaqa")
                        .put("scope_type", "student")
                        .put("plan_type", "hifz")
                        .put("status", "active")
                        .put("start_date", "2026-12-01")
                        .put("end_date", "2026-12-31")
                        .put("target_pages", 20)
                        .put("schedule_weekdays", JSONArray(listOf(0, 1, 2, 3, 4, 5, 6)))
                )
            }
        }
        cache.put(owner, "students", "[]")
        cache.put(owner, "plans", plans.toString())
        cache.put(owner, "plans:phases", "[]")
        cache.put(owner, "plans:phase-states", "[]")
        cache.put(owner, "plans:events", "[]")
        cache.put(owner, "plans:recitations", "[]")
        // Verified coverage ended yesterday -> today is LocalContinuation.
        cache.put(owner, "plans:evidence-range:v1", "2026-06-01|2026-12-05")
        cache.put(owner, "plan-evidence:nov-dec-2026:v1", "verified")
        val halaqaQuery = "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200"
        cache.put(owner, "table:halaqas:${halaqaQuery.hashCode()}", """[{"id":"fixture-halaqa","halaqa_type":"regular"}]""")

        val first = repo.planSnapshotsForDisplay(today, forceRefresh = false)
        assertEquals(3, first.snapshots.size)
        assertTrue(first.unavailableStudentIds.isEmpty())
        assertTrue(
            "LocalContinuation must never be promoted to Complete or StaleComplete",
            first.snapshots.all { it.evidenceState == PlanEvidenceState.LocalContinuation },
        )

        // Disk memos must be persisted for cold-start reuse without extending server watermark or writing last-good server progress.
        val persistedMemos = db.cache().keysByPrefix(owner, PlanSnapshotCodec.PREFIX)
        assertEquals(3, persistedMemos.size)
        assertEquals("2026-06-01|2026-12-05", cache.get(owner, "plans:evidence-range:v1"))
        assertNull(cache.get(owner, "plans:last-good-month:v1"))

        // Warm repeat call must hit memory fast-path and preserve LocalContinuation state.
        val second = repo.planSnapshotsForDisplay(today, forceRefresh = false)
        assertEquals(3, second.snapshots.size)
        assertTrue(second.snapshots.all { it.evidenceState == PlanEvidenceState.LocalContinuation })
        assertTrue(field(repo, "planSnapshotMemoryLocalContinuation").getBoolean(repo))

        // Default server-verified memory check must reject LocalContinuation memory.
        val validMethod = repo.javaClass.getDeclaredMethod("planMemoryValid", LocalDate::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }
        assertFalse(validMethod.invoke(repo, today, false) as Boolean)
        assertTrue(validMethod.invoke(repo, today, true) as Boolean)
    }
}
