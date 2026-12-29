package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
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
internal fun ReportStudioLivePreview(accountId: String, scopeId: String, scopeName: String, from: String, to: String, selected: ReportTypeV2, refresh: Int = 0, studentId: String? = null, track: String = "all", sessionType: String = "all", audience: Set<String> = emptySet()) {
    val mutationEpoch by AppGraph.repo.localMutationEpoch.collectAsState()
    val request = remember(accountId, scopeId, scopeName, from, to, selected, refresh, mutationEpoch, studentId, track, sessionType, audience) {
        StudioGenerationRequest(accountId, scopeId, scopeName, from, to, selected, refresh, mutationEpoch, studentId, track, sessionType, audience)
    }
    StudioReportSetup(request, valid = {
        AppGraph.repo.currentUserId() == accountId && AppGraph.repo.localMutationEpoch.value == request.epoch
    }, read = {
        val reader = ReportStudioLiveReader(AppGraph.repo)
        android.os.Trace.beginSection("ReportStudio.read")
        val result = try {
            reader.readReport(accountId, scopeId, from, to, selected, studentId, track, sessionType, audience = request.audience)
        } finally { android.os.Trace.endSection() }
        currentCoroutineContext().ensureActive()
        android.os.Trace.beginSection("ReportStudio.revalidate")
        try { result.also { if(it.coreRevision==null) check(reader.revalidate(it)) } } finally { android.os.Trace.endSection() }
    }, revalidate = { draft ->
        android.os.Trace.beginSection("ReportStudio.revalidateEdit")
        try { ReportStudioLiveReader(AppGraph.repo).revalidate(draft) }
        finally { android.os.Trace.endSection() }
    }, build = { result, columns ->
        LivePremiumModelV2.build(result, reportStudioCatalog.getValue(selected), scopeName, columns)
    }, verifiedBuild = { result,columns ->
        LivePremiumModelV2.Verified.create(result,reportStudioCatalog.getValue(selected),scopeName,columns)
    }) { ready, settings, close, fail ->
        StudioPreviewScreen(ready, settings, close, fail)
    }
}

