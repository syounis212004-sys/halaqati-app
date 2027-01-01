package com.mohammedsamir.halaqati.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.components.HalaqatiAnimation
import com.mohammedsamir.halaqati.ui.components.HalaqatiMotion
import com.mohammedsamir.halaqati.ui.components.MetricCard
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion

private val HeroDeep = Color(0xFF0A2920)
private val HeroSubtitle = Color(0xFFE3ECE7)

@Composable
private fun tourChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = HalaqatiDesignColors.Hero,
    selectedLabelColor = Color.White,
    selectedLeadingIconColor = HalaqatiDesignColors.GoldCtaBg,
    containerColor = MaterialTheme.colorScheme.surface,
    labelColor = MaterialTheme.colorScheme.onSurface,
)

@Composable
private fun tourChipBorder(selected: Boolean) = FilterChipDefaults.filterChipBorder(
    enabled = true,
    selected = selected,
    borderColor = MaterialTheme.colorScheme.outlineVariant,
    selectedBorderColor = HalaqatiDesignColors.AntiqueGold,
    borderWidth = 1.dp,
    selectedBorderWidth = 1.5.dp,
)

@Composable
private fun goldAccentText(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) HalaqatiDesignColors.AntiqueGold
    else HalaqatiDesignColors.Gold

// Local scenes use the existing theme and actual presentational components, never repositories.
@Composable
internal fun OnboardingScene(page: StoryboardPage, active: Boolean = true, onMushafMode: (Int) -> Unit = {}) {
    val reduced = LocalReducedMotion.current
    when (page.scene) {
        0, 10 -> WelcomeScene(closing = page.scene == 10, active = active && !reduced)
        1 -> WorkDemo(page)
        2 -> MushafFeatureScene(onMushafMode)
        3 -> PlanDemo(page, active, reduced)
        4 -> ReportDemo(page, active, reduced)
        5 -> EcosystemDemo()
        6 -> RoleSelection(-1, {})
        7 -> EducationDemo()
        8 -> TimelineDemo(page)
        9 -> PlanAndReportDemo(page, active, reduced)
    }
    Spacer(Modifier.height(10.dp))
    Text(
        sceneHint(page),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun sceneHint(page: StoryboardPage): String = when (page.scene) {
    0, 10 -> "الجولة متاحة دون إنترنت، ويمكنك تخطيها أو العودة إليها."
    2 -> "صفحة حقيقية من المصحف المدمج. جميع العلامات في الذاكرة فقط."
    3, 4, 9 -> "القيم والفترات للتوضيح وليست بيانات طلاب حقيقيين."
    5 -> "الأطر قد تكون مستقلة؛ العرض للتوضيح وليس لتحديد صلاحية."
    6 -> "اختيار الشرح لا يغيّر صلاحيات حسابك."
    7 -> "حرّك شريط التقييم؛ لا يُحفظ التقييم خارج هذه الجولة."
    else -> "بيانات تعليمية محلية. لا يتم تنفيذ أي عملية على حساب."
}

@Composable
private fun WelcomeScene(closing: Boolean, active: Boolean) {
    val c = MaterialTheme.colorScheme
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(active) {
        if (active) {
            reveal.snapTo(.9f)
            reveal.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        } else reveal.snapTo(1f)
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 22.dp, bottomEnd = 22.dp),
        color = HalaqatiDesignColors.Hero,
        contentColor = Color.White,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        shadowElevation = 4.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(HalaqatiDesignColors.Hero, HeroDeep)))
                .nourPattern(PatternLevel.Hero, Color.White)
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.fillMaxWidth().height(194.dp), contentAlignment = Alignment.Center) {
                // Existing original local Lottie art, one-shot; no new network assets.
                if (active) HalaqatiMotion(
                    if (closing) HalaqatiAnimation.Milestone else HalaqatiAnimation.Welcome,
                    Modifier.size(192.dp),
                    onBand = true,
                )
                else Canvas(Modifier.size(186.dp)) {
                    drawCircle(
                        HalaqatiDesignColors.AntiqueGold.copy(alpha = .55f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
                    )
                    drawCircle(
                        HalaqatiDesignColors.AntiqueGold.copy(alpha = .28f),
                        radius = size.minDimension * .40f,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = c.surface,
                    border = BorderStroke(1.5.dp, HalaqatiDesignColors.AntiqueGold),
                    shadowElevation = 6.dp,
                    modifier = Modifier.graphicsLayer { scaleX = reveal.value; scaleY = reveal.value },
                ) {
                    Image(
                        painterResource(R.drawable.launcher_legacy),
                        "شعار حلقاتي",
                        Modifier.padding(10.dp).size(92.dp),
                    )
                }
            }
            Text(
                if (closing) "رافق رحلة كل طالب" else "نور المعرفة • أثرٌ يبقى",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                color = Color.White,
            )
            Text(
                if (closing) "ابدأ بحسب دورك وصلاحيات حسابك" else "حلقة منظمة. متابعة واضحة. إنجاز يستحق الاحتفاء.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = HeroSubtitle,
            )
        }
    }
}

