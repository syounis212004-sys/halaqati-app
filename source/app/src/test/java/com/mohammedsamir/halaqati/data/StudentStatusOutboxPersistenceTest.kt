package com.mohammedsamir.halaqati.data

import android.app.Application
import androidx.room.Room
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StudentStatusOutboxPersistenceTest {
    private inline fun withDb(db: HalaqatiOfflineDatabase, block: (HalaqatiOfflineDatabase) -> Unit) { try { block(db) } finally { db.close() } }
    @Test fun statusIntentSurvivesReopenWithoutChangingHistoryAndIsAccountScoped() {
        val context = RuntimeEnvironment.getApplication()
        val name = "student-status-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, HalaqatiOfflineDatabase::class.java, name).allowMainThreadQueries().build()
        val owner = "teacher"
        val other = "other"
        val student = "synthetic-student"
        val key = StudentLifecycleRules.PREFIX + student
        val revision = "2026-12-25T08:00:00Z"
        val raw = JSONObject().put("id", student).put("full_name", "Synthetic student")
            .put("status", "active").put("updated_at", revision)
        val intent = JSONObject().put("p_request_id", "synthetic-request").put("p_student_id", student)
            .put("p_expected_updated_at", revision).put("p_status", "withdrawn")
        try {
            withDb(open()) { db ->
                db.students().upsert(StudentLocalEntity.fromJson(owner, raw))
                val cache = LocalCache(db)
                cache.put(owner, "synthetic-attendance", """[{"id":"a","status":"present"}]""")
                cache.put(owner, "synthetic-history", """[{"id":"r","pages":3.25}]""")
                val queue = OfflineQueue(db)
                queue.add(owner, "POST", StudentLifecycleRules.PATH, intent.toString(), key,
                    entityTable = "student_status", entityId = student, preserveExisting = true)
                // The same pending request must not be replaced with a second intent.
                queue.add(owner, "POST", StudentLifecycleRules.PATH, JSONObject(intent.toString()).put("p_status", "active").toString(),
                    key, entityTable = "student_status", entityId = student, preserveExisting = true)
            }
            withDb(open()) { db ->
                val cache = LocalCache(db)
                val queue = OfflineQueue(db)
                val pending = queue.snapshot(owner).single()
                assertEquals(intent.toString(), pending.body)
                assertTrue(queue.snapshot(other).isEmpty())
                assertNull(db.students().byId(other, student))
                val confirmed = requireNotNull(db.students().byId(owner, student))
                assertEquals("active", confirmed.status)
                assertEquals("withdrawn", StudentLifecycleRules.projectStatus(confirmed.status, JSONObject(pending.body!!).getString("p_status")))
                assertEquals("""[{"id":"a","status":"present"}]""", cache.get(owner, "synthetic-attendance"))
                assertEquals("""[{"id":"r","pages":3.25}]""", cache.get(owner, "synthetic-history"))
                queue.markConflict(pending.id, owner, "synthetic conflict", raw.toString())
            }
            withDb(open()) { db ->
                val queue = OfflineQueue(db)
                val item = queue.snapshot(owner).single()
                assertTrue(item.conflict)
                assertEquals("active", db.students().byId(owner, student)?.status)
                assertEquals(intent.toString(), item.body)
                assertEquals("""[{"id":"r","pages":3.25}]""", LocalCache(db).get(owner, "synthetic-history"))
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
