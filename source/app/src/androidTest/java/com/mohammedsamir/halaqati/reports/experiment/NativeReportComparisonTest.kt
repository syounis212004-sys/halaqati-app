package com.mohammedsamir.halaqati.reports.experiment

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.LiveReportRow
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPdfV2
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPlanV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.screens.LivePremiumPdfDraftV2
import com.mohammedsamir.halaqati.ui.screens.LivePremiumStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Same canonical input, paper, orientation and style. Synthetic fixture only.
 * Both paths include staging/validation. No publication and no real records.
 * Different visual layouts are expected; timing alone cannot approve migration.
 */
class NativeReportComparisonTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun compareNativeAndWebViewOnSameCanonicalModel() {
        val activity = compose.activity
        val runId = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("nativeReportRunId") ?: "manual"
        require(runId.matches(Regex("[A-Za-z0-9_-]{1,80}")))
        val style = LivePremiumStyle(cover = false, pattern = false, organizationLogos = false,
            includeDetails = true)
        runBlocking {
            for (count in listOf(20, 120, 1000)) {
                val rows = (1..count).map { i ->
                    LiveReportRow(studentId = "synthetic-$i", studentName = "طالب تجريبي $i",
                        sessionDate = "2026-12-15", detail = "البقرة ١–١٠",
                        sourceKind = "recitation", recordId = "record-$i")
                }
                val draft = LiveReportDraft(accountId = "synthetic-account", halaqaId = "synthetic-circle",
                    from = "2026-12-01", to = "2026-12-31", type = ReportTypeV2.RECITATION_LOG,
                    readAtMillis = 100L, rows = rows, binding = "synthetic-token",
                    role = UserRole.TEACHER, mutationEpoch = 1L)
                val json = LivePremiumModelV2.build(draft, "كشف التسميع التجريبي", "حلقة تجريبية")
                val plan = NativeReportPlanV2.project(json)
                val table = plan.tables.first { it.id == "records" }
                assertEquals(count, table.rows.size)
                val repeats = androidx.test.platform.app.InstrumentationRegistry.getArguments()
                    .getString("nativeReportRepeats")?.toIntOrNull()?.coerceIn(2, 30) ?: 2
                val nativeTimes = mutableListOf<Long>()
                val webTimes = mutableListOf<Long>()
                repeat(repeats + 1) { iteration ->
                    suspend fun native() {
                        val start = SystemClock.elapsedRealtime()
                        val result = NativeReportPdfV2.stage(activity, json, style,
                            compact = false, economic = false, landscape = true)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        if (iteration > 0) nativeTimes.add(elapsed)
                        assertTrue(result.pages > 0 && result.renderedCells >= count.toLong() * table.columns.size)
                        Log.i("NativeReportComparison", "run=$runId engine=native rows=$count iteration=$iteration ms=$elapsed pages=${result.pages} bytes=${result.bytes.size} cells=${result.renderedCells} measureMs=${result.measureMs} writeMs=${result.writeMs} verifyMs=${result.verifyMs} nativeHeapBytes=${android.os.Debug.getNativeHeapAllocatedSize()}")
                    }
                    suspend fun web() {
                        val start = SystemClock.elapsedRealtime()
                        val result = LivePremiumPdfDraftV2.stage(activity, json, false, false, true, style)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        if (iteration > 0) webTimes.add(elapsed)
                        assertTrue(result.pageCount > 0 && result.bytes.isNotEmpty())
                        Log.i("NativeReportComparison", "run=$runId engine=web rows=$count iteration=$iteration ms=$elapsed pages=${result.pageCount} bytes=${result.bytes.size} nativeHeapBytes=${android.os.Debug.getNativeHeapAllocatedSize()}")
                    }
                    // Discard first warm-up; alternate order. Heap values are process snapshots, not peak RSS.
                    if (iteration % 2 == 0) { native(); web() } else { web(); native() }
                }
                fun percentile(values: List<Long>, q: Double): Long = values.sorted()[(kotlin.math.ceil(q * values.size).toInt() - 1).coerceIn(0, values.lastIndex)]
                Log.i("NativeReportComparison", "run=$runId summary rows=$count n=$repeats nativeP50=${percentile(nativeTimes,0.50)} webP50=${percentile(webTimes,0.50)} nativeP95=${percentile(nativeTimes,0.95)} webP95=${percentile(webTimes,0.95)} smoke=${repeats < 20}")
            }
        }
    }
    @Test fun nativeDefaultDecorationsPaperAndEconomicModes() = runBlocking {
        val activity = compose.activity
        val image = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
        val logo = try {
            image.eraseColor(android.graphics.Color.GREEN)
            val out = java.io.ByteArrayOutputStream()
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
            "data:image/png;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        } finally { image.recycle() }
        val row = LiveReportRow("synthetic", "طالب تجريبي", "2026-12-15", "البقرة ١–١٠", sourceKind = "recitation")
        val draft = LiveReportDraft("synthetic-account", "synthetic-circle", "2026-12-01", "2026-12-31",
            ReportTypeV2.RECITATION_LOG, 100L, listOf(row), "synthetic-token", UserRole.TEACHER, 1L,
            emeraldBranding = com.mohammedsamir.halaqati.data.report.EmeraldBranding("حلقة تجريبية", logo, "مركز تجريبي", null))
        val model = LivePremiumModelV2.build(draft, "تقرير تجريبي", "حلقة تجريبية")
        val plan = NativeReportPlanV2.project(model)
        assertEquals(2, plan.brands.size)
        fun sheetCorner(bytes: ByteArray): Int {
            val file = java.io.File.createTempFile("palette-check-", ".pdf", activity.cacheDir)
            try {
                file.writeBytes(bytes)
                val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try { android.graphics.pdf.PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
                return renderer.use {
                    it.openPage(0).use { page ->
                        val bitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            bitmap.getPixel(2, 2)
                        } finally { bitmap.recycle() }
                    }
                }
            } finally { file.delete() }
        }
        for (paper in listOf("A4", "A3", "Letter")) {
            val style = LivePremiumStyle(paper = paper)
            val normal = NativeReportPdfV2.stage(activity, model, style, false, false, false)
            val plain = NativeReportPdfV2.stage(activity, model, style.copy(cover = false), false, false, false)
            assertEquals(plain.pages + 1, normal.pages)
            assertEquals(plain.renderedCells, normal.renderedCells)
            val economic = NativeReportPdfV2.stage(activity, model, style.copy(cover = false), true, true, true)
            assertTrue(economic.bytes.isNotEmpty())
            val emeraldCorner = sheetCorner(plain.bytes)
            assertTrue(android.graphics.Color.green(emeraldCorner) > android.graphics.Color.red(emeraldCorner))
            assertEquals(android.graphics.Color.WHITE, sheetCorner(economic.bytes))
            // Cover remains a separate page even on the shortest landscape sheet.
            // A disabled pattern/header may not disable the metadata or draft status.
            val economicCover = NativeReportPdfV2.stage(activity, model,
                style.copy(pattern = false, showHeader = false, showFooter = false, margins = "wide"),
                compact = true, economic = true, landscape = true)
            val economicWidePlain = NativeReportPdfV2.stage(activity, model,
                style.copy(cover = false, pattern = false, showHeader = false, showFooter = false, margins = "wide"),
                compact = true, economic = true, landscape = true)
            assertEquals(economicWidePlain.pages + 1, economicCover.pages)
            assertEquals(economicWidePlain.renderedCells, economicCover.renderedCells)
            assertEquals(android.graphics.Color.WHITE, sheetCorner(economicCover.bytes))
        }
    }
    @Test fun categoryChipPaletteAppearsOnlyInColorPdf() = runBlocking {
        val activity = compose.activity
        val date = "2026-12-15"
        val session = "synthetic-session"
        val labels = listOf("سنابل", "رواد", "براعم", "فئة تجريبية")
        val students = labels.mapIndexed { index, label ->
            com.mohammedsamir.halaqati.data.report.EmeraldRosterStudent(
                "synthetic-$index", "طالب تجريبي $index", "general_hifz", label)
        }
        val records = students.mapIndexed { index, student ->
            LiveReportRow(student.id, student.name, date, "حاضر", sourceKind = "attendance",
                recordId = "synthetic-record-$index", sessionId = session, recordedAttendance = "present")
        }
        val draft = LiveReportDraft("synthetic-account", "synthetic-circle", date, date,
            ReportTypeV2.ATTENDANCE, 100L, records, "synthetic-token", UserRole.TEACHER, 1L,
            emeraldScope = com.mohammedsamir.halaqati.data.report.EmeraldScopeEvidence(
                students, listOf(date), listOf(session)))
        val model = LivePremiumModelV2.build(draft, "تقرير تجريبي", "حلقة تجريبية")
        val style = LivePremiumStyle(cover = false, pattern = false, organizationLogos = false)
        val colors = setOf(0xffe5f0d4.toInt(), 0xffdceaf8.toInt(), 0xfff8e9d0.toInt(), 0xffdceee3.toInt())
        fun presentChipColors(bytes: ByteArray): Set<Int> {
            val file = java.io.File.createTempFile("chip-check-", ".pdf", activity.cacheDir)
            try {
                file.writeBytes(bytes)
                val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = try { android.graphics.pdf.PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
                val seen = mutableSetOf<Int>()
                renderer.use { pdf ->
                    for (index in 0 until pdf.pageCount) {
                        pdf.openPage(index).use { page ->
                            val bitmap = android.graphics.Bitmap.createBitmap(
                                page.width, page.height, android.graphics.Bitmap.Config.ARGB_8888)
                            try {
                                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val pixels = IntArray(bitmap.width * bitmap.height)
                                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                                for (pixel in pixels) if (pixel in colors) seen.add(pixel)
                            } finally { bitmap.recycle() }
                        }
                    }
                }
                return seen
            } finally { file.delete() }
        }
        val colored = NativeReportPdfV2.stage(activity, model, style, false, false, true)
        val economy = NativeReportPdfV2.stage(activity, model, style, false, true, true)
        assertEquals(colored.renderedCells, economy.renderedCells)
        assertEquals(colors, presentChipColors(colored.bytes))
        assertTrue(presentChipColors(economy.bytes).isEmpty())
    }
    @Test fun nativePreviewAndPrivateDraftSaveReuseVerifiedBytes() = runBlocking {
        val activity = compose.activity
        val draft = LiveReportDraft("synthetic", "synthetic", "2026-12-01", "2026-12-31",
            ReportTypeV2.ATTENDANCE, 123L, emptyList(), "fixture", UserRole.TEACHER, 1L)
        val model = LivePremiumModelV2.build(draft, "اختبار حفظ محلي", "حلقة اختبار")
        val style = LivePremiumStyle()
        val cache = com.mohammedsamir.halaqati.ui.screens.LivePremiumImageV2.PreviewPdf()
        var renders = 0
        val preview = cache.prepare(model, false, false, false, style, native = true) {
            renders++
            val result = NativeReportPdfV2.stage(activity, model, style, false, false, false)
            LivePremiumPdfDraftV2.Staged(result.bytes, result.pages)
        }
        val pages = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.mohammedsamir.halaqati.ui.screens.StagedPdfPages.open(activity.cacheDir, preview.staged)
        }
        try {
            val bitmap = pages.page(0)
            try { assertTrue(bitmap.width > 0 && bitmap.height > 0) } finally { bitmap.recycle() }
        } finally { pages.close() }
        val same = cache.prepare(model, false, false, false, style, native = true) { error("Native PDF generated twice") }
        assertTrue(same === preview)
        assertEquals(1, renders)
        assertTrue(!same.matches(cache, model, false, false, false, style))
        assertTrue(!same.matches(cache, model, false, false, false, style.copy(bold = true), native = true))

        // Real app-local draft publication, synthetic authorized path only.
        // No external recipient receives the file; local source makes no network claims.
        val exporter = com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticDownloadV2
        var checks = 0
        val saved = exporter.publishWithUri(activity, draft, preview.staged.bytes, "pdf", "application/pdf") { checks++ }
        try {
            assertEquals(2, checks)
            val actual = activity.contentResolver.openInputStream(saved.uri)?.use { it.readBytes() }
            assertTrue(actual != null && actual.contentEquals(preview.staged.bytes))
            assertEquals("application/pdf", activity.contentResolver.getType(saved.uri))
        } finally {
            assertEquals(1, activity.contentResolver.delete(saved.uri, null, null))
        }
        val revoked = IllegalStateException("synthetic authorization revoked before export")
        val result = runCatching {
            exporter.publishWithUri(activity, draft, preview.staged.bytes, "pdf", "application/pdf") {
                if (++checks == 4) throw revoked
            }
        }
        assertEquals(4, checks)
        assertTrue(result.exceptionOrNull() === revoked)
    }

    @Test fun previewReaderReusesUnlinkedFileAndClosesSafely() = runBlocking {
        val activity = compose.activity
        val row = LiveReportRow("synthetic", "طالب تجريبي", "2026-12-15", "سجل تجريبي", sourceKind = "recitation")
        val draft = LiveReportDraft("synthetic-account", "synthetic-circle", "2026-12-01", "2026-12-31",
            ReportTypeV2.RECITATION_LOG, 100L, listOf(row), "synthetic-token", UserRole.TEACHER, 1L)
        val model = LivePremiumModelV2.build(draft, "تقرير تجريبي", "حلقة تجريبية")
        val native = NativeReportPdfV2.stage(activity, model, LivePremiumStyle(), false, false, false)
        assertTrue(native.pages >= 2)
        fun files() = activity.cacheDir.listFiles()?.filter { it.name.startsWith("draft-page-") }?.map { it.name }?.toSet().orEmpty()
        val before = files()
        val staged = LivePremiumPdfDraftV2.Staged(native.bytes, native.pages)
        val style = LivePremiumStyle()
        val cache = com.mohammedsamir.halaqati.ui.screens.LivePremiumImageV2.PreviewPdf()
        val web = cache.prepare(model, false, false, false, style) {
            LivePremiumPdfDraftV2.Staged(byteArrayOf(42), 1)
        }
        val direct = cache.prepare(model, false, false, false, style, native = true) { staged }
        val same = cache.prepare(model, false, false, false, style, native = true) {
            error("Visible direct PDF must not be re-rendered")
        }
        assertTrue(direct === same && direct.staged === staged)
        assertTrue(direct.matches(cache, model, false, false, false, style, native = true))
        assertTrue(!web.matches(cache, model, false, false, false, style, native = true))
        assertTrue(!direct.matches(cache, model, false, false, false, style))
        val reader = com.mohammedsamir.halaqati.ui.screens.LivePremiumImageV2.PreviewPageReader.open(activity, staged)
        try {
            assertEquals(before, files())
            for (index in listOf(0, 1, 0)) {
                val bitmap = reader.bitmap(index)
                try { assertTrue(bitmap.width > 0 && bitmap.height > 0) }
                finally { bitmap.recycle() }
            }
            assertTrue(runCatching { reader.bitmap(native.pages) }.isFailure)
        } finally { reader.close() }
        reader.close()
        assertEquals(before, files())
        assertTrue(runCatching { reader.bitmap(0) }.isFailure)
    }
}