@Composable
internal fun StudioReportSetup(
    request: StudioGenerationRequest,
    valid: () -> Boolean,
    read: suspend () -> LiveReportDraft,
    build: (LiveReportDraft, MonthlyColumnsV2) -> String,
    revalidate: ((LiveReportDraft) -> Boolean)? = null,
    verifiedBuild:((LiveReportDraft,MonthlyColumnsV2)->LivePremiumModelV2.Verified)?=null,
    preview: @Composable (Generation.Ready, StudioSettings, () -> Unit, () -> Unit) -> Unit,
) {
    val selected = request.type
    if (!canOpenStudioLivePreview(selected, request.scope)) return
    val controller = androidx.lifecycle.viewmodel.compose.viewModel<ReportGenerationViewModel>(
        key = "studio-${request.account}-${request.scope}"
    )
    val reuseCache = LocalReportReuseCache.current
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()
    }
    val prefs = remember(context) { context.getSharedPreferences("report_studio_monthly_columns_v2", android.content.Context.MODE_PRIVATE) }
    val keyName = remember(request.account, selected) {
        com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2.sha256Hex("monthly-columns-v2:" + request.account + ":" + selected.wireName)
    }
    key(keyName) {
        var monthly by remember { mutableStateOf(MonthlyColumnsV2.decode(prefs.getString(keyName, null))) }
        fun updateColumns(next: MonthlyColumnsV2) {
            monthly = next
            prefs.edit().putString(keyName, next.encode()).apply()
        }
        var design by remember { mutableStateOf(LivePremiumStyle.decode(prefs.getString("$keyName.style", null))) }
        val style = remember(design, monthly.includeDetails) { design.copy(includeDetails = monthly.includeDetails) }
        var compact by remember { mutableStateOf(prefs.getBoolean("$keyName.compact", false)) }
        var economic by remember { mutableStateOf(prefs.getBoolean("$keyName.economic", false)) }
        var paged by remember { mutableStateOf(prefs.getBoolean("$keyName.paged", true)) }
        val defaultLandscape = selected !in setOf(ReportTypeV2.INDIVIDUAL, ReportTypeV2.STUDENT_TREND, ReportTypeV2.GUARDIAN, ReportTypeV2.BEHAVIOR_INDIVIDUAL)
        var landscape by remember { mutableStateOf(prefs.getBoolean("$keyName.landscape", defaultLandscape)) }
        val settings = remember(request, monthly, style, compact, economic, paged, landscape) {
            StudioSettings(request, monthly, style, compact, economic, paged, landscape)
        }
        DisposableEffect(controller, request, reuseCache) {
            controller.attach(settings, reuseCache)
            onDispose { controller.detach(activity?.isChangingConfigurations == true) }
        }
        LaunchedEffect(controller, settings, reuseCache) { controller.attach(settings, reuseCache) }
        val state = controller.stateFor(settings)
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(reportStudioCatalog.getValue(selected), fontWeight = FontWeight.Bold)
            Text("هذه السجلات مسودة للمراجعة، ولا تُحفظ في الأرشيف الرسمي.", style = MaterialTheme.typography.bodySmall)
            Text("تخصيص التقرير", style = MaterialTheme.typography.titleMedium)
            var pageOpen by remember { mutableStateOf(false) }
            var designOpen by remember { mutableStateOf(false) }
            var contentOpen by remember { mutableStateOf(false) }
            var columnsOpen by remember { mutableStateOf(false) }
            val canCustomize = state != Generation.Loading
            StudioChoiceRow(
                icon = Icons.Default.Description,
                title = "الصفحة والطباعة",
                detail = if (!paged) "عرض متصل" else "${style.paper} · ${if (landscape) "أفقي" else "عمودي"}",
                enabled = canCustomize,
                modifier = Modifier.testTag("StudioPageOptions"),
            ) { pageOpen = !pageOpen }
            if (pageOpen && canCustomize) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(compact, { compact = !compact; prefs.edit().putBoolean("$keyName.compact", compact).apply() }, { Text("كثافة عالية") })
                    FilterChip(economic, { economic = !economic; prefs.edit().putBoolean("$keyName.economic", economic).apply() }, { Text("اقتصادي") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(paged, { paged = !paged; prefs.edit().putBoolean("$keyName.paged", paged).apply() }, { Text("صفحات ${style.paper}") })
                    if (paged) FilterChip(landscape, { landscape = !landscape; prefs.edit().putBoolean("$keyName.landscape", landscape).apply() }, { Text("أفقي") })
                }
            }
            StudioChoiceRow(Icons.Default.Palette, "الشكل والتنسيق", "الخط والغلاف والألوان",
                canCustomize, Modifier.testTag("StudioDesignOptions")) { designOpen = true }
            if (designOpen) PremiumStyleDialog(style, { designOpen = false }) {
                design = it
                prefs.edit().putString("$keyName.style", it.encode()).apply()
                designOpen = false
            }
            StudioChoiceRow(Icons.Default.ViewColumn, "المحتوى والأعمدة", "الحقول والأقسام والقوالب",
                canCustomize, Modifier.testTag("StudioContentOptions")) { contentOpen = !contentOpen }
            if (contentOpen && canCustomize) {
                if (selected in monthlyRangeFamilies) {
                    OutlinedButton({ columnsOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("أعمدة الحفظ والسرد والتثبيت")
                    }
                    if (columnsOpen) MonthlyColumnsDialog(monthly, { columnsOpen = false }) {
                        updateColumns(it)
                        columnsOpen = false
                    }
                }
                ReportContentEditor(selected, monthly, ::updateColumns)
                TextButton({
                    design = LivePremiumStyle()
                    compact = false
                    economic = false
                    paged = true
                    landscape = defaultLandscape
                    updateColumns(MonthlyColumnsV2(templates = monthly.templates))
                    prefs.edit().remove("$keyName.style").remove("$keyName.compact").remove("$keyName.economic")
                        .remove("$keyName.paged").remove("$keyName.landscape").apply()
                }) { Text("استعادة الإعدادات الافتراضية مع الاحتفاظ بالقوالب") }
            }
            if (state == Generation.Loading) {
                val progress = controller.progressFor(settings)
                if (progress.isNotEmpty()) Text(progress, style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedButton(controller::reset) { Text("إلغاء التجهيز") }
            } else {
                if (state == Generation.Failed) Text("تعذر تجهيز التقرير أو حفظه. راجع الصلاحيات والاتصال وأعد المحاولة.", color = MaterialTheme.colorScheme.error)
                Button({
                    val verifiedBuilder:((LiveReportDraft)->LivePremiumModelV2.Verified)? =
                        verifiedBuild?.let { factory -> { draft -> factory(draft,settings.columns) } }
                    controller.generate(settings, read, { build(it, settings.columns) }, valid, revalidate,verifiedBuilder)
                }, modifier = Modifier.fillMaxWidth().testTag("StudioGenerate")) {
                    Text(if (state == Generation.Failed) "إعادة المحاولة" else "معاينة التقرير")
                }
            }
        }
        if (state is Generation.Ready) {
            if (valid()) preview(state, settings, controller::edit) { controller.fail(state) }
            else SideEffect { controller.reset() }
        }
    }
}

