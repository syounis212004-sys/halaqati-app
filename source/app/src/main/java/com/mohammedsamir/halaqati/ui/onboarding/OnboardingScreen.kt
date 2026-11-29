package com.mohammedsamir.halaqati.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.screens.AuthScreen
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class StoryboardPage(val title: String, val subtitle: String, val scene: Int, val labels: List<String> = emptyList())

internal val storyboardPages = listOf(
        StoryboardPage("مرحبًا بك في حلقاتي", "نحو حلقات قرآنية أكثر تنظيمًا وتميزًا.", 0),
        StoryboardPage("إدارة حلقتك بسهولة", "نظّم العمل اليومي وتابع الطلاب.", 1, listOf("الطلاب", "الحضور", "الجلسات")),
        StoryboardPage("التسميع والتلاوة والتجويد", "تعرّف على أدوات تقييم التلاوة والتجويد ومتابعة التصحيح.", 2, listOf("التلاوة", "التجويد", "مواضع التصحيح")),
        StoryboardPage("خطط قرآنية منظمة", "تابع المقررات والإنجاز.", 3, listOf("الحفظ", "السرد", "التثبيت")),
        StoryboardPage("تابع التطور والإنجازات", "اقرأ نتائج الأداء بوضوح.", 4),
        StoryboardPage("منظومة متكاملة للحلقات", "لكل دور مساحة وصلاحيات محددة.", 5, listOf("المحفظ", "المشرف", "ولي الأمر", "مسؤول النظام", "المانح")),
        StoryboardPage("اكتشف حلقاتي من منظورك", "اختر الشرح، وليس صلاحيات الحساب.", 6, listOf("المحفظ", "المشرف", "ولي الأمر", "مسؤول النظام", "المانح")),
        StoryboardPage("المحفظ • إدارة الحلقة", "تابع طلابك وجلساتك.", 1, listOf("الطلاب", "الحضور", "الجلسات")),
        StoryboardPage("المحفظ • التلاوة والتجويد", "تعرّف على التقييم ومتابعة مواضع التصحيح.", 2, listOf("العلامات", "التقييم", "التصحيح")),
        StoryboardPage("المحفظ • الخطط والإنجاز", "تابع خطط الحفظ والتقارير والشهادات.", 3, listOf("الحفظ", "السرد", "التثبيت")),
        StoryboardPage("المشرف • متابعة الحلقات", "تابع المحفظين والزيارات.", 1, listOf("الحلقات", "المحفظون", "الزيارات")),
        StoryboardPage("المشرف • التقارير", "تابع الأداء والمقارنة.", 4),
        StoryboardPage("ولي الأمر • خطط أبنائي", "اطلع على خطط أبنائك وتقاريرهم.", 3, listOf("الخطط", "التقارير", "الاختبارات")),
        StoryboardPage("ولي الأمر • الإنجازات", "تابع تطور أبنائك.", 4),
        StoryboardPage("مسؤول النظام • الهيكل", "نظّم الحسابات والهيكل الإداري.", 5, listOf("المراكز", "الحلقات", "الحسابات")),
        StoryboardPage("مسؤول النظام • المتابعة", "تابع الحلقات والتقارير.", 1, listOf("الحلقات", "الطلاب", "التقارير")),
        StoryboardPage("المانح • الدعم", "اطلع على المكرّمين والدعم.", 1, listOf("المكرّمون", "الدعم")),
        StoryboardPage("المانح • أثري", "اطلع على الأثر والإحصاءات.", 4),
        StoryboardPage("ابدأ رحلتك مع حلقاتي", "كل ما تحتاجه لتنظيم حلقات القرآن ومتابعة الإنجاز.", 0)
)


