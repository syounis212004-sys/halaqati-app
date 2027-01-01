package com.mohammedsamir.halaqati.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.screens.AuthScreen
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.abs

// This wrapper never changes the authentication state or account role.
@Composable
internal fun SignedOutOnboarding(
    error: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String, String) -> Unit,
    onGoogleIdToken: (String, String) -> Unit,
    onGoogleOAuthUrl: () -> String,
    onResetPassword: (String, (String) -> Unit) -> Unit,
) {
    var authMode by rememberSaveable { mutableStateOf(if (error == null) 0 else 1) }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(error) { if (error != null && authMode == 0) authMode = 1 }
    BackHandler(enabled = authMode != 0) { authMode = 0 }
    if (authMode == 0) {
        holder.SaveableStateProvider("onboarding") {
            OnboardingScreen(onLogin = { authMode = 1 }, onRegister = { authMode = 2 })
        }
    } else {
        AuthScreen(
            error = error, onLogin = onLogin, onRegister = onRegister,
            onGoogleIdToken = onGoogleIdToken, onGoogleOAuthUrl = onGoogleOAuthUrl,
            onResetPassword = onResetPassword, initialRegister = authMode == 2,
            onExplore = { authMode = 0 },
        )
    }
}


@Composable
internal fun OnboardingScreen(onLogin: () -> Unit, onRegister: () -> Unit, initialRole: Int = -1, initialPage: Int = 0) {
    var role by rememberSaveable { mutableIntStateOf(initialRole) }
    val pages = remember(role) { pagesForRole(role) }
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, pages.lastIndex), pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val reduced = LocalReducedMotion.current || !foreground
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun go(page: Int) {
        scope.launch {
            val target = page.coerceIn(0, pages.lastIndex)
            if (reduced) pager.scrollToPage(target) else pager.animateScrollToPage(target)
        }
    }
    fun returnTo(page: Int) {
        scope.launch {
            pager.scrollToPage(page)
            role = -1
        }
    }
    // Preserve the verified full-screen demo and scroll restoration path from 2.91.20.
    var demoMode by remember { mutableIntStateOf(0) }
    var guidedRoute by remember { mutableStateOf<GuideRoute?>(null) }
    val tourState = rememberSaveableStateHolder()
    BackHandler(enabled = guidedRoute != null || demoMode != 0 || pager.currentPage > 0) {
        if (guidedRoute != null) guidedRoute = null else if (demoMode != 0) demoMode = 0 else go(pager.currentPage - 1)
    }
    guidedRoute?.let { route ->
        CompositionLocalProvider(LocalReducedMotion provides reduced) {
            GuidedProductTour(route = route, onExit = { guidedRoute = null })
        }
        return
    }
    if (demoMode != 0) {
        key(demoMode) {
            CompositionLocalProvider(LocalReducedMotion provides reduced) {
                DemoMushafContent(tilawah = demoMode == 2, onDismiss = { demoMode = 0 })
            }
        }
        return
    }
    tourState.SaveableStateProvider("tour") {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 960.dp).fillMaxSize().padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    TourHeader(pager.currentPage, pages, role, reduced = reduced, onJump = ::go, onSkip = onLogin)
                    HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), key = { pages[it].title }) { index ->
                        val page = pages[index]
                        val active = foreground && pager.currentPage == index
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val wide = maxWidth >= 680.dp
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                val title: @Composable () -> Unit = {
                                    TourTitle(page, index, role)
                                }
                                val body: @Composable () -> Unit = {
                                    if (index == ROLE_PICKER_PAGE) {
                                        RoleSelection(role, onSelect = { role = it })
                                    } else {
                                        CompositionLocalProvider(LocalReducedMotion provides (reduced || !active)) {
                                            Box(Modifier.fillMaxWidth().graphicsLayer {
                                                if (!reduced) {
                                                    val distance = pager.getOffsetDistanceInPages(index).coerceIn(-1f, 1f)
                                                    val amount = abs(distance)
                                                    translationX = (if (rtl) 1f else -1f) * distance * size.width * .045f
                                                    alpha = 1f - amount * .10f
                                                    scaleX = 1f - amount * .025f
                                                    scaleY = scaleX
                                                }
                                            }) {
                                                Column {
                                                    val route = guideForPage(page, role)
                                                    if (route != null) GuidedEntry(page, route, onOpen = { guidedRoute = route })
                                                    else OnboardingScene(page, active = active, onMushafMode = { demoMode = it })
                                                }
                                            }
                                        }
                                    }
                                }
                                if (wide && index != ROLE_PICKER_PAGE) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(.38f)) { title() }
                                        Column(Modifier.weight(.62f)) { body() }
                                    }
                                } else {
                                    title()
                                    body()
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(10.dp))
                    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    val subtleLinkColor = if (isDark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold
                    val goldColors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.GoldCtaBg,
                        contentColor = HalaqatiDesignColors.GoldCtaInk,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (role >= 0 && pager.currentPage == pages.lastIndex) {
                        Button(
                            onClick = onRegister,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = goldColors,
                        ) {
                            Text("إنشاء حساب", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = onLogin,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text("تسجيل الدخول", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = { returnTo(ROLE_PICKER_PAGE) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = subtleLinkColor),
                            ) {
                                Text("استكشاف دور آخر", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Text("•", color = MaterialTheme.colorScheme.outlineVariant)
                            TextButton(
                                onClick = { returnTo(0) },
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                            ) {
                                Text("إعادة الجولة", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { go(pager.currentPage - 1) },
                                enabled = pager.currentPage > 0,
                                modifier = Modifier.weight(0.38f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text("السابق", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = { go(pager.currentPage + 1) },
                                enabled = pager.currentPage < pages.lastIndex,
                                modifier = Modifier.weight(0.62f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = goldColors,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    if (pager.currentPage == 0) "ابدأ الآن" else "التالي",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = onLogin,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = subtleLinkColor),
                            ) {
                                Text("لديك حساب؟ تسجيل الدخول", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Text("•", color = MaterialTheme.colorScheme.outlineVariant)
                            TextButton(
                                onClick = onRegister,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                            ) {
                                Text("إنشاء حساب", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun TourHeader(
    index: Int,
    pages: List<StoryboardPage>,
    role: Int,
    reduced: Boolean,
    onJump: (Int) -> Unit,
    onSkip: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val counterLabel = "${index + 1} من ${pages.size}"
    val targetProgress = (index + 1f) / pages.size
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = if (reduced) snap() else tween(280),
        label = "tour-progress",
    )
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val skipColor = if (isDark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(painterResource(R.drawable.launcher_legacy), "شعار حلقاتي", Modifier.size(34.dp))
            Text(
                "حلقاتي",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = onSkip,
            modifier = Modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = skipColor),
        ) {
            Text("تخطي", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .semantics { stateDescription = "الصفحة ${counterLabel}" },
            color = HalaqatiDesignColors.GoldCtaBg,
            trackColor = HalaqatiDesignColors.Hero.copy(alpha = 0.25f),
        )
        Box {
            TextButton(
                onClick = { expanded = true },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) {
                Text(
                    text = counterLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                // Previous chapters are directly accessible; future chapters retain the guided order.
                pages.take(index + 1).forEachIndexed { i, page ->
                    DropdownMenuItem(text = { Text(page.title) }, onClick = { expanded = false; onJump(i) })
                }
                if (role >= 0 && index > ROLE_PICKER_PAGE) {
                    DropdownMenuItem(text = { Text("تغيير الدور") }, onClick = { expanded = false; onJump(ROLE_PICKER_PAGE) })
                }
            }
        }
    }
}

@Composable
private fun TourTitle(page: StoryboardPage, index: Int, role: Int) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val kickerColor = if (isDark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when {
                index < ROLE_PICKER_PAGE -> "رحلة اكتشاف حلقاتي"
                index == ROLE_PICKER_PAGE -> "اختر مسارك"
                else -> roles[role.coerceIn(0, roles.lastIndex)]
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = kickerColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            page.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Start,
        )
        Text(
            page.subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

