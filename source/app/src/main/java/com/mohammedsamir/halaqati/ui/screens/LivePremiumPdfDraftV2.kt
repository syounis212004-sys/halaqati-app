package com.mohammedsamir.halaqati.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.HalaqatiWebViewPdfWriter
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentInfo
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import com.mohammedsamir.halaqati.data.PerfLog
import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.ceil

/** Android WebView PDF of the exact measured Premium host. No legacy renderer or print-anyway
 * fallback. A measured count mismatch, failed font/layout gate or invalid PDF blocks saving. */
internal object LivePremiumPdfDraftV2 {
    internal const val DRAFT_FILE_PREFIX = "premium-v2-draft-"
    internal const val DRAFT_FILE_SUFFIX = ".pdf"
    private const val ACTIVE_DRAFT_KEY = "active-preview"

    private val sessionToken = AtomicLong(0L)
    private val trackedDrafts = ConcurrentHashMap<String, File>()

    data class Staged(val bytes:ByteArray,val pageCount:Int,val cachedFile:File?=null)

    internal fun currentSessionToken(): Long = sessionToken.get()

    internal fun isDraftFile(file: File?): Boolean =
        file != null && file.name.startsWith(DRAFT_FILE_PREFIX) && file.name.endsWith(DRAFT_FILE_SUFFIX)

    internal fun deleteDraftFile(file: File?): Boolean =
        if (isDraftFile(file)) runCatching { file?.delete() == true }.getOrDefault(false) else false

    /** Replaces any previous tracked draft for [key] and deletes the superseded temp file. */
    internal fun trackAndReplace(key: String, newFile: File): File? {
        val previous = trackedDrafts.put(key, newFile)
        if (previous != null && previous.absolutePath != newFile.absolutePath) {
            deleteDraftFile(previous)
        }
        return previous
    }

    internal fun releaseTrackedDraft(key: String): Boolean {
        val existing = trackedDrafts.remove(key) ?: return false
        return deleteDraftFile(existing)
    }

    /** Deletes all tracked preview draft files (called on preview close, reset, or ViewModel clear). */
    internal fun releaseAllTrackedDrafts(): Int {
        var deleted = 0
        for (key in trackedDrafts.keys.toList()) {
            val file = trackedDrafts.remove(key)
            if (deleteDraftFile(file)) deleted++
        }
        return deleted
    }

    /**
     * Bumps the session token to invalidate any in-flight generation and deletes all
     * `premium-v2-draft-*.pdf` files in [cacheDir] without touching unrelated cache files.
     */
    internal fun purgeDraftFiles(cacheDir: File): Int {
        sessionToken.incrementAndGet()
        var deleted = releaseAllTrackedDrafts()
        runCatching {
            cacheDir.listFiles { dir, name ->
                dir == cacheDir && name.startsWith(DRAFT_FILE_PREFIX) && name.endsWith(DRAFT_FILE_SUFFIX)
            }?.forEach { draft ->
                if (draft.isFile && draft.delete()) deleted++
            }
        }
        return deleted
    }

    internal fun purgeAllDraftFiles(context: Context): Int = purgeDraftFiles(context.cacheDir)

    /**
     * Guards a temp draft file with the atomic [sessionToken]. If [block] throws (including
     * [CancellationException]) or [purgeDraftFiles] invalidated the session while [block] was running,
     * the newly created file is deleted in `finally` so no orphan survives sign-out or cancellation.
     */
    internal fun <T> withDraftFileLifecycle(
        cacheDir: File,
        trackKey: String? = ACTIVE_DRAFT_KEY,
        block: (File) -> T,
    ): Pair<File, T> {
        val tokenAtStart = sessionToken.get()
        val file = File.createTempFile(DRAFT_FILE_PREFIX, DRAFT_FILE_SUFFIX, cacheDir)
        var keepFile = false
        try {
            val result = block(file)
            if (sessionToken.get() != tokenAtStart) {
                throw CancellationException("PDF_SESSION_INVALIDATED")
            }
            keepFile = true
            if (trackKey != null) {
                trackAndReplace(trackKey, file)
                if (sessionToken.get() != tokenAtStart) {
                    keepFile = false
                    trackedDrafts.remove(trackKey, file)
                    throw CancellationException("PDF_SESSION_INVALIDATED")
                }
            }
            return file to result
        } finally {
            if (!keepFile) runCatching { file.delete() }
        }
    }

