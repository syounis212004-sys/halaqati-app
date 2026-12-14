package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import com.mohammedsamir.halaqati.documents.reports.v2.preview.StudioPremiumDraftHtml
import com.mohammedsamir.halaqati.documents.reports.v2.preview.StudioPremiumRow
import com.mohammedsamir.halaqati.documents.reports.v2.preview.LivePremiumModelV2
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import com.mohammedsamir.halaqati.documents.reports.v2.export.LiveDiagnosticDownloadV2
import com.mohammedsamir.halaqati.documents.reports.v2.export.ExportFormatV2
import kotlinx.coroutines.launch
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.report.MonthlyColumnsV2
import com.mohammedsamir.halaqati.data.report.MonthlyColumnV2
import com.mohammedsamir.halaqati.data.report.monthlyRangeFamilies
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Network-only candidate. No legacy cache, synthetic fallback or official export. */
@Composable
internal fun ReportStudioLivePreview(accountId: String, scopeId: String, scopeName: String, from: String, to: String, selected: ReportTypeV2, refresh: Int = 0, studentId: String? = null, track: String = "all", sessionType: String = "all") {
    val mutationEpoch by AppGraph.repo.localMutationEpoch.collectAsState()
    key(accountId, scopeId, from, to, selected, refresh, mutationEpoch, studentId, track, sessionType) {
        val context=LocalContext.current
        val columnPrefs=remember(context){context.getSharedPreferences("report_studio_monthly_columns_v2",android.content.Context.MODE_PRIVATE)}
        val columnKey=remember(accountId,selected){
            com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2.sha256Hex("monthly-columns-v2:"+accountId+":"+selected.wireName)
        }
        var monthly by remember(columnKey){mutableStateOf(MonthlyColumnsV2.decode(columnPrefs.getString(columnKey,null)))}
        val exportScope=rememberCoroutineScope()
        var saving by remember { mutableStateOf(false) }
        var saveMessage by remember { mutableStateOf("") }
        var attempt by remember { mutableIntStateOf(0) }
        var draft by remember { mutableStateOf<LiveReportDraft?>(null) }
        var loading by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var compact by remember { mutableStateOf(false) }
        var economic by remember { mutableStateOf(false) }
        var paged by remember { mutableStateOf(true) }
        var landscape by remember(selected) { mutableStateOf(selected !in setOf(ReportTypeV2.INDIVIDUAL, ReportTypeV2.STUDENT_TREND, ReportTypeV2.GUARDIAN, ReportTypeV2.BEHAVIOR_INDIVIDUAL)) }
        LaunchedEffect(selected, attempt) {
            draft = null
            failed = false
            val reportType = selected
            if (!canOpenStudioLivePreview(reportType, scopeId)) return@LaunchedEffect
            loading = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val reader = ReportStudioLiveReader(AppGraph.repo)
                    reader.readReport(accountId, scopeId, from, to, reportType, studentId, track, sessionType).takeIf { reader.revalidate(it) }
                }
                if (result == null || AppGraph.repo.currentUserId() != accountId) failed = true
                else draft = result
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed = true
            } finally {
                loading = false
            }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Emerald Liquid Glass · سجلات مباشرة", color = MaterialTheme.colorScheme.primary)
            Text("هذه السجلات مسودة للمراجعة، ولا تُحفظ في الأرشيف الرسمي.", style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = { draft = null; saveMessage=""; attempt++ }, enabled = !loading && !saving) { Text("تحديث من الخادم") }
            }
            Text(reportStudioCatalog.getValue(selected), fontWeight = FontWeight.Bold)
            when {
                loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                failed -> Text("تعذر التحقق من البيانات أو الصلاحيات. لا تُعرض نسخة محفوظة.", color = MaterialTheme.colorScheme.error)
                draft != null && AppGraph.repo.currentUserId() == accountId -> {
                    val result = checkNotNull(draft)
                    Text("عدد السجلات: ${result.rows.size}", modifier = Modifier.testTag("StudioLiveAttendanceCount"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = compact, enabled = !saving, onClick = { compact = !compact }, label = { Text("كثافة عالية") })
                        FilterChip(selected = economic, enabled = !saving, onClick = { economic = !economic }, label = { Text("اقتصادي") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = paged, enabled = !saving, onClick = { paged = !paged }, label = { Text("صفحات A4") })
                        if (paged) FilterChip(selected = landscape, enabled = !saving, onClick = { landscape = !landscape }, label = { Text("أفقي") })
                    }
                    var style by remember { mutableStateOf(LivePremiumStyle()) }
                    var customize by remember { mutableStateOf(false) }
                    OutlinedButton({ customize = true }, enabled = !saving) { Text("تخصيص التصميم") }
                    if (customize) PremiumStyleDialog(style, { customize = false }) { style = it; customize = false }
                    var columnsOpen by remember { mutableStateOf(false) }
                    if(selected in monthlyRangeFamilies) {
                        OutlinedButton({columnsOpen=true},enabled=!saving){Text("تخصيص أعمدة الحفظ والسرد")}
                        if(columnsOpen) MonthlyColumnsDialog(monthly,{columnsOpen=false}){monthly=it;columnPrefs.edit().putString(columnKey,it.encode()).apply();columnsOpen=false}
                    }
                    // Keep expensive canonical model preparation off the UI thread.
                    // A new scope or column set starts with no model; no stale export can be clicked.
                    var prepared by remember(result, scopeName, monthly) { mutableStateOf<Result<String>?>(null) }
                    LaunchedEffect(result, scopeName, monthly) {
                        prepared = withContext(Dispatchers.Default) {
                            runCatching { LivePremiumModelV2.build(result, reportStudioCatalog.getValue(result.type), scopeName, monthly) }
                        }
                    }
                    val model = prepared?.getOrNull()
                    if (prepared == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else if (model == null) Text("تعذر تجهيز نموذج المعاينة.", color = MaterialTheme.colorScheme.error)
                    else {
                        var expandedPreview by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("معاينة التقرير · A4", fontWeight = FontWeight.Bold)
                                Text("راجع الصفحات قبل الحفظ والمشاركة. استخدم إصبعين للتكبير.", style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = { expandedPreview = true }, enabled = !saving) { Text("تكبير") }
                        }
                        if (expandedPreview) {
                            Dialog(onDismissRequest = { expandedPreview = false },
                                properties = DialogProperties(usePlatformDefaultWidth = false)) {
                                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                                    Column(Modifier.fillMaxSize()) {
                                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("معاينة التقرير", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                            TextButton(onClick = { expandedPreview = false }) { Text("إغلاق") }
                                        }
                                        HorizontalDivider()
                                        LivePremiumDocumentPreview(model, compact, economic, Modifier.fillMaxWidth().weight(1f),
                                            paged = paged, landscape = landscape, style = style)
                                        HorizontalDivider()
                                        Text(if (landscape) "A4 أفقي · تكبير بإصبعين" else "A4 عمودي · تكبير بإصبعين",
                                            Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        } else {
                            LivePremiumDocumentPreview(model, compact, economic,
                                Modifier.fillMaxWidth().height(if (landscape) 470.dp else 600.dp),
                                paged = paged, landscape = landscape, style = style)
                        }
                        if (selected == ReportTypeV2.GUARDIAN) Text("معاينة خاصة بالطالب المحدد")
                        if(android.os.Build.VERSION.SDK_INT>=29) {
                            var pageText by remember(model, compact, economic, landscape) { mutableStateOf("1") }
                            val page = pageText.toIntOrNull()?.takeIf { it in 1..300 }
                            fun saveMeasuredDraft(imagePage: Int?, share: Boolean) {
                                if (saving) return
                                saving = true
                                saveMessage = ""
                                exportScope.launch {
                                    try {
                                        val name = LivePremiumImageV2.publish(
                                            context, AppGraph.repo, result, reportStudioCatalog.getValue(result.type),
                                            scopeName, model, compact, economic, landscape, imagePage, share, style, monthly,
                                        )
                                        saveMessage = "حُفظت المسودة في Downloads/Halaqati/ReportDrafts: $name"
                                    } catch (e: LivePremiumImageV2.PageOutOfRange) {
                                        saveMessage = "عدد صفحات التقرير ${e.count}، اختر رقمًا ضمن هذا النطاق."
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        draft = null
                                        failed = true
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                            if (paged) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(enabled = !saving, modifier = Modifier.weight(1f),
                                        onClick = { saveMeasuredDraft(null, false) }) { Text("حفظ PDF") }
                                    OutlinedButton(enabled = !saving, modifier = Modifier.weight(1f),
                                        onClick = { saveMeasuredDraft(null, true) }) { Text("حفظ ومشاركة PDF") }
                                }
                                OutlinedTextField(
                                    value = pageText,
                                    onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) pageText = it },
                                    enabled = !saving, singleLine = true, isError = page == null,
                                    label = { Text("رقم الصفحة لحفظها كصورة") },
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(enabled = !saving && page != null, modifier = Modifier.weight(1f),
                                        onClick = { page?.let { saveMeasuredDraft(it, false) } }) { Text("حفظ PNG") }
                                    OutlinedButton(enabled = !saving && page != null, modifier = Modifier.weight(1f),
                                        onClick = { page?.let { saveMeasuredDraft(it, true) } }) { Text("حفظ ومشاركة الصورة") }
                                }
                            } else Text("فعّل صفحات A4 لحفظ ومشاركة مسودة PDF أو صورة الصفحة.", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                listOf(ExportFormatV2.XLSX to "Excel",ExportFormatV2.DOCX to "Word").forEach{(format,label)->
                                    OutlinedButton(enabled=!saving,onClick={
                                        saving=true;saveMessage=""
                                        exportScope.launch {
                                            try {
                                                val name=LiveDiagnosticDownloadV2.saveOffice(context,AppGraph.repo,result,
                                                    reportStudioCatalog.getValue(result.type),scopeName,model,format,monthly)
                                                saveMessage="حُفظت المسودة في Downloads/Halaqati/ReportDrafts: "+name
                                            } catch(e:CancellationException){throw e}
                                            catch(_:Exception){draft=null;failed=true;saveMessage="تعذر الحفظ أو تغيرت البيانات والصلاحيات."}
                                            finally{saving=false}
                                        }
                                    }){Text("مسودة "+label)}
                                }
                            }
                        } else Text("حفظ المسودة في التنزيلات يتطلب Android 10 أو أحدث.",style=MaterialTheme.typography.bodySmall)
                        if(saving)LinearProgressIndicator(Modifier.fillMaxWidth())
                        if(saveMessage.isNotBlank())Text(saveMessage,style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}


/** Isolated from the shared export WebView. No script, links, bridge, cache or network. */
@Composable
internal fun StudioPremiumDraftPreview(html: String, modifier: Modifier) {
    key(html) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = false
                    settings.domStorageEnabled = false
                    settings.allowContentAccess = false
                    settings.allowFileAccess = false
                    settings.blockNetworkLoads = true
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                        @Suppress("DEPRECATION")
                        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = true
                    }
                    loadDataWithBaseURL("file:///android_asset/documents/premium-v2/", html, "text/html", "UTF-8", null)
                }
            },
            onRelease = { view -> view.stopLoading(); view.destroy() },
        )
    }
}

@Composable
private fun MonthlyColumnsDialog(initial:MonthlyColumnsV2,onDismiss:()->Unit,onApply:(MonthlyColumnsV2)->Unit) {
    var columns by remember { mutableStateOf(initial.columns) }
    var reverse by remember { mutableStateOf(initial.reverseSurahs) }
    AlertDialog(onDismissRequest=onDismiss,title={Text("أعمدة التقرير الشهري")},text={
        Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Text("اسم الطالب والشهر ثابتان. اختر الأعمدة ورتّبها.")
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Checkbox(reverse,{reverse=it});Text("السور تنازليًا (الآيات تصاعديًا)")
            }
            val order=columns+MonthlyColumnV2.entries.filterNot{it in columns}
            order.forEach{c->
                val index=columns.indexOf(c)
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Checkbox(index>=0,{checked->columns=if(checked)columns+c else columns-c},enabled=index<0||columns.size>1)
                    Text(c.label,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={columns=columns.toMutableList().apply{add(index-1,removeAt(index))}},enabled=index>0){Text("↑")}
                    TextButton(onClick={columns=columns.toMutableList().apply{add(index+1,removeAt(index))}},enabled=index>=0&&index<columns.lastIndex){Text("↓")}
                }
            }
            TextButton({columns=MonthlyColumnV2.defaults;reverse=true}){Text("استعادة الافتراضي")}
        }
    },confirmButton={TextButton({onApply(MonthlyColumnsV2(columns.toList(),reverse))}){Text("تطبيق")}},
        dismissButton={TextButton(onDismiss){Text("إلغاء")}})
}
