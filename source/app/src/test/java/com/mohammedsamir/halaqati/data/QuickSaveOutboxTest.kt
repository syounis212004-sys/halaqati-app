package com.mohammedsamir.halaqati.data

import android.app.Application
import androidx.room.Room
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuickSaveOutboxTest {
    @Test fun undoRestoresExactPreviousPendingAttendanceAndRejectsNewerEdit() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val queue = OfflineQueue(db)
            val dao = db.outbox()
            val owner = "owner"
            val attendance = "attendance:s:c"
            val recitation = "recitation:s:c:r"
            queue.add(owner, "POST", "/attendance", "old", attendance)
            val previous = checkNotNull(dao.byDedupe(owner, attendance))
            queue.add(owner, "POST", "/attendance", "present", attendance)
            queue.add(owner, "POST", "/recitation", "new", recitation)
            val writes = listOf(checkNotNull(dao.byDedupe(owner, attendance)), checkNotNull(dao.byDedupe(owner, recitation)))
            assertTrue(dao.restoreQuickSave(owner, writes, listOf(previous)))
            assertEquals(previous, dao.byDedupe(owner, attendance))
            assertNull(dao.byDedupe(owner, recitation))
            queue.add(owner, "POST", "/attendance", "newer", attendance)
            assertFalse(dao.restoreQuickSave(owner, writes, listOf(previous)))
            assertEquals("newer", dao.byDedupe(owner, attendance)?.body)
        } finally { db.close() }
    }

    @Test fun attemptedOrOtherAccountWriteCannotBeUndone() {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), HalaqatiOfflineDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val queue = OfflineQueue(db)
            val dao = db.outbox()
            queue.add("a", "POST", "/attendance", "present", "attendance:s:c")
            val write = checkNotNull(dao.byDedupe("a", "attendance:s:c"))
            assertFalse(dao.restoreQuickSave("b", listOf(write), emptyList()))
            queue.fail(write.id, "a", "timeout")
            assertFalse(dao.restoreQuickSave("a", listOf(write), emptyList()))
            assertNotNull(dao.byDedupe("a", "attendance:s:c"))
        } finally { db.close() }
    }
}
