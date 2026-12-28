@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.Contest
import com.mohammedsamir.halaqati.data.ContestDraft
import com.mohammedsamir.halaqati.data.ContestPickerState
import com.mohammedsamir.halaqati.data.ContestRules
import com.mohammedsamir.halaqati.data.ContestStatus
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.NourHeroColors
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.StatusPill
import com.mohammedsamir.halaqati.ui.components.items
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Donor contests (المسابقات). One route, three faces by role: the donor (OBSERVER) manages his own contests, the system admin
 * reviews them, and everyone connected to the halaqa (teacher, supervisor, guardian, student) sees approved ones read-only.
 */
@Composable
fun ContestsScreen(profile: Profile, pending: Int, onRefresh: () -> Unit, initialContestId: String? = null, onContestFocusConsumed: () -> Unit = {}) {
    var enabled by remember(profile.id) { mutableStateOf(false) }
    var checking by remember(profile.id) { mutableStateOf(true) }
    var linkUnavailable by remember(profile.id) { mutableStateOf(false) }
    var legacy by remember(profile.id) { mutableStateOf(false) }
    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    LaunchedEffect(profile.id, syncEpoch, initialContestId) {
        checking = true
        enabled = runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.contestV2Available() } }.getOrDefault(false)
        checking = false
        if (initialContestId != null) {
            if (enabled) legacy = false else { linkUnavailable = true; onContestFocusConsumed() }
        }
    }
    if (checking && initialContestId != null && !enabled) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (enabled && !legacy) {
        key(profile.id) { PrayerCompetitionsScreen(profile.role, onLegacy = { legacy = true }, initialContestId = initialContestId, onContestFocusConsumed = onContestFocusConsumed) }
    } else {
        Column(Modifier.fillMaxSize()) {
            if (linkUnavailable) StateNotice("المسابقة غير متاحة لهذا الحساب أو لم تُفعَّل الميزة بعد.", "warning")
            val openPrayer: (() -> Unit)? = if (enabled) ({ legacy = false }) else null
            Box(Modifier.weight(1f)) {
                when (profile.role) {
                    UserRole.OBSERVER -> DonorContestsScreen(UserRole.OBSERVER, onOpenPrayerCompetitions = openPrayer)
                    UserRole.ADMIN -> AdminContestsScreen(onOpenPrayerCompetitions = openPrayer)
                    UserRole.TEACHER, UserRole.SUPERVISOR -> StaffContestsScreen(profile.role, onOpenPrayerCompetitions = openPrayer)
                    else -> ReadOnlyContestsScreen(onOpenPrayerCompetitions = openPrayer)
                }
            }
        }
    }
}

