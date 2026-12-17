package com.mohammedsamir.halaqati.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.documents.DocumentExportManager
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.PlatformOwnerState
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.items
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.YearMonth

internal val awardMetricLabels = linkedMapOf(
    "hifz" to "الحفظ", "sard" to "السرد", "tathbit" to "التثبيت", "attendance" to "الحضور",
    "behavior" to "السلوك", "improvement" to "التحسن (نقاط مئوية)", "quality" to "جودة التسميع", "exam" to "الاختبارات", "education" to "التقييم التربوي",
)
internal fun awardV2State(state: String): String = when (state) {
    "eligible" -> "مؤهل"
    "ineligible" -> "غير مستوفٍ"
    "incomplete" -> "بيانات ناقصة"
    "excluded" -> "مستبعد"
    else -> "غير معروف"
}
private fun trackLabel(track: String): String = when (track) {
    "general_hifz" -> "الحفظ والسرد"
    "tathbit" -> "التثبيت"
    "program" -> "البرنامج"
    "attendance" -> "الحضور المتميز"
    "behavior" -> "السلوك المتميز"
    "improvement" -> "الأكثر تحسنًا"
    else -> track
}
private fun nullableLong(row: JSONObject?, key: String): Long? =
    row?.takeUnless { it.isNull(key) }?.optLong(key, -1L)?.takeIf { it > 0 }
private fun nullableText(row: JSONObject, key: String): String =
    if (row.isNull(key)) "" else row.optString(key)
private fun reasonText(g: JSONObject): String {
    val missing = g.optJSONArray("missing")
    val unmet = g.optJSONArray("unmet")
    fun labels(a: org.json.JSONArray?): String = (0 until (a?.length() ?: 0)).joinToString("، ") {
        val key = a?.optString(it).orEmpty()
        awardMetricLabels[key] ?: if (key == "absences") "الغياب" else key
    }
    return listOfNotNull(
        labels(missing).takeIf { it.isNotBlank() }?.let { "بيانات غير متاحة لهذا الشهر: $it" },
        labels(unmet).takeIf { it.isNotBlank() }?.let { "لم يتحقق: $it" },
        nullableText(g, "exclusion_reason").takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}

@Composable
fun AwardPortal(profile: Profile, pending: Int, onRefresh: () -> Unit, legacy: @Composable () -> Unit) {
    var archive by rememberSaveable(profile.id) { mutableStateOf(false) }
    if (!archive) {
        AwardsV2Screen(profile, pending, onRefresh, onOpenArchive = { archive = true })
    } else {
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = { archive = false }, modifier = Modifier.align(Alignment.End)) { Text("العودة إلى التكريم الشهري") }
            Box(Modifier.weight(1f)) { legacy() }
        }
    }
}

@Composable
private fun AwardSelection(label: String, selected: String, choices: List<Pair<String, String>>, enabled: Boolean = true, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(onClick = { open = true }, enabled = enabled && choices.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(choices.firstOrNull { it.first == selected }?.second ?: "اختر", Modifier.weight(1f), maxLines = 2)
                Text("▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
                choices.forEach { (key, title) ->
                    DropdownMenuItem(text = { Text(title) }, onClick = { open = false; onSelect(key) })
                }
            }
        }
    }
}

private data class ReviewRequest(val action: String, val student: String? = null)

