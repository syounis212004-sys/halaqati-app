package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.layout.*
import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import com.mohammedsamir.halaqati.data.PerfLog

/** Reuse the bundled mushaf reader. Follow-up marks never change the saved recitation. */
@Composable
internal fun StudentMushafFollowup(studentId: String, halaqaId: String, entryId: String? = null, close: () -> Unit) {
    val owner = remember(studentId, halaqaId) { AppGraph.repo.currentUserId() }
    var days by remember(studentId, halaqaId) { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var rows by remember(studentId, halaqaId, entryId, days, refresh) { mutableStateOf<JSONArray?>(null) }
    var decoded by remember(studentId, halaqaId, entryId, days, refresh) { mutableStateOf<MushafFollowupProjection?>(null) }
    var offlinePreview by remember(studentId, halaqaId, entryId, days, refresh) { mutableStateOf(false) }
    var error by remember(studentId, halaqaId, entryId, days, refresh) { mutableStateOf<String?>(null) }
    var verifiedAt by remember(studentId, halaqaId, entryId, days, refresh) { mutableStateOf(0L) }
    LaunchedEffect(studentId, halaqaId, entryId, days, refresh) {
        try {
            val (data, projection) = withContext(Dispatchers.IO) {
                val history = AppGraph.repo.studentMushafHistory(studentId,halaqaId,days,entryId)
                history to decodeHistory(history.rows)
            }
            if (AppGraph.repo.currentUserId() != owner) { close(); return@LaunchedEffect }
            decoded = projection
            rows = data.rows
            offlinePreview = data.cached
            verifiedAt = data.expiresAt
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { rows = null; error = e.message ?: "تعذر تحميل مصحف الطالب" }
    }
    LaunchedEffect(verifiedAt) {
        if (verifiedAt > 0L) {
            // Do not keep a sensitive offline snapshot open indefinitely.
            while (System.currentTimeMillis() < verifiedAt) {
                kotlinx.coroutines.delay(minOf(1000L,(verifiedAt-System.currentTimeMillis()).coerceAtLeast(1L)))
                if (AppGraph.repo.currentUserId() != owner) { rows = null; close(); return@LaunchedEffect }
            }
            rows = null
            decoded = null
            error = "انتهت صلاحية العرض المحفوظ؛ حدّث البيانات"
        }
    }
    val header: @Composable () -> Unit = {
        StudentFollowupHeader(days, { days = it }, { refresh++ }, offlinePreview, decoded?.mistakes, decoded?.prompts)
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val result = rows
        if (result == null) Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = close) { Text("إغلاق") }
                header()
                if (error == null) CircularProgressIndicator() else Text(error.orEmpty())
            }
        } else {
            val projection = decoded ?: return@Dialog
            val start = result.optJSONObject(0)?.optInt("start_page",1)?.coerceIn(1,604) ?: 1
            val session = remember(result) { MushafEngine.Session(projection.marks.minOfOrNull { it.page } ?: start).apply { restore(projection.marks) } }
            key(result) {
                MushafScreenContent(session, start, { 0 to 0 }, { null }, { _, _, _ -> false }, { _, _ -> }, close,
                    readOnly = true, followupDetails = projection.details, followupCounts = projection.counts, followupHeader = {
                        header()
                        if (result.length() == 0) Text("لا توجد تسميعات في هذه الفترة.", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                        if (projection.unknown > 0) Text("بعض التسميعات القديمة لا تحتوي على مواقع محفوظة للعلامات.", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                        if (days > 0 && result.length() >= 100) Text("تم عرض أحدث ١٠٠ تسميع فقط.", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall)
                    })
            }
        }
    }
}

internal data class MushafFollowupProjection(val marks: List<MushafEngine.Mark>, val details: Map<String,String>,
    val unknown: Int, val counts: Map<String,Int>, val mistakes: Int, val prompts: Int)

internal fun decodeHistory(result: JSONArray): MushafFollowupProjection {
    return PerfLog.time("mushafFollowup (decode)") {
                val all = mutableListOf<Pair<MushafEngine.Mark,String>>()
                var unknown = 0
                for(i in 0 until result.length()) {
                    val row = result.getJSONObject(i)
                    val decoded = MushafMarkJson.decode(row.optJSONObject("mushaf_marks"))
                    if (decoded == null) { unknown++; continue }
                    val date = row.optJSONObject("sessions")?.optString("session_date").orEmpty()
                    val activity = when(row.optString("activity_type")) {
                        "new_hifz" -> "حفظ"; "sard" -> "سرد"; "tathbit","review_far" -> "تثبيت"; "review_near" -> "مراجعة"; else -> "تسميع"
                    }
                    decoded.forEach { mark -> all += mark to "$date · $activity · ${if (mark.type == MushafEngine.MarkType.Mistake) "خطأ" else "تلقين"} · ${mark.labelAr()}" }
                }
                val grouped = all.groupBy { it.first.id }
                MushafFollowupProjection(grouped.values.map { it.first().first }, grouped.mapValues { (_,value) ->
                    "عدد مرات التسجيل: ${digits(value.size)}\n" + value.map { it.second }.joinToString("\n")
                }, unknown, grouped.mapValues { it.value.size },
                    all.count { it.first.type == MushafEngine.MarkType.Mistake },
                    all.count { it.first.type == MushafEngine.MarkType.Prompt })
            }

}

internal fun MushafEngine.MarkKind.labelAr(): String = when (this) {
    MushafEngine.MarkKind.Word -> "كلمة"
    MushafEngine.MarkKind.Harakah -> "حركة"
    MushafEngine.MarkKind.AyahStart -> "بداية آية"
}

internal fun MushafEngine.Mark.labelAr(): String =
    if (focus != null && kind == MushafEngine.MarkKind.Word) "حرف" else kind.labelAr()

@Composable
internal fun StudentFollowupHeader(days: Int, select: (Int) -> Unit, refresh: () -> Unit,
                                   offline: Boolean, mistakes: Int?, prompts: Int?) {
    var expanded by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxWidth().calmContentSize().padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { expanded = !expanded }) {
                Text("مصحف الطالب", style = MaterialTheme.typography.titleSmall)
                Text(if (expanded) " −" else " ＋")
            }
            if (mistakes != null && prompts != null) {
                Text("أخطاء ${digits(mistakes)} · تلقين ${digits(prompts)}", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium)
            } else Spacer(Modifier.weight(1f))
            IconButton(onClick = refresh) { Icon(Icons.Default.Refresh, "تحديث المتابعة") }
        }
        if (offline) Text("محفوظ محليًا", style = MaterialTheme.typography.labelSmall)
        if (expanded) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "آخر تسميع", 7 to "٧ أيام", 30 to "٣٠ يومًا").forEach { (value,label) ->
                FilterChip(selected = days == value, onClick = { select(value) }, label = { Text(label) })
            }
        }
    }
}
