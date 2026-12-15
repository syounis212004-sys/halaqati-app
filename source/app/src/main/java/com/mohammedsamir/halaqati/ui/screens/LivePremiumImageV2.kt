package com.mohammedsamir.halaqati.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.mohammedsamir.halaqati.BuildConfig
import com.mohammedsamir.halaqati.documents.reports.v2.nativepdf.NativeReportPdfV2
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticDownloadV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File

/** Rasterize a complete, watermarked page at 144 dpi, independent of preview zoom. */
internal object LivePremiumImageV2 {
    /** One entry owned by the preview, never the repository, Activity or persistent storage.
     * Only reached after fresh authorization, data and exact model verification. */
    internal class PreviewPdf(private val maxBytes: Int = 6 * 1024 * 1024) {
        private data class Key(val model: String, val compact: Boolean, val economic: Boolean,
                               val landscape: Boolean, val style: LivePremiumStyle, val native: Boolean)
        private val mutex = Mutex()
        private var last: Pair<Key, LivePremiumPdfDraftV2.Staged>? = null

        suspend fun obtain(model: String, compact: Boolean, economic: Boolean, landscape: Boolean,
                           style: LivePremiumStyle, native: Boolean = false, render: suspend () -> LivePremiumPdfDraftV2.Staged)
            : LivePremiumPdfDraftV2.Staged = mutex.withLock {
            val key = Key(model, compact, economic, landscape, style, native)
            last?.takeIf { it.first == key }?.let { return@withLock it.second }
            last = null
            val result = render()
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (result.bytes.size <= maxBytes) last = key to result
            result
        }
        suspend fun requireNative(model: String, compact: Boolean, economic: Boolean, landscape: Boolean, style: LivePremiumStyle): LivePremiumPdfDraftV2.Staged = mutex.withLock {
            check(BuildConfig.REPORT_V2_NATIVE_PDF_TRIAL)
            checkNotNull(last?.takeIf { it.first == Key(model, compact, economic, landscape, style, true) }?.second) { "NATIVE_PREVIEW_REQUIRED" }
        }
    }

    class PageOutOfRange(val count: Int) : IllegalArgumentException()

    /** One private staged file per mounted preview, not one rewrite per page.
     * The caller serializes access and owns close(); PdfRenderer owns its descriptor. */
    internal class PreviewPageReader private constructor(
        private val file: File, private val renderer: PdfRenderer, private val count: Int,
    ) : java.io.Closeable {
        private var closed = false

        @Synchronized
        fun bitmap(index: Int, forPrint: Boolean = false): Bitmap {
            check(!closed)
            if (index !in 0 until count) throw PageOutOfRange(count)
            renderer.openPage(index).use { page ->
                check(page.width in 1..1194 && page.height in 1..1194 && page.width * page.height <= 1_010_000)
                val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null,
                        if (forPrint) PdfRenderer.Page.RENDER_MODE_FOR_PRINT else PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap
                } catch (failure: Throwable) {
                    bitmap.recycle()
                    throw failure
                }
            }
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            try { renderer.close() } finally { file.delete() }
        }

