@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import com.mohammedsamir.halaqati.ui.components.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.SyncState
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.GoldenFeatureHero
import com.mohammedsamir.halaqati.ui.components.MetricCard
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.animatedCountText
import com.mohammedsamir.halaqati.ui.components.halaqatiEnter
import com.mohammedsamir.halaqati.ui.components.halaqatiPressable
import com.mohammedsamir.halaqati.ui.dashboard.DashboardRules
import com.mohammedsamir.halaqati.ui.dashboard.DailyOperationStateEngine
import com.mohammedsamir.halaqati.ui.dashboard.DashboardViewModel
import com.mohammedsamir.halaqati.ui.dashboard.FollowUpRules
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion

@Composable
fun DashboardScreen(
    p: Profile,
    sync: SyncState,
    navigate: (String) -> Unit,
    onSync: () -> Unit,
    vm: DashboardViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val reducedMotion = LocalReducedMotion.current
    var orgRefreshKey by remember(p.id) { mutableStateOf(0L) }
    val uiPrefs by com.mohammedsamir.halaqati.data.AppGraph.uiPreferences.state.collectAsStateWithLifecycle()
    val compactHome = uiPrefs.homeStyle == com.mohammedsamir.halaqati.data.HomeStyle.COMPACT
    // RC27.10: work mode - a program has no smart plans, so plan cards / plan follow-up are hidden there.
    val workKind = com.mohammedsamir.halaqati.ui.components.rememberWorkKind()
    val showPlans = p.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN ||
        com.mohammedsamir.halaqati.plans.WorkModeRules.showSmartPlans(workKind)
    if (!showPlans) {
        ProgramDailyScreen(p, sync, navigate)
        return
    }
    LaunchedEffect(p.id) { vm.bind(p, sync) }
    LaunchedEffect(sync) { vm.updateSync(sync) }
    LaunchedEffect(p.id) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.mohammedsamir.halaqati.data.AppGraph.repo.cleanupNotificationsIfDue() }
        }
    }

    var selectedDailyBucket by remember { mutableStateOf<DailyBoardBucket?>(null) }
    val dailyBuckets = remember(state.notHeard, state.absentLate) { listOf(
        DailyBoardBucket("لم يسمّع اليوم", state.notHeard, "danger"),
        DailyBoardBucket("غائب اليوم", state.absentLate, "warning"),
    ) }
    val planBuckets = remember(state.attention, state.attendance, state.overTarget) { listOf(
        DailyBoardBucket("متأخر عن الخطة", state.attention, "warning"),
        DailyBoardBucket("يحتاج مراجعة", state.attendance, "info"),
        DailyBoardBucket("تجاوز هدفه", state.overTarget, "success"),
    ) }
    val followUpGroups = remember(state.attention, state.attendance, state.absentLate, state.notHeard) {
        FollowUpRules.group(
            delayed = state.attention,
            quality = state.attendance,
            absence = state.absentLate,
            notHeard = state.notHeard,
        )
    }
    val allFollowUp = remember(followUpGroups) { followUpGroups.flatMap { it.items }.distinctBy { it.studentId } }
    val isOffDay = state.dailyOperation.mode == DailyOperationStateEngine.Mode.OFF_DAY
    val waitingForSession = state.dailyOperation.mode == DailyOperationStateEngine.Mode.NO_SESSION_YET

    // RC81 + single source of truth: presentCount == heardInPresentCount + waitingCount ALWAYS.
    val presentSet = state.presentIds
    val presentCount = if (state.dailyOperation.countDailyMetrics) presentSet.size else 0
    val heardInPresentCount = if (state.dailyOperation.countDailyMetrics) presentSet.intersect(state.heardIds).size else 0
    val waitingCount = (presentCount - heardInPresentCount).coerceAtLeast(0)
    val recitationsPending = state.refreshing && state.heardIds.isEmpty() && presentCount > 0
    val firstName = com.mohammedsamir.halaqati.ui.dashboard.HomeMessages.displayName(p.fullName)
    val homeState = com.mohammedsamir.halaqati.ui.dashboard.HomeMessages.state(state.loaded, isOffDay, waitingForSession, heardInPresentCount, waitingCount)
    val homeMessage = remember(homeState, p.role, state.today, waitingCount, heardInPresentCount, state.absentLate.size) {
        com.mohammedsamir.halaqati.ui.dashboard.HomeMessages.pick(
            role = if (p.role == com.mohammedsamir.halaqati.model.UserRole.TEACHER) "teacher" else "admin",
            state = homeState,
            seed = java.time.LocalDate.now().toEpochDay().toInt(),
            waiting = waitingCount,
            absent = state.absentLate.size,
            heard = heardInPresentCount,
        )
    }
    val homeIcon = when (homeMessage.icon) {
        "play" -> Icons.Default.PlayCircle
        "book" -> Icons.Default.MenuBook
        "check" -> Icons.Default.TaskAlt
        "star" -> Icons.Default.EmojiEvents
        "rest" -> Icons.Default.Weekend
        else -> Icons.Default.Sync
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = "أهلًا، $firstName",
            onRefresh = { orgRefreshKey++; vm.refresh(force = true) },
            pending = sync.pending,
            kicker = if (state.today.isBlank()) "لوحة اليوم · متابعة الحلقة" else "${com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(state.today)} · ${hijriToday()}",
            headerStyle = com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle.Home,
            avatarPath = p.avatarPath.takeIf { it.isNotBlank() && it != "null" },
            avatarName = p.fullName.ifBlank { "؟" },
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                start = HalaqatiUiTokens.ScreenHorizontal,
                end = HalaqatiUiTokens.ScreenHorizontal,
                top = 8.dp,
                bottom = HalaqatiUiTokens.SpaceXl,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                // RC81: the greeting + verse live inside the day card (one card instead of two).
                val phrase = remember(p.role) { com.mohammedsamir.halaqati.ui.dashboard.RolePhrases.forRole(p.role.name, java.time.LocalDate.now().toEpochDay()) }
                val greeting = remember { com.mohammedsamir.halaqati.ui.dashboard.RolePhrases.greeting(java.time.LocalTime.now().hour) }
                com.mohammedsamir.halaqati.ui.components.TodayHeroCard(
                    greeting = if (compactHome) "" else greeting,
                    verse = if (compactHome) "" else phrase.text,
                    verseSource = if (compactHome) "" else phrase.source,
                    photo = null,
                    photoName = "",
                    heard = heardInPresentCount,
                    icon = homeIcon,
                    title = homeMessage.title,
                    subtitle = homeMessage.subtitle,
                    loaded = state.loaded,
                    refreshing = state.refreshing,
                    recitationsPending = recitationsPending,
                    offDay = isOffDay,
                    waitingForSession = waitingForSession,
                    present = presentCount,
                    waiting = waitingCount,
                    onStart = { navigate("session_today") },
                )
            }
            if (p.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN || p.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR) item { OrgSummaryCard(p, navigate, refreshKey = orgRefreshKey) }
            item { com.mohammedsamir.halaqati.ui.components.HomeShortcuts(showPlans = showPlans, navigate = navigate, showAwards = p.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN, role = p.role) }
            if (state.cachedPreview != null && state.loaded && state.refreshing) {
                item { StateNotice("عرض البيانات المحفوظة · يجري تحديث التغييرات", kind = "info") }
            }
            if (!state.loaded) {
                state.cachedPreview?.let { preview -> item { StateNotice("آخر بيانات محفوظة · $preview", kind = "info") } }
                item { LoadingSkeleton(rows = 2) }
            } else {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f)),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.weight(1f)) { MetricCard("حاضر اليوم", animatedCountText(presentCount.toString()), icon = Icons.Default.HowToReg, tileRes = com.mohammedsamir.halaqati.R.drawable.hq_tile_attendance, onClick = { navigate("session_today") }) }
                        Box(Modifier.weight(1f)) { MetricCard("أتمّ التسميع", if (recitationsPending) "—" else animatedCountText(heardInPresentCount.toString()), icon = Icons.Default.TaskAlt, tileRes = com.mohammedsamir.halaqati.R.drawable.hq_tile_check, onClick = { navigate("reports") }) }
                        Box(Modifier.weight(1f)) { MetricCard("بانتظارك", if (recitationsPending) "—" else animatedCountText(waitingCount.toString()), icon = Icons.Default.HourglassTop, tileRes = com.mohammedsamir.halaqati.R.drawable.hq_tile_hourglass, onClick = { navigate("follow_up") }) }
                    }
                }
            }
            if (com.mohammedsamir.halaqati.data.ContestsFeature.enabled && p.role != com.mohammedsamir.halaqati.model.UserRole.ADMIN) {
                item(key = "contests-card") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f)),
                    ) {
                        ContestsHomeCard(navigate)
                    }
                }
            }

            if (com.mohammedsamir.halaqati.ui.navigation.RoleNavigationPolicy.canQuickMemorize(p.role, workKind)) item {
                FilledTonalButton(
                    onClick = { navigate("quick_memorization") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Text("التحفيظ السريع", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }

            if (p.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN || p.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR || p.role == com.mohammedsamir.halaqati.model.UserRole.TEACHER) {
                item { ApprovalsInboxCard(onOpen = { navigate("approvals") }) }
            }
            // RC42: the analytical cards (follow-up and comparison) live on their own page so they keep their state and
            // stop reloading every time the home list scrolls; home shows one entry card.
            if (p.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN || p.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR || p.role == com.mohammedsamir.halaqati.model.UserRole.TEACHER) {
                item {
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .halaqatiEnter()
                            .halaqatiPressable { navigate("insights") },
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            HalaqatiGradientIconMedallion(
                                gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                                ringColor = HalaqatiDesignColors.AntiqueGold,
                                iconVector = Icons.Default.Leaderboard,
                                sizeDp = 40.dp,
                                iconSizeDp = 20.dp,
                            )
                            Column(Modifier.weight(1f)) {
                                Text("المتابعة والمقارنة", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Text("الغياب المتكرر، الطلاب المنقطعون، الخطط المتأخرة، ومقارنة الحلقات", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Default.ChevronLeft, contentDescription = null)
                        }
                    }
                }
            }

            if (sync.blocked > 0) {
                item { StateNotice("هناك ${sync.blocked} عمليات مزامنة تحتاج مراجعة.", "error") }
            }

            state.errors.values.firstOrNull()?.let { message ->
                item { StateNotice("بقيت البيانات السابقة ظاهرة. $message", kind = "warning") }
            }


        item {
            Text("المتابعة اليومية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f)),
            ) {
                if (!state.loaded) {
                    LoadingSkeleton(rows = 1)
                } else if (isOffDay || waitingForSession) {
                    DailyOperationBanner(
                        title = state.dailyOperation.title,
                        subtitle = state.dailyOperation.subtitle,
                        offDay = isOffDay,
                    )
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        dailyBuckets.forEach { bucket ->
                            DailyStatusCard(
                                bucket = bucket,
                                modifier = Modifier.weight(1f),
                                onOpen = { selectedDailyBucket = bucket },
                            )
                        }
                    }
                }
            }
        }
        if (showPlans) item {
            Text("متابعة الخطة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (showPlans && !state.loaded) item { LoadingSkeleton(rows = 1) }
        if (showPlans && state.loaded) item {
            Column(
                modifier = Modifier.animateContentSize(animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f)),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                planBuckets.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { bucket ->
                            DailyStatusCard(
                                bucket = bucket,
                                modifier = Modifier.weight(1f),
                                onOpen = { selectedDailyBucket = bucket },
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("طلاب يحتاجون متابعة", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (allFollowUp.isNotEmpty()) {
                    TextButton(onClick = { navigate("follow_up") }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                        Text("فتح المتابعة", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        followUpGroups.forEach { group ->
            val title = group.title
            val itemsInGroup = group.items
            item { Text(title, style = MaterialTheme.typography.labelLarge, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            items(itemsInGroup.take(if (compactHome) 2 else 4), key = { "follow:$title:${it.studentId}" }) { followItem ->
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .halaqatiPressable { navigate("student:${followItem.studentId}") },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconVector = Icons.Default.PersonSearch,
                            sizeDp = 34.dp,
                            iconSizeDp = 18.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            com.mohammedsamir.halaqati.ui.components.OneLineName(followItem.studentName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(followItem.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Default.ChevronLeft, contentDescription = "فتح الطالب", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        if (allFollowUp.isEmpty() && state.loaded) {
            item { EmptyState("لا توجد تنبيهات متابعة حاليًا") }
        }

        item {
            OutlinedButton(
                onClick = { navigate("rankings") },
                modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) { Text("الإحصائيات والترتيب", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        }
        if (sync.pending > 0) {
            item {
                OutlinedButton(
                    onClick = onSync,
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) { Text("مزامنة ${sync.pending} عملية معلقة", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

        selectedDailyBucket?.let { bucket ->
            ModalBottomSheet(onDismissRequest = { selectedDailyBucket = null }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(bucket.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    if (bucket.items.isEmpty()) {
                        EmptyState("لا توجد عناصر في هذه القائمة")
                    } else {
                        LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(bucket.items, key = { "daily:${bucket.title}:${it.studentId}" }) { item ->
                                ListItem(
                                    headlineContent = { Text(item.studentName, fontWeight = FontWeight.SemiBold) },
                                    supportingContent = { Text(item.reason) },
                                    trailingContent = { Icon(Icons.Default.ChevronLeft, contentDescription = "فتح الطالب") },
                                    modifier = Modifier.clickable {
                                        selectedDailyBucket = null
                                        navigate("student:${item.studentId}")
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}


@Composable
private fun DailyOperationBanner(
    title: String,
    subtitle: String,
    offDay: Boolean,
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (offDay) {
                Text(
                    "لم يسمّع اليوم: 0 · غائب اليوم: 0",
                    style = MaterialTheme.typography.labelLarge,
                    color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"),
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(
                    "لن يُحسب أي طالب كـ«لم يسمّع» أو «غائب» قبل بدء الجلسة.",
                    style = MaterialTheme.typography.labelMedium,
                    color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"),
                )
            }
        }
    }
}


private data class DailyBoardBucket(
    val title: String,
    val items: List<com.mohammedsamir.halaqati.ui.dashboard.DashboardAttentionItem>,
    val kind: String,
)

@Composable
private fun DailyStatusCard(
    bucket: DailyBoardBucket,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val tone = when (bucket.kind) { "danger" -> "danger"; "success" -> "success"; "warning" -> "warning"; else -> "neutral" }
    val (accent, _, _) = com.mohammedsamir.halaqati.ui.components.nourTone(tone)
    val badge = when (bucket.kind) {
        "danger" -> Icons.Default.Warning
        "success" -> Icons.Default.EmojiEvents
        else -> Icons.Default.Info
    }
    val medallionGradient = when (bucket.kind) {
        "danger" -> listOf(MaterialTheme.colorScheme.error, accent)
        "success" -> listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary)
        "warning" -> listOf(HalaqatiDesignColors.Gold, HalaqatiDesignColors.AntiqueGold)
        else -> listOf(MaterialTheme.colorScheme.primary, HalaqatiDesignColors.Hero)
    }
    val countColor = if (bucket.items.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else accent
    com.mohammedsamir.halaqati.ui.components.NourCard(
        modifier = modifier
            .halaqatiEnter()
            .animateContentSize(animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f)),
        onClick = onOpen,
        marker = if (bucket.items.isEmpty()) null else accent,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HalaqatiGradientIconMedallion(
                gradientColors = medallionGradient,
                ringColor = HalaqatiDesignColors.AntiqueGold,
                iconVector = badge,
                sizeDp = 38.dp,
                iconSizeDp = 20.dp,
            )
            if (reducedMotion) {
                Text(
                    animatedCountText(bucket.items.size.toString()),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.ExtraBold,
                    color = countColor,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                AnimatedContent(
                    targetState = bucket.items.size,
                    transitionSpec = {
                        val direction = if (targetState >= initialState) 1 else -1
                        (slideInVertically(tween(220, easing = HalaqatiEmphasizedDecelerate)) { h -> direction * h } +
                            fadeIn(tween(180, easing = HalaqatiEmphasizedDecelerate)))
                            .togetherWith(
                                slideOutVertically(tween(190, easing = HalaqatiEmphasizedDecelerate)) { h -> -direction * h } +
                                    fadeOut(tween(130, easing = HalaqatiEmphasizedDecelerate)),
                            ) using SizeTransform(clip = true)
                    },
                    label = "daily-bucket-count",
                ) { currentCount ->
                    Text(
                        animatedCountText(currentCount.toString()),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = countColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        Text(
            bucket.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        bucket.items.take(2).forEach { item ->
            Text(
                item.studentName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (bucket.items.isEmpty()) {
            Text(
                "لا يوجد",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            "عرض القائمة (${bucket.items.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun hijriToday(): String = runCatching {
    val d = java.time.chrono.HijrahDate.from(java.time.LocalDate.now())
    val months = listOf("محرّم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوّال", "ذو القعدة", "ذو الحجة")
    "${d.get(java.time.temporal.ChronoField.DAY_OF_MONTH)} ${months[d.get(java.time.temporal.ChronoField.MONTH_OF_YEAR) - 1]} ${d.get(java.time.temporal.ChronoField.YEAR)}هـ"
}.getOrDefault("لوحة اليوم")
