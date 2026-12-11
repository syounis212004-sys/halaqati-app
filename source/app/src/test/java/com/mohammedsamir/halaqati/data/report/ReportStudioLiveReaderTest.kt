package com.mohammedsamir.halaqati.data.report

import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import org.junit.Assert.*
import org.junit.Test

class ReportStudioLiveReaderTest {
    private val account = "12345678-1234-1234-1234-123456789abc"
    private val circle = "12345678-1234-1234-1234-123456789def"
    private val validRow = LiveAttendanceRow("student", "اسم", "2026-12-01", "present")
    private inner class Port : LiveAttendancePort {
        var marker = "session-a"
        var epoch = 1L
        var pending = 0
        var allowed = true
        var role = UserRole.TEACHER
        var frozen = false
        var rows = listOf(validRow)
        var reads = 0
        var onRead: () -> Unit = {}
        override fun binding(accountId: String) = marker
        override fun profile(accountId: String) = Profile(account, "test", role, "approved", frozen = frozen)
        override fun scopeAllowed(accountId: String, halaqaId: String) = allowed
        override fun pending(accountId: String) = pending
        override fun mutationEpoch() = epoch
        override fun attendance(accountId: String, halaqaId: String, from: String, to: String): List<LiveAttendanceRow> {
            reads++
            onRead()
            return rows
        }
    }
    private fun read(reader: ReportStudioLiveReader) =
        reader.readAttendance(account, circle, "2026-12-01", "2026-12-11")
    @Test fun readFreshRowsAndRejectChangedDataAtRevalidation() {
        val port = Port()
        val reader = ReportStudioLiveReader(port, { 123L })
        val draft = read(reader)
        assertEquals(listOf(validRow), draft.rows)
        assertEquals(123L, draft.readAtMillis)
        assertTrue(reader.revalidate(draft))
        port.rows = emptyList()
        assertFalse(reader.revalidate(draft))
    }
    @Test fun denyUnapprovedScopeAndNonStaffBeforeReading() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.allowed = false
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.allowed = true
        port.role = UserRole.GUARDIAN
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.role = UserRole.TEACHER
        port.frozen = true
        assertThrows(IllegalStateException::class.java) { read(reader) }
        assertEquals(0, port.reads)
    }
    @Test fun pendingAndSessionChangesCannotPublishDraft() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.pending = 1
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.pending = 0
        port.onRead = { port.marker = "session-b" }
        assertThrows(IllegalStateException::class.java) { read(reader) }
        port.onRead = {}
        val draft = read(reader)
        port.epoch++
        assertFalse(reader.revalidate(draft))
    }
    @Test fun scopeRevocationDuringReadCannotPublish() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        port.onRead = { port.allowed = false }
        assertThrows(IllegalStateException::class.java) { read(reader) }
        assertEquals(1, port.reads)
    }
    @Test fun immutableDraftCannotAccidentallyExposeMutatedSourceList() {
        val port = Port()
        val source = mutableListOf(validRow)
        port.rows = source
        val draft = read(ReportStudioLiveReader(port))
        source.clear()
        assertEquals(listOf(validRow), draft.rows)
        assertThrows(UnsupportedOperationException::class.java) {
            (draft.rows as MutableList<LiveAttendanceRow>).clear()
        }
    }
    @Test fun invalidScopeOrRangeIsRejectedBeforeAnyDataRead() {
        val port = Port()
        val reader = ReportStudioLiveReader(port)
        assertThrows(IllegalArgumentException::class.java) {
            reader.readAttendance(account, "all", "2026-12-01", "2026-12-11")
        }
        assertThrows(IllegalArgumentException::class.java) {
            reader.readAttendance(account, circle, "2026-12-11", "2026-12-01")
        }
        assertEquals(0, port.reads)
    }
    @Test fun rejectsIncompleteOrUnknownPostgrestCount() {
        assertTrue(ReportStudioReadCount.isComplete("0-1/2", 2))
        assertTrue(ReportStudioReadCount.isComplete("*/0", 0))
        assertFalse(ReportStudioReadCount.isComplete("0-1/*", 2))
        assertFalse(ReportStudioReadCount.isComplete("0-1/3", 2))
        assertFalse(ReportStudioReadCount.isComplete("*/1", 0))
        assertFalse(ReportStudioReadCount.isComplete(null, 0))
        assertFalse(ReportStudioReadCount.isComplete("0-999/1000", 1000))
    }
}