        companion object {
            fun open(context: Context, staged: LivePremiumPdfDraftV2.Staged): PreviewPageReader {
                require(staged.bytes.isNotEmpty() && staged.bytes.size <= 32 * 1024 * 1024)
                val file = File.createTempFile("draft-page-", ".pdf", context.cacheDir)
                try {
                    file.writeBytes(staged.bytes)
                    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val renderer = try { PdfRenderer(descriptor) } catch (e: Throwable) {
                        descriptor.close()
                        throw e
                    }
                    try {
                        check(renderer.pageCount == staged.pageCount && staged.pageCount in 1..300)
                        // Android/Linux keeps the opened inode alive through the descriptor.
                        // Unlink immediately so a process crash cannot leave a named PDF cache file.
                        check(file.delete()) { "NATIVE_PREVIEW_TEMP_UNLINK" }
                        return PreviewPageReader(file, renderer, staged.pageCount)
                    } catch (e: Throwable) { renderer.close(); throw e }
                } catch (e: Throwable) {
                    file.delete()
                    throw e
                }
            }
        }
    }

    /** Single-page exports retain their existing guarded caller and PNG representation. */
    fun renderBitmap(context: Context, staged: LivePremiumPdfDraftV2.Staged, index: Int, forPrint: Boolean = false): Bitmap =
        PreviewPageReader.open(context, staged).use { it.bitmap(index, forPrint) }

    fun render(context: Context, staged: LivePremiumPdfDraftV2.Staged, index: Int): ByteArray {
        val bitmap = renderBitmap(context, staged, index, forPrint = true)
        try {
            val out = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            return out.toByteArray()
        } finally { bitmap.recycle() }
    }

    /** Explicit trial-only preview. Uses the same validated draft and bounded preview cache. */
    suspend fun prepareNative(context: Context, repo: HalaqatiRepository, ready: Generation.Ready,
                              settings: StudioSettings, pdf: PreviewPdf): LivePremiumPdfDraftV2.Staged = withContext(Dispatchers.IO) {
        check(BuildConfig.REPORT_V2_NATIVE_PDF_TRIAL && settings.paged && ready.draft.type != com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.GUARDIAN)
        val draft = ready.draft
        val reader = ReportStudioLiveReader(repo)
        val job = coroutineContext
        fun verify() {
            job.ensureActive()
            check(repo.currentUserId() == draft.accountId && repo.localMutationEpoch.value == draft.mutationEpoch && reader.revalidate(draft))
            job.ensureActive()
        }
        verify()
        check(LivePremiumModelV2.build(draft, reportStudioCatalog.getValue(draft.type), settings.request.name, settings.columns) == ready.model)
        pdf.obtain(ready.model, settings.compact, settings.economic, settings.landscape, settings.style, native = true) {
            val result = NativeReportPdfV2.stage(context, ready.model, settings.style, settings.compact, settings.economic, settings.landscape)
            coroutineContext.ensureActive()
            check(result.bytes.size <= 6 * 1024 * 1024) { "NATIVE_PREVIEW_SIZE_LIMIT" }
            LivePremiumPdfDraftV2.Staged(result.bytes, result.pages)
        }.also { verify(); coroutineContext.ensureActive() }
    }

    /** A null page means the complete PDF. Only a published URI may leave the app. */
    suspend fun publish(
        context: Context, repo: HalaqatiRepository, draft: LiveReportDraft,
        title: String, scopeName: String, modelJson: String, compact: Boolean,
        economic: Boolean, landscape: Boolean, imagePage: Int?, share: Boolean, style: LivePremiumStyle = LivePremiumStyle(),
        monthly: com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2 = com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2(),
        pdf: PreviewPdf = PreviewPdf(), native: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        if (native) check(BuildConfig.REPORT_V2_NATIVE_PDF_TRIAL && draft.type != com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.GUARDIAN)
        if (draft.type == com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.GUARDIAN) {
            require(!draft.studentId.isNullOrBlank() && draft.rows.all { it.studentId == draft.studentId })
        }
        val reader = ReportStudioLiveReader(repo)
        val job = coroutineContext
        fun verify() {
            job.ensureActive()
            check(repo.currentUserId() == draft.accountId && reader.revalidate(draft))
            job.ensureActive()
        }
        verify()
        check(LivePremiumModelV2.build(draft, title, scopeName,monthly) == modelJson)
        val staged = if (native) pdf.requireNative(modelJson, compact, economic, landscape, style) else pdf.obtain(modelJson, compact, economic, landscape, style) {
            LivePremiumPdfDraftV2.stage(context, modelJson, compact, economic, landscape, style)
        }
        job.ensureActive()
        val bytes = if (imagePage == null) staged.bytes else render(context, staged, imagePage - 1)
        val mime = if (imagePage == null) "application/pdf" else "image/png"
        val saved = LiveDiagnosticDownloadV2.publishWithUri(
            context, draft, bytes, if (imagePage == null) "pdf" else "png", mime, ::verify
        )
        if (share) {
            verify()
            withContext(Dispatchers.Main.immediate) {
                check(repo.currentUserId() == draft.accountId)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, saved.uri)
                    clipData = ClipData.newRawUri(saved.name, saved.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    context.startActivity(Intent.createChooser(send, "مشاركة مسودة التقرير"))
                } catch (_: android.content.ActivityNotFoundException) {
                    Unit
                }
            }
        }
        saved.name
    }
}
