@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.draw.clip
import com.mohammedsamir.halaqati.ui.presentation.SyncPresentationRules
import androidx.compose.foundation.lazy.LazyColumn
import com.mohammedsamir.halaqati.ui.components.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.OfflineQueue
import com.mohammedsamir.halaqati.data.HalaqatiRepository
import com.mohammedsamir.halaqati.data.MushafRetryRules
import com.mohammedsamir.halaqati.model.SyncState
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.StateNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun SyncCenterScreen(sync: SyncState, onSync: () -> Unit, onOpenSessions: (() -> Unit)? = null) {
    var discardId by remember { mutableStateOf<Long?>(null) }
    var preview by remember { mutableStateOf<HalaqatiRepository.BlockedRecitationPreview?>(null) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<OfflineQueue.SnapshotItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var consistencyIssues by remember { mutableStateOf<List<String>>(emptyList()) }
    val pendingRows = rows.count { !it.blocked }
    val blockedRows = rows.count { it.blocked }

    suspend fun reload() {
        loading = true
        rows = try {
            withContext(Dispatchers.IO) { AppGraph.repo.queueSnapshot() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message ?: "تعذر قراءة قائمة المزامنة"
            emptyList()
        }
        consistencyIssues = try {
            withContext(Dispatchers.IO) { AppGraph.repo.tathbitConsistencyIssues() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        loading = false
    }

    LaunchedEffect(sync.pending, sync.blocked) { reload() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = "مركز المزامنة",
            onRefresh = { scope.launch { reload() } },
            pending = pendingRows,
        )
        if (consistencyIssues.isNotEmpty()) {
            StateNotice(
                "فحص مسار التثبيت: ${consistencyIssues.size} حالة تحتاج تصحيح — " + consistencyIssues.take(3).joinToString("؛ "),
                kind = "error",
            )
        }
                if (loading && rows.isNotEmpty()) {
            StateNotice(
                "جارٍ تحديث حالة المزامنة…",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        message?.let {
            StateNotice(it, "error", Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SyncMetric("الاتصال", if (sync.online) "متصل" else "غير متصل", Modifier.weight(1f))
            SyncMetric("معلّق", pendingRows.toString(), Modifier.weight(1f))
            SyncMetric("يحتاج مراجعة", blockedRows.toString(), Modifier.weight(1f))
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            border = BorderStroke(1.dp, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.45f)),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (sync.online) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (sync.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (sync.online) "الاتصال بالخادم متاح" else "أنت تعمل دون اتصال",
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            sync.lastSync?.let { "آخر مزامنة: ${prettyInstant(it)}" }
                                ?: "لم تُسجل مزامنة ناجحة في هذه الجلسة",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = onSync,
                        enabled = sync.online && !sync.syncing,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        if (sync.syncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (sync.syncing) "جارٍ…" else "مزامنة")
                    }
                }
                androidx.compose.animation.AnimatedVisibility(visible = !sync.online) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        com.mohammedsamir.halaqati.ui.components.HalaqatiMotion(com.mohammedsamir.halaqati.ui.components.HalaqatiAnimation.Offline, Modifier.size(84.dp))
                    }
                }
                androidx.compose.animation.AnimatedVisibility(visible = sync.syncing) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        com.mohammedsamir.halaqati.ui.components.HalaqatiMotion(com.mohammedsamir.halaqati.ui.components.HalaqatiAnimation.Sync, Modifier.size(72.dp))
                    }
                }
                if (!sync.online && pendingRows > 0) {
                    val pendingLabel = when (pendingRows) { 1 -> "تغيير واحد"; 2 -> "تغييران"; in 3..10 -> "$pendingRows تغييرات"; else -> "$pendingRows تغييرًا" }
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            "تم حفظ $pendingLabel محليًا على هذا الجهاز. لن تضيع عند إغلاق الشاشة، وستُرفع تلقائيًا بعد عودة الاتصال.",
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (blockedRows > 0) {
                    val blockedLabel = when (blockedRows) { 1 -> "هذه العملية تحتاج"; 2 -> "هاتان العمليتان تحتاجان"; else -> "هذه العمليات تحتاج" }
                    Text(
                        "$blockedLabel مراجعة. افتح التفاصيل، وصحح السجل أو أعد المحاولة بعد معالجة السبب.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    AppGraph.repo.retryAllBlockedQueueItems()
                                }
                                reload()
                            }
                        },
                        enabled = sync.online && !sync.syncing,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Default.Replay, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("إعادة محاولة العمليات التي لا تحتاج مراجعة فردية")
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (loading && rows.isEmpty()) {
            LoadingSkeleton(rows = 3, modifier = Modifier.padding(horizontal = 12.dp))
        }
        if (!loading && rows.isEmpty()) {
            EmptyState("لا توجد عمليات معلقة — البيانات متزامنة")
        } else {
            LazyColumn(
                state = androidx.compose.foundation.lazy.rememberLazyListState(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows, key = { it.id }) { item ->
                    var showTechnicalDetails by remember(item.id) { mutableStateOf(false) }
                    val edgeColor = when {
                        item.conflict -> MaterialTheme.colorScheme.tertiary
                        item.blocked -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    Modifier
                                        .width(4.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(edgeColor),
                                )
                                Icon(
                                    if (item.blocked) Icons.Default.ErrorOutline else Icons.Default.CloudUpload,
                                    contentDescription = null,
                                    tint = edgeColor,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        SyncPresentationRules.title(item.method, item.path),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "المحاولات: ${item.attempts} · ${prettyMillis(item.created)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    color = if (item.blocked) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (item.blocked) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    shape = MaterialTheme.shapes.extraLarge,
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            if (item.blocked) Icons.Default.WarningAmber else Icons.Default.Schedule,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(when { item.conflict -> "تعارض"; item.blocked -> "مراجعة"; else -> "بانتظار الرفع" }, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            TextButton(onClick = { showTechnicalDetails = !showTechnicalDetails }) {
                                Text(if (showTechnicalDetails) "إخفاء التفاصيل التقنية" else "التفاصيل التقنية")
                                Icon(if (showTechnicalDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                            }
                            if (showTechnicalDetails) {
                                val techText = "${item.method} ${item.path.substringBefore('?')}\n${item.lastError.orEmpty()}"
                                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                                var copiedTech by remember(item.id) { mutableStateOf(false) }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text("تقرير تقني (LTR)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                            TextButton(
                                                onClick = {
                                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(techText))
                                                    copiedTech = true
                                                },
                                                modifier = Modifier.heightIn(min = 36.dp),
                                            ) { Text(if (copiedTech) "تم النسخ" else "نسخ", style = MaterialTheme.typography.labelMedium) }
                                        }
                                        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                                            SelectionContainer {
                                                Text(
                                                    techText,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (item.blocked && !item.lastError.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = MaterialTheme.shapes.medium,
                                ) {
                                    Text(
                                        simplifyError(item.lastError),
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                            if (!item.blocked && item.attempts > 0 && !item.lastError.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = .7f),
                                    shape = MaterialTheme.shapes.medium,
                                ) {
                                    Text(
                                        "آخر محاولة: ${simplifyTransientError(item.lastError)} · ستتم إعادة المحاولة تلقائيًا",
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                            if (item.blocked && item.entityTable == "recitation_entries" &&
                                MushafRetryRules.requiresIndividualReview(item.body, item.lastError)) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        try {
                                            preview = withContext(Dispatchers.IO) { AppGraph.repo.blockedRecitationPreview(item.id) }
                                            if (preview == null) message = "تعذر قراءة المعاينة؛ بقي التعديل محفوظًا"
                                        } catch (e: Exception) {
                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                            message = "تعذر معاينة التسميع؛ بقي التعديل محفوظًا"
                                        }
                                    }
                                }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("معاينة الاسترداد") }
                            }
                            if (item.conflict && item.path == com.mohammedsamir.halaqati.data.StudentLifecycleRules.PATH) {
                                Text("تغيرت حالة الطالب أو الخطة على الخادم. اعتمد النسخة الحالية ثم أعد اختيار حالة الطالب والخطة من الملف؛ لا يُفرض الطلب القديم.",
                                    style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { AppGraph.repo.resolveConflictUseServer(item.id) }
                                        reload()
                                    }
                                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("مراجعة النسخة الحالية") }
                            } else if (item.conflict) {
                                Text(
                                    "تم العثور على تعديل أحدث في الخادم. اختر صراحة أي نسخة تريد اعتمادها؛ لن يُحذف أي تعديل تلقائيًا.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { AppGraph.repo.resolveConflictUseLocal(item.id) }
                                            reload()
                                        }
                                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text("اعتماد تعديلي") }
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { AppGraph.repo.resolveConflictUseServer(item.id) }
                                            reload()
                                        }
                                    }, modifier = Modifier.heightIn(min = 48.dp)) { Text("نسخة الخادم") }
                                }
                            } else if (item.blocked) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            message = withContext(Dispatchers.IO) {
                                                val refusal = AppGraph.repo.retryBlockedQueueItem(item.id)
                                                if (refusal == null) AppGraph.repo.scheduleSync()
                                                refusal
                                            }
                                            reload()
                                        }
                                    }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Icon(Icons.Default.Refresh, contentDescription = null)
                                        Text(" إعادة المحاولة")
                                    }
                                    TextButton(onClick = { discardId = item.id }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                        Text(" حذف العملية")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    preview?.let { info ->
        HalaqatiAlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("مراجعة التسميع المحفوظ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(info.reason)
                    Text("الجلسة: ${info.sessionLabel ?: info.sessionId}\nالطالب: ${info.studentName ?: info.studentId}")
                    SelectionContainer {
                        Text("المراجعة المحلية: ${info.localRevision ?: "غير متاحة"}\nالمراجعة الأساسية: ${info.baseRevision ?: "غير متاحة"}\nمراجعة الخادم: ${info.serverRevision ?: "غير متاحة"}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Text("هذه معاينة فقط. لم تُحذف البيانات ولم تُعد عملية الرفع. راجع الجلسة المحددة والطالب قبل أي قرار.")
                }
            },
            confirmButton = {
                if (onOpenSessions != null && info.sessionLabel != null) TextButton(onClick = { preview = null; onOpenSessions() }) { Text("فتح قائمة الجلسات") }
                else TextButton(onClick = { preview = null }) { Text("إغلاق") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("عودة") } },
        )
    }
    discardId?.let { id ->
        HalaqatiAlertDialog(
            onDismissRequest = { discardId = null },
            title = { Text("حذف العملية المعلّقة؟") },
            text = { Text("سيُحذف هذا التعديل من قائمة الرفع، وقد لا يصل إلى الأجهزة الأخرى. راجع التفاصيل قبل المتابعة.") },
            confirmButton = {
                TextButton(onClick = {
                    discardId = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { AppGraph.repo.discardQueueItem(id) }
                            reload()
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { message = "تعذر حذف العملية. حاول مرة أخرى." }
                    }
                }) { Text("حذف العملية", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { discardId = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun SyncMetric(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private fun simplifyError(error: String): String {
    val clean = error.replace("\\n", " ").replace(Regex("\\s+"), " ").trim()
    return when {
        clean.contains("row-level security", ignoreCase = true) || clean.contains("RLS", ignoreCase = true) ->
            "رفضت صلاحيات قاعدة البيانات هذه العملية. أعد فتح الحساب أو تحقق من صلاحية الدور وربط الحلقة/الطالب ثم أعد المحاولة."
        clean.contains("violates check constraint", ignoreCase = true) ->
            "إحدى القيم لا تطابق قواعد البيانات المسموح بها. افتح السجل وصحح القيمة قبل إعادة المحاولة."
        clean.contains("duplicate", ignoreCase = true) ->
            "يوجد سجل مطابق بالفعل في الخادم. حدّث البيانات ثم أعد المحاولة إذا لزم."
        else -> "تعذر إتمام العملية. راجع السجل أو افتح التفاصيل لمعرفة السبب."
    }
}

private fun simplifyTransientError(error: String): String {
    val clean = error.replace("\n", " ").replace(Regex("\\s+"), " ").trim()
    return when {
        clean.contains("timeout", ignoreCase = true) || clean.contains("timed out", ignoreCase = true) -> "انتهت مهلة الاتصال"
        clean.contains("resolve host", ignoreCase = true) || clean.contains("hostname", ignoreCase = true) -> "تعذر الوصول إلى الخادم"
        clean.contains("network", ignoreCase = true) || clean.contains("connection", ignoreCase = true) -> "اتصال الشبكة غير مستقر"
        else -> "تعذر الرفع مؤقتًا"
    }
}

private fun prettyMillis(value: Long): String = runCatching {
    com.mohammedsamir.halaqati.ui.components.GazaTime.fromMillis(value).replace(" م", "\u00A0م").replace(" ص", "\u00A0ص")
}.getOrDefault("—")

private fun prettyInstant(value: String): String =
    com.mohammedsamir.halaqati.ui.components.GazaTime.dateTime(value).replace(" م", "\u00A0م").replace(" ص", "\u00A0ص")
