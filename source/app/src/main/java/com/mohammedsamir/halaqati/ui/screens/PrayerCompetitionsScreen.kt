@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

private fun prayerName(key: String) = when (key) {
    "fajr" -> "الفجر"
    "dhuhr" -> "الظهر"
    "asr" -> "العصر"
    "maghrib" -> "المغرب"
    "isha" -> "العشاء"
    else -> key
}
private fun prayerState(key: String) = when (key) {
    "qualified" -> "محقق للشروط"
    "outside_mosque" -> "خارج المسجد"
    "not_prayed" -> "لم يصلِّ"
    "excused" -> "بعذر"
    "condition_unmet" -> "لم يحقق الشروط"
    "suspended" -> "معلّقة"
    "unrecorded" -> "غير مرصودة"
    "in_mosque" -> "في المسجد"
    "none" -> "إزالة الحكم الإضافي"
    else -> "غير متاح"
}
private fun competitionState(key: String) = when (key) {
    "active" -> "نشطة"
    "upcoming" -> "قادمة"
    "paused" -> "موقوفة مؤقتًا"
    "in_review" -> "قيد المراجعة"
    "finalized" -> "معتمدة"
    "archived" -> "مؤرشفة"
    "cancelled" -> "ملغاة"
    "pending" -> "بانتظار الاعتماد"
    "rejected" -> "مرفوضة"
    else -> "غير متاحة"
}