@Composable
internal fun PhoneFrame(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = c.surfaceContainerLow,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.55f)),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(HalaqatiDesignColors.Hero)
                    .nourPattern(PatternLevel.Card, Color.White)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Image(painterResource(R.drawable.launcher_legacy), null, Modifier.size(28.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = HalaqatiDesignColors.Hero,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Text(
                        "شرح",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun WorkDemo(page: StoryboardPage) {
    var selected by rememberSaveable(page.title) { mutableIntStateOf(0) }
    var attendance by rememberSaveable(page.title) { mutableStateOf("لم يُسجل") }
    val c = MaterialTheme.colorScheme
    PhoneFrame(if (page.title.contains("المشرف")) "متابعة الحلقات" else "حلقة نموذجية") {
        val label = page.labels[selected.coerceIn(0, page.labels.lastIndex)]
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                MetricCard(
                    if (page.title.contains("المشرف")) "الحلقات" else "الطلاب",
                    if (page.title.contains("المشرف")) "3" else "24",
                )
            }
            Box(Modifier.weight(1f)) { MetricCard("جلسات اليوم", "2") }
        }
        page.labels.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    val isSelected = item == label
                    FilterChip(
                        selected = isSelected,
                        onClick = { selected = page.labels.indexOf(item) },
                        label = { Text(item) },
                        colors = tourChipColors(),
                        border = tourChipBorder(isSelected),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = c.surface,
            border = BorderStroke(1.dp, c.outlineVariant),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.onSurface)
                when (label) {
                    "الحضور" -> {
                        Text("طالب نموذجي • حالة الحضور", color = c.onSurfaceVariant)
                        listOf("حاضر", "غائب", "متأخر").forEach { status ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = attendance == status,
                                    onClick = { attendance = status },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = HalaqatiDesignColors.AntiqueGold,
                                        unselectedColor = c.outline,
                                    ),
                                )
                                Text(status, color = c.onSurface)
                            }
                        }
                    }
                    "الطلاب" -> Text("طالب نموذجي ١ • فئة الحفظ\nطالب نموذجي ٢ • فئة التلاوة", color = c.onSurface)
                    "الجلسات" -> Text("جلسة الحفظ • مقررة\nجلسة التلاوة • متابعة", color = c.onSurface)
                    "البرامج" -> Text("دورة تأهيلية • برنامج مستقل\nمتابعة المشاركين والجلسات", color = c.onSurface)
                    "الحلقات" -> Text("حلقة نموذجية • ٢٤ طالبًا\nحلقة ثانية • ١٨ طالبًا", color = c.onSurface)
                    "المحفظون" -> Text("المحفظ النموذجي • متابعة الأداء ضمن النطاق", color = c.onSurface)
                    else -> Text("عرض ${label} حسب الصلاحيات", color = c.onSurface)
                }
            }
        }
    }
}

@Composable
private fun PlanAndReportDemo(page: StoryboardPage, active: Boolean, reduced: Boolean) {
    var report by rememberSaveable(page.title) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !report,
            onClick = { report = false },
            label = { Text("المقررات") },
            colors = tourChipColors(),
            border = tourChipBorder(!report),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        )
        FilterChip(
            selected = report,
            onClick = { report = true },
            label = { Text("التقارير") },
            colors = tourChipColors(),
            border = tourChipBorder(report),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        )
    }
    Spacer(Modifier.height(10.dp))
    if (reduced) {
        if (report) ReportDemo(page, active, true) else PlanDemo(page, active, true)
    } else {
        AnimatedContent(targetState = report, label = "plan-report") { showReport ->
            if (showReport) ReportDemo(page, active, false) else PlanDemo(page, active, false)
        }
    }
}

