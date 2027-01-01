package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.SafetyScoring
import com.mohammedsamir.halaqati.data.TeacherGradingRules
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val TAB_RECITATION = 0
private const val TAB_EXAMS = 1
private const val TAB_TILAWAH = 2

/**
 * Full-width Halaqati-branded dialog allowing each teacher/supervisor/admin to customize
 * their own isolated grading rules (recitation, exams, tilawah/tajweed).
 * Changes affect NEW recitations only and are strictly scoped to `auth.uid()` in Supabase.
 */
@Composable
fun TeacherGradingRulesDialog(
    onDismiss: () -> Unit,
    onSaved: (TeacherGradingRules) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var draft by remember { mutableStateOf(TeacherGradingRules.DEFAULT) }
    var selectedTab by remember { mutableIntStateOf(TAB_RECITATION) }
    var loadingRemote by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(Unit) {
        val local = withContext(Dispatchers.IO) {
            AppGraph.repo.myGradingRules(forceRefresh = false)
        }
        draft = local
        val refreshed = withContext(Dispatchers.IO) {
            AppGraph.repo.myGradingRules(forceRefresh = true)
        }
        draft = refreshed
        loadingRemote = false
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 12.dp, vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            color = cs.surface,
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            shadowElevation = 6.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Compact) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiDesignColors.Gold, HalaqatiDesignColors.AntiqueGold),
                            ringColor = HalaqatiDesignColors.GoldSoft,
                            iconVector = Icons.Default.Rule,
                            sizeDp = 42.dp,
                            iconSizeDp = 22.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "معايير التقييم والأخطاء",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (loadingRemote) "جارٍ التحقق من الإعدادات المحفوظة…" else "قواعد مخصصة لحسابك فقط",
                                style = MaterialTheme.typography.bodySmall,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { if (!saving) onDismiss() },
                            enabled = !saving,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق",
                                tint = Color.White,
                            )
                        }
                    }
                    Image(
                        painter = painterResource(id = R.drawable.hq_divider_gold),
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .padding(horizontal = 24.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.primaryContainer,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "خاصة بك وحدك ومعزولة عن بقية المحفظين والحلقات، وتُطبَّق على التسميعات الجديدة فقط.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = cs.onPrimaryContainer,
                            )
                        }
                    }

                    SegmentedTabs(
                        options = listOf("التسميع", "الاختبارات", "التلاوة"),
                        selected = selectedTab,
                        onSelect = { selectedTab = it },
                    )

                    when (selectedTab) {
                        TAB_RECITATION -> RecitationRulesCard(
                            section = draft.recitation,
                            onChange = { draft = draft.copy(recitation = it) },
                        )
                        TAB_EXAMS -> ExamsRulesCard(
                            section = draft.exams,
                            onChange = { draft = draft.copy(exams = it) },
                        )
                        TAB_TILAWAH -> TilawahRulesCard(
                            section = draft.tilawah,
                            onChange = { draft = draft.copy(tilawah = it) },
                        )
                    }

                    feedback?.let { (message, kind) ->
                        StateNotice(text = message, kind = kind)
                    }
                }

                HorizontalDivider(color = cs.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            saving = true
                            feedback = null
                            val normalized = draft.normalized()
                            draft = normalized
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatchingCancellable { AppGraph.repo.saveMyGradingRules(normalized) }
                                }
                                saving = false
                                result.onSuccess { saved ->
                                    draft = saved
                                    feedback = "تم حفظ معايير التقييم الخاصة بك بنجاح" to "success"
                                    onSaved(saved)
                                }.onFailure { err ->
                                    feedback = (err.message ?: "تعذر حفظ معايير التقييم") to "error"
                                }
                            }
                        },
                        enabled = !saving,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (saving) "جارٍ الحفظ…" else "حفظ المعايير",
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                draft = TeacherGradingRules.DEFAULT
                                feedback = "تمت إعادة القيم الافتراضية. اضغط حفظ المعايير لتثبيتها." to "info"
                            },
                            enabled = !saving,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                tint = HalaqatiDesignColors.Gold,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "إعادة الافتراضي",
                                color = HalaqatiDesignColors.Gold,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        TextButton(
                            onClick = { if (!saving) onDismiss() },
                            enabled = !saving,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = "إلغاء",
                                color = cs.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecitationRulesCard(
    section: TeacherGradingRules.RecitationSection,
    onChange: (TeacherGradingRules.RecitationSection) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sampleSafety = SafetyScoring.calculateWithRules(
        pages = 1.0,
        mistakes = 1,
        prompts = 2,
        rules = section,
    )
    val sampleEval = evaluationLabelAr(
        SafetyScoring.inferredEvaluationWithRules(
            safety = sampleSafety,
            hasContent = true,
            rules = section,
        ),
    )

    GradingSectionCard(
        title = "الحفظ والسرد والتثبيت والمراجعة",
        subtitle = "تحدد الحدود المسموحة لكل صفحة والخصومات ونسب التقييم",
    ) {
        IntRuleStepperRow(
            label = "أخطاء مسموحة بالصفحة",
            value = section.maxMistakesPerPage,
            min = 0,
            max = 15,
            unit = "خطأ",
            onChange = { onChange(section.copy(maxMistakesPerPage = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        IntRuleStepperRow(
            label = "تلقين مسموح بالصفحة",
            value = section.maxPromptsPerPage,
            min = 0,
            max = 30,
            unit = "تلقين",
            onChange = { onChange(section.copy(maxPromptsPerPage = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "خصم الخطأ",
            value = section.mistakePenalty,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(mistakePenalty = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "خصم التلقين",
            value = section.promptPenalty,
            step = 0.5,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(promptPenalty = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "درجة النجاح",
            value = section.passMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(passMark = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "حد جيد جداً",
            value = section.veryGoodMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(veryGoodMark = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "حد ممتاز",
            value = section.excellentMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(excellentMark = it)) },
        )

        Spacer(Modifier.height(4.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = cs.surfaceVariant,
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "معاينة فورية (صفحة واحدة)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary,
                    )
                    Text(
                        text = "عند خطأ واحد وتلقينين",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${formatRuleNumber(sampleSafety)}%",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = cs.primary,
                    )
                    Text(
                        text = sampleEval,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HalaqatiDesignColors.Gold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamsRulesCard(
    section: TeacherGradingRules.ExamsSection,
    onChange: (TeacherGradingRules.ExamsSection) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    GradingSectionCard(
        title = "الاختبارات",
        subtitle = "أوزان الخصم وحدود التقديرات ودرجة الاجتياز في اختباراتك",
    ) {
        DoubleRuleInputRow(
            label = "درجة النجاح",
            value = section.passMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(passMark = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "وزن الخطأ",
            value = section.mistakeWeight,
            step = 0.5,
            min = 0.0,
            max = 50.0,
            unit = "درجة",
            onChange = { onChange(section.copy(mistakeWeight = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "وزن التردد",
            value = section.hesitationWeight,
            step = 0.5,
            min = 0.0,
            max = 50.0,
            unit = "درجة",
            onChange = { onChange(section.copy(hesitationWeight = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "وزن التلقين",
            value = section.promptWeight,
            step = 0.5,
            min = 0.0,
            max = 50.0,
            unit = "درجة",
            onChange = { onChange(section.copy(promptWeight = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "حد جيد",
            value = section.goodMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(goodMark = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "حد جيد جداً",
            value = section.veryGoodMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(veryGoodMark = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "حد ممتاز",
            value = section.excellentMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(excellentMark = it)) },
        )
    }
}

@Composable
private fun TilawahRulesCard(
    section: TeacherGradingRules.TilawahSection,
    onChange: (TeacherGradingRules.TilawahSection) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    GradingSectionCard(
        title = "التلاوة والتجويد",
        subtitle = "قيم الخصم لكل نوع لحن ودرجة النجاح في جلسات التلاوة والتجويد",
    ) {
        DoubleRuleInputRow(
            label = "خصم اللحن الجلي",
            value = section.jaliPenalty,
            step = 0.5,
            min = 0.0,
            max = 50.0,
            unit = "%",
            onChange = { onChange(section.copy(jaliPenalty = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "خصم اللحن الخفي",
            value = section.khafiPenalty,
            step = 0.5,
            min = 0.0,
            max = 50.0,
            unit = "%",
            onChange = { onChange(section.copy(khafiPenalty = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "خصم الغنة والمد",
            value = section.ghunnaMaddPenalty,
            step = 0.5,
            min = 0.0,
            max = 50.0,
            unit = "%",
            onChange = { onChange(section.copy(ghunnaMaddPenalty = it)) },
        )
        HorizontalDivider(color = cs.outlineVariant)
        DoubleRuleInputRow(
            label = "درجة النجاح",
            value = section.passMark,
            step = 1.0,
            min = 0.0,
            max = 100.0,
            unit = "%",
            onChange = { onChange(section.copy(passMark = it)) },
        )
    }
}

@Composable
private fun GradingSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(HalaqatiDesignColors.AntiqueGold),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun IntRuleStepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    unit: String,
    onChange: (Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            Text(
                text = "المدى: $min–$max $unit",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StepperCircleButton(
                icon = Icons.Default.Remove,
                contentDescription = "إنقاص $label",
                enabled = value > min,
                onClick = { onChange((value - 1).coerceIn(min, max)) },
            )
            Text(
                text = "$value",
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = cs.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(38.dp),
            )
            StepperCircleButton(
                icon = Icons.Default.Add,
                contentDescription = "زيادة $label",
                enabled = value < max,
                onClick = { onChange((value + 1).coerceIn(min, max)) },
            )
        }
    }
}

@Composable
private fun DoubleRuleInputRow(
    label: String,
    value: Double,
    step: Double,
    min: Double,
    max: Double,
    unit: String,
    onChange: (Double) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var textValue by remember(value) { mutableStateOf(formatRuleNumber(value)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }
        StepperCircleButton(
            icon = Icons.Default.Remove,
            contentDescription = "إنقاص $label",
            enabled = value > min + 1e-6,
            onClick = {
                val next = (Math.round((value - step) * 10.0) / 10.0).coerceIn(min, max)
                onChange(next)
            },
        )
        OutlinedTextField(
            value = textValue,
            onValueChange = { raw ->
                textValue = raw
                raw.replace('٫', '.').replace(',', '.').toDoubleOrNull()?.let { parsed ->
                    if (!parsed.isNaN() && !parsed.isInfinite()) {
                        onChange(parsed.coerceIn(min, max))
                    }
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                fontFeatureSettings = "tnum",
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.width(74.dp),
        )
        StepperCircleButton(
            icon = Icons.Default.Add,
            contentDescription = "زيادة $label",
            enabled = value < max - 1e-6,
            onClick = {
                val next = (Math.round((value + step) * 10.0) / 10.0).coerceIn(min, max)
                onChange(next)
            },
        )
    }
}

@Composable
private fun StepperCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
    ) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = CircleShape,
            color = if (enabled) cs.primaryContainer else cs.surfaceVariant,
            border = BorderStroke(
                width = 1.dp,
                color = if (enabled) HalaqatiDesignColors.AntiqueGold else cs.outlineVariant,
            ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = if (enabled) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatRuleNumber(value: Double): String =
    if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }

private fun evaluationLabelAr(code: String): String = when (code) {
    "excellent" -> "ممتاز"
    "very_good" -> "جيد جداً"
    "good" -> "جيد"
    "repeat" -> "إعادة"
    else -> "غير مقيّم"
}