/** The server's scoped projection decides editability; a role label alone never grants recording. */
@Composable
internal fun PrayerCompetitionsScreen(role: UserRole, onLegacy: () -> Unit, initialContestId: String? = null, onContestFocusConsumed: () -> Unit = {}) {
    val repo = AppGraph.repo
    var contests by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selection by remember { mutableStateOf<JSONObject?>(null) }
    var filter by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    val creationScope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var lastLoadedTick by remember { mutableIntStateOf(-1) }
    LaunchedEffect(tick, initialContestId) {
        if(initialContestId==null && lastLoadedTick==tick) return@LaunchedEffect
        busy = true
        message = null
        val requested = initialContestId ?: selection?.optString("id")
        runCatchingCancellable { withContext(Dispatchers.IO) {
            val list = if (repo.contestV2Available()) repo.contestV2List() else emptyList()
            val target = requested?.let { id ->
                if(initialContestId!=null) repo.contestV2Get(id).takeIf{it.optString("id")==id}
                else list.firstOrNull{it.optString("id")==id}
                    ?: repo.contestV2Get(id).takeIf{it.optString("id")==id}
            }
            list to target
        } }.onSuccess { (list,target) ->
            contests = list
            if(requested!=null) selection=target
            if(initialContestId!=null){
                if(target==null)message="المسابقة غير متاحة لهذا الحساب."
                else creating=false
            }
        }.onFailure {
            contests = emptyList()
            selection = null
            message = "تعذر التحقق من المسابقات المتاحة."
        }
        lastLoadedTick=tick
        busy = false
        if(initialContestId != null) onContestFocusConsumed()
    }
    if (creating) {
        PrayerCompetitionSetupScreen(onBack = { creating = false }, onCreated = { creating = false; filter = 2; tick++ })
        return
    }
    selection?.let { contest ->
        key(contest.getString("id")) { PrayerCompetitionDetail(contest, role, onBack = { selection = null; tick++ }, onResubmit = {
            if (!copying) {
                copying = true
                creationScope.launch {
                    runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2CopyRejected(contest.getString("id")) } }
                        .onSuccess { selection = null; creating = true }
                        .onFailure { message = it.message ?: "تعذر نسخ الطلب"; selection = null }
                    copying = false
                }
            }
        }, copying = copying) }
        return
    }
    val shown = contests.filter { c ->
        val status = c.optString("run_status")
        when (filter) {
            0 -> status in setOf("active", "paused", "in_review")
            1 -> status == "upcoming"
            2 -> c.optString("approval_status") == "pending" || c.optString("approval_status") == "rejected"
            else -> status in setOf("finalized", "archived", "cancelled")
        }
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "مسابقات الصلاة", onRefresh = { tick++ })
        if (role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR, UserRole.OBSERVER)) {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { Text("إنشاء مسابقة صلاة") }
        }
        TextButton(onClick = onLegacy, modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)) { Text("الإعلانات والمسابقات السابقة") }
        SegmentedTabs(listOf("نشطة", "قادمة", "اعتماد", "أرشيف"), filter, { filter = it }, Modifier.padding(horizontal = 12.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { StateNotice(it, "danger") }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!busy && shown.isEmpty()) item { Text("لا توجد مسابقات في هذا القسم.", style = MaterialTheme.typography.bodyMedium) }
            items(shown, key = { it.getString("id") }) { contest ->
                val status = contest.optString("run_status").takeUnless { it.isBlank() || it == "null" } ?: contest.optString("approval_status")
                Card(onClick = { selection = contest }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(contest.optString("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(competitionState(status), color = MaterialTheme.colorScheme.primary)
                        Text(contest.optString("title"), style = MaterialTheme.typography.bodyMedium)
                        Text("${contest.optString("starts_on")} — ${contest.optString("ends_on")}", style = MaterialTheme.typography.labelMedium)
                        Text("عرض التفاصيل", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrayerCompetitionDetail(contest: JSONObject, role: UserRole, onBack: () -> Unit, onResubmit: () -> Unit, copying: Boolean) {
    val repo = AppGraph.repo
    val id = contest.getString("id")
    val context = LocalContext.current
    val start = LocalDate.parse(contest.getString("starts_on"))
    val end = LocalDate.parse(contest.getString("ends_on"))
    val today = runCatching { LocalDate.parse(contest.getString("server_day")) }.getOrElse { LocalDate.now(ZoneId.of("Asia/Gaza")) }
    val state = contest.optString("run_status").takeUnless { it.isBlank() || it == "null" } ?: contest.optString("approval_status")
    val finalized = state in setOf("finalized", "archived")
    val live = state in setOf("active", "upcoming", "paused", "in_review")
    val staff = role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR)
    var viewTab by remember { mutableIntStateOf(if (role == UserRole.OBSERVER) 0 else 1) }
    var overview by remember { mutableStateOf<JSONObject?>(null) }
    var overviewOffset by remember { mutableIntStateOf(0) }
    var overviewLoading by remember { mutableStateOf(false) }
    var overviewError by remember { mutableStateOf<String?>(null) }
    var day by remember { mutableStateOf(today.coerceIn(start, end)) }
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var results by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var managing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var bulkMode by remember { mutableStateOf(false) }
    var selectedCells by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bulkDialog by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    var certificateTarget by remember { mutableStateOf<Pair<JSONObject, String>?>(null) }
    var certificateBusy by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<Pair<String, String>?>(null) }
    var actionBusy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val epoch by repo.contestV2MutationEpoch.collectAsState()
    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    if (managing) {
        PrayerCompetitionManagementScreen(contest, onBack = { managing = false; tick++ })
        return
    }
    BackHandler(enabled = editing == null && progress == null && action == null && !bulkDialog, onBack = onBack)
    LaunchedEffect(day, tick, syncEpoch, viewTab) {
        selectedCells = emptySet()
        bulkMode = false
        loading = true
        message = null
        rows = emptyList()
        results = emptyList()
        if (state in setOf("active", "upcoming", "paused", "in_review", "finalized", "archived") && (viewTab != 0 || finalized)) {
            runCatchingCancellable { withContext(Dispatchers.IO) {
                check(repo.contestV2Available()) { "ميزة المسابقات غير متاحة" }
                if (finalized) repo.contestV2Results(id) else repo.contestV2Daily(id, day.toString())
            } }.onSuccess { if (finalized) results = it else rows = it }
                .onFailure { message = "تعذر تحديث البيانات. أعد المحاولة بعد التحقق من الاتصال والصلاحيات." }
        }
        loading = false
    }
    LaunchedEffect(epoch) {
        if (!finalized && state in setOf("active", "paused", "in_review") && rows.isNotEmpty()) {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Daily(id, day.toString(), refresh = false) } }
                .onSuccess { rows = it }
        }
    }
    LaunchedEffect(viewTab, tick, syncEpoch, overviewOffset, epoch) {
        if (!live || viewTab != 0) return@LaunchedEffect
        overviewLoading = true
        overview = null
        overviewError = null
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Overview(id, overviewOffset) } }
            .onSuccess { overview = it }.onFailure { overviewError = "تعذر تحميل النظرة العامة؛ تحقق من الاتصال والصلاحية." }
        overviewLoading = false
    }
    fun cellKey(row: JSONObject) = row.getString("student_id") + ":" + row.getString("prayer")
    fun editable(row: JSONObject) = role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR) &&
        row.has("fact_revision") && row.optString("status") != "suspended" && !row.has("local_proposals") && !row.has("local_ack") &&
        state in setOf("active", "paused", "in_review")
    fun openProgress(student: String, name: String) {
        scope.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Progress(id, student) } }
                .onSuccess { if (it.optBoolean("available")) progress = name to it else message = "تقدم الطالب غير متاح." }
                .onFailure { message = "تعذر تحميل تقدم الطالب." }
        }
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = contest.optString("name"), onRefresh = { tick++ })
        TextButton(onClick = onBack, modifier = Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)) { Text("العودة إلى المسابقات") }
        Text(competitionState(state), modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.primary)
        if(state=="rejected") {
            val reason=contest.optString("reject_reason").takeUnless{it.isBlank()||it=="null"}
            reason?.let{Text("سبب الرفض: "+it,modifier=Modifier.padding(12.dp))}
            if(contest.optBoolean("can_resubmit")) Button(onClick=onResubmit,enabled=!copying,modifier=Modifier.padding(horizontal=12.dp)){
                Text(if(copying)"جارٍ استعادة الطلب…" else "تعديل الطلب وإعادة تقديمه")
            }
        }
        if(live) {
            val labels=if(staff) listOf("نظرة عامة","كشف اليوم","مهامي") else if(role==UserRole.OBSERVER) listOf("نظرة عامة") else listOf("نظرة عامة","كشف اليوم")
            if(labels.size>1) SegmentedTabs(labels,viewTab,{viewTab=it;bulkMode=false;selectedCells=emptySet()},Modifier.padding(horizontal=12.dp))
        }
        if ((contest.optBoolean("can_manage") || role == UserRole.SUPERVISOR) && state in setOf("active","upcoming","paused","in_review")) {
            TextButton(onClick = { managing = true }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("المشاركون والتصحيحات والتفويض") }
        }
        val actions = buildList<Pair<String, String>> {
            if (contest.optBoolean("can_manage")) {
                when (state) {
                    "pending" -> { add("approve" to "اعتماد المسابقة"); add("reject" to "رفض الطلب") }
                    "active", "upcoming" -> {
                        if (today in start..end) add("pause" to "إيقاف مؤقت")
                        if (today > end) add("begin_review" to "بدء مراجعة النتائج")
                        add("cancel" to "إلغاء المسابقة")
                    }
                    "paused" -> {
                        if (today <= end) add("resume" to "استئناف")
                        else add("begin_review" to "بدء المراجعة")
                        add("cancel" to "إلغاء المسابقة")
                    }
                    "in_review" -> { add("begin_review" to "تحديث نسخة المراجعة"); add("finalize" to "اعتماد النتائج") }
                    "finalized" -> { add("archive" to "أرشفة"); add("reopen" to "إعادة فتح النتائج") }
                    "archived" -> add("reopen" to "إعادة فتح النتائج")
                }
            }
            if (state == "in_review" && contest.optBoolean("can_signoff")) add("signoff" to "تأكيد اكتمال الرصد")
        }
        if (actions.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            Box(Modifier.padding(horizontal = 12.dp)) {
                OutlinedButton(onClick = { expanded = true }) { Text("إجراءات المسابقة") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    actions.forEach { item -> DropdownMenuItem(text = { Text(item.second) }, onClick = { expanded = false; action = item }) }
                }
            }
        }
        if (live && viewTab != 0) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { day = day.minusDays(1) }, enabled = day > start) { Text("السابق") }
                Text(day.toString(), modifier = Modifier.padding(top = 14.dp))
                TextButton(onClick = { day = day.plusDays(1) }, enabled = day < minOf(today, end)) { Text("التالي") }
            }
        }
        if (viewTab != 0 && rows.any(::editable)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { bulkMode = !bulkMode; selectedCells = emptySet() }) {
                    Text(if (bulkMode) "إلغاء التحديد" else "رصد جماعي")
                }
                if (bulkMode) Button(onClick = { bulkDialog = true }, enabled = selectedCells.isNotEmpty() && !saving) {
                    Text("رصد المحدد (${selectedCells.size})")
                }
            }
        }
        if(finalized || (live && viewTab != 0)) OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), label = { Text("بحث باسم الطالب") }, singleLine = true)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { StateNotice(it, "danger") }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (live && viewTab == 0) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Text(contest.optString("title"),style=MaterialTheme.typography.titleMedium)
                            Text("${start} — ${end}",style=MaterialTheme.typography.bodySmall)
                            Text("الشروط: "+contest.optString("conditions"),style=MaterialTheme.typography.bodyMedium)
                            Text("التكريم: "+contest.optString("reward"),style=MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if(overviewLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                overviewError?.let { error -> item{StateNotice(error,"danger")} }
                val data=overview
                if(data?.optBoolean("available")==true) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                Text(if(data.optString("mode")=="aggregate")"ملخص المشاركة" else "التقدم المرحلي حتى "+data.optString("through"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()})
                                if(data.optBoolean("offline_snapshot")) StateNotice("نسخة محفوظة من آخر اتصال، لا تشمل التغييرات الجديدة.","warning")
                                Text("المشاركون: "+data.optInt("participant_count"),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                                if(data.optString("mode")=="live") {
                                    Text("النقاط: ${data.optLong("points")} من ${data.optLong("counted")}")
                                    val enrolled=data.optLong("enrolled")
                                    if(enrolled>0) {
                                        val fraction=(data.optLong("recorded").toDouble()/enrolled).toFloat().coerceIn(0f,1f)
                                        LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth())
                                        Text("الرصد المكتمل: ${data.optLong("recorded")} من $enrolled")
                                    }
                                    Text("غير مرصود: "+data.optLong("unrecorded"))
                                    Text("الترتيب مرحلي ولا يعني اعتماد التكريم.",style=MaterialTheme.typography.labelMedium)
                                    if(data.optString("scope")=="visible")Text("المراكز ضمن نطاقك المرئي فقط.",style=MaterialTheme.typography.labelMedium)
                                    if(data.optInt("participant_count")>100)Text("صفحات الترتيب المرحلي تتحدث عند كل طلب.",style=MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    val arr=data.optJSONArray("rows")
                    val scores=if(arr==null)emptyList() else (0 until arr.length()).map{arr.getJSONObject(it)}
                    if(scores.isNotEmpty()) item { Text("ترتيب المشاركين",style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics{heading()}) }
                    items(scores,key={it.getString("student_key")}){ score ->
                        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),border=cardHairline(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
                            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                    Text(score.optString("name_snapshot"),modifier=Modifier.weight(1f),fontWeight=FontWeight.Bold)
                                    if(!score.isNull("rank")) Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.secondaryContainer,contentColor=MaterialTheme.colorScheme.onSecondaryContainer){Text("المركز "+score.optInt("rank"),modifier=Modifier.padding(horizontal=10.dp,vertical=6.dp),style=MaterialTheme.typography.labelLarge)}
                                }
                                Text("${score.optInt("points")} / ${score.optInt("counted")} نقطة")
                                Text(if(score.optBoolean("ready"))"مستوفٍ مرحليًا" else if(score.optInt("unrecorded")>0)"رصد غير مكتمل" else "لا يستوفي الشروط حاليًا",style=MaterialTheme.typography.labelMedium)
                                TextButton(onClick={openProgress(score.getString("student_key"),score.optString("name_snapshot"))},modifier=Modifier.heightIn(min=48.dp)){Text("تقويم الطالب")}
                            }
                        }
                    }
                    if(data.optString("mode")=="live" && (overviewOffset>0 || !data.isNull("next_offset"))) item {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                            TextButton(onClick={overviewOffset=(overviewOffset-100).coerceAtLeast(0)},enabled=overviewOffset>0&&!overviewLoading,modifier=Modifier.heightIn(min=48.dp)){Text("السابقة")}
                            Text("صفحة ${overviewOffset/100+1}",style=MaterialTheme.typography.labelMedium)
                            TextButton(onClick={overviewOffset=data.getInt("next_offset")},enabled=!data.isNull("next_offset")&&!overviewLoading,modifier=Modifier.heightIn(min=48.dp)){Text("التالية")}
                        }
                    }
                }else if(!overviewLoading && overviewError==null) item {
                    Text(if(overview?.optBoolean("offline_snapshot")==true)"لا توجد نسخة محفوظة لهذه الصفحة؛ اتصل بالإنترنت." else "لا تتوفر إحصائيات ضمن صلاحيات هذا الحساب.")
                    if(overviewOffset>0)TextButton(onClick={overviewOffset=0}){Text("العودة إلى أول صفحة")}
                }
            } else if (finalized) {
                items(results.filter { it.optString("name_snapshot").contains(search, true) }, key = { it.getString("student_key") }) { result ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(result.optString("name_snapshot"), fontWeight = FontWeight.Bold)
                            Text("النقاط: ${result.optInt("points")} من ${result.optInt("counted")}")
                            if (!result.isNull("rank")) Text("المركز: ${result.getInt("rank")}")
                            if (result.optBoolean("winner")) Text("ضمن المكرّمين")
                            if (result.optBoolean("winner")) TextButton(enabled = !certificateBusy,onClick={certificateTarget=result to "rank"}) {
                                Text(if(contest.optBoolean("can_manage")) "إصدار أو تنزيل شهادة المركز" else "تنزيل شهادة المركز")
                            }
                            if (result.optBoolean("eligible") && result.optInt("points")>0 && contest.optBoolean("achievement_certificates"))
                                TextButton(enabled = !certificateBusy,onClick={certificateTarget=result to "achievement"}) {
                                    Text(if(contest.optBoolean("can_manage")) "إصدار أو تنزيل شهادة الإنجاز" else "تنزيل شهادة الإنجاز")
                                }
                            TextButton(onClick = { openProgress(result.getString("student_key"), result.optString("name_snapshot")) }) { Text("التقويم والإنجاز") }
                        }
                    }
                }
            } else {
                val assigned = if(viewTab==2) rows.filter{it.has("fact_revision") && (it.optString("status")=="unrecorded" || it.has("local_proposals") || it.has("local_ack"))} else rows
                if(viewTab==2) item {
                    Card(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text("مهام الرصد لهذا اليوم",style=MaterialTheme.typography.titleMedium)
                            Text("تحتاج رصدًا: "+assigned.count{editable(it)&&it.optString("status")=="unrecorded"})
                            Text("محفوظة أو قيد المراجعة: "+assigned.count{it.has("local_proposals")||it.has("local_ack")})
                            if(assigned.isEmpty()&&!loading)Text("لا توجد مهام معلقة ضمن نطاقك.")
                        }
                    }
                }
                val grouped = assigned.filter { it.optString("name").contains(search, true) }.groupBy { it.getString("student_id") }
                items(grouped.entries.toList(), key = { it.key }) { entry ->
                    val name = entry.value.first().optString("name")
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            entry.value.forEach { row ->
                                val pending = row.has("local_proposals")
                                val sent = row.has("local_ack")
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                        Text(prayerName(row.optString("prayer")))
                                        Text(prayerState(row.optString("status")), style = MaterialTheme.typography.bodySmall)
                                        if (pending) {
                                            val proposal = row.getJSONArray("local_proposals").getJSONObject(0)
                                            Text((if (proposal.optString("local_state") == "review") "قيد المراجعة: " else "محفوظ على الجهاز: ") + prayerState(proposal.optString("p_status")), style = MaterialTheme.typography.labelMedium)
                                        } else if (sent) Text("وصل تأكيد الحفظ؛ حدّث الكشف", style = MaterialTheme.typography.labelMedium)
                                    }
                                    if (editable(row)) {
                                        if (bulkMode) Checkbox(checked = cellKey(row) in selectedCells, onCheckedChange = { checked ->
                                            val key = cellKey(row)
                                            if (!checked) selectedCells = selectedCells - key
                                            else if (selectedCells.size < 100) selectedCells = selectedCells + key
                                        }) else TextButton(onClick = { editing = row }, modifier = Modifier.heightIn(min = 48.dp)) { Text("رصد") }
                                    }
                                }
                            }
                            TextButton(onClick = { openProgress(entry.key, name) }) { Text("تقدم الطالب") }
                        }
                    }
                }
            }
            if (!loading && (finalized || (live && viewTab != 0)) && rows.isEmpty() && results.isEmpty()) item { Text("لا توجد سجلات مرئية لهذا اليوم أو لم تُعتمد النتائج بعد.") }
        }
    }
    editing?.let { row ->
        PrayerRecordingDialog(row, saving = saving, onDismiss = { editing = null }) { kind, status, mosque ->
            saving = true
            scope.launch {
                runCatchingCancellable { withContext(Dispatchers.IO) {
                    repo.contestV2QueueRecord(id, day.toString(), row.getString("student_id"), row.getString("prayer"),
                        kind, status, mosque, row.getInt(if (kind == "fact") "fact_revision" else "override_revision"))
                } }.onSuccess {
                    editing = null
                    AppGraph.connectivity.requestImmediateSync()
                }.onFailure { message = it.message ?: "تعذر حفظ الرصد محليًا" }
                saving = false
            }
        }
    }
    if (bulkDialog) {
        val cells = rows.filter { cellKey(it) in selectedCells && editable(it) }
        val summary = JSONObject().put("name", "${cells.size} سجلًا محددًا").put("prayer", "")
            .put("can_override", cells.isNotEmpty() && cells.all { it.optBoolean("can_override") })
        PrayerRecordingDialog(summary, saving = saving, onDismiss = { bulkDialog = false }) { kind, status, mosque ->
            saving = true
            scope.launch {
                runCatchingCancellable { withContext(Dispatchers.IO) {
                    check(cells.size == selectedCells.size) { "تغيرت السجلات المحددة؛ حدّث الكشف" }
                    repo.contestV2QueueBatch(id, day.toString(), cells, kind, status, mosque)
                } }.onSuccess {
                    bulkDialog = false
                    selectedCells = emptySet()
                    bulkMode = false
                    AppGraph.connectivity.requestImmediateSync()
                }.onFailure { message = it.message ?: "تعذر حفظ المجموعة" }
                saving = false
            }
        }
    }
    action?.let { (wire, label) ->
        val op = remember(wire) { java.util.UUID.randomUUID().toString() }
        var reason by remember(wire) { mutableStateOf("") }
        val needsReason = wire !in setOf("approve", "signoff", "finalize")
        AlertDialog(
            onDismissRequest = { if (!actionBusy) action = null },
            title = { Text(label) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (wire == "signoff") "أؤكد أنني أكملت إرسال سجلات الرصد الخاصة بي."
                    else if (wire == "finalize") "ستُثبّت نسخة النتائج الحالية بعد تحقق الخادم من جميع شروط الاعتماد."
                    else "هل تريد تنفيذ هذا الإجراء؟")
                if (needsReason) OutlinedTextField(reason, { reason = it }, label = { Text("السبب") }, enabled = !actionBusy)
            } },
            confirmButton = { TextButton(enabled = !actionBusy && (!needsReason || reason.trim().length in 3..500), onClick = {
                actionBusy = true
                scope.launch {
                    runCatchingCancellable { withContext(Dispatchers.IO) {
                        repo.contestV2Action(id, op, wire, reason, contest.optInt("review_version"))
                    } }.onSuccess { action = null; onBack() }
                        .onFailure { message = it.message ?: "تعذر تنفيذ القرار" }
                    actionBusy = false
                }
            }) { Text(if (actionBusy) "جارٍ التحقق…" else "تأكيد") } },
            dismissButton = { TextButton(onClick = { action = null }, enabled = !actionBusy) { Text("إلغاء") } }
        )
    }
    certificateTarget?.let { (result, kind) ->
        val title = if(kind=="rank") "شهادة المركز" else "شهادة الإنجاز"
        var error by remember(result,kind) { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest={if(!certificateBusy) certificateTarget=null},title={Text(title)},text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(result.optString("name_snapshot"))
                Text(if(contest.optBoolean("can_manage")) "إصدار شهادة رسمية من النتيجة المعتمدة أو تنزيل الشهادة الموجودة دون تكرار رقمها." else "تنزيل نسخة الشهادة الرسمية إذا صدرت وكانت مرئية لهذا الحساب.")
                error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            }
        },confirmButton={TextButton(enabled=!certificateBusy,onClick={
            certificateBusy=true
            scope.launch {
                runCatchingCancellable {
                    val owner=requireNotNull(repo.currentUserId())
                    val response=withContext(Dispatchers.IO){
                        val student=result.getString("student_key")
                        if(contest.optBoolean("can_manage")) repo.contestV2IssueCertificate(id,student,contest.getInt("result_version"),kind)
                        else repo.contestV2Certificate(id,student,kind)
                    }
                    require(repo.currentUserId()==owner) { "تغيّر الحساب" }
                    check(response.optBoolean("available")) { if(response.optString("reason")=="rank_hidden") "إظهار رتبة الطالب غير مفعّل لهذه المسابقة" else "الشهادة لم تصدر بعد أو غير متاحة" }
                    val record=com.mohammedsamir.halaqati.model.CertificateRecord.from(response.getJSONObject("record"))
                    val revision=com.mohammedsamir.halaqati.model.CertificateRevisionRow.from(response.getJSONObject("revision"))
                    val draft=NativeCertificate.draftFromRevision(record,revision)
                    NativeCertificate.archive(context,owner,listOf(draft))
                    NativeCertificate.exportToDownloads(context,owner,draft)
                }.onSuccess { certificateTarget=null;message="تم حفظ الشهادة في التنزيلات" }
                    .onFailure { error=it.message?:"تعذر تنزيل الشهادة" }
                certificateBusy=false
            }
        }){Text(if(certificateBusy)"جارٍ التحقق…" else "تأكيد وتنزيل")}},dismissButton={TextButton(onClick={certificateTarget=null},enabled=!certificateBusy){Text("إلغاء")}})
    }
    progress?.let { (name, data) ->
        val score = data.optJSONObject("score") ?: JSONObject()
        val calendar = data.optJSONArray("calendar")
        AlertDialog(onDismissRequest = { progress = null }, title = { Text(name) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (data.optString("mode") == "published") "نتيجة معتمدة" else "تقدم مرحلي")
                Text("النقاط: ${score.optInt("points")} من ${score.optInt("counted")}")
                if (!score.isNull("rank")) Text("المركز: ${score.getInt("rank")}")
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(calendar?.length() ?: 0) { i ->
                        val cell = calendar!!.getJSONObject(i)
                        Text("${cell.optString("day")}  ${prayerName(cell.optString("prayer"))}: ${prayerState(cell.optString("status"))}", modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { progress = null }) { Text("إغلاق") } })
    }
}

