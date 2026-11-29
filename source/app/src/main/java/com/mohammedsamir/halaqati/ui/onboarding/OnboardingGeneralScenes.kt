package com.mohammedsamir.halaqati.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.components.EducationRatingSlider
import com.mohammedsamir.halaqati.ui.components.MetricCard
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion

@Composable
internal fun EcosystemDemo() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val c = MaterialTheme.colorScheme
    val labels = listOf("الجمعية", "المركز", "الحلقة", "البرنامج", "المحفظ", "الطالب", "ولي الأمر")
    val descriptions = listOf(
        "إطار إداري ينظم المراكز والأطر المرتبطة وفق الصلاحية.",
        "يربط الحلقات التابعة له؛ ويمكن أن يبقى مستقلاً.",
        "الحلقة الأساسية للطلاب والجلسات والخطط.",
        "إطار تعليمي أو تأهيلي إضافي؛ قد يضم طلابًا من حلقات مختلفة أو دون حلقة.",
        "يتابع الحلقة الأساسية والبرامج المكلّف بها.",
        "سجل الطالب يرتبط بالأطر المسموح بها دون تكرار بياناته.",
        "يتابع أبناءه المرتبطين بحسابه فقط.",
    )
    PhoneFrame("الهيكل الإداري والتعليمي") {
        Text("اضغط على أي عنصر لاستكشاف علاقته", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
        @Composable fun Node(i: Int, modifier: Modifier = Modifier) {
            val chosen = selected == i
            Surface(onClick = { selected = i }, modifier = modifier.heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp), color = if (chosen) c.primary else c.surfaceContainerHigh,
                contentColor = if (chosen) c.onPrimary else c.onSurface,
                border = BorderStroke(1.dp, if (chosen) c.primary else c.outlineVariant)) {
                Box(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(labels[i], fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
        }
        Node(0, Modifier.fillMaxWidth())
        LinkLine()
        Node(1, Modifier.fillMaxWidth())
        LinkLine(branch = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Node(2, Modifier.weight(1f))
            Node(3, Modifier.weight(1f))
        }
        LinkLine()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Node(4, Modifier.weight(1f))
            Node(5, Modifier.weight(1f))
            Node(6, Modifier.weight(1f))
        }
        Surface(shape = RoundedCornerShape(16.dp), color = c.tertiaryContainer, contentColor = c.onTertiaryContainer) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(labels[selected], fontWeight = FontWeight.ExtraBold)
                Text(descriptions[selected], style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text("الارتباط اختياري بحسب نوع الإطار ونطاق الإدارة.", style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
    }
}

@Composable
private fun LinkLine(branch: Boolean = false) {
    val color = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val x = size.width / 2
        val t = 2.dp.toPx()
        if (branch) {
            drawLine(color, Offset(x, 0f), Offset(x, size.height / 2), t, StrokeCap.Round)
            drawLine(color, Offset(size.width * .25f, size.height / 2), Offset(size.width * .75f, size.height / 2), t, StrokeCap.Round)
            listOf(.25f,.75f).forEach { f -> drawLine(color, Offset(size.width*f, size.height/2), Offset(size.width*f,size.height), t, StrokeCap.Round) }
        } else drawLine(color, Offset(x,0f), Offset(x,size.height), t, StrokeCap.Round)
    }
}

@Composable
internal fun EducationDemo() {
    var score by rememberSaveable { mutableStateOf<Int?>(null) }
    var present by rememberSaveable { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    PhoneFrame("البرنامج التأهيلي • اليوم") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { MetricCard("المشاركون", "18") }
            Box(Modifier.weight(1f)) { MetricCard("الجلسات", "2") }
        }
        Text("جلسة تربوية • نموذج توضيحي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = present, onCheckedChange = { present = it })
            Text(if (present) "تم تسجيل حضور تجريبي" else "تسجيل حضور الطالب النموذجي")
        }
        HorizontalDivider()
        EducationRatingSlider(label = "التقييم العام", score = score, enabled = true, onCommit = { score = it })
        Surface(Modifier.fillMaxWidth(), color = c.secondaryContainer, contentColor = c.onSecondaryContainer, shape = RoundedCornerShape(14.dp)) {
            Text(score?.let { "تقييم محلي: $it من 5" } ?: "حرّك الشريط من ١ إلى ٥ لتجربة التقييم", Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = { score = null; present = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("إعادة التجربة") }
    }
}

@Composable
internal fun MushafFeatureScene(onOpen: (Int) -> Unit) {
    // The verified buttons open the production renderer in an isolated in-memory session.
    PhoneFrame("المصحف والتسميع") {
        val c = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(14.dp), color = c.errorContainer, contentColor = c.onErrorContainer) {
                Column(Modifier.padding(10.dp)) {
                    Text("خطأ", fontWeight = FontWeight.Bold)
                    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                        drawLine(c.error, Offset(0f,size.height/2), Offset(size.width,size.height/2), 3.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(14.dp), color = c.secondaryContainer, contentColor = c.onSecondaryContainer) {
                Column(Modifier.padding(10.dp)) {
                    Text("تلقين", fontWeight = FontWeight.Bold)
                    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                        val blue = if (c.background.red < .5f) androidx.compose.ui.graphics.Color(0xFF64B5F6) else androidx.compose.ui.graphics.Color(0xFF1565C0)
                        drawLine(blue, Offset(0f,size.height/2), Offset(size.width,size.height/2), 3.dp.toPx(), StrokeCap.Round,
                            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())))
                    }
                }
            }
        }
        Text("علامات توضيحية. افتح المصحف لتجربة الرسم على الصفحة المعتمدة.", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        OnboardingMushafDemo(onOpen)
    }
}
