package com.mohammedsamir.halaqati.ui.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Each scene is a local teaching example, not a live account screen.
@Composable
internal fun OnboardingScene(page: StoryboardPage, active: Boolean = true, onMushafMode: (Int) -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = c.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (page.scene == 0) {
                Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
                    val ink = c.onPrimaryContainer.copy(alpha = .28f)
                    Canvas(Modifier.fillMaxSize()) {
                        val radius = size.minDimension * .46f
                        for (ring in 1..3) {
                            val r = radius * ring / 3f
                            for (step in 0 until 8) {
                                val a = step * PI / 4
                                val b = (step + 3) * PI / 4
                                drawLine(ink, center + Offset((cos(a)*r).toFloat(), (sin(a)*r).toFloat()),
                                    center + Offset((cos(b)*r).toFloat(), (sin(b)*r).toFloat()), 1.dp.toPx())
                            }
                        }
                        drawCircle(ink, radius, style = Stroke(1.dp.toPx()))
                    }
                    Surface(shape = RoundedCornerShape(30.dp), color = c.surface) {
                        Image(painterResource(R.drawable.launcher_legacy), "شعار حلقاتي", Modifier.padding(10.dp).size(110.dp))
                    }
                }
                Text(if (page.title.startsWith("مرحبًا")) "رحلة القرآن تبدأ بخطوة" else "ابدأ بثقة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
                Text("حلقات • تسميع • متابعة", color = c.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("تجربة توضيحية • دون تسجيل", color = c.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
                when (page.scene) {
                    2 -> OnboardingMushafDemo(onMushafMode)
                    3 -> PlanDemo(page, active, reduced)
                    4 -> ReportDemo(page, active, reduced)
                    5, 6 -> RolesDemo(page)
                    else -> WorkDemo(page)
                }
            }
        }
    }
    Text(sceneHint(page), modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
}

private fun sceneHint(page: StoryboardPage): String = when {
    page.scene == 0 -> "تستطيع تخطي الجولة أو العودة إليها من شاشة الدخول."
    page.scene == 2 -> "المصحف من الحزمة المعتمدة نفسها. لا تُرسل أي علامة إلى الخادم."
    page.scene == 3 -> "اختر يومًا لعرض مثال مختلف. الأرقام للتوضيح فقط."
    page.scene == 4 -> "بدّل الفترة لرؤية مثال للنتائج، لا بيانات أشخاص حقيقيين."
    page.scene == 5 || page.scene == 6 -> "الشرح لا يمنح صلاحيات؛ اعتماد الحساب يبقى كما هو."
    else -> "اضغط على أحد البنود لاكتشاف طريقة المتابعة."
}

@Composable
private fun WorkDemo(page: StoryboardPage) {
    var selected by rememberSaveable(page.title) { mutableIntStateOf(0) }
    var present by rememberSaveable(page.title) { mutableStateOf(false) }
    val labels = page.labels
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(page.title.substringAfter("• ").takeIf { it != page.title } ?: "حلقة نموذجية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            labels.forEachIndexed { i, label ->
                OutlinedButton(onClick = { selected = i }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { stateDescription = if (selected == i) "محدد" else "غير محدد" }) {
                    Text(label, Modifier.weight(1f))
                    Text(if (selected == i) "✓" else "‹")
                }
            }
            val label = labels.getOrNull(selected).orEmpty()
            val sample = when (label) {
                "الطلاب" -> "٢٤ طالبًا • مثال لقائمة الحلقة"
                "الحضور" -> "تجربة الحضور للطالب النموذجي"
                "الجلسات" -> "جلسة اليوم • تلاوة وحفظ حسب البرنامج"
                "الحلقات" -> "٣ حلقات • متابعة ضمن نطاق الصلاحية"
                "المحفظون" -> "متابعة أداء الكادر المعتمد"
                "الزيارات" -> "زيارة إشرافية • ملاحظات للمتابعة"
                "التقارير" -> "ملخص الإنجاز حسب الحلقة والفترة"
                "المكرّمون" -> "نماذج تكريم معتمدة"
                "الدعم" -> "عرض الدعم والأثر دون دفع أو تحويل"
                else -> "اطلع على تفاصيل $label ضمن صلاحيات دورك"
            }
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(sample, style = MaterialTheme.typography.bodyLarge)
                    if (label == "الحضور") Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = present, onCheckedChange = { present = it })
                        Text(if (present) "حاضر (مثال)" else "تسجيل حضور تجريبي")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanDemo(page: StoryboardPage, active: Boolean, reduced: Boolean) {
    var day by rememberSaveable(page.title) { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("المتابعة الأسبوعية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("أحد", "اثن", "ثلا", "أرب", "خمي").forEachIndexed { i, label ->
                    FilterChip(selected = day == i, onClick = { day = i }, label = { Text(label, maxLines = 1) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                }
            }
            page.labels.forEachIndexed { i, label ->
                val target = ((day * 13 + i * 21 + 43) % 75 + 20) / 100f
                val value by animateFloatAsState(if (active || reduced) target else 0f, animationSpec = if (reduced) snap() else tween(420), label = "plan")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, fontWeight = FontWeight.Medium)
                    Text("${(target * 100).toInt()}٪")
                }
                LinearProgressIndicator(progress = { value }, modifier = Modifier.fillMaxWidth().height(8.dp).semantics { stateDescription = "$label ${(target * 100).toInt()} بالمئة" })
            }
        }
    }
}