@Composable
private fun StudioChoiceRow(
    icon: ImageVector,
    title: String,
    detail: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun StudioPreviewScreen(ready: Generation.Ready, settings: StudioSettings, close: () -> Unit, fail: () -> Unit) {
    val observedProfile by AppGraph.repo.observedProfile.collectAsState()
    val mutationEpoch by AppGraph.repo.localMutationEpoch.collectAsState()
    // A mounted report is not permission to keep displaying it after a known
    // account switch, freeze, role change, or mutation. Hide before launching
    // any effect; fresh server checks remain mandatory on publication.
    val visible = observedProfile?.let { profile ->
        profile.id == ready.draft.accountId && profile.role == ready.draft.role &&
            com.mohammedsamir.halaqati.data.AccountAccessPolicy.allowsOperational(profile)
    } == true && mutationEpoch == ready.draft.mutationEpoch &&
        AppGraph.repo.currentUserId() == ready.draft.accountId
    if (!visible) {
        LaunchedEffect(ready, settings) { fail() }
        return
    }
    var native by remember(ready, settings) { mutableStateOf(false) }
    var rendered by remember(ready, settings, native) { mutableStateOf<Boolean?>(null) }
    var actions by remember(ready, settings, native) { mutableStateOf(false) }
    val pdf = ready.pdf
    val context = LocalContext.current
    val pdfMode = settings.paged && android.os.Build.VERSION.SDK_INT >= 29
    var prepared by remember(ready, settings, native) { mutableStateOf<LivePremiumImageV2.PreviewPdf.Prepared?>(null) }
    if (pdfMode) LaunchedEffect(ready, settings, native) {
        try {
            val artifact = if (native) LivePremiumImageV2.prepareNativeArtifact(context, AppGraph.repo, ready, settings, pdf)
            else pdf.prepare(ready.model, settings.compact, settings.economic, settings.landscape, settings.style) {
                LivePremiumPdfDraftV2.stage(context, ready.model, settings.compact, settings.economic,
                    settings.landscape, settings.style)
            }
            currentCoroutineContext().ensureActive()
            check(AppGraph.repo.currentUserId() == ready.draft.accountId &&
                AppGraph.repo.localMutationEpoch.value == ready.draft.mutationEpoch)
            prepared = artifact
            rendered = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { rendered = false }
    }

    val exportScope = rememberCoroutineScope()
    var saving by remember(ready, settings, native) { mutableStateOf(false) }
    var saveProgress by remember(ready, settings, native) { mutableStateOf("") }
    var saveMessage by remember(ready, settings, native) { mutableStateOf("") }
    var savedPdf by remember(ready, settings, native) { mutableStateOf<android.net.Uri?>(null) }
    fun runExport(label: String, operation: suspend () -> String) {
        if (saving || rendered != true) return
        saving = true
        saveProgress = label
        saveMessage = ""
        exportScope.launch {
            try {
                val name = operation()
                saveMessage = "حُفظت المسودة في Downloads/Halaqati/ReportDrafts: $name"
            } catch (e: LivePremiumImageV2.PageOutOfRange) {
                saveMessage = "عدد صفحات التقرير ${e.count}، اختر رقمًا ضمن هذا النطاق."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail()
                saveMessage = "تعذر الحفظ أو تغيرت البيانات والصلاحيات."
            } finally {
                saveProgress = ""
                saving = false
            }
        }
    }
    fun saveMeasuredDraft(imagePage: Int?, share: Boolean) {
        val artifact = prepared ?: return
        val label = when {
            imagePage == null && share -> "جارٍ تجهيز PDF للمشاركة…"
            imagePage == null -> "جارٍ حفظ PDF…"
            share -> "جارٍ تجهيز الصورة للمشاركة…"
            else -> "جارٍ حفظ الصورة…"
        }
        // When imagePage == null, LivePremiumImageV2.publish reuses artifact.staged directly on IO
        // without re-rendering WebView, while keeping all authorization and hash checks intact.
        runExport(label) {
            val saved = LivePremiumImageV2.publish(
                context, AppGraph.repo, ready.draft, reportStudioCatalog.getValue(ready.draft.type),
                settings.request.name, ready.model, settings.compact, settings.economic, settings.landscape,
                imagePage, share, settings.style, settings.columns, pdf, artifact, ready.verifiedModel, native = native,
            )
            if (imagePage == null) savedPdf = saved.uri
            saved.name
        }
    }
    fun openSavedPdf() {
        val uri = savedPdf ?: return
        if (AppGraph.repo.currentUserId() != ready.draft.accountId) return
        val view = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(android.content.Intent.createChooser(view, "فتح ملف PDF"))
        } catch (_: android.content.ActivityNotFoundException) {
            saveMessage = "افتح الملف من مجلد التنزيلات بواسطة قارئ PDF."
        }
    }
    fun saveOffice(format: ExportFormatV2, raw: Boolean) = runExport(
        if (format == ExportFormatV2.XLSX) "جارٍ حفظ Excel…" else "جارٍ حفظ Word…"
    ) {
        LiveDiagnosticDownloadV2.saveOffice(context, AppGraph.repo, ready.draft,
            reportStudioCatalog.getValue(ready.draft.type), settings.request.name, ready.model,
            format, settings.columns, raw = raw)
    }
    val canNative = remember(ready.draft, pdfMode, settings.compact, settings.economic, settings.landscape, settings.style) {
        LivePremiumImageV2.canUseNative(ready.draft, pdfMode, settings.compact, settings.economic,
            settings.landscape, settings.style)
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("معاينة التقرير", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    TextButton(onClick = close) { Text("تعديل الإعدادات") }
                }
                Text("عدد السجلات: ${ready.draft.rows.size}", Modifier.padding(horizontal = 12.dp).testTag("StudioLiveAttendanceCount"))
                if (ready.draft.type == ReportTypeV2.GUARDIAN) Text("معاينة خاصة بالطالب المحدد")
                if (canNative) {
                    TextButton(onClick = { native = !native }, enabled = !saving) {
                        Text(if (native) "العودة للمعاينة المعتادة" else "معاينة PDF المباشرة")
                    }
                    if (native) Text("المعاينة المباشرة · نسخة اختبار خاصة", Modifier.padding(horizontal = 12.dp))
                }
                when (rendered) {
                    null -> {
                        Text(if (pdfMode) "جارٍ رسم PDF…" else "جارٍ تجهيز الصفحات…",
                            Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    false -> Text("تعذر عرض التقرير. عُد إلى الإعدادات وأعد المحاولة.", color = MaterialTheme.colorScheme.error)
                    true -> Unit
                }
                if (pdfMode) {
                    val artifact = prepared
                    if (artifact != null && rendered == true) StagedPdfPreview(artifact.staged,
                        Modifier.fillMaxWidth().weight(1f), onFailure = { rendered = false })
                    else Spacer(Modifier.weight(1f))
                } else LivePremiumDocumentPreview(ready.model, settings.compact, settings.economic,
                    Modifier.fillMaxWidth().weight(1f), paged = settings.paged, landscape = settings.landscape,
                    style = settings.style, onReady = { rendered = it })
                if (!actions) {
                    if (saving) {
                        if (saveProgress.isNotEmpty()) Text(saveProgress, Modifier.padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    if (saveMessage.isNotBlank()) Text(saveMessage, Modifier.padding(horizontal = 12.dp),
                        style = MaterialTheme.typography.bodySmall)
                }
                if (savedPdf != null) TextButton(::openSavedPdf, Modifier.testTag("StudioOpenSavedPdf")) {
                    Text("فتح PDF المحفوظ للطباعة")
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pdfMode) Button({ saveMeasuredDraft(null, false) },
                        enabled = rendered == true && prepared != null && !saving,
                        modifier = Modifier.weight(1f).testTag("StudioDirectPdfSave")) { Text("حفظ PDF") }
                    OutlinedButton({ actions = true }, enabled = rendered == true && !saving,
                        modifier = Modifier.weight(1f)) { Text("خيارات التصدير") }
                }
            }
        }
    }
    if (actions && rendered == true) {
        Dialog(onDismissRequest = { actions = false }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("خيارات التصدير", fontWeight = FontWeight.Bold)
                    if (saving && saveProgress.isNotEmpty()) Text(saveProgress, style = MaterialTheme.typography.bodySmall)
                    StudioExportActions(ready, settings, saving, saveMessage, ::saveMeasuredDraft, ::saveOffice)
                    TextButton({ actions = false }) { Text("العودة إلى المعاينة") }
                }
            }
        }
    }
}

