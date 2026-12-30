package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens

/**
 * The 4 simplified creation presets for Smart Plans.
 *
 * Uses existing `planType` + `enabledActivities` contracts so `SmartPlanDraft`,
 * `SmartPlanActivityRules.enabledActivities(...)`, and `saveSmartPlan(...)` remain unchanged.
 */
enum class SmartPlanQuickPreset(
    val label: String,
    val subtitle: String,
    val planType: String,
    val enabledActivities: Set<String>,
) {
    HIFZ_ONLY(
        label = "حفظ فقط",
        subtitle = "حفظ جديد",
        planType = "hifz",
        enabledActivities = setOf("hifz"),
    ),
    SARD_ONLY(
        label = "سرد فقط",
        subtitle = "سرد مستمر",
        // Keep planType = "hifz" so non-legacy rows follow current Hifz/Sard contract
        // while SmartPlanActivityRules preserves stored enabled_activities = ["sard"].
        planType = "hifz",
        enabledActivities = setOf("sard"),
    ),
    HIFZ_AND_SARD(
        label = "حفظ وسرد معًا",
        subtitle = "مساران معًا",
        planType = "hifz",
        enabledActivities = setOf("hifz", "sard"),
    ),
    REVIEW_ONLY(
        label = "مراجعة فقط",
        subtitle = "قريبة وبعيدة",
        planType = "review",
        enabledActivities = setOf("review"),
    );

    companion object {
        fun fromState(
            type: String,
            enabledActivities: Set<String>,
        ): SmartPlanQuickPreset = when {
            type == "sard" -> SARD_ONLY
            type == "review" -> REVIEW_ONLY
            "sard" in enabledActivities && "hifz" in enabledActivities -> HIFZ_AND_SARD
            "sard" in enabledActivities -> SARD_ONLY
            "review" in enabledActivities && "hifz" !in enabledActivities && "sard" !in enabledActivities -> REVIEW_ONLY
            else -> HIFZ_ONLY
        }
    }
}

/**
 * Balanced 2x2 preset selector for the simplified Smart Plan creation flow.
 * Matches the app's emerald + gold identity with 48dp+ touch targets and no alpha text/icons.
 */
@Composable
fun SmartPlanPresetsBar(
    selected: SmartPlanQuickPreset,
    onSelect: (SmartPlanQuickPreset) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    title: String = "نوع الخطة السريع",
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmartPlanQuickPreset.entries.chunked(2).forEach { rowPresets ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowPresets.forEach { preset ->
                        val isSelected = selected == preset
                        val isCombined = preset == SmartPlanQuickPreset.HIFZ_AND_SARD
                        val icon: ImageVector = when (preset) {
                            SmartPlanQuickPreset.HIFZ_ONLY -> Icons.Default.MenuBook
                            SmartPlanQuickPreset.SARD_ONLY -> Icons.Default.AutoStories
                            SmartPlanQuickPreset.HIFZ_AND_SARD -> Icons.Default.AutoAwesome
                            SmartPlanQuickPreset.REVIEW_ONLY -> Icons.Default.Replay
                        }
                        SmartPlanPresetCard(
                            label = preset.label,
                            subtitle = preset.subtitle,
                            icon = icon,
                            selected = isSelected,
                            highlightGold = isCombined,
                            enabled = enabled,
                            onClick = { onSelect(preset) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                    if (rowPresets.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartPlanPresetCard(
    label: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    highlightGold: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val targetContainer: Color = when {
        selected && highlightGold -> HalaqatiDesignColors.Hero
        selected -> cs.primary
        highlightGold -> HalaqatiDesignColors.GoldSoft
        else -> cs.surface
    }
    val targetContent: Color = when {
        selected -> cs.onPrimary
        highlightGold -> HalaqatiDesignColors.Gold
        else -> cs.onSurface
    }
    val targetSubtitle: Color = when {
        selected && highlightGold -> HalaqatiDesignColors.GoldSoft
        selected -> cs.primaryContainer
        highlightGold -> HalaqatiDesignColors.Ink
        else -> cs.onSurfaceVariant
    }
    val borderColor: Color = when {
        selected && highlightGold -> HalaqatiDesignColors.AntiqueGold
        selected -> cs.primary
        highlightGold -> HalaqatiDesignColors.AntiqueGold
        else -> cs.outlineVariant
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        label = "smart-plan-preset-container",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        label = "smart-plan-preset-content",
    )

    Surface(
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
        color = containerColor,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = borderColor,
        ),
        modifier = modifier
            .heightIn(min = 84.dp)
            .semantics {
                this.selected = selected
                this.role = Role.RadioButton
            }
            .clickable(
                enabled = enabled,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = targetSubtitle,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Collapsible header row for advanced Smart Plan settings (default closed).
 */
@Composable
fun SmartPlanAdvancedToggleRow(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "خيارات متقدمة",
    subtitle: String = "الأيام، الاستدراك، التقييم، والتنبيهات",
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
        color = if (expanded) cs.primaryContainer else cs.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) cs.primary else cs.outlineVariant,
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = HalaqatiUiTokens.TouchTarget)
            .clickable(onClick = onToggle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                tint = if (expanded) cs.onPrimaryContainer else cs.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (expanded) cs.onPrimaryContainer else cs.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (expanded) cs.onPrimaryContainer else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "إخفاء الخيارات المتقدمة" else "عرض الخيارات المتقدمة",
                tint = if (expanded) cs.onPrimaryContainer else cs.onSurfaceVariant,
            )
        }
    }
}
