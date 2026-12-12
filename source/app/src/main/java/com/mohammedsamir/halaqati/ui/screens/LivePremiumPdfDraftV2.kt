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
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.documents.reports.v2.export.DocumentModelP6BridgeV2
import com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticDownloadV2
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.ceil

/** Android WebView PDF of the exact measured Premium host. No legacy renderer or print-anyway
 * fallback. A measured count mismatch, failed font/layout gate or invalid PDF blocks saving. */
internal object LivePremiumPdfDraftV2 {
    data class Staged(val bytes:ByteArray,val pageCount:Int)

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
            if(n==0)delay(100)
        }
        n
    }

    private suspend fun print(view:WebView,file:File,landscape:Boolean,expected:Int):Unit=withTimeout(45000L){
        suspendCancellableCoroutine<Unit>{cont->
            val adapter=view.createPrintDocumentAdapter("Halaqati V2 draft")
            val descriptor=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_READ_WRITE)
            val attrs=PrintAttributes.Builder()
                .setMediaSize(if(landscape)PrintAttributes.MediaSize.ISO_A4.asLandscape()else PrintAttributes.MediaSize.ISO_A4.asPortrait())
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

    internal suspend fun stage(context:Context,modelJson:String,compact:Boolean,economic:Boolean,landscape:Boolean):Staged=withContext(Dispatchers.IO){
        val plan=DocumentModelP6BridgeV2.adaptLiveDiagnostic(modelJson)
        check(!plan.official&&plan.table.provenance.requiresDraftWatermark)
        val file=File.createTempFile("premium-v2-draft-",".pdf",context.cacheDir)
        try{
            val expected=withContext(Dispatchers.Main.immediate){
                val owner=activity(context)
                check(!owner.isFinishing&&!owner.isDestroyed)
                val root=owner.window.decorView as ViewGroup
                val density=owner.resources.displayMetrics.density
                val w=ceil((if(landscape)1123 else 794)*density.toDouble()).toInt()
                val h=ceil((if(landscape)794 else 1123)*density.toDouble()).toInt()
                val host=FrameLayout(owner).apply{
                    isClickable=false;isFocusable=false
                    importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    translationX=-(w+4000).toFloat()
                }
                val view=createLivePremiumWebView(owner,modelJson,compact,economic,true,landscape,zoom=false)
                try{
                    view.settings.useWideViewPort=true;view.settings.loadWithOverviewMode=false
                    host.addView(view,FrameLayout.LayoutParams(w,h))
                    root.addView(host,ViewGroup.LayoutParams(w,h))
                    view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    view.layout(0,0,w,h)
                    val n=measuredCount(view,plan.table.provenance.contentHash)
                    print(view,file,landscape,n)
                    n
                }finally{
                    host.removeView(view);root.removeView(host);view.stopLoading();view.destroy()
                }
            }
            coroutineContext.ensureActive()
            check(file.length() in 100L..(32L*1024*1024))
            val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer=try{PdfRenderer(fd)}catch(t:Throwable){fd.close();throw t}
            renderer.use{
                check(it.pageCount==expected){"PDF_PAGE_COUNT_MISMATCH"}
                val w=if(landscape)842 else 595
                val h=if(landscape)595 else 842
                for(i in 0 until it.pageCount)it.openPage(i).use{page->
                    check(abs(page.width-w)<=3&&abs(page.height-h)<=3){"PDF_PAGE_SIZE_MISMATCH"}
                }
            }
            val bytes=file.readBytes()
            check(bytes.copyOfRange(0,5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
            Staged(bytes,expected)
        }finally{file.delete()}
    }

    suspend fun save(context:Context,repo:HalaqatiRepository,draft:LiveReportDraft,title:String,scopeName:String,
        modelJson:String,compact:Boolean,economic:Boolean,landscape:Boolean):String=withContext(Dispatchers.IO){
        val reader=ReportStudioLiveReader(repo)
        val jobContext=coroutineContext
        fun verify(){
            jobContext.ensureActive()
            check(repo.currentUserId()==draft.accountId&&reader.revalidate(draft)){"REPORT_CHANGED"}
            jobContext.ensureActive()
        }
        verify()
        check(LivePremiumModelV2.build(draft,title,scopeName)==modelJson){"PREVIEW_CHANGED"}
        val staged=stage(context,modelJson,compact,economic,landscape)
        verify()
        LiveDiagnosticDownloadV2.publish(context,draft,staged.bytes,"pdf","application/pdf",::verify)
    }
}