@Composable
private fun ReportDemo(page: StoryboardPage, active: Boolean, reduced: Boolean) {
    var week by rememberSaveable(page.title) { mutableIntStateOf(0) }
    val values = if (week == 0) listOf(42, 58, 65, 73, 82) else listOf(49, 64, 72, 79, 91)
    val heading = when {
        page.title.contains("المانح") -> "مؤشر الأثر"
        page.title.contains("ولي الأمر") -> "إنجاز الطالب النموذجي"
        page.title.contains("المشرف") -> "متابعة أداء الحلقات"
        else -> "مؤشر الإنجاز"
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(heading, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(week == 0, { week = 0 }, { Text("الأسبوع الأول") }, modifier = Modifier.heightIn(min = 48.dp))
                FilterChip(week == 1, { week = 1 }, { Text("الأسبوع الثاني") }, modifier = Modifier.heightIn(min = 48.dp))
            }
            Text("${values.last()}٪", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Row(Modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                values.forEachIndexed { i, n ->
                    val v by animateFloatAsState(if (active || reduced) n / 100f else 0f, animationSpec = if (reduced) snap() else tween(420), label = "report")
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$n", style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.fillMaxWidth().height((98 * v).dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).semantics { stateDescription = "اليوم ${i + 1}: $n بالمئة" })
                        Text("${i+1}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Text("بيانات تدريبية فقط", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RolesDemo(page: StoryboardPage) {
    var index by rememberSaveable(page.title) { mutableIntStateOf(0) }
    val details = if (page.title.contains("مسؤول النظام")) listOf("تنظيم المراكز حسب النطاق", "إدارة الحلقات والبرامج", "اعتماد الحسابات وفق الصلاحيات")
        else listOf("متابعة الطلاب والجلسات", "متابعة المحفظين والزيارات", "خطط وتقارير الأبناء فقط", "إدارة الهيكل والاعتمادات", "المكرّمون والدعم والأثر")
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            page.labels.forEachIndexed { i, label ->
                TextButton(onClick = { index = i }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(label, Modifier.weight(1f), fontWeight = if (index == i) FontWeight.Bold else FontWeight.Normal)
                    Text(if (index == i) "✓" else "‹")
                }
                if (index == i) Text(details.getOrElse(i) { "عرض توضيحي" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
        }
    }
}
