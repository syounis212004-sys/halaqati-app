package com.mohammedsamir.halaqati.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2
import java.io.ByteArrayInputStream

private const val LIVE_ORIGIN = "report-live.invalid"
private const val PREFIX = "documents/premium-live/"
private val liveAssets = mapOf(
    "system-v2/host.html" to "text/html", "system-v2/host.js" to "text/javascript",
    "system-v2/style-config-schema.js" to "text/javascript", "system-v2/style-config.js" to "text/javascript",
    "system-v2/optional-order.js" to "text/javascript", "system-v2/components.js" to "text/javascript",
    "system-v2/document-model-adapter.js" to "text/javascript",
    "system-v2/measured-planner.js" to "text/javascript", "system-v2/measured-pages.js" to "text/javascript",
    "system-v2/measured-pages.css" to "text/css",
    "system-v2/emerald-family-pages.css" to "text/css", "system-v2/emerald-family-pages.js" to "text/javascript",
    "system-v2/tokens.css" to "text/css", "system-v2/components.css" to "text/css",
    "system-v2/paper.svg" to "image/svg+xml", "premium/assets/pattern.png" to "image/png",
    "cairo.ttf" to "font/ttf"
)
internal object LivePremiumRequest {
    /** External script response, not HTML injection, URL data or a JavaScript bridge. */
    fun script(modelJson:String,compact:Boolean,economic:Boolean,paged:Boolean=false,landscape:Boolean=false,style:LivePremiumStyle=LivePremiumStyle()):String {
        require(modelJson.length <= 8_000_000)
        val quoted = ReportCanonicalHasherV2.canonicalizeJcs(modelJson)
            .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        return "window.HALAQATI_LIVE_REQUEST={model:JSON.parse(" + quoted +
            "),style:" + style.json() + ",compact:" + compact + ",economic:" + economic + ",paged:" + paged + ",landscape:" + landscape + ",cover:" + style.cover + ",includeDetails:" + style.includeDetails + ",showHeader:" + style.showHeader + ",showFooter:" + style.showFooter + ",organizationLogos:" + style.organizationLogos + "};"
    }
}
private fun reject(status:Int=403) = WebResourceResponse("text/plain","UTF-8",status,
    if(status==404)"Missing" else "Blocked",mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(ByteArray(0)))

private fun localLiveResponse(context:Context, uri:Uri, method:String, script: () -> String):WebResourceResponse {
    if(method!="GET" || uri.scheme!="https" || uri.host!=LIVE_ORIGIN || uri.port!=-1 ||
        uri.userInfo!=null || uri.encodedQuery!=null) return reject()
    val path=uri.path?.removePrefix("/").orEmpty()
    if(uri.encodedPath != "/"+path) return reject()
    if(path=="system-v2/request.js") return WebResourceResponse("text/javascript","UTF-8",200,"OK",
        mapOf("Cache-Control" to "no-store"),ByteArrayInputStream(script().toByteArray(Charsets.UTF_8)))
    val mime=liveAssets[path]?:return reject()
    return try {
        val asset=if(path=="cairo.ttf") "documents/cairo.ttf" else PREFIX+path
        WebResourceResponse(mime,if(mime.startsWith("text/"))"UTF-8" else null,200,"OK",
            mapOf("Cache-Control" to "no-store"),context.assets.open(asset))
    } catch(_:Exception){reject(404)}
}

/** Same isolated local-only renderer for screen preview and private measured PDF staging. */
@SuppressLint("SetJavaScriptEnabled")
internal fun createLivePremiumWebView(context:Context,modelJson:String,compact:Boolean,economic:Boolean,paged:Boolean,landscape:Boolean,zoom:Boolean=true,style:LivePremiumStyle=LivePremiumStyle()):WebView {
    require(modelJson.length <= 8_000_000)
    // shouldInterceptRequest runs off Main. Avoid quoting the entire model during composition.
    val script = lazy {
        android.os.Trace.beginSection("ReportStudio.requestScript")
        try { LivePremiumRequest.script(modelJson,compact,economic,paged,landscape,style=style) }
        finally { android.os.Trace.endSection() }
    }
    return WebView(context).apply {
        settings.javaScriptEnabled=true
        settings.domStorageEnabled=false
        settings.allowFileAccess=false
        settings.allowContentAccess=false
        settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.cacheMode=WebSettings.LOAD_NO_CACHE
        settings.javaScriptCanOpenWindowsAutomatically=false
        settings.setSupportMultipleWindows(false)
        settings.setSupportZoom(zoom)
        settings.builtInZoomControls=zoom
        settings.displayZoomControls=false
        // Preview-only fit-to-width; private PDF measurement sets its own exact viewport.
        if (zoom) { settings.useWideViewPort=true; settings.loadWithOverviewMode=true }
        webViewClient=object:WebViewClient(){
            override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse =
                localLiveResponse(context,request.url,request.method) { script.value }
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view:WebView,url:String)=true
        }
        loadUrl("https://"+LIVE_ORIGIN+"/system-v2/host.html")
    }
}

private suspend fun awaitLiveLayout(view: WebView): Boolean {
    // The local host sets ready only after the asynchronous font and page checks.
    while (true) {
        val state = suspendCancellableCoroutine<String?> { continuation ->
            view.evaluateJavascript("document.getElementById('preview')?.dataset.state") {
                if (continuation.isActive) continuation.resume(it)
            }
        }
        when (state) {
            "\"ready\"" -> return true
            "\"failed\"" -> return false
        }
        delay(100)
    }
}

@Composable
internal fun LivePremiumDocumentPreview(
    modelJson: String, compact: Boolean, economic: Boolean, modifier: Modifier,
    paged: Boolean = false, landscape: Boolean = false, style: LivePremiumStyle = LivePremiumStyle(),
    onReady: (Boolean) -> Unit = {},
) {
    val notify = rememberUpdatedState(onReady)
    key(modelJson, compact, economic, paged, landscape, style) {
        val current = remember { mutableStateOf<WebView?>(null) }
        AndroidView(modifier = modifier, factory = { context ->
            createLivePremiumWebView(context, modelJson, compact, economic, paged, landscape, style = style)
                .also { current.value = it }
        }, onRelease = { view ->
            current.value = null
            view.stopLoading()
            view.destroy()
        })
        val view = current.value
        LaunchedEffect(view) {
            if (view != null) {
                val ready = traceReportStage("previewLayout") {
                    withTimeoutOrNull(30_000L) { awaitLiveLayout(view) } ?: false
                }
                if (current.value === view) notify.value(ready)
            }
        }
    }
}