@Composable
internal fun StudioExportActions(ready: Generation.Ready, settings: StudioSettings, saving: Boolean,
                                saveMessage: String, saveMeasuredDraft: (Int?, Boolean) -> Unit,
                                saveOffice: (ExportFormatV2, Boolean) -> Unit) {
    val compact = settings.compact
    val economic = settings.economic
    val paged = settings.paged
    val landscape = settings.landscape
    val model = ready.model
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        var pageText by remember(model, compact, economic, landscape) { mutableStateOf("1") }
        val page = pageText.toIntOrNull()?.takeIf { it in 1..300 }
        if (paged) {
            StudioChoiceRow(Icons.Default.Share, "حفظ ومشاركة PDF", "التقرير كاملًا", !saving) {
                saveMeasuredDraft(null, true)
            }
            Text("صورة من التقرير", style = MaterialTheme.typography.titleSmall)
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
            StudioChoiceRow(Icons.Default.Image, "حفظ الصورة", "الصفحة المحددة", !saving && page != null) {
                page?.let { saveMeasuredDraft(it, false) }
            }
            StudioChoiceRow(Icons.Default.Share, "حفظ ومشاركة الصورة", "الصفحة المحددة", !saving && page != null) {
                page?.let { saveMeasuredDraft(it, true) }
            }
        } else Text("فعّل خيار الصفحات لحفظ ومشاركة مسودة PDF أو صورة الصفحة.", style = MaterialTheme.typography.bodySmall)
        var raw by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(raw, { raw = it }, enabled = !saving)
            Text("تصدير جداول البيانات الخام قبل إخفاء الحقول والأقسام (Excel وWord)", style = MaterialTheme.typography.bodySmall)
        }
        StudioChoiceRow(Icons.Default.GridOn, "حفظ Excel", "جدول بيانات قابل للتعديل", !saving) {
            saveOffice(ExportFormatV2.XLSX, raw)
        }
        StudioChoiceRow(Icons.Default.Description, "حفظ Word", "مستند قابل للتعديل", !saving) {
            saveOffice(ExportFormatV2.DOCX, raw)
        }
    } else Text("حفظ المسودة في التنزيلات يتطلب Android 10 أو أحدث.",style=MaterialTheme.typography.bodySmall)
    if(saving)LinearProgressIndicator(Modifier.fillMaxWidth())
    if (saveMessage.isNotBlank()) Text(saveMessage, style = MaterialTheme.typography.bodySmall)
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
    var showTable by remember { mutableStateOf(initial.showMonthlyTable) }
    var explicit by remember { mutableStateOf(initial.explicit) }
    var columns by remember { mutableStateOf(initial.columns) }
    var reverse by remember { mutableStateOf(initial.reverseSurahs) }
    AlertDialog(onDismissRequest=onDismiss,title={Text("أعمدة التقرير الشهري")},text={
        Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(showTable, { showTable = it })
                Text("إضافة جدول مستقل لكل طالب وشهر")
            }
            Text("تُطبّق الأعمدة المتوافقة على جداول المسارات ما لم تخصّص الجدول بصورة مستقلة.")
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                Checkbox(reverse,{reverse=it});Text("السور تنازليًا (الآيات تصاعديًا)")
            }
            val order=columns+MonthlyColumnV2.entries.filterNot{it in columns}
            order.forEach{c->
                val index=columns.indexOf(c)
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Checkbox(index>=0,{checked->explicit=true;columns=if(checked)columns+c else columns-c},enabled=index<0||columns.size>1)
                    Text(c.label,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={explicit=true;columns=columns.toMutableList().apply{add(index-1,removeAt(index))}},enabled=index>0){Text("↑")}
                    TextButton(onClick={explicit=true;columns=columns.toMutableList().apply{add(index+1,removeAt(index))}},enabled=index>=0&&index<columns.lastIndex){Text("↓")}
                }
            }
            TextButton({columns=MonthlyColumnV2.defaults;reverse=true;explicit=false;showTable=false}){Text("استعادة الافتراضي")}
        }
    },confirmButton={TextButton({onApply(initial.copy(columns=columns.toList(),reverseSurahs=reverse,explicit=explicit,showMonthlyTable=showTable))}){Text("تطبيق")}},
        dismissButton={TextButton(onDismiss){Text("إلغاء")}})
}