    private fun usedMemoryMb(): Long {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
    }

    private tailrec fun activity(context:Context):Activity=when(context){
        is Activity->context
        is ContextWrapper->activity(context.baseContext)
        else->error("ACTIVITY_REQUIRED")
    }

    private suspend fun evaluate(view:WebView,script:String):Int=suspendCancellableCoroutine{cont->
        view.evaluateJavascript(script){raw->
            if(cont.isActive)cont.resume(raw?.toIntOrNull()?:0)
        }
    }

    private suspend fun measuredCount(view:WebView,hash:String):Int=withTimeout(30000L){
        val script="""(function(){const r=document.getElementById('preview');if(!r)return 0;
          if(r.dataset.state==='failed')return -1;if(r.dataset.state!=='ready')return 0;
          const n=Number(r.dataset.pageCount),s=[...r.querySelectorAll('.sheet')];
          if(r.dataset.mode!=='paged'||!Number.isSafeInteger(n)||n<1||n>300||s.length!==n||Number(r.dataset.fragmentCount)<1)return -1;
          return s.every(p=>{const a=p.querySelector('[data-diagnostic="true"]');return a&&a.dataset.contentHash==='$hash';})?n:-1;})()"""
        var n=0
        while(n==0){
            n=withTimeout(3000L){evaluate(view,script)}
            check(n>=0){"PREMIUM_MEASUREMENT_FAILED"}
            if(n==0)delay(25)
        }
        n
    }

