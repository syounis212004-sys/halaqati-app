@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui

import com.mohammedsamir.halaqati.ui.theme.motionEnter
import com.mohammedsamir.halaqati.ui.theme.motionExit
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mohammedsamir.halaqati.R
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.mohammedsamir.halaqati.data.DeepLinkRules
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.SyncState
import com.mohammedsamir.halaqati.ui.components.SyncBanner
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.navEnter
import com.mohammedsamir.halaqati.ui.components.navExit
import com.mohammedsamir.halaqati.ui.components.navPopEnter
import com.mohammedsamir.halaqati.ui.components.navPopExit
import com.mohammedsamir.halaqati.ui.components.HalaqatiLoader
import com.mohammedsamir.halaqati.ui.components.GoldenBottomBar
import com.mohammedsamir.halaqati.ui.components.GoldenDrawerContent
import com.mohammedsamir.halaqati.ui.components.GoldenShellActions
import com.mohammedsamir.halaqati.ui.components.LocalGoldenShellActions
import com.mohammedsamir.halaqati.ui.components.roleTitle
import com.mohammedsamir.halaqati.ui.navigation.AppDestination
import com.mohammedsamir.halaqati.ui.navigation.RoleNavigationPolicy
import com.mohammedsamir.halaqati.ui.navigation.returnToHome
import com.mohammedsamir.halaqati.ui.screens.*
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HalaqatiApp(
    initialDeepLink: String? = null,
    vm: AppViewModel = viewModel(),
    deepLinkEventId: Long = 0L,
    onDeepLinkConsumed: (Long) -> Unit = {},
) {
    val auth by vm.auth.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val observedProfile by com.mohammedsamir.halaqati.data.AppGraph.repo.observedProfile.collectAsStateWithLifecycle()

    LaunchedEffect(initialDeepLink, deepLinkEventId) {
        vm.handleDeepLink(initialDeepLink)
        if (initialDeepLink?.startsWith(com.mohammedsamir.halaqati.data.SupabaseApi.APP_DEEP_LINK) == true)
            onDeepLinkConsumed(deepLinkEventId)
    }

    // RC27.16: a short welcome after a fresh sign-in (not after every cold start of an already signed-in session).
    var sawSignedOut by remember { mutableStateOf(false) }
    LaunchedEffect(auth) {
        when (auth) {
            is AuthState.SignedOut, is AuthState.Error -> sawSignedOut = true
            is AuthState.Ready -> if (sawSignedOut) {
                sawSignedOut = false
                com.mohammedsamir.halaqati.ui.components.HalaqatiMotionEvents.welcome()
            }
            else -> Unit
        }
    }

    // RC55: no stretch/bounce at the end of a list or sheet. The Android 12 stretch effect made lists and the phases sheet
    // "shake" up and down when the finger reached the top or the bottom.
    CompositionLocalProvider(androidx.compose.foundation.LocalOverscrollFactory provides null) {
    LaunchedEffect(auth) {
        if (auth is AuthState.SignedOut || auth is AuthState.Error) {
            com.mohammedsamir.halaqati.subscription.SubscriptionStore.clearAll()
            com.mohammedsamir.halaqati.data.AccountSnapshotStore.clearAll()
        }
    }
    when (val state = auth) {
        AuthState.Loading -> BrandLoadingScreen()

        AuthState.SignedOut, is AuthState.Error -> com.mohammedsamir.halaqati.ui.onboarding.SignedOutOnboarding(
            error = (state as? AuthState.Error)?.message,
            onLogin = vm::login,
            onRegister = vm::register,
            onGoogleIdToken = vm::loginWithGoogleIdToken,
            onGoogleOAuthUrl = vm::googleOAuthUrl,
            onResetPassword = vm::requestPasswordReset,
        )

        is AuthState.NeedsSetup -> CompleteSignupScreen(state.profile, vm::completeSignup, vm::logout)
        is AuthState.Pending -> PendingApprovalScreen(state.profile, vm::refreshApproval, vm::logout)
        is AuthState.Frozen -> FrozenAccountScreen(state.profile, vm::refreshApproval, vm::logout)
        is AuthState.Recovery -> PasswordRecoveryScreen(
            email = state.email,
            onSubmit = vm::completePasswordRecovery,
            onCancel = vm::cancelPasswordRecovery,
        )
        is AuthState.Ready -> {
            // The profile observer can revoke access before the ViewModel updates AuthState.
            // Remove the operational composition immediately; never erase account Outbox rows.
            val latest = observedProfile?.takeIf { it.id == state.profile.id }
            when {
                latest != null && latest.frozen -> FrozenAccountScreen(latest, vm::refreshApproval, vm::logout)
                latest != null && !com.mohammedsamir.halaqati.data.AccountAccessPolicy.allowsOperational(latest) ->
                    PendingApprovalScreen(latest, vm::refreshApproval, vm::logout)
                else -> androidx.compose.runtime.key(state.profile.id) {
                    val reportCache = remember(state.profile.id, state.profile.role, latest?.role) { ReportReuseCache() }
                    DisposableEffect(reportCache) { onDispose { reportCache.clear() } }
                    CompositionLocalProvider(LocalReportReuseCache provides reportCache) {
                        MainShell(state.profile, sync, vm::sync, vm::logout, initialDeepLink, deepLinkEventId, onDeepLinkConsumed)
                    }
                }
            }
        }
    }
    }
}


