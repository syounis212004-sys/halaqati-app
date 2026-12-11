package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.report.LiveAttendanceDraft
import com.mohammedsamir.halaqati.data.report.ReportStudioLiveReader
import com.mohammedsamir.halaqati.domain.report.v2.ReportTypeV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Network-only candidate. No legacy cache, synthetic fallback or official export. */
@Composable
internal fun ReportStudioLivePreview(accountId: String, scopeId: String, scopeName: String, from: String, to: String) {
    key(accountId, scopeId, from, to) {
        var query by remember { mutableStateOf("") }
        var selected by remember { mutableStateOf<ReportTypeV2?>(null) }
        var attempt by remember { mutableIntStateOf(0) }
        var draft by remember { mutableStateOf<LiveAttendanceDraft?>(null) }
        var loading by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(selected, attempt) {
            draft = null
            failed = false
            if (selected != ReportTypeV2.ATTENDANCE) return@LaunchedEffect
            loading = true
            try {
                val result = withContext(Dispatchers.IO) {
                    val reader = ReportStudioLiveReader(AppGraph.repo)
                    reader.readAttendance(accountId, scopeId, from, to).takeIf { reader.revalidate(it) }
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
            Text("استوديو التقارير V2", style = MaterialTheme.typography.titleLarge)
            Text("سجلات الحضور المسجلة المتاحة للحساب · قراءة مباشرة غير معتمدة · التصدير والأرشفة مغلقان",
                color = MaterialTheme.colorScheme.error)
            Text("$scopeName · $from — $to")
            if (selected == null) {
                OutlinedTextField(query, { query = it.take(80) }, label = { Text("البحث في 19 تقريرًا") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (scopeId == "all" || scopeId.isBlank()) Text("اختر حلقة واحدة من فلاتر التقارير قبل تحميل المعاينة.")
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(reportStudioCatalog.entries.filter { it.value.contains(query) || it.key.wireName.contains(query, true) }.toList(),
                        key = { it.key.wireName }) { (type, title) ->
                        val enabled = canOpenStudioLivePreview(type, scopeId)
                        OutlinedButton(onClick = { selected = type }, enabled = enabled,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(if (enabled) title else "$title · غير متاح حاليًا")
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { selected = null; draft = null }) { Text("العائلات") }
                    TextButton(onClick = { draft = null; attempt++ }, enabled = !loading) { Text("تحديث من الخادم") }
                }
                Text("الحضور والغياب", fontWeight = FontWeight.Bold)
                when {
                    loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    failed -> Text("تعذر التحقق من البيانات أو الصلاحيات. لا تُعرض نسخة محفوظة.", color = MaterialTheme.colorScheme.error)
                    draft != null && AppGraph.repo.currentUserId() == accountId -> {
                        val result = checkNotNull(draft)
                        Text("عدد السجلات: ${result.rows.size}", modifier = Modifier.testTag("StudioLiveAttendanceCount"))
                        if (result.rows.isEmpty()) Text("لا توجد سجلات حضور في هذه الفترة.")
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                            items(result.rows) { row ->
                                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                    Text(row.studentName, fontWeight = FontWeight.Medium)
                                    Text("${row.sessionDate} · " + when (row.status) {
                                        "present" -> "حاضر"
                                        "absent" -> "غائب"
                                        "late" -> "متأخر"
                                        "excused" -> "بعذر"
                                        else -> row.status
                                    })
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}
