package com.mohammedsamir.halaqati.reportstudio

import android.content.Context
import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import com.mohammedsamir.halaqati.BuildConfig
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.io.ByteArrayInputStream
import java.io.File

/** Debug-only internal activity. Never receives account, scope, live data or official output. */
class ReportStudioDebugActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.DEBUG) { finish(); return }
        setContent { HalaqatiTheme { Surface(Modifier.fillMaxSize()) { Studio { finish() } } } }
    }
}

private val titles = listOf("الشامل المختصر","الشامل التحليلي","مصفوفة التسميع","سجل التسميع","الأسبوعي","الشهري","الخطط","الفردي","ولي الأمر","تطور الطالب","الحضور والغياب","التقييم التربوي الفردي","التقييم التربوي الجماعي","النقاط","الأوائل","التكريم","البرامج","إكمال الدورات","المسابقات")
private val catalog = ReportTypeV2.entries.zip(titles)
private const val ORIGIN = "report-studio.invalid"
private val allowed = mapOf(
    "system-v2/host.html" to "text/html", "system-v2/host.js" to "text/javascript",
    "system-v2/models.js" to "text/javascript", "system-v2/tokens.css" to "text/css",
    "system-v2/components.css" to "text/css", "system-v2/style-config-schema.js" to "text/javascript",
    "system-v2/style-config.js" to "text/javascript", "system-v2/optional-order.js" to "text/javascript",
    "system-v2/components.js" to "text/javascript", "system-v2/document-model-adapter.js" to "text/javascript",
    "system-v2/paper.svg" to "image/svg+xml", "cairo.ttf" to "font/ttf", "premium/assets/pattern.png" to "image/png"
)
private fun localResponse(context:Context, uri:Uri):WebResourceResponse {
    val p=uri.path?.removePrefix("/").orEmpty()
    val mime=allowed[p]
    if (uri.scheme!="https" || uri.host!=ORIGIN || uri.port!=-1 || uri.userInfo!=null || mime==null)
        return WebResourceResponse("text/plain","UTF-8",403,"Blocked",emptyMap(),ByteArrayInputStream(ByteArray(0)))
    return try {
        WebResourceResponse(mime, if(mime.startsWith("text/")) "UTF-8" else null,
            context.assets.open("report-studio/"+p))
    } catch(_:Exception) { WebResourceResponse("text/plain","UTF-8",404,"Missing",emptyMap(),ByteArrayInputStream("Missing test asset".toByteArray())) }
}
@Composable private fun Studio(close:()->Unit) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<ReportTypeV2?>(null) }
    var density by remember { mutableStateOf("comfortable") }
    var font by remember { mutableStateOf("11") }
    var pattern by remember { mutableStateOf(true) }
    var economic by remember { mutableStateOf(false) }
    var pdf by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf("") }
    var pendingExport by remember { mutableStateOf<StudioExportRequest?>(null) }
    fun finishExport(uri:Uri?,format:String) {
        val request=pendingExport
        pendingExport=null
        if(uri==null||request==null||request.format!=format){busy=false;return}
        scope.launch {
            try {
                withContext(Dispatchers.IO){StudioFixtureExport.write(context,request,uri)}
                exportMessage="تم حفظ عينة "+format.uppercase()+" غير المعتمدة"
            } catch(e:CancellationException){throw e}
              catch(_:Exception){exportMessage="تعذر حفظ العينة"}
            finally{busy=false}
        }
    }
    val xlsx=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){finishExport(it,"xlsx")}
    val docx=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")){finishExport(it,"docx")}
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text("استوديو تقارير حلقاتي",style=MaterialTheme.typography.titleLarge)
            TextButton(onClick=close){Text("إغلاق")}
        }
        Text("نسخة اختبار · بيانات اصطناعية فقط · غير معتمدة",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
        if(selected==null) {
            OutlinedTextField(query,{query=it.take(80)},label={Text("البحث في 19 تقريرًا")},singleLine=true,modifier=Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                items(catalog.filter{it.second.contains(query)||it.first.wireName.contains(query,ignoreCase=true)},key={it.first.wireName}) { (type,title) ->
                    OutlinedButton(onClick={selected=type;pdf=false;settings=false},enabled=type!=ReportTypeV2.GUARDIAN,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
                        Text(if(type==ReportTypeV2.GUARDIAN)"$title · محجوب حتى التفويض" else title)
                    }
                }
            }
        } else {
            val family=checkNotNull(selected)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={selected=null;pdf=false;exportMessage=""},enabled=!busy,modifier=Modifier.weight(1f)){Text("التقارير")}
                OutlinedButton(onClick={settings=!settings},modifier=Modifier.weight(1f)){Text("المظهر")}
            }
            if(settings) {
                Text("الكثافة: "+when(density){"compact"->"مضغوطة";"spacious"->"واسعة";else->"متوازنة"})
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf("compact" to "مضغوط","comfortable" to "متوازن","spacious" to "واسع").forEach{(key,label)->
                        FilterChip(selected=density==key,onClick={density=key;pdf=false},label={Text(label)})
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf("11","12","13").forEach{n->FilterChip(selected=font==n,onClick={font=n;pdf=false},label={Text(n+"px")})}
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilterChip(selected=pattern,onClick={pattern=!pattern;pdf=false},label={Text("زخرفة")})
                    FilterChip(selected=economic,onClick={economic=!economic;pdf=false},label={Text("اقتصادي")})
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                OutlinedButton(onClick={busy=true;pendingExport=StudioExportRequest(family.wireName,"xlsx");xlsx.launch("synthetic-"+family.wireName+".xlsx")},enabled=!busy,modifier=Modifier.weight(1f)){Text("Excel")}
                OutlinedButton(onClick={busy=true;pendingExport=StudioExportRequest(family.wireName,"docx");docx.launch("synthetic-"+family.wireName+".docx")},enabled=!busy,modifier=Modifier.weight(1f)){Text("Word")}
            }
            if(exportMessage.isNotEmpty())Text(exportMessage,style=MaterialTheme.typography.bodySmall)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            val sample=when(family){ReportTypeV2.MONTHLY->"monthly-wide";ReportTypeV2.SUMMARY_ANALYTIC->"analytic";else->null}
            if(sample!=null) {
                TextButton(onClick={pdf=!pdf;settings=false}){Text(if(pdf)"المعاينة التفاعلية" else "عرض PDF اختباري ثابت")}
            }
            if(pdf&&sample!=null) {
                Text("ملف قياس مستقل محفوظ من CI، لا يتغير بإعدادات المعاينة الحالية.",style=MaterialTheme.typography.bodySmall)
                key(sample){SamplePdf(sample,Modifier.weight(1f))}
            } else {
                val url=Uri.Builder().scheme("https").authority(ORIGIN).path("system-v2/host.html")
                    .appendQueryParameter("family",family.wireName).appendQueryParameter("density",density)
                    .appendQueryParameter("font",font).appendQueryParameter("pattern",pattern.toString())
                    .appendQueryParameter("economic",economic.toString()).build().toString()
                key(url){LocalPreview(url,Modifier.weight(1f).fillMaxWidth())}
            }
        }
    }
}
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable private fun LocalPreview(url:String,modifier:Modifier) {
    AndroidView(modifier=modifier,factory={context->
        WebView(context).apply {
            settings.javaScriptEnabled=true
            settings.domStorageEnabled=false
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode=WebSettings.LOAD_NO_CACHE
            settings.setSupportZoom(true)
            settings.builtInZoomControls=true
            settings.displayZoomControls=false
            settings.javaScriptCanOpenWindowsAutomatically=false
            settings.setSupportMultipleWindows(false)
            webViewClient=object:WebViewClient(){
                override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest):WebResourceResponse =
                    localResponse(context,request.url)
                override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view:WebView,url:String)=true
            }
            loadUrl(url)
        }
    },onRelease={view->view.stopLoading();view.destroy()})
}
private data class PdfPage(val bitmap:Bitmap?,val count:Int,val error:String?=null)
@Composable private fun SamplePdf(name:String,modifier:Modifier){
    val context=LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    val page by produceState<PdfPage?>(null,name,index){
        value=null
        value=withContext(Dispatchers.IO){
            var f:File?=null
            try{
                val local=File.createTempFile("studio-sample-",".pdf",context.cacheDir)
                f=local
                context.assets.open("report-studio/pdf/"+name+".pdf").use{src->local.outputStream().use{dst->src.copyTo(dst)}}
                val fd=ParcelFileDescriptor.open(local,ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
                renderer.use{r->
                    require(index in 0 until r.pageCount)
                    r.openPage(index).use{p->
                        val scale=minOf(1080f/p.width,1500f/p.height)
                        val bitmap=Bitmap.createBitmap((p.width*scale).toInt().coerceAtLeast(1),(p.height*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        p.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        PdfPage(bitmap,r.pageCount)
                    }
                }
            }catch(_:Exception){PdfPage(null,0,"العينة غير متاحة في هذا البناء")}finally{f?.delete()}
        }
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        val p=page
        if(p==null){CircularProgressIndicator()}else if(p.error!=null){Text(p.error)}else{
            p.bitmap?.let{Image(it.asImageBitmap(),"صفحة PDF "+(index+1),Modifier.weight(1f).fillMaxWidth(),contentScale=ContentScale.Fit)}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                TextButton(onClick={index--},enabled=index>0){Text("السابق")}
                Text("${index+1} / ${p.count}")
                TextButton(onClick={index++},enabled=index+1<p.count){Text("التالي")}
            }
        }
    }
}