@Composable
private fun PrayerRecordingDialog(row: JSONObject, saving: Boolean, onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit) {
    var status by remember { mutableStateOf("") }
    var mosque by remember { mutableStateOf("") }
    val options = listOf("in_mosque", "outside_mosque", "not_prayed") +
        if (row.optBoolean("can_override")) listOf("excused", "condition_unmet", "none") else emptyList()
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(listOf(row.optString("name"), prayerName(row.optString("prayer"))).filter { it.isNotBlank() }.joinToString(" — ")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("اختر حالة واحدة. الحفظ محلي أولًا، ثم يتحقق الخادم من الصلاحية والمراجعة.")
                options.forEach { option ->
                    Row {
                        RadioButton(selected = status == option, onClick = { status = option }, enabled = !saving)
                        Text(prayerState(option), modifier = Modifier.padding(top = 14.dp))
                    }
                }
                if (status == "in_mosque") OutlinedTextField(mosque, { mosque = it }, label = { Text("المسجد") }, singleLine = true, enabled = !saving)
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && status.isNotBlank() && (status != "in_mosque" || mosque.isNotBlank()),
                onClick = {
                    val kind = if (status in setOf("excused", "condition_unmet", "none")) "override" else "fact"
                    onSave(kind, status, mosque.trim().takeIf { status == "in_mosque" })
                }) { Text("حفظ الرصد") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("إلغاء") } })
}
