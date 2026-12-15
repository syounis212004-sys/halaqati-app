package com.mohammedsamir.halaqati.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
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
    /** One entry owned by a verified generation, never an Activity or persistent storage.
     * Only reached after fresh authorization, data and exact model verification. */
    internal class PreviewPdf(private val maxBytes: Int = 6 * 1024 * 1024) {
        internal data class Key(val model: String, val compact: Boolean, val economic: Boolean,
                                val landscape: Boolean, val style: LivePremiumStyle)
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
                        landscape: Boolean, style: LivePremiumStyle): Boolean =
                owner === cache && key == Key(model, compact, economic, landscape, style)
        }

        private val mutex = Mutex()
        private var last: Pair<Key, Prepared>? = null

        suspend fun prepare(model: String, compact: Boolean, economic: Boolean, landscape: Boolean,
                            style: LivePremiumStyle, render: suspend () -> LivePremiumPdfDraftV2.Staged)
            : Prepared = mutex.withLock {
            val key = Key(model, compact, economic, landscape, style)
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
            : LivePremiumPdfDraftV2.Staged = prepare(model, compact, economic, landscape, style, render).staged
    }

    class PageOutOfRange(val count: Int) : IllegalArgumentException()

    fun render(context: Context, staged: LivePremiumPdfDraftV2.Staged, index: Int): ByteArray {
        if (index !in 0 until staged.pageCount) throw PageOutOfRange(staged.pageCount)
        val file = File.createTempFile("draft-page-", ".pdf", context.cacheDir)
        try {
            file.writeBytes(staged.bytes)
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try { PdfRenderer(descriptor) } catch (e: Throwable) {
                descriptor.close()
                throw e
            }
            renderer.use {
                check(it.pageCount == staged.pageCount)
                it.openPage(index).use { page ->
                    check(page.width in 1..1194 && page.height in 1..1194 && page.width * page.height <= 1_010_000)
                    val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val out = ByteArrayOutputStream()
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                        return out.toByteArray()
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            file.delete()
        }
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
    ): String = withContext(Dispatchers.IO) {
        if (draft.type == com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2.GUARDIAN) {
            require(!draft.studentId.isNullOrBlank() && draft.rows.all { it.studentId == draft.studentId })
        }
        val reader = ReportStudioLiveReader(repo)
        val job = coroutineContext
        fun verify() {
            job.ensureActive()
            android.os.Trace.beginSection("ReportStudio.exportVerify")
            try { check(repo.currentUserId() == draft.accountId && reader.revalidate(draft)) }
            finally { android.os.Trace.endSection() }
            job.ensureActive()
        }
        if (prepared != null) check(prepared.matches(pdf, modelJson, compact, economic, landscape, style))
        // The paged preview already staged the exact bytes. No new print job for PDF saving.
        // The two publication checks still run before writing and before visibility; share checks again.
        if (prepared == null || imagePage != null) verify()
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
        saved.name
    }
}