/** Sleek switch pill placed below the emerald header to return to Prayer Competitions. */
@Composable
private fun PrayerCompetitionsSwitchBar(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val medallionGradient = remember(colors.primary) { NourHeroColors.stops(colors.primary) }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .heightIn(min = HalaqatiUiTokens.TouchTarget),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(PatternLevel.Subtle, colors.primary)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(medallionGradient)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_halaqati_mosque),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Text(
                text = "مسابقات الصلاة",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "عرض",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun contestError(e: Throwable, fallback: String): String {
    val m = e.message.orEmpty()
    return when {
        m.contains("contest_", true) || m.contains("Could not find the function", true) || m.contains("PGRST202", true) ->
            "ميزة المسابقات لم تُفعَّل على الخادم بعد. حاول لاحقًا أو تواصل مع مدير النظام."
        m.isBlank() -> fallback
        else -> m
    }
}

private fun statusBadgeKey(s: ContestStatus) = when (s) {
    ContestStatus.APPROVED -> "approved"
    ContestStatus.REJECTED -> "rejected"
    ContestStatus.PENDING -> "pending"
}

@Composable
private fun ContestCard(c: Contest, showDonor: Boolean, showStatus: Boolean, actions: (@Composable RowScope.() -> Unit)? = null) {
    val crownColor = when (c.status) {
        ContestStatus.APPROVED -> MaterialTheme.colorScheme.primary
        ContestStatus.REJECTED -> MaterialTheme.colorScheme.error
        ContestStatus.PENDING -> HalaqatiDesignColors.Gold
    }
    val borderColor = when (c.status) {
        ContestStatus.APPROVED -> HalaqatiDesignColors.AntiqueGold
        ContestStatus.REJECTED -> MaterialTheme.colorScheme.error
        ContestStatus.PENDING -> MaterialTheme.colorScheme.outlineVariant
    }
    CompetitionHeroCrownCard(
        title = c.name,
        crownColor = crownColor,
        borderColor = borderColor,
        iconRes = R.drawable.hq_tile_trophy,
        isBitmapIcon = true,
        badgeText = if (showStatus) c.status.label else null,
        badgeStatusKey = statusBadgeKey(c.status),
    ) {
        if (c.title.isNotBlank() && c.title != c.name) {
            Text(c.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        }
        val halaqaLabel = c.halaqaName ?: if (c.halaqaId == null) "لم تُحدَّد بعد" else null
        if (halaqaLabel != null) {
            ContestInfoRow(Icons.Default.Groups, "الحلقة: $halaqaLabel")
        }
        if (showDonor && !c.donorName.isNullOrBlank()) {
            ContestInfoRow(Icons.Default.Person, "${ContestRules.creatorLabel(c.creatorRole)}: ${c.donorName}")
        }
        if (c.startsOn != null || c.endsOn != null) {
            val dateText = listOfNotNull(
                c.startsOn?.let { "من ${SessionDisplayRules.formatArabicSessionDate(it)}" },
                c.endsOn?.let { "إلى ${SessionDisplayRules.formatArabicSessionDate(it)}" },
            ).joinToString("  ·  ")
            ContestInfoRow(Icons.Default.CalendarMonth, dateText)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ContestSectionBlock(
            icon = Icons.Default.Description,
            label = "الشروط",
            body = c.conditions,
            badgeBg = MaterialTheme.colorScheme.primaryContainer,
            badgeFg = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        ContestSectionBlock(
            icon = Icons.Default.EmojiEvents,
            label = "المكافأة",
            body = c.reward,
            badgeBg = HalaqatiDesignColors.GoldSoft,
            badgeFg = HalaqatiDesignColors.Gold,
        )
        if (c.status == ContestStatus.REJECTED && c.rejectReason != null) {
            StateNotice("سبب الرفض: ${c.rejectReason}", "danger")
        }
        if (actions != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

@Composable
private fun ContestInfoRow(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.size(30.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            }
        }
        Text(
            text,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ContestSectionBlock(
    icon: ImageVector,
    label: String,
    body: String,
    badgeBg: androidx.compose.ui.graphics.Color,
    badgeFg: androidx.compose.ui.graphics.Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = CircleShape, color = badgeBg, modifier = Modifier.size(28.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(16.dp))
                }
            }
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Shared loader: stored lists open offline; a manual refresh re-reads from the server. */
@Composable
private fun rememberContestList(load: (Boolean) -> List<Contest>): ContestListState {
    val scope = rememberCoroutineScope()
    val state = remember { ContestListState() }
    state.scope = scope
    state.load = load
    LaunchedEffect(Unit) { state.reload(true) }
    return state
}

private class ContestListState {
    var items by mutableStateOf<List<Contest>>(emptyList())
    var loading by mutableStateOf(true)
    var message by mutableStateOf<String?>(null)
    var isError by mutableStateOf(false)
    lateinit var scope: kotlinx.coroutines.CoroutineScope
    lateinit var load: (Boolean) -> List<Contest>

    fun reload(force: Boolean) {
        scope.launch {
            loading = true
            runCatchingCancellable { withContext(Dispatchers.IO) { load(force) } }
                .onSuccess { items = it; if (isError) message = null; isError = false }
                .onFailure { message = contestError(it, "تعذر تحميل المسابقات"); isError = true }
            loading = false
        }
    }
}

@Composable
private fun StatusFilterRow(selected: ContestStatus?, items: List<Contest>, onSelect: (ContestStatus?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProFilterChip(selected == null, { onSelect(null) }, "الكل (${items.size})")
        ContestStatus.entries.forEach { s ->
            ProFilterChip(selected == s, { onSelect(s) }, "${s.label} (${items.count { it.status == s }})")
        }
    }
}

// ---------------------------------------------------------------- donor

@Composable
fun DonorContestsScreen(
    role: UserRole = UserRole.OBSERVER,
    embedded: Boolean = false,
    reloadTick: Int = 0,
    onOpenPrayerCompetitions: (() -> Unit)? = null,
) {
    val st = rememberContestList { AppGraph.repo.contestsMine(it) }
    LaunchedEffect(reloadTick) { if (reloadTick > 0) st.reload(true) }
    val scope = rememberCoroutineScope()
    var halaqas by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var halaqasLoaded by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<ContestStatus?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.contestHalaqas(true) } }
            .onSuccess { halaqas = it; halaqasLoaded = true }
    }
    val shown = ContestRules.filter(st.items, filter)

    Column(Modifier.fillMaxSize()) {
        if (!embedded) {
            CompetitionEmeraldHeader(
                title = "مسابقاتي",
                subtitle = if (st.items.isNotEmpty()) "${st.items.size} مسابقة" else "إدارة ومتابعة المسابقات",
                iconRes = R.drawable.hq_tile_trophy,
                isBitmapIcon = true,
                onRefresh = { st.reload(true) },
            )
            onOpenPrayerCompetitions?.let { PrayerCompetitionsSwitchBar(onClick = it) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (!embedded && onOpenPrayerCompetitions != null) 4.dp else 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            notice?.let { item { StateNotice(it, "success") } }
            st.message?.let { item { StateNotice(it, if (st.isError) "danger" else "success") } }
            if (halaqasLoaded && ContestRules.pickerState(halaqas.map { it.optString("id") }) == ContestPickerState.NO_HALAQA) {
                item { StateNotice(ContestRules.noHalaqaMessage(role), "info") }
            }
            item {
                Button(
                    enabled = !opening,
                    shape = RoundedCornerShape(16.dp),
                    onClick = {
                        notice = null; opening = true
                        // the donor's halaqat are read fresh each time (an admin may have linked one a minute ago); the saved copy is used only when offline
                        scope.launch {
                            runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.contestHalaqas(true) } }.onSuccess { halaqas = it; halaqasLoaded = true }
                            opening = false; showForm = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (opening) "جارٍ التحميل…" else "مسابقة جديدة", fontWeight = FontWeight.Bold)
                }
            }
            if (st.items.isNotEmpty()) item { StatusFilterRow(filter, st.items, { filter = it }) }
            if (st.loading && st.items.isEmpty()) item { LoadingSkeleton(rows = 3) }
            if (!st.loading && st.items.isEmpty() && !st.isError) item { EmptyState("لم تضف أي مسابقة بعد. أضف مسابقتك الأولى وسترسل إلى مدير النظام للمراجعة.", animated = false) }
            if (!st.loading && st.items.isNotEmpty() && shown.isEmpty()) item { EmptyState("لا توجد مسابقات بهذه الحالة", animated = false) }
            items(shown, key = { it.id }) { c -> ContestCard(c, showDonor = false, showStatus = true) }
        }
    }

    if (showForm) {
        ContestFormDialog(
            halaqas = halaqas, role = role,
            onDismiss = { showForm = false },
            onSubmit = { draft, halaqaId ->
                val error = withContext(Dispatchers.IO) { runCatching { AppGraph.repo.contestSubmit(draft, halaqaId) }.exceptionOrNull() }
                if (error == null) {
                    showForm = false
                    notice = "أُرسلت المسابقة إلى مدير النظام للمراجعة"
                    st.reload(true)
                }
                error?.let { contestError(it, "تعذر إرسال المسابقة") }
            },
        )
    }
}

@Composable
private fun ContestFormDialog(halaqas: List<JSONObject>, role: UserRole, onDismiss: () -> Unit, onSubmit: suspend (ContestDraft, String?) -> String?) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var conditions by remember { mutableStateOf("") }
    var reward by remember { mutableStateOf("") }
    var startsOn by remember { mutableStateOf("") }
    var endsOn by remember { mutableStateOf("") }
    val ids = halaqas.map { it.optString("id") }
    var halaqaId by remember { mutableStateOf(ids.singleOrNull()) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var serverError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = ContestRules.pickerState(ids)

    @Composable
    fun field(key: String, value: String, label: String, onChange: (String) -> Unit, lines: Int = 1, hint: String? = null) {
        OutlinedTextField(
            value = value, onValueChange = onChange, label = { Text(label) }, minLines = lines, enabled = !busy,
            isError = key in errors, supportingText = (errors[key] ?: hint)?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    HalaqatiAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("مسابقة جديدة") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field("name", name, "اسم المسابقة", { name = it })
                field("title", title, "العنوان", { title = it })
                field("conditions", conditions, "الشروط", { conditions = it }, lines = 3)
                field("reward", reward, "المكافأة", { reward = it }, lines = 2)
                DateField("تاريخ البداية (اختياري)", startsOn, { startsOn = it }, errors["startsOn"], "اختر من التقويم أو اكتب 01-12-2026", !busy)
                DateField("تاريخ النهاية (اختياري)", endsOn, { endsOn = it }, errors["endsOn"], "اختر من التقويم أو اكتب 31-12-2026", !busy, minDate = ContestRules.parseDate(startsOn))
                Text("الحلقة المستهدفة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                when (picker) {
                    ContestPickerState.NO_HALAQA -> StateNotice(ContestRules.noHalaqaMessage(role), "info")
                    ContestPickerState.SINGLE -> StatusPill(halaqas.first().optString("name"), "neutral")
                    ContestPickerState.CHOOSE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        halaqas.forEach { h -> ProFilterChip(halaqaId == h.optString("id"), { halaqaId = h.optString("id") }, h.optString("name"), enabled = !busy) }
                    }
                }
                if (picker == ContestPickerState.CHOOSE && halaqaId == null) {
                    Text("اختر الحلقة التي تستهدفها المسابقة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (role == UserRole.ADMIN) "تُعتمد مسابقتك فورًا وتظهر لأصحاب الحلقة." else "تصل المسابقة إلى مدير النظام، وتظهر لأصحاب الحلقة بعد اعتمادها.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                serverError?.let { StateNotice(it, "danger") }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && (picker != ContestPickerState.CHOOSE || halaqaId != null),
                onClick = {
                    val draft = ContestDraft(name, title, conditions, reward, ContestRules.normalizeDate(startsOn), ContestRules.normalizeDate(endsOn))
                    errors = ContestRules.validate(draft)
                    if (errors.isEmpty()) scope.launch { busy = true; serverError = onSubmit(draft, halaqaId); busy = false }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (busy) "جارٍ الإرسال…" else "إرسال للمراجعة") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") } },
    )
}

// ---------------------------------------------------------------- admin

@Composable
fun AdminContestsScreen(onOpenPrayerCompetitions: (() -> Unit)? = null) {
    val st = rememberContestList { AppGraph.repo.contestsAdmin(it) }
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf<ContestStatus?>(ContestStatus.PENDING) }
    var halaqas by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var deciding by remember { mutableStateOf<Pair<Contest, Boolean>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeError by remember { mutableStateOf(false) }
    var showForm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.contestHalaqas(true) } }.onSuccess { halaqas = it }
    }
    val shown = ContestRules.filter(st.items, filter)
    val pendingCount = st.items.count { it.status == ContestStatus.PENDING }

    Column(Modifier.fillMaxSize()) {
        CompetitionEmeraldHeader(
            title = "المسابقات",
            subtitle = if (st.items.isNotEmpty()) "${st.items.size} مسابقة · $pendingCount بانتظار القرار" else "اعتماد ومراجعة المسابقات",
            badgeText = if (pendingCount > 0) "$pendingCount معلقة" else null,
            badgeStatusKey = "pending",
            iconRes = R.drawable.hq_tile_trophy,
            isBitmapIcon = true,
            onRefresh = { st.reload(true) },
        )
        onOpenPrayerCompetitions?.let { PrayerCompetitionsSwitchBar(onClick = it) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (onOpenPrayerCompetitions != null) 4.dp else 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            notice?.let { item { StateNotice(it, if (noticeError) "danger" else "success") } }
            st.message?.let { item { StateNotice(it, if (st.isError) "danger" else "success") } }
            item {
                Button(
                    onClick = { showForm = true; notice = null },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("مسابقة جديدة", fontWeight = FontWeight.Bold)
                }
            }
            if (st.items.isNotEmpty()) {
                item { StateNotice(if (pendingCount > 0) "بانتظار قرارك: $pendingCount" else "لا توجد مسابقات بانتظار القرار", if (pendingCount > 0) "warning" else "info") }
                item { StatusFilterRow(filter, st.items, { filter = it }) }
            }
            if (st.loading && st.items.isEmpty()) item { LoadingSkeleton(rows = 3) }
            if (!st.loading && st.items.isEmpty() && !st.isError) item { EmptyState("لا توجد مسابقات بعد", animated = false) }
            if (!st.loading && st.items.isNotEmpty() && shown.isEmpty()) item { EmptyState("لا توجد مسابقات بهذه الحالة", animated = false) }
            items(shown, key = { it.id }) { c ->
                ContestCard(
                    c, showDonor = true, showStatus = true,
                    actions = if (c.status == ContestStatus.PENDING) ({
                        Button(onClick = { deciding = c to true }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                            Text(if (c.halaqaId == null) "تحديد الحلقة واعتماد" else "اعتماد", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(onClick = { deciding = c to false }, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.error), modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                            Text("رفض", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                    }) else null,
                )
            }
        }
    }

    if (showForm) ContestFormDialog(
        halaqas = halaqas, role = UserRole.ADMIN, onDismiss = { showForm = false },
        onSubmit = { draft, halaqaId ->
            val error = withContext(Dispatchers.IO) { runCatching { AppGraph.repo.contestSubmit(draft, halaqaId) }.exceptionOrNull() }
            if (error == null) { showForm = false; noticeError = false; notice = "أُنشئت المسابقة واعتُمدت، وأُبلغ أصحاب الحلقة"; st.reload(true) }
            error?.let { contestError(it, "تعذر إنشاء المسابقة") }
        },
    )

    deciding?.let { (contest, approve) ->
        DecisionDialog(
            contest = contest, approve = approve, halaqas = halaqas, onDismiss = { deciding = null },
            onConfirm = { reason, halaqaId, link ->
                val result = withContext(Dispatchers.IO) { runCatching { AppGraph.repo.contestDecide(contest, approve, reason, halaqaId, link) } }
                deciding = null
                result.onSuccess { ok ->
                    noticeError = !ok
                    notice = if (!ok) "تم البت في هذه المسابقة سابقًا" else if (approve) "اعتُمدت المسابقة وأُبلغ صاحبها وأصحاب الحلقة" else "رُفضت المسابقة وأُبلغ المانح"
                }.onFailure { noticeError = true; notice = contestError(it, "تعذر تنفيذ القرار") }
                st.reload(true)
            },
        )
    }
}

@Composable
private fun DecisionDialog(contest: Contest, approve: Boolean, halaqas: List<JSONObject>, onDismiss: () -> Unit, onConfirm: suspend (String, String?, Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("") }
    var halaqaId by remember { mutableStateOf(contest.halaqaId) }
    var link by remember { mutableStateOf(contest.halaqaId == null && contest.creatorRole == "donor") }
    var busy by remember { mutableStateOf(false) }
    val to = if (approve) ContestStatus.APPROVED else ContestStatus.REJECTED
    val error = ContestRules.decisionError(contest.status, to, reason, halaqaId)
    HalaqatiAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (approve) "اعتماد المسابقة" else "رفض المسابقة") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(contest.name, fontWeight = FontWeight.Bold)
                if (approve) {
                    Text("الحلقة المستهدفة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    if (halaqas.isEmpty()) StateNotice("لا توجد حلقات لعرضها. تحقق من الاتصال ثم أعد المحاولة.", "warning")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        halaqas.forEach { h -> ProFilterChip(halaqaId == h.optString("id"), { halaqaId = h.optString("id") }, h.optString("name"), enabled = !busy) }
                    }
                    if (contest.creatorRole == "donor" && (halaqaId != contest.halaqaId || contest.halaqaId == null)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Checkbox(checked = link, onCheckedChange = { link = it }, enabled = !busy)
                            Text("ربط المانح ${contest.donorName.orEmpty()} بهذه الحلقة", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text("بعد الاعتماد تظهر المسابقة لمحفّظي الحلقة ومشرفيها وأولياء أمور طلابها وطلابها للقراءة فقط.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("اختر سببًا سريعًا أو اكتب سببًا مخصصًا:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    val presetReasons = listOf(
                        "الشروط غير واضحة أو ناقصة",
                        "المكافأة غير محددة بشكل كافٍ",
                        "تعارض في التواريخ أو المدة",
                        "الحلقة المستهدفة غير مطابقة",
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        presetReasons.forEach { preset ->
                            ProFilterChip(
                                selected = reason.trim() == preset,
                                onClick = { reason = preset },
                                label = preset,
                                enabled = !busy,
                                showCheckIcon = false,
                            )
                        }
                    }
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("سبب الرفض (يظهر لصاحب المسابقة)") }, minLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && error == null,
                onClick = { scope.launch { busy = true; onConfirm(reason, halaqaId, approve && link) } },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (busy) "جارٍ التنفيذ…" else if (approve) "اعتماد" else "رفض") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") } },
    )
}

// ---------------------------------------------------------------- everyone connected to the halaqa (read-only)

@Composable
fun ReadOnlyContestsScreen(
    embedded: Boolean = false,
    reloadTick: Int = 0,
    onOpenPrayerCompetitions: (() -> Unit)? = null,
) {
    val st = rememberContestList { AppGraph.repo.contestsVisible(it) }
    LaunchedEffect(reloadTick) { if (reloadTick > 0) st.reload(true) }
    Column(Modifier.fillMaxSize()) {
        if (!embedded) {
            CompetitionEmeraldHeader(
                title = "المسابقات",
                subtitle = if (st.items.isNotEmpty()) "${st.items.size} مسابقة معتمدة" else "المسابقات المعتمدة لحلقتك",
                iconRes = R.drawable.hq_tile_trophy,
                isBitmapIcon = true,
                onRefresh = { st.reload(true) },
            )
            onOpenPrayerCompetitions?.let { PrayerCompetitionsSwitchBar(onClick = it) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (!embedded && onOpenPrayerCompetitions != null) 4.dp else 12.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            st.message?.let { item { StateNotice(it, "danger") } }
            if (st.loading && st.items.isEmpty()) item { LoadingSkeleton(rows = 2) }
            if (!st.loading && st.items.isEmpty() && !st.isError) item { EmptyState("لا توجد مسابقات معتمدة لحلقتك الآن", animated = false) }
            items(st.items, key = { it.id }) { c -> ContestCard(c, showDonor = true, showStatus = false) }
        }
    }
}

/** Small home card: how many approved contests the user's halaqa has; tap opens the list. Hidden when there are none or it cannot load. */
@Composable
fun ContestsHomeCard(navigate: (String) -> Unit) {
    var count by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        count = runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.contestsVisible(false).size } }.getOrNull()
    }
    val n = count ?: return
    if (n == 0) return
    Card(
        onClick = { navigate("contests") },
        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
        shape = RoundedCornerShape(16.dp), border = cardHairline(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("المسابقات", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                Text(if (n == 1) "مسابقة واحدة معتمدة لحلقتك" else "$n مسابقات معتمدة لحلقتك", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
            }
            Text("عرض", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}


// ---------------------------------------------------------------- teacher / supervisor: own contests + the halaqa's approved ones

@Composable
fun StaffContestsScreen(role: UserRole, onOpenPrayerCompetitions: (() -> Unit)? = null) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        CompetitionEmeraldHeader(
            title = "المسابقات",
            subtitle = if (tab == 0) "مسابقاتي الخاصة" else "مسابقات حلقاتي المعتمدة",
            iconRes = R.drawable.hq_tile_trophy,
            isBitmapIcon = true,
            onRefresh = { tick++ },
        )
        onOpenPrayerCompetitions?.let { PrayerCompetitionsSwitchBar(onClick = it) }
        SegmentedTabs(listOf("مسابقاتي", "مسابقات حلقاتي"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp, vertical = if (onOpenPrayerCompetitions != null) 4.dp else 12.dp))
        Box(Modifier.weight(1f)) {
            if (tab == 0) DonorContestsScreen(role, embedded = true, reloadTick = tick) else ReadOnlyContestsScreen(embedded = true, reloadTick = tick)
        }
    }
}

/** A date text field with a calendar button. The calendar writes day-first text; typing works too (see ContestRules.parseDate). */
@Composable
internal fun DateField(label: String, value: String, onChange: (String) -> Unit, error: String?, hint: String, enabled: Boolean, minDate: java.time.LocalDate? = null) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, enabled = enabled,
        isError = error != null, supportingText = { Text(error ?: hint) }, modifier = Modifier.fillMaxWidth(),
        trailingIcon = {
            IconButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.CalendarMonth, contentDescription = "اختيار $label من التقويم")
            }
        },
    )
    if (open) {
        val utc = java.time.ZoneOffset.UTC
        val initial = ContestRules.parseDate(value) ?: minDate ?: java.time.LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(utc).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    minDate == null || !java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(utc).toLocalDate().isBefore(minDate)
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(ContestRules.formatDate(java.time.Instant.ofEpochMilli(it).atZone(utc).toLocalDate())) }
                    open = false
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("إلغاء") } },
        ) { DatePicker(state = state) }
    }
}
