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
import com.mohammedsamir.halaqati.data.PerfLog
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticDownloadV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.model.UserRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException

/** Rasterize a complete, watermarked page at 144 dpi, independent of preview zoom. */
internal object LivePremiumImageV2 {
    @Volatile private var lastNativeFallbackReason: String? = null

    internal fun nativeFallbackReason(
        draft: LiveReportDraft, paged: Boolean, compact: Boolean, economic: Boolean,
        landscape: Boolean, style: LivePremiumStyle, api: Int = android.os.Build.VERSION.SDK_INT,
        trial: Boolean = BuildConfig.REPORT_V2_NATIVE_PDF_TRIAL,
        signedCandidate: Boolean = BuildConfig.REPORT_V2_NATIVE_PDF_CANDIDATE,
    ): String? {
        if (!paged) return "unpaged"
        if (api < 29) return "api:$api"
        if (draft.type == ReportTypeV2.GUARDIAN) return "guardian_type"
        if (draft.role == UserRole.GUARDIAN || draft.role == UserRole.STUDENT) return "guardian_role"
        if (trial) return null
        // The private release has direct rendering only for the verified layout and
        // four comprehensive report families. All other settings retain WebView.
        if (!signedCandidate) return "flag_off"
        if (api !in 35..36) return "api:$api"
        if (!landscape) return "orientation"
        if (compact) return "compact"
        if (economic) return "economic"
        if (draft.emeraldScope == null) return "unscoped"
        if (style != LivePremiumStyle()) return "style"
        if (draft.type !in setOf(ReportTypeV2.SUMMARY_COMPACT, ReportTypeV2.SUMMARY_ANALYTIC,
                ReportTypeV2.WEEKLY, ReportTypeV2.MONTHLY)) return "type:${draft.type.name}"
        return null
    }

    internal fun canUseNative(
        draft: LiveReportDraft, paged: Boolean, compact: Boolean, economic: Boolean,
        landscape: Boolean, style: LivePremiumStyle, api: Int = android.os.Build.VERSION.SDK_INT,
        trial: Boolean = BuildConfig.REPORT_V2_NATIVE_PDF_TRIAL,
        signedCandidate: Boolean = BuildConfig.REPORT_V2_NATIVE_PDF_CANDIDATE,
    ): Boolean {
        val reason = nativeFallbackReason(draft, paged, compact, economic, landscape, style, api, trial, signedCandidate)
        if (reason != null && lastNativeFallbackReason != reason) {
            lastNativeFallbackReason = reason
            PerfLog.record("pdf: native-skip:$reason", 0L)
        }
        return reason == null
    }
    /** One entry owned by a verified generation, never an Activity or persistent storage.
     * Only reached after fresh authorization, data and exact model verification. */
    internal class PreviewPdf(private val maxBytes: Int = 6 * 1024 * 1024) {
        internal data class Key(val model: String, val compact: Boolean, val economic: Boolean,
                                val landscape: Boolean, val style: LivePremiumStyle, val native: Boolean)
        internal class Prepared internal constructor(
            private val owner: PreviewPdf, private val key: Key, val staged: LivePremiumPdfDraftV2.Staged,
        ) {
            private val modelMutex = Mutex()
            private data class Checked(val draft:LiveReportDraft,val title:String,val scope:String,
                val columns:com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2)
            private var checked:Checked?=null
            suspend fun verifyModel(draft:LiveReportDraft,title:String,scope:String,
                columns:com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2,verify:()->Unit) = modelMutex.withLock {
                val expected=Checked(draft,title,scope,columns)
                if(checked!=expected) { verify(); checked=expected }
            }
            fun matches(cache: PreviewPdf, model: String, compact: Boolean, economic: Boolean,
                        landscape: Boolean, style: LivePremiumStyle, native: Boolean = false): Boolean =
                owner === cache && key == Key(model, compact, economic, landscape, style, native)
        }

        private val mutex = Mutex()
        private var last: Pair<Key, Prepared>? = null

        suspend fun prepare(model: String, compact: Boolean, economic: Boolean, landscape: Boolean,
                            style: LivePremiumStyle, native: Boolean = false, render: suspend () -> LivePremiumPdfDraftV2.Staged)
            : Prepared = mutex.withLock {
            val key = Key(model, compact, economic, landscape, style, native)
            last?.takeIf { it.first == key }?.let {
                return@withLock traceReportStage("pdfCacheHit") { it.second }
            }
            last = null
            val result = traceReportStage("pdfCacheMiss") { render() }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            Prepared(this, key, result).also {
                if (result.bytes.size <= maxBytes) last = key to it
            }
        }

        suspend fun obtain(model: String, compact: Boolean, economic: Boolean, landscape: Boolean,
                           style: LivePremiumStyle, render: suspend () -> LivePremiumPdfDraftV2.Staged)
            : LivePremiumPdfDraftV2.Staged = prepare(model, compact, economic, landscape, style, render = render).staged
    }

    class PageOutOfRange(val count: Int) : IllegalArgumentException()

