package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import com.mohammedsamir.halaqati.documents.reports.v2.preview.StudioPremiumDraftHtml
import com.mohammedsamir.halaqati.documents.reports.v2.preview.StudioPremiumRow
import androidx.compose.ui.platform.testTag
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.report.LiveReportDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Network-only candidate. No legacy cache, synthetic fallback or official export. */
@Composable
internal fun ReportStudioLivePreview(accountId: String, scopeId: String, scopeName: String, from: String, to: String, selected: ReportTypeV2) {
    key(accountId, scopeId, from, to, selected) {
        var attempt by remember { mutableIntStateOf(0) }
        var draft by remember { mutableStateOf<LiveReportDraft?>(null) }
        var loading by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var compact by remember { mutableStateOf(false) }
        var economic by remember { mutableStateOf(false) }
        LaunchedEffect(selected, attempt) {
            draft = null
            failed = false
            val reportType = selected
            if (!canOpenStudioLivePreview(reportType, scopeId)) return@LaunchedEffect
            loading = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val reader = ReportStudioLiveReader(AppGraph.repo)
                    reader.readReport(accountId, scopeId, from, to, reportType).takeIf { reader.revalidate(it) }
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
            Text("سجلات مباشرة · للمعاينة فقط", color = MaterialTheme.colorScheme.primary)
            Row {
                TextButton(onClick = { draft = null; attempt++ }, enabled = !loading) { Text("تحديث من الخادم") }
            }
            Text(reportStudioCatalog.getValue(selected), fontWeight = FontWeight.Bold)
            when {
                loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                failed -> Text("تعذر التحقق من البيانات أو الصلاحيات. لا تُعرض نسخة محفوظة.", color = MaterialTheme.colorScheme.error)
                draft != null && AppGraph.repo.currentUserId() == accountId -> {
                    val result = checkNotNull(draft)
                    if (result.rows.isEmpty()) { Text("لا توجد سجلات في هذه الفترة"); return@Column }
                    Text("عدد السجلات: ${result.rows.size}", modifier = Modifier.testTag("StudioLiveAttendanceCount"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = compact, onClick = { compact = !compact }, label = { Text("كثافة عالية") })
                        FilterChip(selected = economic, onClick = { economic = !economic }, label = { Text("اقتصادي") })
                    }
                    val html = remember(result, compact, economic, scopeName) {
                        StudioPremiumDraftHtml.build(
                            title = reportStudioCatalog[result.type].orEmpty(),
                            scope = scopeName, from = from, to = to,
                            rows = result.rows.map { StudioPremiumRow(it.studentName, it.sessionDate, it.detail) },
                            compact = compact, economic = economic, type = result.type,
                        )
                    }
                    StudioPremiumDraftPreview(html, Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 400.dp))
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
