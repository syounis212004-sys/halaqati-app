@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.contestV2AllowsStaleRead
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.HalaqatiDatePickerDialog
import com.mohammedsamir.halaqati.ui.theme.LocalHalaqatiSpacing
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import com.mohammedsamir.halaqati.ui.components.NourSectionTitle
import com.mohammedsamir.halaqati.ui.components.NourStar
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.nourPattern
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
    val profile by repo.observedProfile.collectAsState()
    val owner = profile?.id?.takeIf { it == repo.currentUserId() }
    if (owner == null) {
        StateNotice("المسابقات غير متاحة لهذا الحساب.")
        return
    }
    key(owner, profile?.role, role) { PrayerCompetitionsForAccount(role, onLegacy, initialContestId, onContestFocusConsumed) }
}

@Composable
private fun PrayerCompetitionsForAccount(role: UserRole, onLegacy: () -> Unit, initialContestId: String?, onContestFocusConsumed: () -> Unit) {
    val repo = AppGraph.repo
    val online by AppGraph.connectivity.online.collectAsState()
    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    val spacing = LocalHalaqatiSpacing.current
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
    var lastLoadedSyncEpoch by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(tick, initialContestId, syncEpoch) {
        if (initialContestId == null && lastLoadedTick == tick && lastLoadedSyncEpoch == syncEpoch) return@LaunchedEffect
        busy = true
        message = null
        val requested = initialContestId ?: selection?.optString("id")
        runCatchingCancellable { withContext(Dispatchers.IO) {
            if (!repo.contestV2Available()) return@withContext emptyList<JSONObject>() to null
            val list = repo.contestV2List()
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
        }.onFailure { failure ->
            val cached = if (contestV2AllowsStaleRead(failure)) runCatchingCancellable {
                withContext(Dispatchers.IO) { repo.contestV2ListCached() }
            }.getOrNull().orEmpty() else emptyList()
            contests = cached
            selection = requested?.let { id -> cached.firstOrNull { it.optString("id") == id } }
            message = if (cached.isNotEmpty()) "تعذر التحديث؛ تُعرض آخر قائمة محفوظة." else "تعذر التحقق من المسابقات المتاحة."
        }
        lastLoadedTick = tick
        lastLoadedSyncEpoch = syncEpoch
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
    val activeCount = contests.count { it.optString("run_status") in setOf("active", "paused", "in_review") }
    val upcomingCount = contests.count { it.optString("run_status") == "upcoming" }
    val requestCount = contests.count { it.optString("approval_status") == "pending" || it.optString("approval_status") == "rejected" }
    val archiveCount = contests.count { it.optString("run_status") in setOf("finalized", "archived", "cancelled") }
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
        val filters = listOf(
            "نشطة ($activeCount)",
            "قادمة ($upcomingCount)",
            "الطلبات ($requestCount)",
            "الأرشيف",
        )
        com.mohammedsamir.halaqati.ui.components.SegmentedTabs(
            options = filters,
            selected = filter,
            onSelect = { filter = it },
            modifier = Modifier.padding(horizontal = spacing.md, vertical = 6.dp),
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { StateNotice(it, if (contests.isEmpty()) "danger" else "info", modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp)) }
        if (!online && message == null) StateNotice("دون اتصال · تُعرض المسابقات المحفوظة على الجهاز.", modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp))
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = spacing.md, end = spacing.md, top = 6.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR, UserRole.OBSERVER)) {
                        Button(
                            onClick = { creating = true },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("+ إنشاء مسابقة", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
                    }
                    OutlinedButton(
                        onClick = onLegacy,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("المسابقات السابقة", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
                }
            }
            if (!busy && shown.isEmpty()) item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.mohammedsamir.halaqati.R.drawable.hq_empty_competitions),
                            contentDescription = null,
                            modifier = Modifier.size(116.dp),
                        )
                        Text(
                            if (!online) "لا توجد مسابقات محفوظة في هذا القسم" else "لا توجد مسابقات في هذا القسم حاليًا",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "يمكنك إنشاء مسابقة جديدة أو التبديل بين التبويبات لمتابعة الطلبات والأرشيف.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
            items(shown, key = { it.getString("id") }) { contest ->
                val status = contest.optString("run_status").takeUnless { it.isBlank() || it == "null" } ?: contest.optString("approval_status")
                val accent = when (status) {
                    "active", "finalized" -> MaterialTheme.colorScheme.primary
                    "rejected", "cancelled" -> MaterialTheme.colorScheme.error
                    else -> com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold
                }
                val startAr = com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(contest.optString("starts_on"))
                val endAr = com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(contest.optString("ends_on"))
                Surface(
                    onClick = { selection = contest },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (status == "active") com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(4.dp)
                                .height(54.dp)
                                .background(accent, RoundedCornerShape(999.dp)),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CompetitionStatusLabel(competitionState(status))
                            Text(contest.optString("name"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            contest.optString("title").takeIf { it.isNotBlank() && it != contest.optString("name") }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                "من $startAr  ·  إلى $endAr",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
    val spacing = LocalHalaqatiSpacing.current
    val online by AppGraph.connectivity.online.collectAsState()
    val start = LocalDate.parse(contest.getString("starts_on"))
    val end = LocalDate.parse(contest.getString("ends_on"))
    val today = runCatching { LocalDate.parse(contest.getString("server_day")) }.getOrElse { LocalDate.now(ZoneId.of("Asia/Gaza")) }
    val state = contest.optString("run_status").takeUnless { it.isBlank() || it == "null" } ?: contest.optString("approval_status")
    val finalized = state in setOf("finalized", "archived")
    val live = state in setOf("active", "upcoming", "paused", "in_review")
    val staff = role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR)
    var viewTab by rememberSaveable { mutableIntStateOf(if (role == UserRole.OBSERVER) 0 else 1) }
    var overview by remember { mutableStateOf<JSONObject?>(null) }
    var overviewOffset by remember { mutableIntStateOf(0) }
    var overviewLoading by remember { mutableStateOf(false) }
    var overviewError by remember { mutableStateOf<String?>(null) }
    val lastRegisterDay = maxOf(start, minOf(today, end))
    var dayValue by rememberSaveable { mutableStateOf(today.coerceIn(start, end).toString()) }
    val day = LocalDate.parse(dayValue).coerceIn(start, lastRegisterDay)
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    var rows by remember(day) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var results by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var managing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var bulkMode by remember(day, viewTab) { mutableStateOf(false) }
    var selectedCells by remember(day, viewTab) { mutableStateOf<Set<String>>(emptySet()) }
    var bulkDialog by remember(day, viewTab) { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<String, JSONObject>?>(null) }
    var certificateTarget by remember { mutableStateOf<Pair<JSONObject, String>?>(null) }
    var certificateBusy by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<Pair<String, String>?>(null) }
    var actionBusy by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var unrecordedOnly by rememberSaveable { mutableStateOf(false) }
    var selectedPrayer by rememberSaveable { mutableStateOf("fajr") }
    var lastMosque by rememberSaveable(id) { mutableStateOf("") }
    var focusMode by rememberSaveable(day) { mutableStateOf(false) }
    var resumeFocusMode by rememberSaveable(day) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val epoch by repo.contestV2MutationEpoch.collectAsState()
    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    if (managing) {
        PrayerCompetitionManagementScreen(contest, onBack = { managing = false; tick++ })
        return
    }
    BackHandler(enabled = editing == null && progress == null && action == null && !bulkDialog && !focusMode, onBack = onBack)
    fun cellKey(row: JSONObject) = row.getString("student_id") + ":" + row.getString("prayer")
    fun editable(row: JSONObject) = staff && row.has("fact_revision") && row.optString("status") != "suspended" &&
        !row.has("local_proposals") && !row.has("local_ack") && state in setOf("active", "paused", "in_review")
    fun cellRevision(row: JSONObject) = row.optInt("fact_revision", -1) to row.optInt("override_revision", -1)
    fun replaceRows(fresh: List<JSONObject>) {
        if (selectedCells.isNotEmpty()) {
            val before = rows.associateBy(::cellKey)
            val after = fresh.associateBy(::cellKey)
            val stillValid = selectedCells.filterTo(mutableSetOf()) { key ->
                val original = before[key]
                val current = after[key]
                original != null && current != null && editable(current) && cellRevision(original) == cellRevision(current)
            }
            if (stillValid.size != selectedCells.size) {
                bulkDialog = false
                message = "تغيّرت بعض السجلات المحددة. راجع الكشف وأعد تحديدها."
            }
            selectedCells = stillValid
        }
        editing?.let { original ->
            val current = fresh.firstOrNull { cellKey(it) == cellKey(original) }
            if (current == null || !editable(current) || cellRevision(current) != cellRevision(original)) {
                editing = null
                if (!saving) message = "تغيّر سجل الرصد؛ افتحه من الكشف المحدّث."
            }
        }
        rows = fresh
    }
    var authorizedForDay by remember(day) { mutableStateOf(false) }
    LaunchedEffect(day, tick, syncEpoch, viewTab, state) {
        loading = true
        message = null
        if ((live || finalized) && (viewTab != 0 || finalized)) {
            runCatchingCancellable { withContext(Dispatchers.IO) {
                check(repo.contestV2Available()) { "ميزة المسابقات غير متاحة" }
                if (finalized) repo.contestV2Results(id) else repo.contestV2Daily(id, day.toString())
            } }.onSuccess {
                authorizedForDay = true
                if (finalized) results = it else replaceRows(it)
            }.onFailure { failure ->
                val canKeepScopedCache = contestV2AllowsStaleRead(failure)
                if (!canKeepScopedCache) {
                    authorizedForDay = false
                    results = emptyList()
                    replaceRows(emptyList())
                } else if (!finalized && rows.isEmpty()) {
                    // Cold entry on a slow connection: only read a saved, still-scoped contest/day.
                    val cached = runCatchingCancellable {
                        withContext(Dispatchers.IO) {
                            if (repo.contestV2ListCached().any { it.optString("id") == id }) {
                                repo.contestV2Daily(id, day.toString(), refresh = false)
                            } else emptyList()
                        }
                    }.getOrNull().orEmpty()
                    if (cached.isNotEmpty()) {
                        authorizedForDay = true
                        replaceRows(cached)
                    }
                }
                message = when {
                    authorizedForDay && rows.isNotEmpty() -> "تعذر التحديث؛ يُعرض آخر كشف محفوظ لهذا اليوم."
                    canKeepScopedCache && results.isNotEmpty() -> "تعذر تحديث النتائج؛ تُعرض آخر نتائج معتمدة في هذه الجلسة."
                    else -> "تعذر تحميل البيانات. تحقق من الاتصال والصلاحيات."
                }
            }
        }
        loading = false
    }
    LaunchedEffect(epoch) {
        if (!finalized && authorizedForDay && state in setOf("active", "paused", "in_review") && rows.isNotEmpty()) {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Daily(id, day.toString(), refresh = false) } }
                .onSuccess { replaceRows(it) }
                .onFailure { if (!contestV2AllowsStaleRead(it)) { authorizedForDay = false; replaceRows(emptyList()) } }
        }
    }
    var overviewLoadedOffset by remember { mutableIntStateOf(-1) }
    LaunchedEffect(viewTab, tick, syncEpoch, overviewOffset, epoch, state) {
        if (!live || viewTab != 0) return@LaunchedEffect
        overviewLoading = true
        if (overviewLoadedOffset != overviewOffset) overview = null
        overviewError = null
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Overview(id, overviewOffset) } }
            .onSuccess { overview = it; overviewLoadedOffset = overviewOffset }
            .onFailure {
                if (!contestV2AllowsStaleRead(it)) overview = null
                overviewError = "تعذر تحديث النظرة العامة؛ تحقق من الاتصال والصلاحية."
            }
        overviewLoading = false
    }
    fun openProgress(student: String, name: String) {
        scope.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Progress(id, student) } }
                .onSuccess { if (it.optBoolean("available")) progress = name to it else message = "تقدم الطالب غير متاح." }
                .onFailure { message = "تعذر تحميل تقدم الطالب." }
        }
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = contest.optString("name"), onBack = onBack, onRefresh = { tick++ }, kicker = competitionState(state))
        if(state=="rejected") {
            val reason=contest.optString("reject_reason").takeUnless{it.isBlank()||it=="null"}
            reason?.let{Text("سبب الرفض: "+it,modifier=Modifier.padding(12.dp))}
            if(contest.optBoolean("can_resubmit")) Button(onClick=onResubmit,enabled=!copying,modifier=Modifier.padding(horizontal=12.dp)){
                Text(if(copying)"جارٍ استعادة الطلب…" else "تعديل الطلب وإعادة تقديمه")
            }
        }
        if(live) {
            val labels = if (staff) listOf("الترتيب", "كشف اليوم", "مهام الرصد") else if (role == UserRole.OBSERVER) listOf("نظرة عامة") else listOf("الترتيب", "كشف اليوم")
            if (labels.size > 1) {
                SegmentedTabs(
                    options = labels,
                    selected = viewTab.coerceIn(0, labels.lastIndex),
                    onSelect = { viewTab = it },
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = 6.dp),
                )
            }
        }
        val canOpenManagement = (contest.optBoolean("can_manage") || role == UserRole.SUPERVISOR) && live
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
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (showCalendar && live && viewTab != 0) HalaqatiDatePickerDialog(day, "يوم كشف الصلاة", { showCalendar = false }) { chosen ->
            showCalendar = false
            if (chosen in start..lastRegisterDay) dayValue = chosen.toString()
            else message = "اختر يومًا بين $start و$lastRegisterDay."
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = spacing.md, end = spacing.md, top = 6.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state == "pending" && contest.optBoolean("can_manage")) item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    border = BorderStroke(
                        1.dp,
                        com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.55f),
                    ),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("قرار الاعتماد", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { action = "approve" to "اعتماد المسابقة" },
                                enabled = online,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) { Text("اعتماد المسابقة", fontWeight = FontWeight.Bold, maxLines = 1) }
                            Button(
                                onClick = { action = "reject" to "رفض الطلب" },
                                enabled = online,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = androidx.compose.ui.graphics.Color(0xFFA63A32),
                                    contentColor = androidx.compose.ui.graphics.Color.White,
                                ),
                            ) { Text("رفض الطلب", fontWeight = FontWeight.Bold, maxLines = 1) }
                        }
                        if (!online) Text("تحتاج إجراءات الاعتماد والرفض إلى اتصال بالإنترنت.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else if (actions.isNotEmpty() || canOpenManagement) item {
                var expanded by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    OutlinedButton(
                        onClick = { expanded = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إدارة المسابقة", fontWeight = FontWeight.Bold)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        if (canOpenManagement) DropdownMenuItem(
                            text = { Text("المشاركون والتصحيحات والتفويض") },
                            onClick = { expanded = false; managing = true }
                        )
                        actions.forEach { item ->
                            DropdownMenuItem(text = { Text(item.second) }, enabled = online,
                                onClick = { expanded = false; action = item })
                        }
                        if (!online) DropdownMenuItem(text = { Text("تحتاج الإجراءات الإدارية إلى اتصال.") }, onClick = {}, enabled = false)
                    }
                }
            }
            message?.let { warning -> item { StateNotice(warning, if (rows.isEmpty() && results.isEmpty()) "danger" else "info") } }
            if (!online) item { StateNotice("دون اتصال · قد يُعرض آخر كشف محفوظ. عرض تقدم الطالب والإدارة يحتاجان اتصالًا.") }
            if (live && viewTab != 0) item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { dayValue = day.minusDays(1).toString() }, enabled = day > start, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "اليوم السابق")
                        }
                        TextButton(onClick = { showCalendar = true }, modifier = Modifier.heightIn(min = 44.dp)) {
                            Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(day.toString(), includeWeekday = true),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { dayValue = day.plusDays(1).toString() }, enabled = day < lastRegisterDay, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "اليوم التالي")
                        }
                    }
                }
            }
            if (live && viewTab == 1) item {
                // Connected 5-prayer bar for fast single-prayer bulk recording
                val availablePrayers = prayerOrder.filter { p -> rows.isEmpty() || rows.any { it.optString("prayer") == p } }
                    .ifEmpty { prayerOrder }
                if (selectedPrayer != "all" && selectedPrayer !in availablePrayers) {
                    selectedPrayer = availablePrayers.first()
                }
                val prayerOptions = availablePrayers + listOf("all")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "اختر الصلاة للرصد السريع",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            prayerOptions.forEach { p ->
                                val isSelected = selectedPrayer == p
                                val label = if (p == "all") "الكل" else prayerName(p)
                                Surface(
                                    onClick = { selectedPrayer = p },
                                    modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (finalized || (live && viewTab != 0)) item {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("بحث باسم الطالب") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    singleLine = true,
                )
            }
            if (live && viewTab != 0 && rows.isNotEmpty()) item {
                val activeRows = if (viewTab == 1 && selectedPrayer != "all") rows.filter { it.optString("prayer") == selectedPrayer } else rows
                val totalActive = activeRows.size
                val notYetRecorded = activeRows.count(::isUnrecordedPrayerCell)
                val recordedCount = (totalActive - notYetRecorded).coerceAtLeast(0)
                val pct = if (totalActive == 0) 0 else ((recordedCount * 100f) / totalActive).toInt().coerceIn(0, 100)
                val hasUnrecordedEditable = activeRows.any { editable(it) && isUnrecordedPrayerCell(it) }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(MaterialTheme.colorScheme.primary)
                                .nourPattern(PatternLevel.Strip, androidx.compose.ui.graphics.Color.White),
                        )
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PrayerCompletionRing(percent = pct, modifier = Modifier.size(56.dp))
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PrayerKpiTile("الإجمالي", totalActive.toString(), MaterialTheme.colorScheme.surfaceContainerLow, Modifier.weight(1f))
                                    PrayerKpiTile("مرصود", recordedCount.toString(), MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                                    PrayerKpiTile("متبقٍ", notYetRecorded.toString(), MaterialTheme.colorScheme.tertiaryContainer, Modifier.weight(1f))
                                }
                            }
                        if (lastMosque.isNotBlank()) {
                            Text(
                                "المسجد الافتراضي للرصد السريع: $lastMosque",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasUnrecordedEditable) {
                                Button(
                                    onClick = { focusMode = true },
                                    enabled = !saving,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("وضع التركيز", fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            FilterChip(
                                selected = unrecordedOnly,
                                onClick = { unrecordedOnly = !unrecordedOnly },
                                label = { Text("غير المرصودة", maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            if (activeRows.any(::editable)) {
                                OutlinedButton(
                                    onClick = { bulkMode = !bulkMode; selectedCells = emptySet() },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(if (bulkMode) "إلغاء" else "جماعي", maxLines = 1)
                                }
                            }
                        }
                        if (bulkMode) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("حد المجموعة 100 سجل.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                Button(
                                    onClick = { bulkDialog = true },
                                    enabled = selectedCells.isNotEmpty() && !saving && !loading,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("رصد المحدد (${selectedCells.size})", maxLines = 1) }
                            }
                        }
                        }
                    }
                }
            }
            if (live && viewTab == 0) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .background(com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold)
                                    .nourPattern(PatternLevel.Strip, androidx.compose.ui.graphics.Color.White),
                            )
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NourStar(size = 14.dp, color = com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold)
                                    Text(contest.optString("title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    Text(
                                        "${com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(start.toString())} — ${com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(end.toString())}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text("الشروط", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(contest.optString("conditions"), style = MaterialTheme.typography.bodyMedium)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text("التكريم", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(contest.optString("reward"), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if(overviewLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                overviewError?.let { error -> item{StateNotice(error,"danger")} }
                val data=overview
                if(data?.optBoolean("available")==true) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .nourPattern(PatternLevel.Strip, androidx.compose.ui.graphics.Color.White),
                                )
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    NourSectionTitle(
                                        text = if(data.optString("mode")=="aggregate")"ملخص المشاركة" else "التقدم المرحلي حتى " + com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(data.optString("through")),
                                    )
                                    if(data.optBoolean("offline_snapshot")) StateNotice("نسخة محفوظة من آخر اتصال، لا تشمل التغييرات الجديدة.","warning")
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(data.optInt("participant_count").toString(), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                                                Text("المشاركون", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        if(data.optString("mode")=="live") {
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            ) {
                                                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                    Text(data.optLong("unrecorded").toString(), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                                                    Text("غير مرصود", style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                    }
                                    if(data.optString("mode")=="live") {
                                        Text("النقاط: ${data.optLong("points")} من ${data.optLong("counted")}", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold)
                                        val enrolled=data.optLong("enrolled")
                                        if(enrolled>0) {
                                            val fraction=(data.optLong("recorded").toDouble()/enrolled).toFloat().coerceIn(0f,1f)
                                            LinearProgressIndicator(
                                                progress={fraction},
                                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
                                            )
                                            Text("الرصد المكتمل: ${data.optLong("recorded")} من $enrolled", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text("الترتيب مرحلي ولا يعني اعتماد التكريم.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if(data.optString("scope")=="visible") Text("المراكز ضمن نطاقك المرئي فقط.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if(data.optInt("participant_count")>100) Text("صفحات الترتيب المرحلي تتحدث عند كل طلب.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    val arr=data.optJSONArray("rows")
                    val scores=if(arr==null)emptyList() else (0 until arr.length()).map{arr.getJSONObject(it)}
                    if(scores.isNotEmpty()) item { NourSectionTitle("الترتيب المرحلي") }
                    items(scores, key = { it.getString("student_key") }) { score ->
                        val rankNum = if (!score.isNull("rank")) score.optInt("rank") else 0
                        val isTopOne = rankNum == 1
                        val medalBg = when (rankNum) {
                            1 -> com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold
                            2 -> MaterialTheme.colorScheme.secondaryContainer
                            3 -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.primaryContainer
                        }
                        val medalFg = when (rankNum) {
                            1 -> androidx.compose.ui.graphics.Color.White
                            2 -> MaterialTheme.colorScheme.onSecondaryContainer
                            3 -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onPrimaryContainer
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isTopOne) com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .let { if (isTopOne) it.nourPattern(PatternLevel.Subtle, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold) else it }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (rankNum > 0) medalBg else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            if (rankNum > 0) rankNum.toString() else "—",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (rankNum > 0) medalFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(score.optString("name_snapshot"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${score.optInt("points")} / ${score.optInt("counted")} نقطة · " +
                                            (if (score.optBoolean("ready")) "مستوفٍ مرحليًا" else if (score.optInt("unrecorded") > 0) "رصد غير مكتمل" else "لا يستوفي الشروط"),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { openProgress(score.getString("student_key"), score.optString("name_snapshot")) },
                                    enabled = online,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 38.dp),
                                ) { Text("التقويم", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                            }
                        }
                    }
                    if(data.optString("mode")=="live" && (overviewOffset>0 || !data.isNull("next_offset"))) item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { overviewOffset = (overviewOffset - 100).coerceAtLeast(0) }, enabled = overviewOffset > 0 && !overviewLoading, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = 44.dp)) { Text("السابقة") }
                            Text("صفحة ${overviewOffset / 100 + 1}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            OutlinedButton(onClick = { overviewOffset = data.getInt("next_offset") }, enabled = !data.isNull("next_offset") && !overviewLoading, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = 44.dp)) { Text("التالية") }
                        }
                    }
                }else if(!overviewLoading && overviewError==null) item {
                    Text(if(overview?.optBoolean("offline_snapshot")==true)"لا توجد نسخة محفوظة لهذه الصفحة؛ اتصل بالإنترنت." else "لا تتوفر إحصائيات ضمن صلاحيات هذا الحساب.")
                    if(overviewOffset>0) TextButton(onClick={overviewOffset=0}){Text("العودة إلى أول صفحة")}
                }
            } else if (finalized) {
                item { Text("النتائج المعتمدة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() }) }
                items(results.filter { it.optString("name_snapshot").contains(search, true) }, key = { it.getString("student_key") }) { result ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(result.optString("name_snapshot"), fontWeight = FontWeight.Bold)
                            Text("النقاط: ${result.optInt("points")} من ${result.optInt("counted")}")
                            if (!result.isNull("rank")) Text("المركز: ${result.getInt("rank")}")
                            if (result.optBoolean("winner")) Text("ضمن المكرّمين")
                            if (result.optBoolean("winner")) TextButton(enabled = online && !certificateBusy,onClick={certificateTarget=result to "rank"}) {
                                Text(if(contest.optBoolean("can_manage")) "إصدار أو تنزيل شهادة المركز" else "تنزيل شهادة المركز")
                            }
                            if (result.optBoolean("eligible") && result.optInt("points")>0 && contest.optBoolean("achievement_certificates"))
                                TextButton(enabled = online && !certificateBusy,onClick={certificateTarget=result to "achievement"}) {
                                    Text(if(contest.optBoolean("can_manage")) "إصدار أو تنزيل شهادة الإنجاز" else "تنزيل شهادة الإنجاز")
                                }
                            TextButton(onClick = { openProgress(result.getString("student_key"), result.optString("name_snapshot")) }, enabled = online, modifier = Modifier.heightIn(min = 48.dp)) { Text("التقويم والإنجاز") }
                        }
                    }
                }
            } else {
                val baseRows = if (viewTab == 2) rows.filter { it.has("fact_revision") && (it.optString("status") == "unrecorded" || it.has("local_proposals") || it.has("local_ack")) } else rows
                val assigned = if (viewTab == 1 && selectedPrayer != "all") baseRows.filter { it.optString("prayer") == selectedPrayer } else baseRows
                if (viewTab == 2) item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .nourPattern(PatternLevel.Strip, androidx.compose.ui.graphics.Color.White),
                            )
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                NourSectionTitle("مهام الرصد لهذا اليوم")
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                    ) {
                                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(assigned.count { editable(it) && it.optString("status") == "unrecorded" }.toString(), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                                            Text("تحتاج رصدًا", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                    ) {
                                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(assigned.count { it.has("local_proposals") || it.has("local_ack") }.toString(), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                                            Text("محفوظة أو مراجعة", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                if (assigned.isEmpty() && !loading) {
                                    Text("لا توجد مهام معلقة ضمن نطاقك.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                val grouped = assigned.filter {
                    it.optString("name").contains(search.trim(), ignoreCase = true) &&
                        (!unrecordedOnly || isUnrecordedPrayerCell(it))
                }.groupBy { it.getString("student_id") }
                if (grouped.isEmpty() && assigned.isNotEmpty()) item { StateNotice("لا توجد سجلات مطابقة للبحث أو التصفية.") }
                items(grouped.entries.toList(), key = { it.key }) { entry ->
                    val name = entry.value.first().optString("name")
                    PrayerRegisterStudentCard(name, entry.value, bulkMode, selectedCells,
                        canEdit = { editable(it) && !saving },
                        onSelect = { key, checked ->
                            if (!checked) selectedCells = selectedCells - key
                            else if (selectedCells.size < 100) selectedCells = selectedCells + key
                            else message = "يمكن تحديد 100 سجل في المجموعة الواحدة."
                        }, onOpen = { editing = it },
                        onProgress = if (online) { { openProgress(entry.key, name) } } else null)
                }
            }
            if (!loading && message == null && (finalized || (live && viewTab != 0)) && rows.isEmpty() && results.isEmpty()) item {
                StateNotice(if (!online) "لا توجد سجلات محفوظة لهذا العرض." else if (finalized) "لا توجد نتائج معتمدة مرئية." else "لا توجد سجلات مرئية لهذا اليوم.")
            }
        }
    }
    editing?.let { row ->
        PrayerRecordingDialog(
            row,
            saving = saving,
            onDismiss = {
                editing = null
                if (resumeFocusMode) {
                    resumeFocusMode = false
                    focusMode = true
                }
            },
        ) { kind, status, mosque ->
            saving = true
            scope.launch {
                runCatchingCancellable { withContext(Dispatchers.IO) {
                    repo.contestV2QueueRecord(id, day.toString(), row.getString("student_id"), row.getString("prayer"),
                        kind, status, mosque, row.getInt(if (kind == "fact") "fact_revision" else "override_revision"))
                } }.onSuccess {
                    if (!mosque.isNullOrBlank()) lastMosque = mosque.trim()
                    editing = null
                    if (resumeFocusMode) {
                        resumeFocusMode = false
                        focusMode = true
                    }
                    AppGraph.connectivity.requestImmediateSync()
                }.onFailure { message = it.message ?: "تعذر حفظ الرصد محليًا" }
                saving = false
            }
        }
    }
    if (focusMode) {
        val focusRows = (if (viewTab == 1 && selectedPrayer != "all") rows.filter { it.optString("prayer") == selectedPrayer } else rows)
            .filter { editable(it) && isUnrecordedPrayerCell(it) }
        val totalScope = (if (viewTab == 1 && selectedPrayer != "all") rows.filter { it.optString("prayer") == selectedPrayer } else rows).size
        PrayerFocusModeDialog(
            title = if (viewTab == 1 && selectedPrayer != "all") "وضع التركيز · ${prayerName(selectedPrayer)}" else "وضع التركيز · رصد اليوم",
            dateLabel = com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(day.toString(), includeWeekday = true),
            pendingRows = focusRows,
            totalCount = totalScope,
            defaultMosque = lastMosque,
            saving = saving,
            onNeedMosqueName = { row ->
                focusMode = false
                resumeFocusMode = true
                editing = row
            },
            onRecord = { row, kind, status, mosque ->
                saving = true
                scope.launch {
                    runCatchingCancellable { withContext(Dispatchers.IO) {
                        repo.contestV2QueueRecord(
                            id, day.toString(), row.getString("student_id"), row.getString("prayer"),
                            kind, status, mosque, row.getInt(if (kind == "fact") "fact_revision" else "override_revision"),
                        )
                    } }.onSuccess {
                        if (!mosque.isNullOrBlank()) lastMosque = mosque.trim()
                        AppGraph.connectivity.requestImmediateSync()
                    }.onFailure { message = it.message ?: "تعذر حفظ الرصد محليًا" }
                    saving = false
                }
            },
            onDismiss = { focusMode = false },
        )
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

private val prayerOrder = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")
internal fun isUnrecordedPrayerCell(row: JSONObject): Boolean =
    row.optString("status") == "unrecorded" && !row.has("local_proposals") && !row.has("local_ack")

@Composable
private fun CompetitionStatusLabel(label: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun PrayerRegisterStudentCard(
    name: String,
    rows: List<JSONObject>,
    bulk: Boolean,
    selection: Set<String>,
    canEdit: (JSONObject) -> Boolean,
    onSelect: (String, Boolean) -> Unit,
    onOpen: (JSONObject) -> Unit,
    onProgress: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (onProgress != null) TextButton(onClick = onProgress, modifier = Modifier.heightIn(min = 40.dp)) { Text("التقدم ‹", style = MaterialTheme.typography.labelLarge) }
            }
            val cells = rows.sortedBy {
                prayerOrder.indexOf(it.optString("prayer")).let { order -> if (order < 0) Int.MAX_VALUE else order }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                cells.forEach { row ->
                    val key = row.getString("student_id") + ":" + row.getString("prayer")
                    PrayerRegisterCell(
                        row = row,
                        bulk = bulk,
                        checked = key in selection,
                        canEdit = canEdit(row),
                        onSelect = { checked -> onSelect(key, checked) },
                        onOpen = { onOpen(row) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun prayerShortState(key: String) = when (key) {
    "qualified", "in_mosque" -> "مسجد"
    "outside_mosque" -> "خارج"
    "not_prayed" -> "لم يصلِّ"
    "excused" -> "بعذر"
    "condition_unmet" -> "غير مستوفٍ"
    "suspended" -> "معلّقة"
    "unrecorded" -> "—"
    else -> "—"
}

@Composable
internal fun PrayerRegisterCell(
    row: JSONObject,
    bulk: Boolean,
    checked: Boolean,
    canEdit: Boolean,
    onSelect: (Boolean) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val proposal = row.optJSONArray("local_proposals")?.optJSONObject(0)
    val acknowledged = row.has("local_ack")
    val rawStatus = proposal?.optString("p_status") ?: row.optString("status")
    val shortLabel = when {
        proposal != null -> prayerShortState(rawStatus)
        acknowledged -> "محفوظ"
        else -> prayerShortState(rawStatus)
    }
    val colors = MaterialTheme.colorScheme
    val (bg, fg, borderCol) = when {
        checked -> Triple(colors.primary, colors.onPrimary, colors.primary)
        rawStatus in setOf("qualified", "in_mosque") -> Triple(colors.primaryContainer.copy(alpha = 0.65f), colors.onPrimaryContainer, colors.primary.copy(alpha = 0.35f))
        rawStatus in setOf("outside_mosque", "excused") -> Triple(com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.GoldSoft, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.Gold, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.55f))
        rawStatus in setOf("not_prayed", "condition_unmet") -> Triple(colors.errorContainer.copy(alpha = 0.7f), colors.onErrorContainer, colors.error.copy(alpha = 0.35f))
        proposal != null || acknowledged -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary.copy(alpha = 0.35f))
        else -> Triple(colors.surfaceVariant.copy(alpha = 0.45f), colors.onSurfaceVariant, colors.outlineVariant)
    }
    val interaction = when {
        !canEdit -> Modifier
        bulk -> Modifier.toggleable(value = checked, role = Role.Checkbox, onValueChange = onSelect)
        else -> Modifier.clickable(role = Role.Button, onClickLabel = "رصد الصلاة", onClick = onOpen)
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = bg,
        contentColor = fg,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderCol),
    ) {
        Column(
            modifier = interaction.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (bulk && canEdit) Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.size(18.dp))
            Text(
                prayerName(row.optString("prayer")),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                shortLabel,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PrayerRecordingDialog(row: JSONObject, saving: Boolean, onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit) {
    var status by rememberSaveable { mutableStateOf("") }
    var mosque by rememberSaveable { mutableStateOf("") }
    val options = listOf("in_mosque", "outside_mosque", "not_prayed") +
        if (row.optBoolean("can_override")) listOf("excused", "condition_unmet", "none") else emptyList()
    val canSave = !saving && status.isNotBlank() && (status != "in_mosque" || mosque.trim().length in 1..120)
    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                listOf(row.optString("name"), prayerName(row.optString("prayer"))).filter { it.isNotBlank() }.joinToString(" — "),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                "حفظ محلي فوري ثم مزامنة تلقائية في الخلفية",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            options.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { option ->
                        val selected = status == option
                        val isDestructive = option == "none"
                        Surface(
                            onClick = { if (!saving) status = option },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.surface
                            },
                            contentColor = when {
                                selected -> MaterialTheme.colorScheme.onPrimary
                                isDestructive -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                when {
                                    selected -> MaterialTheme.colorScheme.primary
                                    isDestructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                        ) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                                Text(prayerState(option), style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (status == "in_mosque") {
                OutlinedTextField(
                    mosque,
                    { mosque = it },
                    label = { Text("اسم المسجد") },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                if (mosque.isBlank()) {
                    Text(
                        "أدخل اسم المسجد لتفعيل زر «حفظ الرصد ومزامنة».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else if (status.isBlank()) {
                Text(
                    "اختر حالة الصلاة أولًا لتفعيل زر الحفظ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = canSave,
                    onClick = {
                        val kind = if (status in setOf("excused", "condition_unmet", "none")) "override" else "fact"
                        onSave(kind, status, mosque.trim().takeIf { status == "in_mosque" })
                    },
                    modifier = Modifier.weight(2f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("حفظ الرصد ومزامنة ✓", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("إلغاء") }
            }
        }
    }
}

@Composable
private fun PrayerCompletionRing(percent: Int, modifier: Modifier = Modifier) {
    val safePct = percent.coerceIn(0, 100)
    val track = MaterialTheme.colorScheme.outlineVariant
    val active = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "نسبة الإنجاز $safePct بالمئة"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color = track, startAngle = 0f, sweepAngle = 360f, useCenter = false, style = stroke)
            drawArc(color = active, startAngle = -90f, sweepAngle = (safePct / 100f) * 360f, useCenter = false, style = stroke)
        }
        Text(
            text = "$safePct%",
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun PrayerKpiTile(
    label: String,
    value: String,
    containerColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PrayerFocusModeDialog(
    title: String,
    dateLabel: String,
    pendingRows: List<JSONObject>,
    totalCount: Int,
    defaultMosque: String,
    saving: Boolean,
    onNeedMosqueName: (JSONObject) -> Unit,
    onRecord: (JSONObject, String, String, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var skippedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val ordered = pendingRows.filterNot { (it.getString("student_id") + ":" + it.getString("prayer")) in skippedKeys }
    val current = ordered.firstOrNull()
    val recorded = (totalCount - pendingRows.size).coerceAtLeast(0)
    val pct = if (totalCount == 0) 100 else ((recorded * 100f) / totalCount).toInt().coerceIn(0, 100)

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface(
                    style = com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle.Session,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dateLabel, style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White, maxLines = 1)
                        }
                        Surface(
                            onClick = { if (!saving) onDismiss() },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(16.dp))
                                Text("خروج", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Progress bar card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PrayerCompletionRing(percent = pct, modifier = Modifier.size(56.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("تم الرصد $recorded من $totalCount", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    if (defaultMosque.isNotBlank()) "المسجد السريع: $defaultMosque" else "سيُطلب اسم المسجد أول مرة عند اختيار «في المسجد»",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (current == null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                                Text("اكتمل الرصد المتسلسل!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    if (skippedKeys.isEmpty()) "تم رصد جميع الطلاب المتاحين." else "تبقى ${skippedKeys.size} سجلات تم تخطيها.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(onClick = onDismiss, shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text("العودة للكشف", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                ) {
                                    Text(
                                        prayerName(current.optString("prayer")),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                    )
                                }
                                Text(
                                    current.optString("name"),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Button(
                                        enabled = !saving,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                        onClick = {
                                            if (defaultMosque.isNotBlank()) onRecord(current, "fact", "in_mosque", defaultMosque)
                                            else onNeedMosqueName(current)
                                        },
                                    ) { Text("في المسجد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            enabled = !saving,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold),
                                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                            onClick = { onRecord(current, "fact", "outside_mosque", null) },
                                        ) { Text("خارج المسجد", fontWeight = FontWeight.Bold) }
                                        OutlinedButton(
                                            enabled = !saving,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                            onClick = { onRecord(current, "fact", "not_prayed", null) },
                                        ) { Text("لم يصلِّ", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                                    }
                                    if (current.optBoolean("can_override")) {
                                        OutlinedButton(
                                            enabled = !saving,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                            onClick = { onRecord(current, "override", "excused", null) },
                                        ) { Text("بعذر", fontWeight = FontWeight.SemiBold) }
                                    }
                                    TextButton(
                                        enabled = !saving,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                        onClick = {
                                            val key = current.getString("student_id") + ":" + current.getString("prayer")
                                            skippedKeys = skippedKeys + key
                                        },
                                    ) { Text("تخطي مؤقتًا") }
                                }
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                    color = MaterialTheme.colorScheme.primary,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("إجمالي الطلاب: $totalCount", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                        Text("المتبقي: ${ordered.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