    /** One private staged file per mounted preview, not one rewrite per page.
     * The caller serializes access and owns close(); PdfRenderer owns its descriptor. */
    internal class PreviewPageReader private constructor(
        private val ownedTempFile: File?, private val renderer: PdfRenderer, private val count: Int,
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
            try { renderer.close() } finally { ownedTempFile?.delete() }
        }

        companion object {
            fun open(context: Context, staged: LivePremiumPdfDraftV2.Staged): PreviewPageReader {
                val expectedSize = staged.bytes.size
                require(expectedSize in 1..(32 * 1024 * 1024))
                val cached = staged.cachedFile?.takeIf { it.isFile && it.length() == expectedSize.toLong() }
                if (cached != null) {
                    val descriptor = try {
                        ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY)
                    } catch (_: FileNotFoundException) {
                        null
                    }
                    if (descriptor != null) {
                        val renderer = try { PdfRenderer(descriptor) } catch (e: Throwable) {
                            descriptor.close()
                            throw e
                        }
                        try {
                            check(renderer.pageCount == staged.pageCount && staged.pageCount in 1..300)
                            // Staged still owns cachedFile; do not delete it when closing this reader.
                            return PreviewPageReader(ownedTempFile = null, renderer = renderer, count = staged.pageCount)
                        } catch (e: Throwable) { renderer.close(); throw e }
                    }
                }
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
                        return PreviewPageReader(ownedTempFile = file, renderer = renderer, count = staged.pageCount)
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
                              settings: StudioSettings, pdf: PreviewPdf): LivePremiumPdfDraftV2.Staged =
        prepareNativeArtifact(context, repo, ready, settings, pdf).staged

    suspend fun prepareNativeArtifact(context: Context, repo: HalaqatiRepository, ready: Generation.Ready,
                                      settings: StudioSettings, pdf: PreviewPdf): PreviewPdf.Prepared = withContext(Dispatchers.IO) {
        check(canUseNative(ready.draft, settings.paged, settings.compact, settings.economic,
            settings.landscape, settings.style))
        val draft = ready.draft
        val reader = ReportStudioLiveReader(repo)
        val job = coroutineContext
        fun verify() {
            job.ensureActive()
            check(repo.currentUserId() == draft.accountId && repo.localMutationEpoch.value == draft.mutationEpoch && reader.revalidate(draft))
            job.ensureActive()
        }
        verify()
        val title = reportStudioCatalog.getValue(draft.type)
        val proof = ready.verifiedModel
        if (proof != null) check(proof.matches(draft, title, settings.request.name, settings.columns, ready.model))
        else check(LivePremiumModelV2.build(draft, title, settings.request.name, settings.columns) == ready.model)
        pdf.prepare(ready.model, settings.compact, settings.economic, settings.landscape, settings.style, native = true) {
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
        pdf: PreviewPdf = PreviewPdf(),
        prepared: PreviewPdf.Prepared? = null,
        verifiedModel:LivePremiumModelV2.Verified?=null,
        native: Boolean = false,
    ): LiveDiagnosticDownloadV2.Published = withContext(Dispatchers.IO) {
        if (native) check(prepared != null && canUseNative(draft, paged = true, compact = compact,
            economic = economic, landscape = landscape, style = style))
        if (draft.type == com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.GUARDIAN) {
            require(!draft.studentId.isNullOrBlank() && draft.rows.all { it.studentId == draft.studentId })
        }
        val reader = ReportStudioLiveReader(repo)
        val job = coroutineContext
        var lastVerifiedAtMs = 0L
        fun verify() {
            job.ensureActive()
            check(repo.currentUserId() == draft.accountId)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if (lastVerifiedAtMs > 0L && nowMs - lastVerifiedAtMs < 10_000L) return
            android.os.Trace.beginSection("ReportStudio.exportVerify")
            try { check(reader.revalidate(draft)) }
            finally { android.os.Trace.endSection() }
            lastVerifiedAtMs = android.os.SystemClock.elapsedRealtime()
            job.ensureActive()
        }
        if (prepared != null) check(prepared.matches(pdf, modelJson, compact, economic, landscape, style, native))
        // The paged preview already staged the exact bytes. No new print job for PDF saving.
        // The two publication checks still run before writing and before visibility; share checks again.
        if (native || prepared == null || imagePage != null) verify()
        fun verifyModel() { check(LivePremiumModelV2.build(draft, title, scopeName,monthly) == modelJson) }
        traceReportStage("exportModelVerify") {
            if(verifiedModel!=null) check(verifiedModel.matches(draft,title,scopeName,monthly,modelJson))
            else if(prepared!=null) prepared.verifyModel(draft,title,scopeName,monthly,::verifyModel)
            else verifyModel()
        }
        val staged = prepared?.staged ?: pdf.obtain(modelJson, compact, economic, landscape, style) {
            LivePremiumPdfDraftV2.stage(context, modelJson, compact, economic, landscape, style)
        }
        job.ensureActive()
        val bytes = if (imagePage == null) staged.bytes else render(context, staged, imagePage - 1)
        val mime = if (imagePage == null) "application/pdf" else "image/png"
        val saved = traceReportStage("publishFile") {
            LiveDiagnosticDownloadV2.publishWithUri(
                context, draft, bytes, if (imagePage == null) "pdf" else "png", mime, ::verify
            )
        }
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
        saved
    }
}