private val roles = listOf("المحفظ", "المشرف", "ولي الأمر", "مسؤول النظام", "المانح")
private val roleDescriptions = listOf("الطلاب والجلسات والتسميع", "متابعة الحلقات والمحفظين", "خطط الأبناء وإنجازاتهم", "الهيكل والحسابات", "الدعم والأثر والإحصاءات")
internal fun pagesForRole(role: Int): List<StoryboardPage> = storyboardPages.take(7) + when (role) {
    0 -> storyboardPages.subList(7, 10) + storyboardPages.last()
    1 -> storyboardPages.subList(10, 12) + storyboardPages.last()
    2 -> storyboardPages.subList(12, 14) + storyboardPages.last()
    3 -> storyboardPages.subList(14, 16) + storyboardPages.last()
    4 -> storyboardPages.subList(16, 18) + storyboardPages.last()
    else -> emptyList()
}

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
    val reduced = LocalReducedMotion.current
    fun go(page: Int) {
        scope.launch {
            val target = page.coerceIn(0, pages.lastIndex)
            if (reduced) pager.scrollToPage(target) else pager.animateScrollToPage(target)
        }
    }
    // The demo is a full-screen route, not a Dialog inside a lazy pager item.
    var demoMode by remember { mutableIntStateOf(0) }
    val tourState = rememberSaveableStateHolder()
    BackHandler(enabled = demoMode != 0 || pager.currentPage > 0) {
        if (demoMode != 0) demoMode = 0 else go(pager.currentPage - 1)
    }
    if (demoMode != 0) {
        key(demoMode) {
            DemoMushafContent(tilawah = demoMode == 2, onDismiss = { demoMode = 0 })
        }
        return
    }
    // Preserve the pager item scroll positions and local exercise state when leaving the demo.
    tourState.SaveableStateProvider("tour") {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(painterResource(R.drawable.launcher_legacy), null, Modifier.size(36.dp))
                        Text("حلقاتي", style = MaterialTheme.typography.titleLarge)
                    }
                    TextButton(onClick = onLogin, modifier = Modifier.heightIn(min = 48.dp)) { Text("تخطي") }
                }
                LinearProgressIndicator(progress = { (pager.currentPage + 1f) / pages.size },
                    modifier = Modifier.fillMaxWidth().semantics { stateDescription = "الصفحة ${pager.currentPage + 1} من ${pages.size}" })
                HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
                    val page = pages[index]
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(if (index < 6) "اكتشف حلقاتي  •  ${index + 1} / 6" else if (index == 6) "اختر مسارك" else roles[role.coerceIn(0, roles.lastIndex)], style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(page.title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(page.subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (index == 6) {
                            roles.forEachIndexed { i, label ->
                                OutlinedButton(onClick = { role = i }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { stateDescription = if (role == i) "محدد" else "غير محدد" }) {
                                    Column(Modifier.weight(1f)) {
                                        Text(label, style = MaterialTheme.typography.titleMedium)
                                        Text(roleDescriptions[i], style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (role == i) Text("محدد")
                                }
                            }
                        } else {
                            OnboardingScene(page, active = pager.currentPage == index, onMushafMode = { demoMode = it })
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (role >= 0 && pager.currentPage == pages.lastIndex) {
                    Button(onClick = onLogin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("تسجيل الدخول") }
                    TextButton(onClick = { scope.launch { pager.scrollToPage(6); role = -1 } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("استكشاف دور آخر") }
                    TextButton(onClick = { scope.launch { pager.scrollToPage(0); role = -1 } }, modifier = Modifier.heightIn(min = 48.dp)) { Text("إعادة مشاهدة الجولة") }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { go(pager.currentPage - 1) }, enabled = pager.currentPage > 0,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("السابق") }
                        Button(onClick = { go(pager.currentPage + 1) }, enabled = pager.currentPage < pages.lastIndex,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(if (pager.currentPage == 0) "اكتشف التطبيق" else "التالي") }
                    }
                    TextButton(onClick = onLogin, modifier = Modifier.heightIn(min = 48.dp)) { Text("تسجيل الدخول") }
                }
                TextButton(onClick = onRegister, modifier = Modifier.heightIn(min = 48.dp)) { Text("إنشاء حساب") }
            }
        }
    }
}

