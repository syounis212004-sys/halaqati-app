package com.mohammedsamir.halaqati.ui.onboarding

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Debug-only visual studies. No auth, repository, real student data, or Quran rendering.
data class StoryboardPage(val title: String, val subtitle: String, val scene: Int, val labels: List<String> = emptyList())

class OnboardingStoryboardProvider : PreviewParameterProvider<StoryboardPage> {
    override val values = sequenceOf(
        StoryboardPage("مرحبًا بك في حلقاتي", "نحو حلقات قرآنية أكثر تنظيمًا وتميزًا.", 0),
        StoryboardPage("إدارة حلقتك بسهولة", "نظّم العمل اليومي وتابع الطلاب.", 1, listOf("الطلاب", "الحضور", "الجلسات")),
        StoryboardPage("تسميع قرآني تفاعلي", "تعرّف على أدوات التسميع.", 2, listOf("خطأ", "تلقين", "تراجع")),
        StoryboardPage("خطط قرآنية منظمة", "تابع المقررات والإنجاز.", 3, listOf("الحفظ", "السرد", "التثبيت")),
        StoryboardPage("تابع التطور والإنجازات", "اقرأ نتائج الأداء بوضوح.", 4),
        StoryboardPage("منظومة متكاملة للحلقات", "لكل دور مساحة وصلاحيات محددة.", 5, listOf("المحفظ", "المشرف", "ولي الأمر", "مسؤول النظام", "المانح")),
        StoryboardPage("اكتشف حلقاتي من منظورك", "اختر الشرح، وليس صلاحيات الحساب.", 6, listOf("المحفظ", "المشرف", "ولي الأمر", "مسؤول النظام", "المانح")),
        StoryboardPage("المحفظ • إدارة الحلقة", "تابع طلابك وجلساتك.", 1, listOf("الطلاب", "الحضور", "الجلسات")),
        StoryboardPage("المحفظ • التسميع", "تعرّف على العلامات والتقييم.", 2, listOf("خطأ", "تلقين", "تراجع")),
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
}

@Preview(name = "Storyboard light", showBackground = true, widthDp = 360, heightDp = 780)
@Preview(name = "Storyboard dark", showBackground = true, widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun OnboardingStoryboardPreview(@PreviewParameter(OnboardingStoryboardProvider::class) page: StoryboardPage) {
    HalaqatiTheme {
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("حلقاتي", style = MaterialTheme.typography.titleMedium)
                    Text("تخطي", color = colors.primary)
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = colors.primaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(20.dp)) {
                        val ornament = colors.onPrimaryContainer.copy(alpha = .20f)
                        Canvas(Modifier.fillMaxWidth().height(250.dp)) {
                            val radius = size.minDimension * .44f
                            for (ring in 1..3) {
                                val r = radius * ring / 3f
                                for (step in 0 until 8) {
                                    val a = step * PI / 4
                                    val b = (step + 3) * PI / 4
                                    drawLine(ornament, center + Offset((cos(a)*r).toFloat(), (sin(a)*r).toFloat()),
                                        center + Offset((cos(b)*r).toFloat(), (sin(b)*r).toFloat()), 1.dp.toPx())
                                }
                            }
                            drawCircle(ornament, radius, style = Stroke(1.dp.toPx()))
                        }
                        when (page.scene) {
                            0 -> Image(painterResource(R.drawable.launcher_legacy), "شعار حلقاتي", Modifier.size(112.dp))
                            2 -> Surface(shape = RoundedCornerShape(16.dp), color = colors.surface) {
                                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("موضع مصحف معتمد", style = MaterialTheme.typography.titleMedium)
                                    Text("نموذج تخطيطي — بانتظار تحقق العلامات", style = MaterialTheme.typography.bodyMedium)
                                    Text(page.labels.joinToString("  •  "))
                                }
                            }
                            4 -> Surface(shape = RoundedCornerShape(16.dp), color = colors.surface) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("بيانات توضيحية", style = MaterialTheme.typography.labelLarge)
                                    Text("٨٢٪", style = MaterialTheme.typography.headlineLarge)
                                    Row(Modifier.height(100.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                                        listOf(36, 60, 48, 80, 92).forEach { h ->
                                            Box(Modifier.weight(1f).height(h.dp).background(colors.primary, RoundedCornerShape(6.dp)))
                                        }
                                    }
                                }
                            }
                            else -> Surface(shape = RoundedCornerShape(20.dp), color = colors.surface) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    page.labels.forEachIndexed { index, label ->
                                        Surface(shape = RoundedCornerShape(12.dp), color = colors.surfaceVariant) {
                                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                                if (page.scene == 3) Text(listOf("٧٠٪", "٤٠٪", "٨٠٪")[index % 3], color = colors.primary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Text(page.title, style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
                Text(page.subtitle, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(6) { index -> Box(Modifier.size(if (index == page.scene) 20.dp else 8.dp, 8.dp).background(if (index == page.scene) colors.primary else colors.outlineVariant, RoundedCornerShape(8.dp))) }
                }
                Button(onClick = {}, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (page.scene == 0) "اكتشف التطبيق" else "التالي")
                }
                OutlinedButton(onClick = {}, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("تسجيل الدخول") }
                TextButton(onClick = {}, modifier = Modifier.heightIn(min = 48.dp)) { Text("إنشاء حساب") }
            }
        }
    }
}
