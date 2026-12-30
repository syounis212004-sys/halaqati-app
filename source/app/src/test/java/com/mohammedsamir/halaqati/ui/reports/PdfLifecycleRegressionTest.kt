package com.mohammedsamir.halaqati.ui.reports

import com.mohammedsamir.halaqati.data.PerfLog
import com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PdfLifecycleRegressionTest {

    private fun tempCacheDir(): File = Files.createTempDirectory("halaqati-pdf-lifecycle-test").toFile()

    @Test
    fun purgeDraftFilesDeletesAllDraftPdfsAndPreservesUnrelatedCacheFiles() {
        val cacheDir = tempCacheDir()
        try {
            val draft1 = File.createTempFile(LivePremiumPdfDraftV2.DRAFT_FILE_PREFIX, LivePremiumPdfDraftV2.DRAFT_FILE_SUFFIX, cacheDir)
            val draft2 = File.createTempFile(LivePremiumPdfDraftV2.DRAFT_FILE_PREFIX, LivePremiumPdfDraftV2.DRAFT_FILE_SUFFIX, cacheDir)
            val unrelatedPdf = File(cacheDir, "unrelated-export.pdf").apply { writeText("keep-me") }
            val unrelatedImg = File(cacheDir, "avatar-cache.png").apply { writeText("keep-img") }
            val wrongSuffix = File(cacheDir, "${LivePremiumPdfDraftV2.DRAFT_FILE_PREFIX}notes.txt").apply { writeText("keep-txt") }

            val tokenBefore = LivePremiumPdfDraftV2.currentSessionToken()
            val deleted = LivePremiumPdfDraftV2.purgeDraftFiles(cacheDir)

            assertTrue("Session token must advance on purge", LivePremiumPdfDraftV2.currentSessionToken() > tokenBefore)
            assertTrue("Both draft PDFs must be deleted", deleted >= 2)
            assertFalse(draft1.exists())
            assertFalse(draft2.exists())
            assertTrue(unrelatedPdf.exists())
            assertTrue(unrelatedImg.exists())
            assertTrue(wrongSuffix.exists())
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun cacheReplacementAndReleaseDeleteSupersededDraftFiles() {
        val cacheDir = tempCacheDir()
        try {
            val first = File.createTempFile(LivePremiumPdfDraftV2.DRAFT_FILE_PREFIX, LivePremiumPdfDraftV2.DRAFT_FILE_SUFFIX, cacheDir)
                .apply { writeText("%PDF-1.4 first") }
            val second = File.createTempFile(LivePremiumPdfDraftV2.DRAFT_FILE_PREFIX, LivePremiumPdfDraftV2.DRAFT_FILE_SUFFIX, cacheDir)
                .apply { writeText("%PDF-1.4 second") }

            LivePremiumPdfDraftV2.trackAndReplace("test-preview", first)
            assertTrue(first.exists())

            LivePremiumPdfDraftV2.trackAndReplace("test-preview", second)
            assertFalse("Replaced draft file must be deleted", first.exists())
            assertTrue("Newest draft file must stay intact", second.exists())

            val released = LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
            assertTrue(released >= 1)
            assertFalse("Released draft file must be deleted on preview close/clear", second.exists())
        } finally {
            LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun cancelledAndPostSignOutInFlightGenerationsNeverLeakTempFiles() {
        val cacheDir = tempCacheDir()
        try {
            // Case 1: explicit CancellationException during generation
            var createdOnCancel: File? = null
            var cancelled = false
            try {
                LivePremiumPdfDraftV2.withDraftFileLifecycle(cacheDir, trackKey = "cancel-test") { file ->
                    createdOnCancel = file
                    file.writeText("%PDF-1.4 partial")
                    throw CancellationException("user closed report")
                }
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
            assertEquals(false, createdOnCancel?.exists())
            assertEquals(0, remainingDraftCount(cacheDir))

            // Case 2: signOut / purgeDraftFiles races while generation is in flight
            var createdDuringSignOut: File? = null
            var invalidated = false
            try {
                LivePremiumPdfDraftV2.withDraftFileLifecycle(cacheDir, trackKey = "signout-race-test") { file ->
                    createdDuringSignOut = file
                    // Simulate signOut() purging cacheDir while generation is mid-flight,
                    // then the renderer finishes writing bytes to `file`.
                    LivePremiumPdfDraftV2.purgeDraftFiles(cacheDir)
                    file.writeText("%PDF-1.4 late-write-after-signout")
                    "done"
                }
            } catch (_: CancellationException) {
                invalidated = true
            }
            assertTrue("In-flight generation must abort when session token changes", invalidated)
            assertEquals(false, createdDuringSignOut?.exists())
            assertEquals("No orphaned PDF may survive post-signOut race", 0, remainingDraftCount(cacheDir))
        } finally {
            LivePremiumPdfDraftV2.releaseAllTrackedDrafts()
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun perfLogRecordsSyncAndPdfDiagnostics() {
        PerfLog.record("sync: flush pushed=5 seq=1 par=4 http=5", 42L)
        PerfLog.record("pdf: stage-total mem=12MB->14MB kept=true", 180L)
        val names = PerfLog.snapshot().map { it.name }
        assertTrue(names.any { it.startsWith("sync: flush pushed=5 seq=1 par=4 http=5") })
        assertTrue(names.any { it.startsWith("pdf: stage-total mem=12MB->14MB kept=true") })
    }

    private fun remainingDraftCount(cacheDir: File): Int =
        cacheDir.listFiles { _, name ->
            name.startsWith(LivePremiumPdfDraftV2.DRAFT_FILE_PREFIX) && name.endsWith(LivePremiumPdfDraftV2.DRAFT_FILE_SUFFIX)
        }?.size ?: 0
}