@Composable
fun AwardsV2Screen(profile: Profile, pending: Int, onRefresh: () -> Unit, onOpenArchive: (() -> Unit)? = null) {
    val context = LocalContext.current
    val prefs = remember(profile.id) { context.getSharedPreferences("awards_v2_" + profile.id, Context.MODE_PRIVATE) }
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    val draftExit = com.mohammedsamir.halaqati.ui.navigation.LocalDraftExitGuard.current
    fun changeSelection(action: () -> Unit) { if (draftExit != null) draftExit.request(action) else action() }
    val online by AppGraph.connectivity.online.collectAsState()
    var month by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("month", null)?.let { runCatching { YearMonth.parse(it) }.getOrNull() }?.takeUnless { it.isAfter(YearMonth.now()) }?.toString() ?: YearMonth.now().minusMonths(1).toString()) }
    var halaqa by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("halaqa", "").orEmpty()) }
    var track by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("track", "general_hifz").orEmpty()) }
    var category by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("category", "").orEmpty()) }
    var query by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("query", "").orEmpty()) }
    var tab by rememberSaveable(profile.id) { mutableIntStateOf(prefs.getInt("tab", 0).coerceIn(0,4)) }
    var revision by remember(profile.id) { mutableIntStateOf(0) }
    var scopes by remember(profile.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var contextLoading by remember(profile.id) { mutableStateOf(true) }
    var contextError by remember(profile.id) { mutableStateOf<String?>(null) }
    var snapshot by remember(profile.id, month, halaqa, track, revision, online) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(profile.id, month, halaqa, track, revision, online) { mutableStateOf(true) }
    var message by remember(profile.id) { mutableStateOf<String?>(null) }
    var busy by remember(profile.id) { mutableStateOf(false) }
    var detail by remember(profile.id, month, halaqa, track, revision) { mutableStateOf<JSONObject?>(null) }
    var review by remember(profile.id, month, halaqa, track, revision) { mutableStateOf<ReviewRequest?>(null) }
    var reason by remember { mutableStateOf("") }
    var exportData by remember(profile.id) { mutableStateOf<NativeReportExport.Table?>(null) }
    var exportTitle by remember(profile.id) { mutableStateOf("") }
    LaunchedEffect(profile.id, month, halaqa, track, category, query, tab) {
        prefs.edit().putString("month", month).putString("halaqa", halaqa).putString("track", track)
            .putString("category", category).putString("query", query).putInt("tab", tab).apply()
    }
    LaunchedEffect(profile.id, revision, online) {
        contextLoading = true
        scopes = emptyList()
        contextError = null
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardV2Context().awardObjects() } }
            .onSuccess { rows ->
                scopes = rows
                if (rows.none { it.optString("id") == halaqa }) halaqa = rows.firstOrNull()?.optString("id").orEmpty()
            }.onFailure {
                contextError = if (it is com.mohammedsamir.halaqati.data.SupabaseException && it.status == 404)
                    "محرك التكريم المطور لم يُفعّل على الخادم بعد." else (it.message ?: "تعذر تحميل النطاقات")
            }
        contextLoading = false
    }
    val selected = scopes.firstOrNull { it.optString("id") == halaqa }
    val access = selected?.optString("role").orEmpty()
    val admin = access == "admin"
    val staff = access == "staff"
    val allowedTracks = if (selected?.optString("type") == "regular")
        listOf("general_hifz", "tathbit", "attendance", "behavior", "improvement") else listOf("program", "attendance", "behavior", "improvement")
    LaunchedEffect(halaqa, selected?.optString("type")) {
        if (selected != null && track !in allowedTracks) track = allowedTracks.first()
    }
    LaunchedEffect(profile.id, month, halaqa, track, selected?.optString("id"), revision, online) {
        snapshot = null
        if (selected == null || track !in allowedTracks) { loading = false; return@LaunchedEffect }
        loading = true
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardV2Snapshot("$month-01", halaqa, track) } }
            .onSuccess { row ->
                if (row.optString("month").take(7) == month && row.optString("halaqa_id") == halaqa && row.optString("track") == track) snapshot = row
                else message = "استلم التطبيق نتيجة لنطاق مختلف"
            }.onFailure { message = it.message ?: "تعذر تحميل النتيجة" }
        loading = false
    }
    val rows = snapshot?.optJSONArray("rows")?.awardObjects().orEmpty()
    val categories = rows.associate { nullableText(it, "category_id") to nullableText(it, "category_name").ifBlank { "غير مصنف" } }
    LaunchedEffect(snapshot, category) { if (snapshot != null && category.isNotBlank() && category !in categories) category = "" }
    val filtered = rows.filter { (category.isBlank() || nullableText(it, "category_id") == category) && it.optString("name").contains(query.trim(), ignoreCase = true) }
    val incompleteCount = rows.count { row ->
        val grade = row.optJSONObject("grade")
        grade == null || (grade.optString("state") != "excluded" && (grade.optString("state") !in setOf("eligible", "ineligible") || (grade.optJSONArray("missing")?.length() ?: 0) > 0))
    }
    var eligibilityFilter by remember(profile.id, month, halaqa, track) { mutableStateOf("all") }
    val currentRun = nullableLong(snapshot, "run_id")
    val status = snapshot?.optString("status").orEmpty()
    val staleDraft = status == "draft" && snapshot?.optBoolean("needs_recompute") == true
    val writable = online && !busy && !loading && !contextLoading && selected != null && snapshot != null
    val approvalReady = writable && status == "draft" && currentRun != null && YearMonth.parse(month) < YearMonth.now() && rows.isNotEmpty() && incompleteCount == 0 && !staleDraft
    com.mohammedsamir.halaqati.ui.navigation.RegisterDraftExit(dirty = false, saving = busy)
    val xlsxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
        val data = exportData
        if (uri != null && data != null && repo.currentUserId() == profile.id) DocumentExportManager.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { NativeReportExport.exportXlsx(context, uri, data, "التكريم") } }
                .onFailure { message = it.message ?: "تعذر حفظ التقرير" }
        }
        exportData = null
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val data = exportData
        val title = exportTitle
        if (uri != null && data != null && repo.currentUserId() == profile.id) DocumentExportManager.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { AwardsV2Export.pdf(context, uri, data, title) } }
                .onFailure { message = it.message ?: "تعذر حفظ التقرير" }
        }
        exportData = null
    }
    fun issueCertificates(chosen: List<JSONObject>) {
        val run = currentRun ?: return
        if (!writable || !admin || status != "approved" || chosen.isEmpty()) return
        val ids = chosen.filter { it.optBoolean("certificate") && it.optBoolean("winner") }.map { it.optString("student_id") }.filter { it.isNotBlank() }.distinct()
        if (ids.isEmpty()) return
        busy = true
        scope.launch {
            var exported = 0
            var failed = 0
            try {
                for (id in ids) {
                    if (repo.currentUserId() != profile.id) break
                    runCatchingCancellable {
                        val result = withContext(Dispatchers.IO) { repo.issueAwardV2Certificate(run,id) }
                        require(repo.currentUserId() == profile.id) { "تغيّر الحساب النشط" }
                        val record = com.mohammedsamir.halaqati.model.CertificateRecord.from(result.getJSONObject("record"))
                        val revisionRow = com.mohammedsamir.halaqati.model.CertificateRevisionRow.from(result.getJSONObject("revision"))
                        val draft = NativeCertificate.draftFromRevision(record,revisionRow)
                        NativeCertificate.archive(context,profile.id,listOf(draft))
                        NativeCertificate.exportToDownloads(context,profile.id,draft)
                    }.onSuccess { exported++ }.onFailure { failed++; message = it.message ?: "تعذر إصدار شهادة" }
                }
                message = "تم حفظ $exported شهادة PDF، وتعذر $failed. إعادة الطلب لا تخصص رقمًا جديدًا للشهادة نفسها."
            } finally { busy = false }
        }
    }
    fun perform(action: String, student: String? = null, explanation: String? = null) {
        if (!writable || (action == "approve" && !approvalReady)) return
        val m = month; val h = halaqa; val t = track; val expected = currentRun
        busy = true
        scope.launch {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    if (action == "compute" || action == "reopen") repo.computeAwardV2("$m-01", h, t, expected, explanation)
                    else repo.reviewAwardV2("$m-01", h, t, requireNotNull(expected), action, student, requireNotNull(explanation))
                }
            }.onSuccess { message = "تم تأكيد العملية من الخادم"; revision++ }
                .onFailure { message = it.message ?: "تعذر تنفيذ العملية" }
            busy = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "التكريم الشهري", pending = pending, onRefresh = { if (!busy) changeSelection { revision++; onRefresh() } })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!online) item { StateNotice("آخر نسخة محلية مصرح بها سابقًا. التعديلات تحتاج الإنترنت.", "warning") }
            message?.let { item { StateNotice(it, "info") } }
            contextError?.let { item { StateNotice(it, "warning") } }
            if (contextLoading) item { LoadingSkeleton(rows = 3) }
            if (!contextLoading && contextError == null && scopes.isEmpty()) item { Text("لا توجد حلقات مصرح بها.") }
            if (scopes.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = !busy && YearMonth.parse(month).year > 2000, onClick = { changeSelection { month = YearMonth.parse(month).minusMonths(1).toString() } }) { Text("السابق") }
                        Text(awardMonthLabel(month), fontWeight = FontWeight.Bold)
                        TextButton(enabled = !busy && YearMonth.parse(month) < YearMonth.now(), onClick = { changeSelection { month = YearMonth.parse(month).plusMonths(1).toString() } }) { Text("التالي") }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AwardSelection("الحلقة أو البرنامج", halaqa, scopes.map { it.optString("id") to it.optString("name") }, !busy) { value ->
                                changeSelection { halaqa = value; category = "" }
                            }
                            AwardSelection("نوع التكريم", track, allowedTracks.map { it to trackLabel(it) }, !busy) { value ->
                                changeSelection { track = value; category = "" }
                            }
                            AwardSelection("العرض", tab.toString(), listOf("0" to "الملخص", "1" to "الترتيب", "2" to "الأهلية", "3" to "الإعدادات", "4" to "الإدارة"), !busy) { value ->
                                changeSelection { tab = value.toInt() }
                            }
                        }
                    }
                }
                if (admin && (tab in 0..2 || staleDraft)) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = writable, onClick = {
                            if (status == "approved") { review = ReviewRequest("reopen"); reason = "" } else perform("compute")
                        }) { Text(if (status == "approved") "إعادة فتح" else if (currentRun != null) "إعادة حساب النتائج" else "حساب النتائج") }
                        Button(enabled = approvalReady, onClick = {
                            review = ReviewRequest("approve"); reason = ""
                        }) { Text("اعتماد النطاق") }
                    }
                }
                if (staleDraft) item { StateNotice("تغيرت بيانات الشهر بعد حساب المسودة. أعد الحساب لعرض النتائج الصحيحة؛ لا يمكن اعتماد المسودة القديمة.", "warning") }
                if (tab == 4 && selected != null) item {
                    AwardOperationsPanel(month, halaqa, track, admin, online, busy, onChanged = { revision++ })
                }
                if (tab == 4 && onOpenArchive != null) item { TextButton(onClick = { changeSelection { onOpenArchive() } }, modifier = Modifier.fillMaxWidth()) { Text("التكريم المعتمد سابقًا") } }
                if (loading && tab in 0..2) item { LoadingSkeleton(rows = 3) }
                if (!loading && status == "unavailable" && tab in 0..2) item { Text("لا توجد نسخة محسوبة لهذا النطاق.") }
                if (tab == 3 && selected != null) item {
                    if (admin) AwardPolicyEditor(profile, halaqa, track, revision, online, busy, onSaved = { message = "حُفظت نسخة المعايير. أعد الحساب لتطبيقها على المسودة."; revision++ })
                    else Text("لا تملك صلاحية تعديل المعايير.")
                }
                if (!loading && !staleDraft && snapshot != null && status != "unavailable" && tab in 0..2) {
                    item { Text(if (status == "approved") "نتائج معتمدة" else "مسودة · نتائج أولية", fontWeight = FontWeight.Bold) }
                    if (tab == 0) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("الطلاب الظاهرون: ${rows.size}")
                                    Text("المؤهلون: ${rows.count { it.optJSONObject("grade")?.optString("state") == "eligible" }}")
                                    Text("المكرّمون: ${rows.count { it.optBoolean("winner") }}")
                                    if (admin || staff) {
                                        Text("البيانات الناقصة: $incompleteCount")
                                        Text("المستبعدون: ${rows.count { it.optJSONObject("grade")?.optString("state") == "excluded" }}")
                                        if (incompleteCount > 0 && status == "draft") StateNotice("راجع البيانات الناقصة في تبويب الأهلية قبل الاعتماد.", "warning")
                                    }
                                }
                            }
                        }
                        if (admin && status == "approved") item {
                            val entitled = filtered.filter { it.optBoolean("certificate") && it.optBoolean("winner") }
                            Button(enabled = writable && entitled.isNotEmpty(), onClick = { issueCertificates(entitled) }) { Text("إصدار ${entitled.size} شهادة للمستحقين الظاهرين") }
                        }
                        if (admin || staff) item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = online && !busy && rows.isNotEmpty() && exportData == null, onClick = {
                                    exportData = AwardsV2Export.table(snapshot!!, filtered); xlsxLauncher.launch("Halaqati-awards-$month.xlsx")
                                }) { Text("Excel") }
                                OutlinedButton(enabled = online && !busy && rows.isNotEmpty() && exportData == null, onClick = {
                                    exportData = AwardsV2Export.table(snapshot!!, filtered); exportTitle = "تكريم ${awardMonthLabel(month)} · ${selected?.optString("name").orEmpty()}"; pdfLauncher.launch("Halaqati-awards-$month.pdf")
                                }) { Text("PDF") }
                            }
                        }
                    } else {
                        item { OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("البحث بالاسم") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                        item {
                            AwardSelection("الفئة", category, listOf("" to "كل الفئات") + categories.entries.filter { it.key.isNotBlank() }.map { it.key to it.value }) { category = it }
                        }
                        if (tab == 2) item {
                            AwardSelection("حالة الأهلية", eligibilityFilter, listOf("all" to "الجميع", "eligible" to "مؤهل", "ineligible" to "غير مستوفٍ", "incomplete" to "بيانات ناقصة", "excluded" to "مستبعد")) { eligibilityFilter = it }
                        }
                        if (tab == 1) {
                            val groups = filtered.filter { it.optBoolean("winner") && it.optInt("rank") in 1..3 }.groupBy { nullableText(it, "category_id") }
                            items(groups.values.toList()) { group ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(nullableText(group.first(), "category_name").ifBlank { "غير مصنف" }, fontWeight = FontWeight.Bold)
                                        group.sortedBy { it.optInt("rank") }.forEach { row ->
                                            Row(Modifier.fillMaxWidth().clickable { detail = row }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Text("المركز ${row.optInt("rank")}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                                                Text(row.optString("name"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                                Text(awardNum(row.optJSONObject("grade")?.optDouble("score") ?: Double.NaN))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val visibleRows = when {
                            tab == 1 -> filtered.filter { !it.isNull("rank") && !it.optBoolean("winner") }
                            eligibilityFilter != "all" -> filtered.filter { it.optJSONObject("grade")?.optString("state") == eligibilityFilter }
                            else -> filtered
                        }
                        if (visibleRows.isEmpty() && (tab != 1 || filtered.none { !it.isNull("rank") })) item {
                            Text(if (tab == 1) "لا يوجد ترتيب مؤهل حاليًا؛ راجع الأهلية." else "لا توجد نتائج مطابقة لهذا الاختيار.")
                        }
                        items(visibleRows) { row ->
                            val g = row.optJSONObject("grade") ?: JSONObject()
                            Card(Modifier.fillMaxWidth().clickable { detail = row }) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(row.optString("name"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                        Text(awardNum(g.optDouble("score")))
                                    }
                                    Text(awardV2State(g.optString("state")) + (if (row.isNull("rank")) "" else " · المركز ${row.optInt("rank")}"), style = MaterialTheme.typography.bodySmall)
                                    reasonText(g).takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    detail?.let { row ->
        val grade = row.optJSONObject("grade") ?: JSONObject()
        val breakdown = grade.optJSONObject("breakdown") ?: JSONObject()
        HalaqatiAlertDialog(onDismissRequest = { detail = null }, title = { Text(row.optString("name")) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${awardV2State(grade.optString("state"))} · ${awardNum(grade.optDouble("score"))} / 100")
                awardMetricLabels.forEach { (key, label) -> breakdown.optJSONObject(key)?.let { item ->
                    Text("$label: ${awardNum(item.optDouble("value"))}٪ · ${awardNum(item.optDouble("points"))} / ${awardNum(item.optDouble("weight"))}")
                } }
                reasonText(grade).takeIf { it.isNotBlank() }?.let { Text(it) }
                if (status == "approved" && admin && row.optBoolean("certificate") && row.optBoolean("winner")) {
                    TextButton(enabled = writable, onClick = { detail = null; issueCertificates(listOf(row)) }) { Text("إصدار شهادة الطالب") }
                }
                if (status == "approved" && row.optBoolean("winner") && access in setOf("guardian","donor")) {
                    AwardContactPanel(access, row.optString("student_id"), halaqa, month, track, online)
                }
            }
        }, confirmButton = {
            TextButton(onClick = { detail = null }) { Text("إغلاق") }
        }, dismissButton = {
            if (writable && currentRun != null && (staff || admin && status == "draft")) TextButton(onClick = {
                review = ReviewRequest(if (staff) "suggest" else if (grade.optString("state") == "excluded") "restore" else "exclude", row.optString("student_id")); reason = ""; detail = null
            }) { Text(if (staff) "اقتراح تصحيح" else if (grade.optString("state") == "excluded") "إلغاء الاستبعاد" else "استبعاد") }
        })
    }
    review?.let { req ->
        HalaqatiAlertDialog(onDismissRequest = { review = null }, title = { Text(if (req.action == "approve") "اعتماد نتائج الشهر" else "تأكيد العملية") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (req.action == "approve") Text("${awardMonthLabel(month)} · ${rows.size} طالبًا · ${rows.count { it.optBoolean("winner") }} مكرّمًا")
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("السبب") }, modifier = Modifier.fillMaxWidth())
            }
        }, confirmButton = {
            TextButton(enabled = writable && (req.action != "approve" || approvalReady) && reason.trim().length in 3..1000, onClick = {
                review = null; perform(req.action, req.student, reason.trim())
            }) { Text("تأكيد") }
        }, dismissButton = { TextButton(onClick = { review = null }) { Text("إلغاء") } })
    }
}

@Composable
private fun AwardPolicyEditor(profile: Profile, halaqa: String, track: String, revision: Int, online: Boolean, parentBusy: Boolean, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val repo = AppGraph.repo
    var global by remember(halaqa, track) { mutableStateOf(false) }
    val target = if (global) null else halaqa
    val draftExit = com.mohammedsamir.halaqati.ui.navigation.LocalDraftExitGuard.current
    var payload by remember(profile.id, target, track, revision, online) { mutableStateOf<JSONObject?>(null) }
    var error by remember(profile.id, target, track, revision) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val keys = when (track) {
        "general_hifz" -> listOf("hifz","sard","attendance","behavior","quality","exam","education")
        "tathbit" -> listOf("tathbit","attendance","behavior","quality","exam","education")
        "program" -> listOf("attendance","behavior","quality","exam","education")
        else -> listOf(track)
    }
    val required = when (track) { "general_hifz" -> setOf("hifz","sard"); "tathbit" -> setOf("tathbit"); else -> emptySet() }
    var weights by remember(payload, track) { mutableStateOf(keys.associateWith { key -> payload?.optJSONObject("policy")?.optJSONObject("weights")?.optInt(key,0)?.toString() ?: "0" }) }
    var thresholds by remember(payload, track) { mutableStateOf(keys.associateWith { key -> payload?.optJSONObject("policy")?.optJSONObject("minimums")?.let { nullableText(it,key) }.orEmpty() }) }
    var absences by remember(payload) { mutableStateOf(payload?.optJSONObject("policy")?.let { nullableText(it,"max_absences") }.orEmpty()) }
    var winners by remember(payload) { mutableStateOf(payload?.optJSONObject("policy")?.let { nullableText(it,"winner_count") }?.ifBlank { "3" } ?: "3") }
    var certificates by remember(payload) { mutableStateOf(payload?.optJSONObject("policy")?.let { nullableText(it,"certificate_count") }.orEmpty()) }
    LaunchedEffect(profile.id, target, track, revision, online) {
        payload = null; error = null
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardV2Policy(target, track) } }
            .onSuccess { payload = it }.onFailure { error = it.message ?: "تعذر تحميل المعايير" }
    }
    val baseline = payload?.optJSONObject("policy")
    val initialWeights = keys.associateWith { key -> baseline?.optJSONObject("weights")?.optInt(key,0)?.toString() ?: "0" }
    val initialThresholds = keys.associateWith { key -> baseline?.optJSONObject("minimums")?.let { nullableText(it,key) }.orEmpty() }
    val dirty = payload != null && (weights != initialWeights || thresholds != initialThresholds ||
        absences != baseline?.let { nullableText(it,"max_absences") }.orEmpty() ||
        winners != (baseline?.let { nullableText(it,"winner_count") }?.ifBlank { "3" } ?: "3") ||
        certificates != baseline?.let { nullableText(it,"certificate_count") }.orEmpty())
    com.mohammedsamir.halaqati.ui.navigation.RegisterDraftExit(dirty, busy)
    fun switchScope(next: Boolean) {
        if (next == global || busy) return
        if (draftExit != null) draftExit.request { global = next } else global = next
    }
    val total = weights.values.sumOf { it.toIntOrNull() ?: 0 }
    val valid = weights.values.all { (it.toIntOrNull() ?: -1) in 0..100 } && total == 100 &&
        thresholds.all { (k,v) -> if (v.isBlank()) k !in required else v.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..100.0 } == true } &&
        (absences.toIntOrNull() ?: -1) in 0..1000 && (winners.toIntOrNull() ?: -1) in 1..1000 &&
        certificates.toIntOrNull()?.let { it in 0..(winners.toIntOrNull() ?: -1) } == true
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (PlatformOwnerState.isOwner) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProFilterChip(!global, { switchScope(false) }, "الحلقة")
            ProFilterChip(global, { switchScope(true) }, "عام")
        }
        error?.let { StateNotice(it,"warning") }
        if (payload == null) { if (error == null) LoadingSkeleton(rows = 2); return@Column }
        Text("مجموع الأوزان: $total / 100", fontWeight = FontWeight.Bold)
        Text("الحد الفارغ يعني عدم اشتراطه، باستثناء الخطط المطلوبة للمسار. البيانات غير المرصودة لا تُقدّر تلقائيًا.", style = MaterialTheme.typography.bodySmall)
        keys.forEach { key ->
            Text(awardMetricLabels[key] ?: key, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = weights[key].orEmpty(), onValueChange = { weights = weights + (key to it.take(3)) }, label = { Text("الوزن") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
                OutlinedTextField(value = thresholds[key].orEmpty(), onValueChange = { thresholds = thresholds + (key to it.take(6)) }, label = { Text("حد التأهل") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), enabled = online && !busy && !parentBusy)
            }
        }
        OutlinedTextField(value = absences, onValueChange = { absences = it.take(4) }, label = { Text("أقصى غياب دون عذر") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
        OutlinedTextField(value = winners, onValueChange = { winners = it.take(4) }, label = { Text("عدد المكرمين") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
        OutlinedTextField(value = certificates, onValueChange = { certificates = it.take(4) }, label = { Text("عدد المستحقين للشهادات") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
        Button(enabled = online && valid && !busy && !parentBusy, onClick = {
            val p = JSONObject().put("weights", JSONObject().apply { weights.forEach { (k,v) -> put(k,v.toInt()) } })
                .put("minimums", JSONObject().apply { thresholds.filterValues { it.isNotBlank() }.forEach { (k,v) -> put(k,v.toDouble()) } })
                .put("max_absences", absences.toInt()).put("winner_count", winners.toInt()).put("certificate_count", certificates.toInt())
            val expected = nullableLong(payload, "local_version")
            busy = true
            scope.launch {
                runCatchingCancellable { withContext(Dispatchers.IO) { repo.saveAwardV2Policy(target, track, p, expected) } }
                    .onSuccess { onSaved() }.onFailure { error = it.message ?: "تعذر حفظ المعايير" }
                busy = false
            }
        }) { Text("حفظ المعايير") }
    }
}
