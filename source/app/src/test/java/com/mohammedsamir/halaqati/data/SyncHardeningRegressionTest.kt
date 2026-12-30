package com.mohammedsamir.halaqati.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SyncHardeningRegressionTest {

    private fun item(
        id: Long = 1L,
        method: String = "POST",
        path: String,
        body: String? = null,
        entityTable: String? = null,
        entityId: String? = null,
    ) = OfflineQueue.Item(
        id = id,
        method = method,
        path = path,
        body = body,
        attempts = 0,
        baseUpdatedAt = null,
        entityTable = entityTable,
        entityId = entityId,
        forceLocal = false,
    )

    @Test
    fun parallelConflictKeyAllowsOnlyCanonicalPostAndPostIfAbsent() {
        val attBody = JSONObject().put("session_id", "s-1").put("student_id", "st-1").put("status", "present")
        val attPost = item(
            method = "POST_IF_ABSENT",
            path = "/rest/v1/attendance_records?on_conflict=session_id,student_id",
            body = attBody.toString(),
            entityTable = "attendance_records",
        )
        assertTrue(HalaqatiRepository.isParallelizableChild(attPost, attBody, emptySet(), emptySet()))
        assertEquals("att:s-1:st-1", HalaqatiRepository.parallelConflictKey(attPost, attBody))

        val noteBody = JSONObject().put("session_id", "s-1").put("student_id", "st-2").put("note", "ok")
        val notePost = item(
            method = "POST",
            path = "/rest/v1/student_daily_notes",
            body = noteBody.toString(),
            entityTable = "student_daily_notes",
        )
        assertEquals("note:s-1:st-2", HalaqatiRepository.parallelConflictKey(notePost, noteBody))

        val eduRpcBody = JSONObject().put("p_session_id", "s-1").put("p_student_id", "st-1").put("p_metric", "adab")
        val eduRpc = item(
            method = "POST",
            path = "/rest/v1/rpc/rc_save_education_score_v12",
            body = eduRpcBody.toString(),
        )
        val eduTableBody = JSONObject().put("session_id", "s-1").put("student_id", "st-1").put("metric", "adab")
        val eduTable = item(
            method = "POST",
            path = "/rest/v1/educational_assessments",
            body = eduTableBody.toString(),
            entityTable = "educational_assessments",
        )
        assertEquals("edu:s-1:st-1:adab", HalaqatiRepository.parallelConflictKey(eduRpc, eduRpcBody))
        assertEquals(
            HalaqatiRepository.parallelConflictKey(eduRpc, eduRpcBody),
            HalaqatiRepository.parallelConflictKey(eduTable, eduTableBody),
        )

        val recBody = JSONObject().put("id", "rec-9").put("session_id", "s-1").put("student_id", "st-1")
        val recPost = item(
            method = "POST",
            path = "/rest/v1/recitation_entries",
            body = recBody.toString(),
            entityTable = "recitation_entries",
            entityId = "rec-9",
        )
        assertEquals("rec:rec-9", HalaqatiRepository.parallelConflictKey(recPost, recBody))

        val sardBody = JSONObject().put("student_id", "st-3").put("juz", 12)
        val sardPost = item(
            method = "POST",
            path = "/rest/v1/sard_juz_approvals",
            body = sardBody.toString(),
            entityTable = "sard_juz_approvals",
        )
        assertEquals("sard:st-3:12", HalaqatiRepository.parallelConflictKey(sardPost, sardBody))
    }

    @Test
    fun parallelConflictKeyRejectsPatchDeleteNullBodyAndIncompleteKeys() {
        val fullAtt = JSONObject().put("session_id", "s-1").put("student_id", "st-1").put("status", "absent")
        val patchAtt = item(
            method = "PATCH",
            path = "/rest/v1/attendance_records?id=eq.row-1",
            body = fullAtt.toString(),
            entityTable = "attendance_records",
            entityId = "row-1",
        )
        assertFalse(HalaqatiRepository.isParallelizableChild(patchAtt, fullAtt, emptySet(), emptySet()))
        assertNull(HalaqatiRepository.parallelConflictKey(patchAtt, fullAtt))

        val deleteAtt = item(
            method = "DELETE",
            path = "/rest/v1/attendance_records?id=eq.row-1",
            body = null,
            entityTable = "attendance_records",
            entityId = "row-1",
        )
        assertFalse(HalaqatiRepository.isParallelizableChild(deleteAtt, null, emptySet(), emptySet()))
        assertNull(HalaqatiRepository.parallelConflictKey(deleteAtt, null))

        val patchRec = item(
            method = "PATCH",
            path = "/rest/v1/recitation_entries?id=eq.rec-1",
            body = JSONObject().put("mistakes", 2).toString(),
            entityTable = "recitation_entries",
            entityId = "rec-1",
        )
        assertNull(HalaqatiRepository.parallelConflictKey(patchRec, JSONObject(patchRec.body.orEmpty())))

        // POST with null body
        val nullBodyPost = item(
            method = "POST",
            path = "/rest/v1/attendance_records",
            body = null,
            entityTable = "attendance_records",
        )
        assertNull(HalaqatiRepository.parallelConflictKey(nullBodyPost, null))

        // POST with missing student_id
        val missingStudent = JSONObject().put("session_id", "s-1")
        val attMissingStudent = item(
            method = "POST",
            path = "/rest/v1/attendance_records",
            body = missingStudent.toString(),
            entityTable = "attendance_records",
        )
        assertNull(HalaqatiRepository.parallelConflictKey(attMissingStudent, missingStudent))

        // Education RPC with blank p_metric
        val blankMetric = JSONObject().put("p_session_id", "s-1").put("p_student_id", "st-1").put("p_metric", "  ")
        val eduBlank = item(
            method = "POST",
            path = "/rest/v1/rpc/rc_save_education_score_v12",
            body = blankMetric.toString(),
        )
        assertNull(HalaqatiRepository.parallelConflictKey(eduBlank, blankMetric))

        // Recitation with mismatched body.id vs entityId
        val mismatchedRec = JSONObject().put("id", "rec-A").put("session_id", "s-1")
        val recMismatchItem = item(
            method = "POST",
            path = "/rest/v1/recitation_entries",
            body = mismatchedRec.toString(),
            entityTable = "recitation_entries",
            entityId = "rec-B",
        )
        assertNull(HalaqatiRepository.parallelConflictKey(recMismatchItem, mismatchedRec))

        // Sard with only entityId and no (student_id, juz) must not collide with natural-key POST
        val sardOnlyId = JSONObject().put("id", "sard-1")
        val sardItem = item(
            method = "POST",
            path = "/rest/v1/sard_juz_approvals",
            body = sardOnlyId.toString(),
            entityTable = "sard_juz_approvals",
            entityId = "sard-1",
        )
        assertNull(HalaqatiRepository.parallelConflictKey(sardItem, sardOnlyId))

        // Pending or failed parent session blocks parallelism
        val childOfPending = item(
            method = "POST",
            path = "/rest/v1/attendance_records",
            body = fullAtt.toString(),
            entityTable = "attendance_records",
        )
        assertFalse(HalaqatiRepository.isParallelizableChild(childOfPending, fullAtt, setOf("s-1"), emptySet()))
        assertFalse(HalaqatiRepository.isParallelizableChild(childOfPending, fullAtt, emptySet(), setOf("s-1")))
    }

    @Test
    fun pushLockSerializesFlushCoordinatorsAndNeverDeadlocksWithFlushPool() {
        val pushLock = Any()
        val flushPool = Executors.newFixedThreadPool(4)
        val callers = Executors.newFixedThreadPool(4)
        val activeCoordinators = AtomicInteger(0)
        val maxConcurrentCoordinators = AtomicInteger(0)
        val completedBatches = AtomicInteger(0)
        val startGate = CountDownLatch(1)
        val doneLatch = CountDownLatch(4)
        try {
            repeat(4) { idx ->
                callers.submit {
                    assertTrue(startGate.await(5, TimeUnit.SECONDS))
                    synchronized(pushLock) {
                        val current = activeCoordinators.incrementAndGet()
                        maxConcurrentCoordinators.accumulateAndGet(current, ::maxOf)
                        try {
                            // Model reentrant rpcOrQueue -> flushQueue on the same thread
                            synchronized(pushLock) {
                                flushPool.invokeAll((0 until 4).map { worker ->
                                    Callable {
                                        // Workers never acquire pushLock
                                        Thread.sleep(5L)
                                        idx * 10 + worker
                                    }
                                })
                                completedBatches.incrementAndGet()
                            }
                        } finally {
                            activeCoordinators.decrementAndGet()
                        }
                    }
                    doneLatch.countDown()
                }
            }
            startGate.countDown()
            assertTrue("Flush coordinators must finish without deadlocking", doneLatch.await(10, TimeUnit.SECONDS))
            assertEquals(1, maxConcurrentCoordinators.get())
            assertEquals(4, completedBatches.get())
        } finally {
            callers.shutdownNow()
            flushPool.shutdownNow()
        }
    }

    @Test
    fun syncFlushEnvelopeBlocksStaleReportsDuringActiveMutationAndOnFailure() {
        val inFlight = AtomicInteger(0)
        val epoch = AtomicLong(10L)
        val memoCleared = AtomicBoolean(false)
        val inFlightDuringSignal = AtomicInteger(-1)

        // Before flush: report with captured epoch 10 is fresh.
        assertTrue(HalaqatiRepository.isReportFresh(10L, epoch.get(), inFlight.get(), pendingCount = 0))

        val pushed = HalaqatiRepository.runSyncFlushEnvelope(
            inFlightCounter = inFlight,
            hasWork = true,
            bumpStartEpoch = { epoch.incrementAndGet() },
            onFinallyBeforeRelease = {
                inFlightDuringSignal.set(inFlight.get())
                memoCleared.set(true)
                epoch.incrementAndGet()
            },
        ) {
            // Mid-flush: inFlight > 0 and epoch bumped; neither pre-flush nor mid-flush report may publish.
            assertEquals(1, inFlight.get())
            assertEquals(11L, epoch.get())
            assertFalse(HalaqatiRepository.isReportFresh(10L, epoch.get(), inFlight.get(), pendingCount = 0))
            assertFalse(HalaqatiRepository.isReportFresh(11L, epoch.get(), inFlight.get(), pendingCount = 0))
            3
        }

        assertEquals(3, pushed)
        assertEquals(1, inFlightDuringSignal.get())
        assertTrue(memoCleared.get())
        assertEquals(0, inFlight.get())
        assertEquals(12L, epoch.get())
        // Pre-flush report remains rejected; new post-flush report at epoch 12 is fresh.
        assertFalse(HalaqatiRepository.isReportFresh(10L, epoch.get(), inFlight.get(), pendingCount = 0))
        assertTrue(HalaqatiRepository.isReportFresh(12L, epoch.get(), inFlight.get(), pendingCount = 0))

        // Mid-flush failure still signals mutation and releases inFlight back to 0.
        var caught = false
        try {
            HalaqatiRepository.runSyncFlushEnvelope(
                inFlightCounter = inFlight,
                hasWork = true,
                bumpStartEpoch = { epoch.incrementAndGet() },
                onFinallyBeforeRelease = { epoch.incrementAndGet() },
            ) {
                throw IllegalStateException("simulated transient failure")
            }
        } catch (_: IllegalStateException) {
            caught = true
        }
        assertTrue(caught)
        assertEquals(0, inFlight.get())
        assertEquals(14L, epoch.get())

        // Empty queue does not bump epoch.
        val beforeEmpty = epoch.get()
        HalaqatiRepository.runSyncFlushEnvelope(
            inFlightCounter = inFlight,
            hasWork = false,
            bumpStartEpoch = { epoch.incrementAndGet() },
            onFinallyBeforeRelease = {},
        ) { 0 }
        assertEquals(beforeEmpty, epoch.get())
        assertEquals(0, inFlight.get())
    }
}