@Composable
private fun BrandLoadingScreen() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            enter = motionEnter(fadeIn(tween(320)) + scaleIn(tween(360), initialScale = .96f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Image(
                        painter = painterResource(R.drawable.launcher_legacy),
                        contentDescription = "شعار حلقاتي",
                        modifier = Modifier.padding(8.dp).size(76.dp).clip(RoundedCornerShape(20.dp)),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "حلقاتي",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(8.dp))
                HalaqatiLoader(size = 56.dp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "صُنع بأيدٍ شرقية",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Designed by : Dr. Mohammed Samir Abu Younis",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MainShell(
    profile: Profile,
    sync: SyncState,
    onSync: () -> Unit,
    onLogout: () -> Unit,
    initialDeepLink: String?,
    deepLinkEventId: Long,
    onDeepLinkConsumed: (Long) -> Unit,
) {
    val reducedMotion = com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion.current
    // RC17 role isolation: the guardian and student graphs never contain teacher/staff-only routes.
    val guardianMode = profile.role == com.mohammedsamir.halaqati.model.UserRole.GUARDIAN
    val readOnlyLearnerMode = guardianMode || profile.role == com.mohammedsamir.halaqati.model.UserRole.STUDENT
    val nav = rememberNavController()
    val draftExit = remember(profile.id) { com.mohammedsamir.halaqati.ui.navigation.DraftExitGuard() }
    val staffMode = RoleNavigationPolicy.isStaff(profile.role)
    val shellContext = androidx.compose.ui.platform.LocalContext.current
    val workModeState by com.mohammedsamir.halaqati.data.WorkModeHolder.state.collectAsStateWithLifecycle()
    val workKind = com.mohammedsamir.halaqati.ui.components.rememberWorkKind()
    val bottomTabRoutes = RoleNavigationPolicy.bottom(profile.role, workModeState.mode)
        .filterNot { it == AppDestination.Add || it == AppDestination.More }.map { it.route }.toSet()
    LaunchedEffect(profile.id) {
        com.mohammedsamir.halaqati.data.WorkModeHolder.bindOwner(profile.id)
        com.mohammedsamir.halaqati.ui.navigation.AddActionBus.bindOwner(profile.id)
    }
    val destinations = remember(profile.role) { RoleNavigationPolicy.destinations(profile.role) }
    val destinationRoutes = remember(destinations) { destinations.map { it.route }.toSet() }
    val tabOrder = remember(destinations) { destinations.map { it.route } }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var deepLinkedStudentId by remember(profile.id) { mutableStateOf<String?>(null) }
    var deepLinkedContestId by remember(profile.id) { mutableStateOf<String?>(null) }
    var guardianFocus by remember(profile.id) { mutableStateOf<String?>(null) }
    var supervisorFocus by remember(profile.id) { mutableStateOf<String?>(null) }
    val current = nav.currentBackStackEntryAsState().value?.destination?.route ?: AppDestination.Home.route
    remember(current) { com.mohammedsamir.halaqati.ui.components.HalaqatiEnterClock.screenOpened(); current }

    androidx.compose.runtime.SideEffect { com.mohammedsamir.halaqati.documents.LogoPolicy.builtIn = profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN }

    val safeLogout: () -> Unit = {
        com.mohammedsamir.halaqati.subscription.SubscriptionStore.clearAll()
        com.mohammedsamir.halaqati.data.AccountSnapshotStore.clearAll()
        onLogout()
    }
    var quickAddOpen by remember { mutableStateOf(false) }
    val sessionExpired by com.mohammedsamir.halaqati.data.SessionExpiry.expired.collectAsStateWithLifecycle()
    // A new expiry (false -> true) always shows the prompt again, even if an earlier one was dismissed with «لاحقًا».
    var expiredDismissed by remember(sessionExpired) { mutableStateOf(false) }
    if (sessionExpired && !expiredDismissed) {
        com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog(
            onDismissRequest = { expiredDismissed = true },
            title = { androidx.compose.material3.Text("انتهت جلسة الدخول") },
            text = { androidx.compose.material3.Text("انتهت جلسة الدخول على هذا الجهاز (تظل جلسة الويب تعمل). سجّل الدخول من جديد لعرض أحدث البيانات ومتابعة الرفع. ما لم يُرفع بعد يبقى محفوظًا على جهازك.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = safeLogout) { androidx.compose.material3.Text("تسجيل الدخول") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { expiredDismissed = true }) { androidx.compose.material3.Text("لاحقًا") } },
        )
    }

    fun openStudentRoute(raw: String) {
        if (!staffMode || AppDestination.Students.route !in destinationRoutes) return
        val value = raw.substringAfter("student:")
        val id = value.substringBefore('?').takeIf { it.isNotBlank() } ?: return
        val activity = value.substringAfter("?activityId=", "").takeIf { it.isNotBlank() }
        val route = "student/" + android.net.Uri.encode(id) +
            (activity?.let { "?activityId=" + android.net.Uri.encode(it) } ?: "")
        draftExit.request { nav.navigate(route) { launchSingleTop = true } }
    }

    fun navigateUnchecked(destination: AppDestination) {
        if (!RoleNavigationPolicy.canOpen(profile.role, destination)) return
        if (destination.route in setOf("guardian_profile", "guardian_achievements", "guardian_competition")) guardianFocus = null
        if (destination.route == "halaqas") supervisorFocus = null
        if (destination == AppDestination.Home) {
            quickAddOpen = false
            deepLinkedStudentId = null
            deepLinkedContestId = null
            guardianFocus = null
            supervisorFocus = null
            scope.launch { drawerState.close() }
            nav.returnToHome()
        } else {
            nav.navigate(destination.route) { launchSingleTop = true }
        }
    }

    fun navigateTo(destination: AppDestination) {
        if (!RoleNavigationPolicy.canOpen(profile.role, destination)) return
        if (nav.currentDestination?.route == destination.route) return
        draftExit.request { navigateUnchecked(destination) }
    }

    fun selectTab(destination: AppDestination) {
        if (!RoleNavigationPolicy.canOpen(profile.role, destination) || destination.route !in bottomTabRoutes) return
        if (destination == AppDestination.Home) { navigateTo(destination); return }
        val actualRoute = nav.currentDestination?.route
        if (actualRoute == destination.route || (destination == AppDestination.Sessions && actualRoute == AppDestination.SessionToday.route)) return
        draftExit.request {
            if (destination == AppDestination.GuardianProfile || destination == AppDestination.GuardianAchievements) guardianFocus = null
            if (destination == AppDestination.Halaqas) supervisorFocus = null
            nav.navigate(destination.route) {
                launchSingleTop = true
                popUpTo(AppDestination.Home.route) { saveState = false }
            }
        }
    }

    fun runQuickAction(what: String) {
        quickAddOpen = false
        val target = when (what) {
            "session" -> AppDestination.Sessions
            "today" -> AppDestination.SessionToday
            "student" -> AppDestination.Students
            "announcement" -> AppDestination.Community
            "quick" -> AppDestination.QuickMemorization
            "visit" -> AppDestination.Visits
            "alert" -> AppDestination.Supervision
            else -> return
        }
        if (!staffMode || !RoleNavigationPolicy.canOpen(profile.role, target)) return
        if (what == "quick" && !RoleNavigationPolicy.canQuickMemorize(profile.role, workKind)) return
        draftExit.request {
            if (what in setOf("session", "student", "announcement", "visit", "alert")) {
                com.mohammedsamir.halaqati.ui.navigation.AddActionBus.request(what)
            }
            val route = nav.currentDestination?.route
            if (route != target.route && !(what == "session" && route == AppDestination.SessionToday.route)) {
                navigateUnchecked(target)
            }
        }
    }

    fun drawerNavigate(destination: AppDestination) {
        if (destination != AppDestination.Home) scope.launch { drawerState.close() }
        if (destination.route in bottomTabRoutes) selectTab(destination) else navigateTo(destination)
    }

    // RC60: tapping a chat push (deep_link = "chat:<thread id>") opens that conversation straight away.
    var chatDeepLinkId by remember { mutableStateOf<String?>(null) }
    // the contribution reminder is local: tell it who is signed in (its text depends on the role) and make sure the next one is scheduled
    val reminderContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(profile.role) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.mohammedsamir.halaqati.reminders.ReminderPrefs.setRole(reminderContext, profile.role.name)
            com.mohammedsamir.halaqati.reminders.ReminderScheduler.apply(reminderContext)
        }
    }
    LaunchedEffect(profile.id) {
        // The system owner sits above every association, so his role label reads "مسؤول النظام" everywhere.
        com.mohammedsamir.halaqati.ui.components.PlatformOwnerState.isOwner = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.mohammedsamir.halaqati.data.AppGraph.repo.table("profiles", "select=id,is_platform_owner&id=eq.${profile.id}&limit=1").sRows().firstOrNull()?.optBoolean("is_platform_owner", false) }.getOrNull() == true
        }
    }
    fun openDeepLink(raw: String): Boolean {
        val chatId = raw.trim().takeIf { it.startsWith("chat:") }?.substringAfter("chat:")?.let {
            runCatching { java.util.UUID.fromString(it).toString() }.getOrNull()
        }
        if (chatId != null && profile.role in setOf(com.mohammedsamir.halaqati.model.UserRole.ADMIN, com.mohammedsamir.halaqati.model.UserRole.OBSERVER)) {
            chatDeepLinkId = chatId
            return true
        }
        val parsed = DeepLinkRules.navigation(raw) ?: return false
        val studentId = parsed.studentId
        if (studentId != null) {
            if (staffMode && AppDestination.Students.route in destinationRoutes) {
                draftExit.request { nav.navigate("student/$studentId") { launchSingleTop = true } }
                return true
            }
            if (guardianMode && AppDestination.GuardianProfile.route in destinationRoutes) {
                draftExit.request {
                    navigateUnchecked(AppDestination.GuardianProfile)
                    guardianFocus = studentId
                }
                return true
            }
            return false
        }
        val dest = AppDestination.fromRoute(parsed.route)?.takeIf { it.route in destinationRoutes } ?: return false
        draftExit.request {
            if (nav.currentDestination?.route != dest.route) navigateUnchecked(dest)
            if (dest.route == "contests") deepLinkedContestId = parsed.contestId
        }
        return true
    }
    LaunchedEffect(initialDeepLink, deepLinkEventId, profile.id) {
        val raw = initialDeepLink ?: return@LaunchedEffect
        if (raw.startsWith(com.mohammedsamir.halaqati.data.SupabaseApi.APP_DEEP_LINK)) return@LaunchedEffect
        if (!openDeepLink(raw)) android.widget.Toast.makeText(shellContext, "الرابط غير متاح لهذا الحساب", android.widget.Toast.LENGTH_SHORT).show()
        onDeepLinkConsumed(deepLinkEventId)
    }
    chatDeepLinkId?.let { id ->
        com.mohammedsamir.halaqati.ui.screens.ChatSheet(id, if (profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN) "محادثة مع مانح" else "محادثة مع المدير") { chatDeepLinkId = null }
    }

    // RC27.10: work mode (halaqa / program) follows the halaqat the person can reach and the scope-bar choice.
    val modeScopes by com.mohammedsamir.halaqati.data.AppGraph.halaqaScope.selected.collectAsStateWithLifecycle()
    val modeEpoch by com.mohammedsamir.halaqati.data.AppGraph.connectivity.syncEpoch.collectAsStateWithLifecycle()
    LaunchedEffect(profile.id, profile.role, modeScopes, modeEpoch) {
        if (!staffMode) return@LaunchedEffect
        val (typesAndNames, activeIds) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val arr = com.mohammedsamir.halaqati.data.AppGraph.repo.table("halaqas", "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200")
            val rows = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            (rows.associate { it.optString("id") to it.optString("halaqa_type", "regular") } to rows.associate { it.optString("id") to it.optString("name", "حلقة") }) to rows.filter { it.optBoolean("active", true) }.map { it.optString("id") }
        }
        val userId = com.mohammedsamir.halaqati.data.AppGraph.store.load()?.userId
        val sel = com.mohammedsamir.halaqati.ui.scope.HalaqaScopeRules.resolve(
            profile.role.name.lowercase(), activeIds, com.mohammedsamir.halaqati.data.AppGraph.halaqaScope.savedFor(userId),
        ).selectedId
        com.mohammedsamir.halaqati.data.WorkModeHolder.updateForOwner(profile.id, typesAndNames.first, activeIds, sel, typesAndNames.second)
    }

    // RC27.10: warm the heavy reads in the background (after login and after every sync) so Plans / Sessions / Students
    // open instantly from memory instead of computing on first tap. Timings go to the diagnostics log.
    val warmEpoch by com.mohammedsamir.halaqati.data.AppGraph.connectivity.syncEpoch.collectAsStateWithLifecycle()
    LaunchedEffect(profile.id, profile.role, warmEpoch) {
        if (!staffMode) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val repo = com.mohammedsamir.halaqati.data.AppGraph.repo
            val today = java.time.LocalDate.now()
            // The staff home ViewModel already computes plans. Avoid competing startup reads.
            val dashboardOwnsPlans = current == AppDestination.Home.route &&
                profile.role in setOf(com.mohammedsamir.halaqati.model.UserRole.ADMIN, com.mohammedsamir.halaqati.model.UserRole.TEACHER)
            if (!dashboardOwnsPlans) {
                com.mohammedsamir.halaqati.data.PerfLog.time("warm.planSnapshots") { runCatchingCancellable { repo.planSnapshots(today) } }
            }
            com.mohammedsamir.halaqati.data.PerfLog.time("warm.monthSummary") {
                runCatching { repo.reportSummary(today.withDayOfMonth(1).toString(), today.toString(), "all", "all", "all") }
            }
        }
    }

    val subscriptionEnabled = com.mohammedsamir.halaqati.subscription.SubscriptionV2Feature.ENABLED &&
        profile.role != com.mohammedsamir.halaqati.model.UserRole.OBSERVER
    val subStatusMap by com.mohammedsamir.halaqati.subscription.SubscriptionStore.statusFlow.collectAsStateWithLifecycle()
    val subscriptionStatus = if (subscriptionEnabled) subStatusMap[profile.id] else null
    var subscriptionIsOwner by remember(profile.id) { mutableStateOf(false) }
    LaunchedEffect(profile.id, sync.online, subscriptionEnabled) {
        if (!subscriptionEnabled) {
            subscriptionIsOwner = false
            return@LaunchedEffect
        }
        val expectedOwner = profile.id
        if (!sync.online) return@LaunchedEffect
        val loadedStatus = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatchingCancellable {
                com.mohammedsamir.halaqati.subscription.SubscriptionApi.status()
            }.getOrNull()
        }
        if (loadedStatus != null && com.mohammedsamir.halaqati.data.AppGraph.store.load()?.userId == expectedOwner) {
            com.mohammedsamir.halaqati.subscription.SubscriptionStore.putStatus(expectedOwner, loadedStatus)
        }
        if (profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN) {
            val ownerFlag = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatchingCancellable {
                    com.mohammedsamir.halaqati.subscription.SubscriptionApi.isOwner()
                }.getOrNull()
            }
            if (ownerFlag != null && com.mohammedsamir.halaqati.data.AppGraph.store.load()?.userId == expectedOwner) {
                subscriptionIsOwner = ownerFlag
            }
        }
    }
    val openSubscription: (() -> Unit)? = if (subscriptionEnabled) {
        {
            val target = if (profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN && subscriptionIsOwner) {
                AppDestination.SubscriptionAdmin
            } else {
                AppDestination.Subscription
            }
            navigateTo(target)
        }
    } else null

    CompositionLocalProvider(
        com.mohammedsamir.halaqati.ui.navigation.LocalDraftExitGuard provides draftExit,
        LocalGoldenShellActions provides GoldenShellActions(
            roleLabel = roleTitle(profile.role),
            online = sync.online,
            pending = sync.pending,
            openDrawer = { scope.launch { drawerState.open() } },
            openNotifications = { navigateTo(AppDestination.Notifications) },
            openSyncCenter = { navigateTo(AppDestination.SyncCenter) },
            subscriptionState = if (subscriptionEnabled) subscriptionStatus?.state else null,
            subscriptionDaysRemaining = if (subscriptionEnabled) subscriptionStatus?.daysRemaining else null,
            onOpenSubscription = openSubscription,
        ),
    ) {
    if (quickAddOpen && staffMode) {
        com.mohammedsamir.halaqati.ui.components.QuickAddSheet(
            showQuickMemorization = RoleNavigationPolicy.canQuickMemorize(profile.role, workKind),
            supervisor = profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR,
            onDismiss = { quickAddOpen = false },
            onPick = ::runQuickAction,
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            // RC27.29: the menu is a full-screen page (width and height); the content adds the system-bar insets itself.
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                shape = androidx.compose.ui.graphics.RectangleShape,
            ) {
                GoldenDrawerContent(
                    profile = profile,
                    currentRoute = current,
                    onNavigate = ::drawerNavigate,
                    onClose = { scope.launch { drawerState.close() } },
                    onLogout = safeLogout,
                )
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                GoldenBottomBar(
                    role = profile.role,
                    currentRoute = current,
                    drawerOpen = drawerState.isOpen,
                    onNavigate = ::selectTab,
                    onMore = { scope.launch { drawerState.open() } },
                    onAdd = { if (staffMode) quickAddOpen = true },
                    mode = workModeState.mode,
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                SyncBanner(
                    online = sync.online,
                    pending = sync.pending,
                    blocked = sync.blocked,
                    error = sync.error,
                    onSync = onSync,
                    onDetails = { navigateTo(AppDestination.SyncCenter) },
                    stalePendingMinutes = sync.stalePendingMinutes,
                    showOfflineBar = false,
                )
                SubscriptionBanner(profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN || profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR, sync.online)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                // RC28: keep operational pages quiet; decorative art stays in splash/certificates.

                NavHost(
                    navController = nav,
                    startDestination = AppDestination.Home.route,
                    // RC98: on tablets the page is a centred 720dp column instead of cards stretched to both edges.
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    enterTransition = { navEnter(tabOrder, reducedMotion) },
                    exitTransition = { navExit(tabOrder, reducedMotion) },
                    popEnterTransition = { navPopEnter(reducedMotion) },
                    popExitTransition = { navPopExit(reducedMotion) },
                ) {
                    destinations.forEach { destination ->
                        composable(destination.route) {
                            FeatureRouter(
                                destination,
                                profile,
                                sync,
                                onSync,
                                { raw ->
                                    when {
                                        raw.startsWith("deep_link:") -> {
                                            if (!openDeepLink(raw.substringAfter("deep_link:"))) android.widget.Toast.makeText(shellContext, "الرابط غير متاح لهذا الحساب", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                        raw.startsWith("student:") -> {
                                            openStudentRoute(raw)
                                        }
                                        raw == "follow_up" -> {
                                            if (staffMode && AppDestination.Students.route in destinationRoutes) draftExit.request { nav.navigate("follow_up") { launchSingleTop = true } }
                                        }
                                        guardianMode && raw.substringBefore(':') in setOf("guardian_profile", "guardian_achievements", "guardian_competition") && ':' in raw -> {
                                            AppDestination.fromRoute(raw.substringBefore(':'))?.takeIf { it.route in destinationRoutes }?.let {
                                                navigateTo(it)
                                                guardianFocus = raw.substringAfter(':').takeIf(String::isNotBlank)
                                            }
                                        }
                                        profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR && raw.startsWith("halaqas:") -> {
                                            AppDestination.fromRoute("halaqas")?.takeIf { it.route in destinationRoutes }?.let {
                                                navigateTo(it)
                                                supervisorFocus = raw.substringAfter(':').takeIf(String::isNotBlank)
                                            }
                                        }
                                        raw.startsWith("students:") -> {
                                            deepLinkedStudentId = raw.substringAfter("students:").takeIf { it.isNotBlank() }
                                            AppDestination.Students.takeIf { it.route in destinationRoutes }?.let(::navigateTo)
                                        }
                                        else -> AppDestination.fromRoute(raw)?.takeIf { it.route in destinationRoutes }?.let(::navigateTo)
                                    }
                                },
                                safeLogout,
                                if (guardianMode) guardianFocus else if (destination.route == "halaqas") supervisorFocus else deepLinkedStudentId,
                                { deepLinkedStudentId = null },
                                initialContestId = deepLinkedContestId,
                                onContestFocusConsumed = { deepLinkedContestId = null },
                            )
                        }
                    }
                    if (staffMode && AppDestination.Students.route in destinationRoutes) composable("follow_up") {
                        StudentFollowUpScreen(
                            profile = profile,
                            sync = sync,
                            onBack = { nav.popBackStack() },
                            navigate = { raw ->
                                if (raw.startsWith("student:")) {
                                    openStudentRoute(raw)
                                }
                            },
                        )
                    }
                    if (staffMode && AppDestination.Students.route in destinationRoutes) composable(
                        route = "student/{studentId}?activityId={activityId}",
                        arguments = listOf(navArgument("studentId") { type = NavType.StringType },
                            navArgument("activityId") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    ) { entry ->
                        StudentProfileScreen(
                            studentId = entry.arguments?.getString("studentId").orEmpty(),
                            initialActivityId = entry.arguments?.getString("activityId"),
                            pending = sync.pending,
                            onBack = { nav.popBackStack() },
                            navigate = { raw ->
                                if (raw.startsWith("students:")) {
                                    deepLinkedStudentId = raw.substringAfter("students:").takeIf { it.isNotBlank() }
                                    AppDestination.Students.takeIf { it.route in destinationRoutes }?.let(::navigateTo)
                                } else {
                                    AppDestination.fromRoute(raw)?.takeIf { it.route in destinationRoutes }?.let(::navigateTo)
                                }
                            },
                        )
                    }
                }
                }
            }
        }
    }
    com.mohammedsamir.halaqati.ui.navigation.DraftExitDialog(draftExit)
    androidx.activity.compose.BackHandler(enabled = draftExit.hasDraft && !drawerState.isOpen) {
        draftExit.request { nav.popBackStack() }
    }
    }
}

@Composable
private fun FeatureRouter(destination:AppDestination,profile:Profile,sync:SyncState,onSync:()->Unit,navigate:(String)->Unit,onLogout:()->Unit,deepLinkedStudentId:String?,onStudentFocusConsumed:()->Unit,initialContestId:String?=null,onContestFocusConsumed:()->Unit={}){
    when(destination.route){
        "home"->if (profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR) SupervisorHomeScreen(profile,sync.pending,onSync,navigate) else if (profile.role == com.mohammedsamir.halaqati.model.UserRole.OBSERVER) com.mohammedsamir.halaqati.ui.screens.DonorHomeScreen(profile,sync.pending,onSync,navigate) else if (profile.role == com.mohammedsamir.halaqati.model.UserRole.GUARDIAN) com.mohammedsamir.halaqati.ui.guardian.GuardianHomeScreen(navigate, vm = androidx.lifecycle.viewmodel.compose.viewModel(key = "guardian:${profile.id}")) else if (profile.role == com.mohammedsamir.halaqati.model.UserRole.STUDENT) StudentHomeScreen(profile,sync.pending,onSync,navigate) else if (RoleNavigationPolicy.isStaff(profile.role)) DashboardScreen(profile,sync,navigate,onSync) else EmptyState("لا توجد واجهة تشغيلية معتمدة لهذا الدور")
        "observer_requests"->ObserverRequestsAdminScreen(profile)
        "contests"->com.mohammedsamir.halaqati.ui.screens.ContestsScreen(profile,sync.pending,onSync,initialContestId,onContestFocusConsumed)
        "contribute"->com.mohammedsamir.halaqati.ui.screens.ContributeScreen(profile,sync.pending,onSync,navigate)
        "students"->StudentsScreen(sync.pending,onSync,initialStudentId=deepLinkedStudentId,onInitialStudentConsumed=onStudentFocusConsumed,openStudentProfile={ navigate("student:$it") },role=profile.role.name.lowercase(),openScopedStudentProfile={ id, activity -> navigate("student:$id" + (activity?.let { "?activityId=$it" } ?: "")) })
        "sessions"->if (profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR) SupervisorSessionsScreen(profile,sync.pending,onSync) else SessionsScreen(sync.pending,onSync,role=profile.role.name.lowercase(),onOpenSyncCenter={ navigate("sync_center") },openStudentProfile={ navigate("student:$it") })
        "session_today"->SessionsScreen(sync.pending,onSync,openTodayOnLaunch=true,role=profile.role.name.lowercase(),onOpenSyncCenter={ navigate("sync_center") },openStudentProfile={ navigate("student:$it") })
        "quick_memorization"->QuickMemorizationScreen(sync.pending,onSync)
        "plans"->PlansScreen(profile,sync.pending,onSync)
        "reports"->ReportsScreen(profile,sync.pending,onSync)
        "org"->com.mohammedsamir.halaqati.ui.screens.OrgScreen(profile,sync.pending,onSync,navigate)
        "team"->com.mohammedsamir.halaqati.ui.screens.TeamScreen(profile,sync.pending,onSync,navigate)
        "exams"->com.mohammedsamir.halaqati.ui.screens.ExamsScreen(profile,sync.pending,onSync,navigate)
        "certificates"->CertificatesScreen(profile,sync.pending,onSync)
        "notifications"->NotificationsNativeScreen(profile,sync.pending,onSync,onOpenDeepLink={ navigate("deep_link:$it") })
        "halaqas"->if (profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR) SupervisorHalaqasScreen(profile,sync.pending,onSync,navigate,initialHalaqaId=deepLinkedStudentId) else HalaqasManagementScreen(profile,sync.pending,onSync)
        "community"->CommunityNativeScreen(profile,sync.pending,onSync)
        "rankings"->RankingsScreen(profile,sync.pending,onSync)
        "guardian_competition"->GuardianCompetitionNativeScreen(profile,sync.pending,onSync,initialStudentId=deepLinkedStudentId)
        "guardian_achievements"->GuardianAchievementsNativeScreen(profile,sync.pending,onSync,initialStudentId=deepLinkedStudentId)
        "importexport"->ImportExportScreen(profile,sync.pending,onSync)
        "sync_center"->SyncCenterScreen(sync,onSync, onOpenSessions = if (RoleNavigationPolicy.canOpen(profile.role, AppDestination.Sessions)) ({ navigate("sessions") }) else null)
        "supervision"->StaffMonitorScreen(profile,sync.pending,onSync,navigate)
        "visits"->SupervisorVisitsScreen(profile,sync.pending,onSync)
        "users"->AccountsAndApprovalsScreen(profile,sync.pending,onSync)
        "approvals"->if (profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN) AccountsAndApprovalsScreen(profile,sync.pending,onSync) else ApprovalsScreen(profile)
        "mushaf"->com.mohammedsamir.halaqati.ui.screens.MushafHomeScreen(
            studentMode = profile.role == com.mohammedsamir.halaqati.model.UserRole.STUDENT,
            studentId = deepLinkedStudentId,
        )
        "quran"->com.mohammedsamir.halaqati.ui.screens.MushafHomeScreen(
            initialTab = 1,
            studentMode = profile.role == com.mohammedsamir.halaqati.model.UserRole.STUDENT,
            studentId = deepLinkedStudentId,
        )
        "awards"->if (profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN) {
            AwardPortal(profile,sync.pending,onSync) { back -> AwardsScreen(profile,sync.pending,onSync,navigate,onBack = back) }
        } else AwardsV2Screen(profile,sync.pending,onSync)
        "donor_awards"->AwardPortal(profile,sync.pending,onSync) { back -> DonorAwardsPage(profile,sync.pending,onSync,onBack = back) }
        "donor_support"->com.mohammedsamir.halaqati.ui.screens.DonorSupportPage(profile,sync.pending,onSync)
        "donor_impact"->com.mohammedsamir.halaqati.ui.screens.DonorImpactPage(profile,sync.pending,onSync)
        "donor_stats"->com.mohammedsamir.halaqati.ui.screens.ObserverScreen(profile,sync.pending,onSync)
        "support"->com.mohammedsamir.halaqati.ui.screens.SupportAdminScreen(profile,sync.pending,onSync)
        "donor_chats"->com.mohammedsamir.halaqati.ui.screens.DonorChatsScreen(profile,sync.pending,onSync)
        "insights"->if (profile.role == com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR) SupervisorInsightsScreen(profile,sync.pending,onSync,navigate) else com.mohammedsamir.halaqati.ui.screens.InsightsScreen(profile,sync.pending,onSync,navigate)
        "guardian_profile"->GuardianProfileNativeScreen(profile,sync.online,sync.pending,onSync,initialStudentId=deepLinkedStudentId)
        "subscription"->com.mohammedsamir.halaqati.ui.screens.subscription.SubscriptionRoute(
            profile = profile,
            online = sync.online,
            onBack = { navigate(AppDestination.Home.route) },
            onOpenAdmin = if (profile.role == com.mohammedsamir.halaqati.model.UserRole.ADMIN) ({ navigate(AppDestination.SubscriptionAdmin.route) }) else null,
        )
        "subscription_admin"->com.mohammedsamir.halaqati.ui.screens.subscription.SubscriptionAdminRoute(
            profile = profile,
            online = sync.online,
            onBack = { navigate(AppDestination.Home.route) },
        )
        "settings"->SettingsScreen(profile,onLogout)
        else->UnknownRouteScreen(destination.route){navigate(AppDestination.Home.route)}
    }
}

@Composable
private fun UnknownRouteScreen(route: String, onHome: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("صفحة غير متاحة") })
        EmptyState(
            text = "تعذر فتح المسار: $route",
            actionLabel = "العودة للرئيسية",
            onAction = onHome,
            animated = false,
        )
    }
}


fun iconFor(key: String) = when (key) {
    "home" -> Icons.Default.Home
    "notifications" -> Icons.Default.Notifications
    "group" -> Icons.Default.Groups
    "forum" -> Icons.Default.Forum
    "event" -> Icons.Default.Event
    "person" -> Icons.Default.Person
    "timeline" -> Icons.Default.Timeline
    "award" -> Icons.Default.EmojiEvents
    "report" -> Icons.Default.Assessment
    "book" -> Icons.Default.MenuBook
    "leaderboard" -> Icons.Default.Leaderboard
    "competition" -> Icons.Default.BarChart
    "importexport" -> Icons.Default.ImportExport
    "sync" -> Icons.Default.Sync
    "supervisor" -> Icons.Default.SupervisorAccount
    "users" -> Icons.Default.ManageAccounts
    "profile" -> Icons.Default.AccountCircle
    "settings" -> Icons.Default.Settings
    "sessions" -> Icons.Default.Event
    "students" -> Icons.Default.Groups
    "plans" -> Icons.Default.Timeline
    "reports" -> Icons.Default.Assessment
    "more" -> Icons.Default.MoreHoriz
    else -> Icons.Default.Apps
}