@Composable
private fun PlanDemo(page: StoryboardPage, active: Boolean, reduced: Boolean) {
    var day by rememberSaveable(page.title) { mutableIntStateOf(0) }
    val days = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس")
    val c = MaterialTheme.colorScheme
    PhoneFrame("المتابعة الأسبوعية") {
        Text(days[day], style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onSurface)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            days.forEachIndexed { i, label ->
                val isSelected = i == day
                FilterChip(
                    selected = isSelected,
                    onClick = { day = i },
                    label = {
                        Text(
                            (i + 1).toString(),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        )
                    },
                    colors = tourChipColors(),
                    border = tourChipBorder(isSelected),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { stateDescription = label },
                )
            }
        }
        page.labels.forEachIndexed { i, label ->
            val target = ((day * 13 + i * 21 + 43) % 75 + 20) / 100f
            val value by animateFloatAsState(
                target,
                animationSpec = if (reduced || !active) snap() else tween(420),
                label = "plan-$i",
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, fontWeight = FontWeight.Medium, color = c.onSurface)
                Text(
                    "${(target * 100).toInt()}٪",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = goldAccentText(),
                )
            }
            LinearProgressIndicator(
                progress = { value },
                modifier = Modifier.fillMaxWidth().height(9.dp)
                    .semantics { stateDescription = "${label} ${(target * 100).toInt()} بالمئة" },
                color = HalaqatiDesignColors.GoldCtaBg,
                trackColor = HalaqatiDesignColors.Hero.copy(alpha = 0.25f),
            )
        }
        Text(
            "المقررات حسب نوع الحلقة وصلاحيات الحساب",
            style = MaterialTheme.typography.labelMedium,
            color = c.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReportDemo(page: StoryboardPage, active: Boolean, reduced: Boolean) {
    var week by rememberSaveable(page.title) { mutableIntStateOf(0) }
    val values = if (week == 0) listOf(42, 58, 65, 73, 82) else listOf(49, 64, 72, 79, 91)
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(week, active, reduced) {
        if (active && !reduced) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        } else reveal.snapTo(1f)
    }
    val c = MaterialTheme.colorScheme
    val heading = when {
        page.title.contains("المانح") -> "مؤشر الأثر"
        page.title.contains("ولي الأمر") -> "إنجاز الطالب النموذجي"
        page.title.contains("المشرف") -> "متابعة أداء الحلقات"
        else -> "مؤشر الإنجاز"
    }
    PhoneFrame(heading) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = week == 0,
                onClick = { week = 0 },
                label = { Text("الأسبوع الأول") },
                colors = tourChipColors(),
                border = tourChipBorder(week == 0),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
            FilterChip(
                selected = week == 1,
                onClick = { week = 1 },
                label = { Text("الأسبوع الثاني") },
                colors = tourChipColors(),
                border = tourChipBorder(week == 1),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "${values.last()}٪",
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = goldAccentText(),
            )
            Text("مؤشر توضيحي\n↑ تحسّن تدريجي", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Canvas(
            Modifier.fillMaxWidth().height(130.dp)
                .semantics { stateDescription = "تطور خمسة أيام: ${values.joinToString("، ")} بالمئة" },
        ) {
            val step = size.width / values.size
            val base = size.height - 5.dp.toPx()
            for (n in 0..2) {
                val y = base - size.height * n / 3f
                drawLine(c.outlineVariant, Offset(0f, y), Offset(size.width, y))
            }
            val points = values.mapIndexed { i, n ->
                Offset(size.width - step * (i + .5f), base - (base * n / 100f) * reveal.value)
            }
            points.forEachIndexed { i, pt ->
                drawLine(
                    HalaqatiDesignColors.Hero.copy(alpha = .55f),
                    Offset(pt.x, base),
                    pt,
                    strokeWidth = step * .52f,
                    cap = StrokeCap.Round,
                )
                if (i > 0) drawLine(
                    HalaqatiDesignColors.GoldCtaBg,
                    points[i - 1],
                    pt,
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(HalaqatiDesignColors.GoldCtaBg, 4.5.dp.toPx(), pt)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            values.forEach {
                Text(
                    "${it}٪",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = c.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TimelineDemo(page: StoryboardPage) {
    var selected by rememberSaveable(page.title) { mutableIntStateOf(0) }
    val c = MaterialTheme.colorScheme
    PhoneFrame(page.title.substringAfter("• ")) {
        page.labels.forEachIndexed { i, label ->
            val chosen = i == selected
            Surface(
                onClick = { selected = i },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                color = if (chosen) HalaqatiDesignColors.Hero else c.surface,
                contentColor = if (chosen) Color.White else c.onSurface,
                border = BorderStroke(
                    if (chosen) 1.5.dp else 1.dp,
                    if (chosen) HalaqatiDesignColors.AntiqueGold else c.outlineVariant,
                ),
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (chosen) HalaqatiDesignColors.GoldCtaBg else HalaqatiDesignColors.Hero,
                        contentColor = if (chosen) HalaqatiDesignColors.GoldCtaInk else Color.White,
                    ) {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            Text(
                                (i + 1).toString(),
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (chosen) Text("عرض توضيحي للمتابعة المسموح بها", style = MaterialTheme.typography.bodySmall, color = HeroSubtitle)
                    }
                }
            }
        }
    }
}

