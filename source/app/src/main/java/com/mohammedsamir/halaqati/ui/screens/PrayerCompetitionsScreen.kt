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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.contestV2AllowsStaleRead
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.HalaqatiDatePickerDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.LocalGoldenShellActions
import com.mohammedsamir.halaqati.ui.components.NourHeroColors
import com.mohammedsamir.halaqati.ui.components.NourSectionTitle
import com.mohammedsamir.halaqati.ui.components.NourStar
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalHalaqatiSpacing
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
    fun effectiveRunStatus(c: JSONObject): String {
        val raw = c.optString("run_status")
        if (raw != "upcoming" || c.optString("approval_status") != "approved") return raw
        val start = runCatching { LocalDate.parse(c.optString("starts_on")) }.getOrNull() ?: return raw
        val end = runCatching { LocalDate.parse(c.optString("ends_on")) }.getOrNull()
        val zone = runCatching { java.time.ZoneId.of(c.optString("timezone").ifBlank { "Asia/Gaza" }) }
            .getOrElse { java.time.ZoneId.of("Asia/Gaza") }
        val today = LocalDate.now(zone)
        return if (!today.isBefore(start) && (end == null || !today.isAfter(end))) "active" else raw
    }
    val activeCount = contests.count { effectiveRunStatus(it) in setOf("active", "paused", "in_review") }
    val upcomingCount = contests.count { effectiveRunStatus(it) == "upcoming" }
    val requestCount = contests.count { it.optString("approval_status") == "pending" || it.optString("approval_status") == "rejected" }
    val archiveCount = contests.count { effectiveRunStatus(it) in setOf("finalized", "archived", "cancelled") }
    val shown = contests.filter { c ->
        val status = effectiveRunStatus(c)
        when (filter) {
            0 -> status in setOf("active", "paused", "in_review")
            1 -> status == "upcoming"
            2 -> c.optString("approval_status") == "pending" || c.optString("approval_status") == "rejected"
            else -> status in setOf("finalized", "archived", "cancelled")
        }
    }
    Column(Modifier.fillMaxSize()) {
        CompetitionEmeraldHeader(
            title = "مسابقات الصلاة",
            subtitle = if (contests.isNotEmpty()) "${contests.size} مسابقة · $activeCount نشطة" else "متابعة الصلوات والترتيب",
            badgeText = when {
                !online -> "دون اتصال"
                activeCount > 0 -> "$activeCount نشطة"
                requestCount > 0 -> "$requestCount طلب"
                else -> null
            },
            badgeStatusKey = if (!online) "warning" else if (activeCount > 0) "active" else "pending",
            subtitleIcon = null,
            onRefresh = { tick++ },
        )
        val filters = listOf(
            "نشطة ($activeCount)",
            "قادمة ($upcomingCount)",
            "الطلبات ($requestCount)",
            "الأرشيف ($archiveCount)",
        )
        SegmentedTabs(
            options = filters,
            selected = filter,
            onSelect = { filter = it },
            modifier = Modifier.padding(horizontal = spacing.md, vertical = 8.dp),
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { StateNotice(it, if (contests.isEmpty()) "danger" else "info", modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp)) }
        if (!online && message == null) StateNotice("دون اتصال · تُعرض المسابقات المحفوظة على الجهاز.", modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp))
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = spacing.md, end = spacing.md, top = 4.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (role in setOf(UserRole.ADMIN, UserRole.TEACHER, UserRole.SUPERVISOR, UserRole.OBSERVER)) {
                        Button(
                            onClick = { creating = true },
                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("إنشاء مسابقة", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    OutlinedButton(
                        onClick = onLegacy,
                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) { Text("المسابقات السابقة", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                }
            }
            if (!busy && shown.isEmpty()) item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.hq_empty_competitions),
                            contentDescription = null,
                            modifier = Modifier.size(112.dp),
                        )
                        Image(
                            painter = painterResource(R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.45f).height(8.dp),
                        )
                        Text(
                            if (!online) "لا توجد مسابقات محفوظة في هذا القسم" else "لا توجد مسابقات في هذا القسم حاليًا",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            "يمكنك إنشاء مسابقة جديدة أو التبديل بين التبويبات لمتابعة الطلبات والأرشيف.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            items(shown, key = { it.getString("id") }) { contest ->
                val status = contest.optString("run_status").takeUnless { it.isBlank() || it == "null" } ?: contest.optString("approval_status")
                val crownColor = when (status) {
                    "active", "finalized" -> MaterialTheme.colorScheme.primary
                    "rejected", "cancelled" -> MaterialTheme.colorScheme.error
                    else -> HalaqatiDesignColors.Gold
                }
                val borderColor = when (status) {
                    "active" -> HalaqatiDesignColors.AntiqueGold
                    "rejected", "cancelled" -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                val startAr = SessionDisplayRules.formatArabicSessionDate(contest.optString("starts_on"))
                val endAr = SessionDisplayRules.formatArabicSessionDate(contest.optString("ends_on"))
                val isCompleted = status in setOf("finalized", "archived")
                val ctaLabel = when {
                    isCompleted -> "عرض النتائج المعتمدة"
                    status == "pending" -> "مراجعة الطلب"
                    else -> "فتح الكشف والمتابعة"
                }
                val dateMedallionGradient = remember(crownColor) { NourHeroColors.stops(crownColor) }
                CompetitionHeroCrownCard(
                    title = contest.optString("name"),
                    crownColor = crownColor,
                    borderColor = borderColor,
                    iconRes = if (isCompleted) R.drawable.hq_tile_trophy else R.drawable.ic_halaqati_mosque,
                    isBitmapIcon = isCompleted,
                    badgeText = competitionState(status),
                    badgeStatusKey = status,
                    onClick = { selection = contest },
                ) {
                    contest.optString("title").takeIf { it.isNotBlank() && it != contest.optString("name") }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OrnateGradientIconMedallion(
                            gradientColors = dateMedallionGradient,
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconTint = Color.White,
                            iconVector = Icons.Default.CalendarToday,
                            sizeDp = 30.dp,
                            iconSizeDp = 15.dp,
                        )
                        Text(
                            "من $startAr  ·  إلى $endAr",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            ctaLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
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
    var mosques by remember(id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var showMosquePicker by rememberSaveable(id) { mutableStateOf(false) }
    var pendingMosqueRow by remember { mutableStateOf<JSONObject?>(null) }
    var focusMode by rememberSaveable(day) { mutableStateOf(false) }
    var resumeFocusMode by rememberSaveable(day) { mutableStateOf(false) }
    val canManageMosques = role in setOf(UserRole.ADMIN, UserRole.SUPERVISOR, UserRole.TEACHER)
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
    LaunchedEffect(id, tick, online) {
        val cached = runCatchingCancellable {
            withContext(Dispatchers.IO) { repo.mosquesListCached() }
        }.getOrDefault(emptyList())
        val initialMerged = mergeMosqueChoices(cached, contest, lastMosque)
        mosques = initialMerged
        if (lastMosque.isBlank() && initialMerged.size == 1) {
            lastMosque = initialMerged.first().optString("name")
        }
        if (online) {
            val remote = runCatchingCancellable {
                withContext(Dispatchers.IO) { repo.mosquesList(forceRefresh = true) }
            }.getOrNull()
            if (remote != null) {
                val refreshedMerged = mergeMosqueChoices(remote, contest, lastMosque)
                mosques = refreshedMerged
                if (lastMosque.isBlank() && refreshedMerged.size == 1) {
                    lastMosque = refreshedMerged.first().optString("name")
                }
            }
        }
    }
    fun queueQuickRecord(row: JSONObject, kind: String, status: String, mosque: String?) {
        if (!editable(row) || saving) return
        saving = true
        scope.launch {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    repo.contestV2QueueRecord(
                        id,
                        day.toString(),
                        row.getString("student_id"),
                        row.getString("prayer"),
                        kind,
                        status,
                        mosque,
                        row.getInt(if (kind == "fact") "fact_revision" else "override_revision"),
                    )
                }
            }.onSuccess {
                if (!mosque.isNullOrBlank()) {
                    lastMosque = mosque.trim()
                    mosques = mergeMosqueChoices(mosques, contest, lastMosque)
                }
                AppGraph.connectivity.requestImmediateSync()
            }.onFailure { message = it.message ?: "تعذر حفظ الرصد محليًا" }
            saving = false
        }
    }
    val startAr = SessionDisplayRules.formatArabicSessionDate(start.toString())
    val endAr = SessionDisplayRules.formatArabicSessionDate(end.toString())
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
    val showManageMenu = !(state == "pending" && contest.optBoolean("can_manage")) && (actions.isNotEmpty() || canOpenManagement)
    val primaryColor = MaterialTheme.colorScheme.primary
    val emeraldGradient = remember(primaryColor) { NourHeroColors.stops(primaryColor) }
    Column(Modifier.fillMaxSize()) {
        CompetitionEmeraldHeader(
            title = contest.optString("name"),
            subtitle = "$startAr — $endAr",
            badgeText = competitionState(state),
            badgeStatusKey = state,
            onBack = onBack,
            onRefresh = { tick++ },
            trailingContent = if (showManageMenu) {
                {
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(
                            onClick = { expanded = true },
                            modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "إدارة المسابقة",
                                tint = Color.White,
                            )
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            if (canOpenManagement) DropdownMenuItem(
                                text = { Text("المشاركون والتصحيحات والتفويض") },
                                onClick = { expanded = false; managing = true },
                            )
                            actions.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item.second) },
                                    enabled = online,
                                    onClick = { expanded = false; action = item },
                                )
                            }
                            if (!online) DropdownMenuItem(
                                text = { Text("تحتاج الإجراءات الإدارية إلى اتصال.") },
                                onClick = {},
                                enabled = false,
                            )
                        }
                    }
                }
            } else null,
        )
        if (state == "rejected") {
            val reason = contest.optString("reject_reason").takeUnless { it.isBlank() || it == "null" }
            reason?.let { StateNotice("سبب الرفض: $it", "danger", modifier = Modifier.padding(horizontal = spacing.md, vertical = 8.dp)) }
            if (contest.optBoolean("can_resubmit")) {
                Button(
                    onClick = onResubmit,
                    enabled = !copying,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.md, vertical = 4.dp).heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text(if (copying) "جارٍ استعادة الطلب…" else "تعديل الطلب وإعادة تقديمه", fontWeight = FontWeight.Bold)
                }
            }
        }
        if (live) {
            val labels = if (staff) listOf("الترتيب", "كشف اليوم", "مهام الرصد") else if (role == UserRole.OBSERVER) listOf("نظرة عامة") else listOf("الترتيب", "كشف اليوم")
            if (labels.size > 1) {
                SegmentedTabs(
                    options = labels,
                    selected = viewTab.coerceIn(0, labels.lastIndex),
                    onSelect = { viewTab = it },
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = 8.dp),
                )
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (showCalendar && live && viewTab != 0) HalaqatiDatePickerDialog(day, "يوم كشف الصلاة", { showCalendar = false }) { chosen ->
            showCalendar = false
            if (chosen in start..lastRegisterDay) dayValue = chosen.toString()
            else message = "اختر يومًا بين $start و$lastRegisterDay."
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = spacing.md, end = spacing.md, top = 4.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state == "pending" && contest.optBoolean("can_manage")) item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("قرار الاعتماد", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { action = "approve" to "اعتماد المسابقة" },
                                enabled = online,
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) { Text("اعتماد المسابقة", fontWeight = FontWeight.Bold, maxLines = 1) }
                            Button(
                                onClick = { action = "reject" to "رفض الطلب" },
                                enabled = online,
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                            ) { Text("رفض الطلب", fontWeight = FontWeight.Bold, maxLines = 1) }
                        }
                        if (!online) Text("تحتاج إجراءات الاعتماد والرفض إلى اتصال بالإنترنت.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            message?.let { warning -> item { StateNotice(warning, if (rows.isEmpty() && results.isEmpty()) "danger" else "info") } }
            if (!online) item { StateNotice("دون اتصال · قد يُعرض آخر كشف محفوظ. عرض تقدم الطالب والإدارة يحتاجان اتصالًا.") }
            if (live && viewTab != 0) item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { dayValue = day.minusDays(1).toString() }, enabled = day > start, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "اليوم السابق")
                        }
                        TextButton(
                            onClick = { showCalendar = true },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            OrnateGradientIconMedallion(
                                gradientColors = emeraldGradient,
                                ringColor = HalaqatiDesignColors.AntiqueGold,
                                iconTint = Color.White,
                                iconVector = Icons.Default.CalendarToday,
                                sizeDp = 28.dp,
                                iconSizeDp = 14.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                SessionDisplayRules.formatArabicSessionDate(day.toString(), includeWeekday = true),
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { dayValue = day.plusDays(1).toString() }, enabled = day < lastRegisterDay, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "اليوم التالي")
                        }
                    }
                }
            }
            if (live && staff && viewTab != 0) item {
                CompetitionChoiceTile(
                    label = "المسجد النشط للرصد السريع",
                    value = lastMosque.ifBlank { "اختر المسجد لتسجيل «في المسجد» بنقرة واحدة" },
                    iconRes = R.drawable.ic_halaqati_mosque,
                    iconContainerColor = if (lastMosque.isNotBlank()) MaterialTheme.colorScheme.primary else HalaqatiDesignColors.AntiqueGold,
                    iconTint = Color.White,
                    borderColor = if (lastMosque.isNotBlank()) MaterialTheme.colorScheme.primary else HalaqatiDesignColors.AntiqueGold,
                    onClick = {
                        pendingMosqueRow = null
                        showMosquePicker = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (live && viewTab == 1) item {
                // Connected 5-prayer bar for fast single-prayer recording
                val availablePrayers = prayerOrder.filter { p -> rows.isEmpty() || rows.any { it.optString("prayer") == p } }
                    .ifEmpty { prayerOrder }
                if (selectedPrayer != "all" && selectedPrayer !in availablePrayers) {
                    selectedPrayer = availablePrayers.first()
                }
                val prayerOptions = availablePrayers + listOf("all")
                val colors = MaterialTheme.colorScheme
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, colors.primary)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OrnateGradientIconMedallion(
                                gradientColors = emeraldGradient,
                                ringColor = HalaqatiDesignColors.AntiqueGold,
                                iconTint = Color.White,
                                iconRes = R.drawable.ic_halaqati_mosque,
                                sizeDp = 26.dp,
                                iconSizeDp = 14.dp,
                            )
                            Text(
                                "الصلاة النشطة للرصد السريع",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Text(
                                    "${availablePrayers.size} صلوات",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            prayerOptions.forEach { p ->
                                val isSelected = selectedPrayer == p
                                val label = if (p == "all") "الكل" else prayerName(p)
                                Surface(
                                    onClick = { selectedPrayer = p },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Transparent,
                                    contentColor = if (isSelected) Color.White else colors.onSurface,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) HalaqatiDesignColors.AntiqueGold else colors.outlineVariant,
                                    ),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                            .let { mod ->
                                                if (isSelected) mod.background(Brush.linearGradient(emeraldGradient))
                                                else mod.background(colors.surfaceContainerLow)
                                            }
                                            .padding(horizontal = 2.dp),
                                    ) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (isSelected) Color.White else colors.onSurface,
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
                    leadingIcon = {
                        OrnateGradientIconMedallion(
                            gradientColors = emeraldGradient,
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconTint = Color.White,
                            iconVector = Icons.Default.Search,
                            sizeDp = 28.dp,
                            iconSizeDp = 15.dp,
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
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
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary),
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .nourHeroFill(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                when {
                                    viewTab == 2 -> "ملخص مهام الرصد"
                                    viewTab == 1 && selectedPrayer != "all" -> "ملخص رصد ${prayerName(selectedPrayer)}"
                                    else -> "ملخص رصد اليوم"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            Image(
                                painter = painterResource(R.drawable.hq_divider_gold),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth(0.45f).height(7.dp),
                            )
                        }
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            if (viewTab == 2) {
                                val pendingRows = rows.filter { it.has("fact_revision") && (it.optString("status") == "unrecorded" || it.has("local_proposals") || it.has("local_ack")) }
                                val needsRecording = pendingRows.count { editable(it) && it.optString("status") == "unrecorded" }
                                val savedOrAck = pendingRows.count { it.has("local_proposals") || it.has("local_ack") }
                                Text(
                                    text = if (pendingRows.isEmpty() && !loading) "لا توجد مهام معلقة ضمن نطاقك."
                                    else "تحتاج رصدًا: $needsRecording · محفوظة أو مراجعة: $savedOrAck",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                val data = overview
                if (data?.optBoolean("available") == true) {
                    item {
                        CompetitionHeroCrownCard(
                            title = if (data.optString("mode") == "aggregate") "ملخص المشاركة" else "التقدم المرحلي حتى " + SessionDisplayRules.formatArabicSessionDate(data.optString("through")),
                            crownColor = MaterialTheme.colorScheme.primary,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                            iconRes = R.drawable.hq_tile_trophy,
                            isBitmapIcon = true,
                        ) {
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
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) { Text("التقويم", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                            }
                        }
                    }
                    if(data.optString("mode")=="live" && (overviewOffset>0 || !data.isNull("next_offset"))) item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { overviewOffset = (overviewOffset - 100).coerceAtLeast(0) }, enabled = overviewOffset > 0 && !overviewLoading, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("السابقة") }
                            Text("صفحة ${overviewOffset / 100 + 1}", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                            OutlinedButton(onClick = { overviewOffset = data.getInt("next_offset") }, enabled = !data.isNull("next_offset") && !overviewLoading, shape = RoundedCornerShape(12.dp), modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("التالية") }
                        }
                    }
                }else if(!overviewLoading && overviewError==null) item {
                    Text(if(overview?.optBoolean("offline_snapshot")==true)"لا توجد نسخة محفوظة لهذه الصفحة؛ اتصل بالإنترنت." else "لا تتوفر إحصائيات ضمن صلاحيات هذا الحساب.")
                    if(overviewOffset>0) TextButton(onClick={overviewOffset=0}, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)){Text("العودة إلى أول صفحة")}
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
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(result.optString("name_snapshot"), fontWeight = FontWeight.Bold)
                            Text("النقاط: ${result.optInt("points")} من ${result.optInt("counted")}", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                            if (!result.isNull("rank")) Text("المركز: ${result.getInt("rank")}", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                            if (result.optBoolean("winner")) Text("ضمن المكرّمين", color = HalaqatiDesignColors.Gold, fontWeight = FontWeight.Bold)
                            if (result.optBoolean("winner")) TextButton(enabled = online && !certificateBusy, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget), onClick={certificateTarget=result to "rank"}) {
                                Text(if(contest.optBoolean("can_manage")) "إصدار أو تنزيل شهادة المركز" else "تنزيل شهادة المركز")
                            }
                            if (result.optBoolean("eligible") && result.optInt("points")>0 && contest.optBoolean("achievement_certificates"))
                                TextButton(enabled = online && !certificateBusy, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget), onClick={certificateTarget=result to "achievement"}) {
                                    Text(if(contest.optBoolean("can_manage")) "إصدار أو تنزيل شهادة الإنجاز" else "تنزيل شهادة الإنجاز")
                                }
                            TextButton(onClick = { openProgress(result.getString("student_key"), result.optString("name_snapshot")) }, enabled = online, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("التقويم والإنجاز") }
                        }
                    }
                }
            } else {
                val baseRows = if (viewTab == 2) rows.filter { it.has("fact_revision") && (it.optString("status") == "unrecorded" || it.has("local_proposals") || it.has("local_ack")) } else rows
                val assigned = if (viewTab == 1 && selectedPrayer != "all") baseRows.filter { it.optString("prayer") == selectedPrayer } else baseRows
                val grouped = assigned.filter {
                    it.optString("name").contains(search.trim(), ignoreCase = true) &&
                        (!unrecordedOnly || isUnrecordedPrayerCell(it))
                }.groupBy { it.getString("student_id") }
                if (grouped.isEmpty() && assigned.isNotEmpty()) item { StateNotice("لا توجد سجلات مطابقة للبحث أو التصفية.") }
                items(grouped.entries.toList(), key = { it.key }) { entry ->
                    val name = entry.value.first().optString("name")
                    PrayerRegisterStudentCard(
                        name = name,
                        rows = entry.value,
                        bulk = bulkMode,
                        selection = selectedCells,
                        canEdit = { editable(it) && !saving },
                        onSelect = { key, checked ->
                            if (!checked) selectedCells = selectedCells - key
                            else if (selectedCells.size < 100) selectedCells = selectedCells + key
                            else message = "يمكن تحديد 100 سجل في المجموعة الواحدة."
                        },
                        onOpen = { editing = it },
                        onProgress = if (online) { { openProgress(entry.key, name) } } else null,
                        activeMosque = lastMosque,
                        quickPrayerKey = if (viewTab == 1) selectedPrayer else "all",
                        onQuickRecord = if (staff) ({ row, kind, status, mosque ->
                            queueQuickRecord(row, kind, status, mosque)
                        }) else null,
                        onNeedMosque = if (staff) ({ row ->
                            pendingMosqueRow = row
                            showMosquePicker = true
                        }) else null,
                    )
                }
            }
            if (!loading && message == null && (finalized || (live && viewTab != 0)) && rows.isEmpty() && results.isEmpty()) item {
                StateNotice(if (!online) "لا توجد سجلات محفوظة لهذا العرض." else if (finalized) "لا توجد نتائج معتمدة مرئية." else "لا توجد سجلات مرئية لهذا اليوم.")
            }
        }
    }
    if (showMosquePicker) {
        MosquePickerSheet(
            title = if (pendingMosqueRow != null) "اختر المسجد لتسجيل «في المسجد»" else "المسجد النشط للرصد السريع",
            mosques = mosques,
            selectedName = lastMosque,
            canAddMosque = canManageMosques,
            online = online,
            onDismiss = {
                showMosquePicker = false
                pendingMosqueRow = null
            },
            onSelect = { mosqueName ->
                val trimmed = mosqueName.trim()
                if (trimmed.isNotBlank()) {
                    lastMosque = trimmed
                    mosques = mergeMosqueChoices(mosques, contest, trimmed)
                }
                val rowToRecord = pendingMosqueRow
                pendingMosqueRow = null
                showMosquePicker = false
                if (rowToRecord != null && trimmed.isNotBlank()) {
                    queueQuickRecord(rowToRecord, "fact", "in_mosque", trimmed)
                }
            },
            onAddMosque = { newName ->
                withContext(Dispatchers.IO) { repo.mosqueUpsert(newName) }
            },
            onMosquesUpdated = { updatedRow ->
                mosques = mergeMosqueChoices(listOf(updatedRow) + mosques, contest, updatedRow.optString("name"))
            },
        )
    }
    editing?.let { row ->
        PrayerRecordingDialog(
            row = row,
            saving = saving,
            defaultMosque = lastMosque,
            mosques = mosques,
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
                    if (!mosque.isNullOrBlank()) {
                        lastMosque = mosque.trim()
                        mosques = mergeMosqueChoices(mosques, contest, lastMosque)
                    }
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
private fun OrnateGradientIconMedallion(
    gradientColors: List<Color>,
    ringColor: Color = HalaqatiDesignColors.AntiqueGold,
    iconTint: Color = Color.White,
    iconVector: ImageVector? = null,
    iconRes: Int? = null,
    sizeDp: androidx.compose.ui.unit.Dp = 24.dp,
    iconSizeDp: androidx.compose.ui.unit.Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(Brush.linearGradient(gradientColors)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, ringColor),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    iconRes != null -> Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizeDp),
                    )
                    iconVector != null -> Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizeDp),
                    )
                }
            }
        }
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
    activeMosque: String = "",
    quickPrayerKey: String? = null,
    onQuickRecord: ((JSONObject, String, String, String?) -> Unit)? = null,
    onNeedMosque: ((JSONObject) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val cells = rows.sortedBy {
        prayerOrder.indexOf(it.optString("prayer")).let { order -> if (order < 0) Int.MAX_VALUE else order }
    }
    val editableCells = cells.filter { canEdit(it) }
    val studentId = cells.firstOrNull()?.optString("student_id").orEmpty()
    val defaultActivePrayer = remember(quickPrayerKey, studentId, cells.size) {
        when {
            !quickPrayerKey.isNullOrBlank() && quickPrayerKey != "all" ->
                cells.firstOrNull { it.optString("prayer") == quickPrayerKey }?.optString("prayer")
            else -> editableCells.firstOrNull(::isUnrecordedPrayerCell)?.optString("prayer")
                ?: editableCells.firstOrNull()?.optString("prayer")
                ?: cells.firstOrNull()?.optString("prayer")
        }
    }
    var selectedPrayerKey by remember(quickPrayerKey, studentId) {
        mutableStateOf(defaultActivePrayer)
    }
    val activePrayerRow = if (!bulk && onQuickRecord != null) {
        editableCells.firstOrNull { it.optString("prayer") == selectedPrayerKey }
            ?: editableCells.firstOrNull(::isUnrecordedPrayerCell)
            ?: editableCells.firstOrNull()
    } else null

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .nourHeroFill(colors.primary),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nourPattern(PatternLevel.Subtle, colors.primary)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NourStar(
                        size = 14.dp,
                        color = HalaqatiDesignColors.AntiqueGold,
                        hole = colors.surface,
                    )
                    Text(
                        name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (onProgress != null) {
                        TextButton(
                            onClick = onProgress,
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) { Text("التقدم ‹", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    cells.forEach { row ->
                        val prayerKey = row.optString("prayer")
                        val key = row.getString("student_id") + ":" + prayerKey
                        val editable = canEdit(row)
                        val isActive = activePrayerRow != null && activePrayerRow.optString("prayer") == prayerKey
                        PrayerRegisterCell(
                            row = row,
                            bulk = bulk,
                            checked = key in selection,
                            canEdit = editable,
                            isActive = isActive,
                            onSelect = { checked -> onSelect(key, checked) },
                            onOpen = {
                                if (!bulk && onQuickRecord != null && editable) {
                                    selectedPrayerKey = prayerKey
                                } else {
                                    onOpen(row)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (activePrayerRow != null && onQuickRecord != null) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.45f).height(6.dp),
                        )
                    }
                    QuickPrayerActionBar(
                        row = activePrayerRow,
                        showPrayerLabel = editableCells.size > 1 || quickPrayerKey == "all",
                        activeMosque = activeMosque,
                        onQuickRecord = onQuickRecord,
                        onNeedMosque = onNeedMosque,
                        onDetails = { onOpen(activePrayerRow) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickPrayerActionBar(
    row: JSONObject,
    showPrayerLabel: Boolean,
    activeMosque: String,
    onQuickRecord: (JSONObject, String, String, String?) -> Unit,
    onNeedMosque: ((JSONObject) -> Unit)?,
    onDetails: () -> Unit,
) {
    val proposal = row.optJSONArray("local_proposals")?.optJSONObject(0)
    val currentStatus = proposal?.optString("p_status") ?: row.optString("status")
    val hasOverride = row.optBoolean("can_override")
    val colors = MaterialTheme.colorScheme
    val emeraldGradient = remember(colors.primary) { NourHeroColors.stops(colors.primary) }
    val goldGradient = listOf(HalaqatiDesignColors.Gold, HalaqatiDesignColors.AntiqueGold)
    val errorGradient = remember(colors.error) { NourHeroColors.stops(colors.error) }
    val tertiaryGradient = remember(colors.tertiary) { NourHeroColors.stops(colors.tertiary) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showPrayerLabel) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NourStar(
                    size = 12.dp,
                    color = HalaqatiDesignColors.AntiqueGold,
                    hole = colors.surface,
                )
                Text(
                    "رصد صلاة ${prayerName(row.optString("prayer"))}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QuickPrayerStatusButton(
                label = "في المسجد",
                selected = currentStatus in setOf("qualified", "in_mosque"),
                selectedBg = colors.primary,
                selectedFg = colors.onPrimary,
                idleBg = colors.primaryContainer,
                idleFg = colors.onPrimaryContainer,
                borderColor = if (currentStatus in setOf("qualified", "in_mosque")) HalaqatiDesignColors.AntiqueGold else colors.primary,
                gradientColors = emeraldGradient,
                iconRes = R.drawable.ic_halaqati_mosque,
                modifier = Modifier.weight(1.22f),
                onClick = {
                    if (activeMosque.isNotBlank()) onQuickRecord(row, "fact", "in_mosque", activeMosque)
                    else onNeedMosque?.invoke(row) ?: onDetails()
                },
            )
            QuickPrayerStatusButton(
                label = "خارج",
                selected = currentStatus == "outside_mosque",
                selectedBg = HalaqatiDesignColors.Gold,
                selectedFg = Color.White,
                idleBg = HalaqatiDesignColors.GoldSoft,
                idleFg = HalaqatiDesignColors.Gold,
                borderColor = HalaqatiDesignColors.AntiqueGold,
                gradientColors = goldGradient,
                iconVector = Icons.Default.Place,
                modifier = Modifier.weight(0.92f),
                onClick = { onQuickRecord(row, "fact", "outside_mosque", null) },
            )
            QuickPrayerStatusButton(
                label = "لم يصلِّ",
                selected = currentStatus == "not_prayed",
                selectedBg = colors.error,
                selectedFg = colors.onError,
                idleBg = colors.errorContainer,
                idleFg = colors.onErrorContainer,
                borderColor = if (currentStatus == "not_prayed") HalaqatiDesignColors.AntiqueGold else colors.error,
                gradientColors = errorGradient,
                iconVector = Icons.Default.Cancel,
                modifier = Modifier.weight(1f),
                onClick = { onQuickRecord(row, "fact", "not_prayed", null) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasOverride) {
                QuickPrayerStatusButton(
                    label = "بعذر",
                    selected = currentStatus == "excused",
                    selectedBg = colors.tertiary,
                    selectedFg = colors.onTertiary,
                    idleBg = colors.tertiaryContainer,
                    idleFg = colors.onTertiaryContainer,
                    borderColor = if (currentStatus == "excused") HalaqatiDesignColors.AntiqueGold else colors.outline,
                    gradientColors = tertiaryGradient,
                    iconVector = Icons.Default.EventBusy,
                    modifier = Modifier.weight(1f),
                    onClick = { onQuickRecord(row, "override", "excused", null) },
                )
            }
            OutlinedButton(
                onClick = onDetails,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                OrnateGradientIconMedallion(
                    gradientColors = goldGradient,
                    ringColor = colors.surface,
                    iconTint = Color.White,
                    iconVector = Icons.Default.Edit,
                    sizeDp = 22.dp,
                    iconSizeDp = 12.dp,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "تعديل / تفاصيل",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickPrayerStatusButton(
    label: String,
    selected: Boolean,
    selectedBg: Color,
    selectedFg: Color,
    idleBg: Color,
    idleFg: Color,
    borderColor: Color,
    gradientColors: List<Color>,
    iconVector: ImageVector? = null,
    iconRes: Int? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) selectedBg else idleBg,
        contentColor = if (selected) selectedFg else idleFg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            OrnateGradientIconMedallion(
                gradientColors = gradientColors,
                ringColor = if (selected) Color.White else HalaqatiDesignColors.AntiqueGold,
                iconTint = Color.White,
                iconVector = iconVector,
                iconRes = iconRes,
                sizeDp = 24.dp,
                iconSizeDp = 13.dp,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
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
    isActive: Boolean = false,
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
        rawStatus in setOf("qualified", "in_mosque") -> Triple(colors.primaryContainer, colors.onPrimaryContainer, colors.primary)
        rawStatus in setOf("outside_mosque", "excused") -> Triple(HalaqatiDesignColors.GoldSoft, HalaqatiDesignColors.Gold, HalaqatiDesignColors.AntiqueGold)
        rawStatus in setOf("not_prayed", "condition_unmet") -> Triple(colors.errorContainer, colors.onErrorContainer, colors.error)
        proposal != null || acknowledged -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary)
        else -> Triple(colors.surfaceContainerLow, colors.onSurfaceVariant, colors.outlineVariant)
    }
    val finalBorderCol = if (isActive && !checked) HalaqatiDesignColors.AntiqueGold else borderCol
    val finalBorderWidth = if (isActive && !checked) 2.dp else 1.dp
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
        border = BorderStroke(finalBorderWidth, finalBorderCol),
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
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Bold,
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
private fun PrayerRecordingDialog(
    row: JSONObject,
    saving: Boolean,
    defaultMosque: String = "",
    mosques: List<JSONObject> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit,
) {
    var status by rememberSaveable { mutableStateOf("") }
    var mosque by rememberSaveable { mutableStateOf(defaultMosque) }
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
                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                selected -> MaterialTheme.colorScheme.primary
                                isDestructive -> MaterialTheme.colorScheme.errorContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            contentColor = when {
                                selected -> MaterialTheme.colorScheme.onPrimary
                                isDestructive -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    selected -> MaterialTheme.colorScheme.primary
                                    isDestructive -> MaterialTheme.colorScheme.error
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
                if (mosques.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        mosques.take(8).forEach { m ->
                            val mName = m.optString("name")
                            val picked = mosque.trim().equals(mName.trim(), ignoreCase = true)
                            FilterChip(
                                selected = picked,
                                onClick = { if (!saving) mosque = mName },
                                label = { Text(mName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_halaqati_mosque),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            )
                        }
                    }
                }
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
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            shape = RoundedCornerShape(999.dp),
                            color = HalaqatiDesignColors.GoldCtaBg,
                            contentColor = HalaqatiDesignColors.GoldCtaInk,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("خروج", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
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
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PrayerCompletionRing(percent = pct, modifier = Modifier.size(56.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("تم الرصد $recorded من $totalCount", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
                                Text(
                                    if (defaultMosque.isNotBlank()) "المسجد السريع: $defaultMosque" else "سيُطلب اختيار المسجد أول مرة عند «في المسجد»",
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
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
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
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(onClick = onDismiss, shape = RoundedCornerShape(999.dp), modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget)) {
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
                                    textAlign = TextAlign.Center,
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
                                    ) {
                                        Icon(painter = painterResource(R.drawable.ic_halaqati_mosque), contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("في المسجد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            enabled = !saving,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                            onClick = { onRecord(current, "fact", "outside_mosque", null) },
                                        ) {
                                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("خارج المسجد", fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                        OutlinedButton(
                                            enabled = !saving,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                            onClick = { onRecord(current, "fact", "not_prayed", null) },
                                        ) {
                                            Icon(Icons.Default.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("لم يصلِّ", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }
                                    if (current.optBoolean("can_override")) {
                                        OutlinedButton(
                                            enabled = !saving,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                            onClick = { onRecord(current, "override", "excused", null) },
                                        ) {
                                            Icon(Icons.Default.EventBusy, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("بعذر", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    TextButton(
                                        enabled = !saving,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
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
                        Text("إجمالي الطلاب: $totalCount", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                        Text("المتبقي: ${ordered.size}", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Shared emerald Islamic header matching the approved "جلسة الطالب" visual identity. */
@Composable
internal fun CompetitionEmeraldHeader(
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeStatusKey: String = "pending",
    iconRes: Int = R.drawable.ic_halaqati_mosque,
    isBitmapIcon: Boolean = false,
    subtitleIcon: ImageVector? = Icons.Default.CalendarToday,
    onBack: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val shell = LocalGoldenShellActions.current
    val colors = MaterialTheme.colorScheme
    val medallionGradient = remember(colors.primary) { NourHeroColors.stops(colors.primary) }
    HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Session) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White,
                        )
                    }
                } else if (shell != null) {
                    IconButton(
                        onClick = shell.openDrawer,
                        modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "القائمة",
                            tint = Color.White,
                        )
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(medallionGradient)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.25.dp, HalaqatiDesignColors.AntiqueGold),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isBitmapIcon) {
                                Image(
                                    painter = painterResource(id = iconRes),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(19.dp),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(id = iconRes),
                                    contentDescription = null,
                                    tint = HalaqatiDesignColors.AntiqueGold,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(2.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (trailingContent != null) {
                    trailingContent()
                }
                if (onRefresh != null) {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "تحديث",
                            tint = Color.White,
                        )
                    }
                } else if (trailingContent == null) {
                    Spacer(Modifier.width(8.dp))
                }
            }
            if (!subtitle.isNullOrBlank() || !badgeText.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        CompetitionBadgePill(text = badgeText, statusKey = badgeStatusKey)
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (subtitleIcon != null) {
                                Icon(
                                    imageVector = subtitleIcon,
                                    contentDescription = null,
                                    tint = HalaqatiDesignColors.AntiqueGold,
                                    modifier = Modifier.size(14.dp),
                                )
                            } else {
                                NourStar(
                                    size = 12.dp,
                                    color = HalaqatiDesignColors.AntiqueGold,
                                )
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = Color.White,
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

/** Semantic solid badge pill with high-contrast Material color pairs (zero alpha washes). */
@Composable
internal fun CompetitionBadgePill(
    text: String,
    statusKey: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (statusKey) {
        "active", "finalized", "approved", "in_mosque", "qualified" -> cs.primaryContainer to cs.onPrimaryContainer
        "pending", "upcoming", "paused", "in_review", "outside_mosque", "excused", "warning" -> HalaqatiDesignColors.GoldSoft to HalaqatiDesignColors.Gold
        "rejected", "cancelled", "not_prayed", "condition_unmet", "danger" -> cs.errorContainer to cs.onErrorContainer
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        contentColor = fg,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Hero-crowned competition card matching "جلسة الطالب" banners (nourHeroFill + gold divider). */
@Composable
internal fun CompetitionHeroCrownCard(
    title: String,
    crownColor: Color,
    borderColor: Color,
    iconRes: Int = R.drawable.ic_halaqati_mosque,
    isBitmapIcon: Boolean = false,
    badgeText: String? = null,
    badgeStatusKey: String = "pending",
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nourHeroFill(crownColor)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isBitmapIcon) {
                        Image(
                            painter = painterResource(id = iconRes),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Icon(
                            painter = painterResource(id = iconRes),
                            contentDescription = null,
                            tint = HalaqatiDesignColors.AntiqueGold,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (!badgeText.isNullOrBlank()) {
                        CompetitionBadgePill(text = badgeText, statusKey = badgeStatusKey)
                    }
                }
                Image(
                    painter = painterResource(id = R.drawable.hq_divider_gold),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth(0.5f).height(8.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nourPattern(PatternLevel.Subtle, crownColor)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, borderColor),
            content = body,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, borderColor),
            content = body,
        )
    }
}

/** SessionChoiceMenu-style picker tile: circular semantic badge + small label + bold value + chevron. */
@Composable
internal fun CompetitionChoiceTile(
    label: String,
    value: String,
    iconRes: Int? = null,
    iconVector: ImageVector? = null,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(PatternLevel.Subtle, iconContainerColor)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val tileGradient = remember(iconContainerColor) { NourHeroColors.stops(iconContainerColor) }
            OrnateGradientIconMedallion(
                gradientColors = tileGradient,
                ringColor = HalaqatiDesignColors.AntiqueGold,
                iconTint = Color.White,
                iconRes = iconRes,
                iconVector = iconVector,
                sizeDp = 36.dp,
                iconSizeDp = 19.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    value,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun mergeMosqueChoices(
    primary: List<JSONObject>,
    contest: JSONObject,
    localMosqueName: String = "",
): List<JSONObject> {
    val result = linkedMapOf<String, JSONObject>()
    primary.forEach { row ->
        val name = row.optString("name").trim()
        if (name.isNotEmpty() && row.optBoolean("active", true)) {
            result.putIfAbsent(name.lowercase(), row)
        }
    }
    val approvedArr = contest.optJSONArray("approved_mosques")
        ?: contest.optJSONObject("rules")?.optJSONArray("approved_mosques")
    if (approvedArr != null) {
        for (i in 0 until approvedArr.length()) {
            val name = approvedArr.optString(i).trim()
            if (name.isNotEmpty() && !name.equals("null", ignoreCase = true)) {
                result.putIfAbsent(name.lowercase(), JSONObject().put("name", name))
            }
        }
    }
    val localTrimmed = localMosqueName.trim()
    if (localTrimmed.isNotEmpty()) {
        result.putIfAbsent(localTrimmed.lowercase(), JSONObject().put("name", localTrimmed))
    }
    return result.values.toList()
}

@Composable
internal fun MosquePickerSheet(
    title: String,
    mosques: List<JSONObject>,
    selectedName: String,
    canAddMosque: Boolean,
    online: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onAddMosque: suspend (String) -> JSONObject,
    onMosquesUpdated: (JSONObject) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filterQuery by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var newMosqueName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var allowLocalFallback by remember { mutableStateOf<String?>(null) }

    val filtered = mosques.filter {
        val n = it.optString("name")
        filterQuery.isBlank() || n.contains(filterQuery.trim(), ignoreCase = true)
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_halaqati_mosque),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
            if (mosques.size > 4) {
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    label = { Text("بحث عن مسجد") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (filtered.isEmpty()) {
                StateNotice(
                    if (mosques.isEmpty()) "لا توجد مساجد محفوظة بعد. يمكنك إضافة مسجد الآن."
                    else "لا توجد مساجد مطابقة للبحث.",
                    "info",
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filtered.forEach { m ->
                        val mName = m.optString("name")
                        val isSelected = selectedName.trim().equals(mName.trim(), ignoreCase = true)
                        val centerName = m.optString("center_name").takeUnless { it.isBlank() || it == "null" }
                        Surface(
                            onClick = { if (!busy) onSelect(mName) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_halaqati_mosque),
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(mName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (centerName != null) {
                                        Text(centerName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (isSelected) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (canAddMosque) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (!adding) {
                    OutlinedButton(
                        onClick = { adding = true; feedback = null; allowLocalFallback = null },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("إضافة مسجد", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newMosqueName,
                            onValueChange = { newMosqueName = it; feedback = null; allowLocalFallback = null },
                            label = { Text("اسم المسجد الجديد") },
                            singleLine = true,
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        feedback?.let { msg -> StateNotice(msg, "warning") }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !busy && newMosqueName.trim().length >= 2,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.4f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                onClick = {
                                    val trimmed = newMosqueName.trim()
                                    if (!online) {
                                        feedback = "لا يوجد اتصال حاليًا؛ يمكنك استخدام الاسم محليًا للرصد فورًا."
                                        allowLocalFallback = trimmed
                                        return@Button
                                    }
                                    busy = true
                                    scope.launch {
                                        runCatchingCancellable { onAddMosque(trimmed) }
                                            .onSuccess { row ->
                                                onMosquesUpdated(row)
                                                onSelect(row.optString("name").ifBlank { trimmed })
                                            }
                                            .onFailure { err ->
                                                val m = err.message.orEmpty()
                                                feedback = if (m.contains("PGRST202", true) || m.contains("rc_mosque_upsert", true) || m.contains("Could not find", true)) {
                                                    "لم تُفعّل قائمة المساجد على الخادم بعد. يمكنك استخدام المسجد محليًا الآن دون تعطيل الرصد."
                                                } else {
                                                    "تعذر الحفظ على الخادم (${m.ifBlank { "تحقق من الاتصال" }}). يمكنك استخدامه محليًا الآن."
                                                }
                                                allowLocalFallback = trimmed
                                            }
                                        busy = false
                                    }
                                },
                            ) { Text(if (busy) "جارٍ الحفظ…" else "حفظ واختيار", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                enabled = !busy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                onClick = { adding = false; feedback = null; allowLocalFallback = null },
                            ) { Text("إلغاء") }
                        }
                        allowLocalFallback?.let { fallbackName ->
                            OutlinedButton(
                                enabled = !busy,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                onClick = { onSelect(fallbackName) },
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_halaqati_mosque), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("استخدام «$fallbackName» محليًا الآن", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}