    private suspend fun print(view:WebView,file:File,media:PrintAttributes.MediaSize,expected:Int):Unit=withTimeout(45000L){
        suspendCancellableCoroutine<Unit>{cont->
            val adapter=view.createPrintDocumentAdapter("Halaqati V2 draft")
            val descriptor=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_READ_WRITE)
            val attrs=PrintAttributes.Builder()
                .setMediaSize(media)
                .setResolution(PrintAttributes.Resolution("halaqati-v2","Halaqati V2",600,600))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR).build()
            val handle=HalaqatiWebViewPdfWriter.write(adapter,attrs,descriptor,object:HalaqatiWebViewPdfWriter.Callback{
                override fun onSuccess(info:PrintDocumentInfo?,pages:Array<PageRange>?){
                    if(!cont.isActive)return
                    val count=info?.pageCount?:-1
                    if(count>=0&&count!=expected)cont.resumeWithException(IllegalStateException("PRINT_LAYOUT_COUNT_MISMATCH"))
                    else cont.resume(Unit)
                }
                override fun onFailure(message:String?){if(cont.isActive)cont.resumeWithException(IllegalStateException("PREMIUM_PRINT_FAILED"))}
                override fun onCancelled(){if(cont.isActive)cont.resumeWithException(IllegalStateException("PREMIUM_PRINT_CANCELLED"))}
            })
            cont.invokeOnCancellation{
                if(Looper.myLooper()==Looper.getMainLooper())handle.cancel()
                else Handler(Looper.getMainLooper()).post{handle.cancel()}
            }
        }
    }

    private fun pruneStaleDraftFiles(cacheDir:File){
        val cutoff=System.currentTimeMillis()-3_600_000L
        runCatching{
            cacheDir.listFiles{dir,name->dir==cacheDir&&name.startsWith(DRAFT_FILE_PREFIX)&&name.endsWith(DRAFT_FILE_SUFFIX)}
                ?.forEach{old->if(old.isFile&&old.lastModified()<cutoff)old.delete()}
        }
    }

    internal suspend fun stage(context:Context,modelJson:String,compact:Boolean,economic:Boolean,landscape:Boolean,style:LivePremiumStyle=LivePremiumStyle(),
        onStage: ((String) -> Unit)? = null
    ):Staged=withContext(Dispatchers.IO){
        val totalStart = System.nanoTime()
        var stageStart = totalStart
        val memBeforeMb = usedMemoryMb()
        fun markStage(stageName: String) {
            val now = System.nanoTime()
            val elapsedMs = (now - stageStart) / 1_000_000L
            stageStart = now
            PerfLog.record("pdf: $stageName", elapsedMs)
            onStage?.invoke(stageName)
        }
        val tokenAtStart = sessionToken.get()
        val plan=DocumentModelP6BridgeV2.adaptLiveDiagnostic(modelJson)
        check(!plan.official&&plan.table.provenance.requiresDraftWatermark)
        val paper = when(style.paper) {
            "A4" -> PrintAttributes.MediaSize.ISO_A4
            "A3" -> PrintAttributes.MediaSize.ISO_A3
            "Letter" -> PrintAttributes.MediaSize.NA_LETTER
            else -> error("INVALID_PAPER")
        }
        val media = if (landscape) paper.asLandscape() else paper.asPortrait()
        pruneStaleDraftFiles(context.cacheDir)
        val file=File.createTempFile(DRAFT_FILE_PREFIX,DRAFT_FILE_SUFFIX,context.cacheDir)
        var keepFile=false
        try{
            markStage("bridgeAndSetupMs")
            val expected=withContext(Dispatchers.Main.immediate){
                val owner=activity(context)
                check(!owner.isFinishing&&!owner.isDestroyed)
                val root=owner.window.decorView as ViewGroup
                val density=owner.resources.displayMetrics.density
                val w=ceil(ceil(media.widthMils * 96.0 / 1000) * density).toInt()
                val h=ceil(ceil(media.heightMils * 96.0 / 1000) * density).toInt()
                val host=FrameLayout(owner).apply{
                    isClickable=false;isFocusable=false
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    translationX=-(w+4000).toFloat()
                }
                val view=createLivePremiumWebView(owner,modelJson,compact,economic,true,landscape,zoom=false,style=style)
                try{
                    view.settings.useWideViewPort=true;view.settings.loadWithOverviewMode=false
                    host.addView(view,FrameLayout.LayoutParams(w,h))
                    root.addView(host,ViewGroup.LayoutParams(w,h))
                    view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    view.layout(0,0,w,h)
                    val n=traceReportStage("printLayout") { measuredCount(view,plan.table.provenance.contentHash) }
                    markStage("webViewAndLayoutMs")
                    traceReportStage("pdfWrite") { print(view,file,media,n) }
                    markStage("pdfWriteMs")
                    n
                }finally{
                    host.removeView(view);root.removeView(host);view.stopLoading();view.destroy()
                }
            }
            coroutineContext.ensureActive()
            markStage("webViewDisposeMs")
            check(file.length() in 100L..(32L*1024*1024))
            val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer=try{PdfRenderer(fd)}catch(t:Throwable){fd.close();throw t}
            renderer.use{
                check(it.pageCount==expected){"PDF_PAGE_COUNT_MISMATCH"}
                val w=media.widthMils * 72.0 / 1000
                val h=media.heightMils * 72.0 / 1000
                for(i in 0 until it.pageCount) {
                    coroutineContext.ensureActive()
                    it.openPage(i).use{page->
                        check(abs(page.width-w)<=3&&abs(page.height-h)<=3){"PDF_PAGE_SIZE_MISMATCH"}
                    }
                }
            }
            markStage("verifyPagesMs")
            val bytes=file.readBytes()
            check(bytes.copyOfRange(0,5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
            markStage("readBytesMs")
            coroutineContext.ensureActive()
            if (sessionToken.get() != tokenAtStart) throw CancellationException("PDF_SESSION_INVALIDATED")
            keepFile=true
            trackAndReplace(ACTIVE_DRAFT_KEY, file)
            if (sessionToken.get() != tokenAtStart) {
                keepFile = false
                trackedDrafts.remove(ACTIVE_DRAFT_KEY, file)
                throw CancellationException("PDF_SESSION_INVALIDATED")
            }
            Staged(bytes,expected,file)
        }finally{
            val totalMs = (System.nanoTime() - totalStart) / 1_000_000L
            val memAfterMb = usedMemoryMb()
            PerfLog.record("pdf: stage-total mem=${memBeforeMb}MB->${memAfterMb}MB kept=$keepFile", totalMs)
            if(!keepFile) runCatching { file.delete() }
        }
    }
}
