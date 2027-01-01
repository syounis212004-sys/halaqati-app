package com.mohammedsamir.halaqati.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.scope.HalaqaOverviewRow
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens

/**
 * RC25: the current halaqa is always visible on the screens that depend on it.
 * It is a context switch (it swaps the data set), not a filter that narrows the current one.
 * Hidden for people who only ever see one halaqa (a teacher), so their screens stay clean.
 */
@Composable
fun HalaqaScopeBar(
    halaqas: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    allowAll: Boolean = true,
    allLabel: String = "كل الحلقات",
) {
    var open by remember { mutableStateOf(false) }
    val name = halaqas.firstOrNull { it.first == selectedId }?.second ?: allLabel
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget).clickable { open = true },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(20.dp))
            Text("الحلقة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("تغيير", style = MaterialTheme.typography.labelMedium, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
    }
    if (open) {
        HalaqatiLazySelectSheet(
            title = "اختر الحلقة",
            selectedKey = selectedId.orEmpty(),
            options = halaqas,
            searchable = halaqas.size > 8,
            allowEmpty = allowAll,
            emptyKey = "",
            emptyOptionLabel = allLabel,
            onDismiss = { open = false },
            onSelected = { key ->
                open = false
                onSelect(key.takeIf { it.isNotBlank() })
            },
        )
    }
}

/** Collapsible month header used by sessions, plans and reports so they all look and behave the same. */
@Composable
fun MonthSectionHeader(
    label: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget).clickable(onClick = onToggle),
        shape = RoundedCornerShape(12.dp),
        color = if (expanded) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        tonalElevation = if (expanded) 0.dp else 1.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (expanded) "طيّ" else "فتح")
        }
    }
}

/** Entry page for an admin / supervisor: one card per halaqa, then open the one you need. */
@Composable
fun HalaqaOverviewCard(
    name: String,
    row: HalaqaOverviewRow,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
) {
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .nourHeroFill(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (row.hasTodaySession) androidx.compose.ui.graphics.Color(0xFFC7A765).copy(alpha = .32f) else androidx.compose.ui.graphics.Color.Black.copy(alpha = .22f),
                ) {
                    Text(
                        if (row.hasTodaySession) "جلسة اليوم مفتوحة" else "لا جلسة اليوم",
                        style = MaterialTheme.typography.labelMedium,
                        color = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${row.studentCount} طالب", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("${row.sessionCount} جلسة", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        row.lastSessionDate?.let { "آخر جلسة ${com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules.formatArabicSessionDate(it)}" } ?: "لا جلسات بعد",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private val planHistoryTokenRules = listOf(
    Regex("(?<![A-Za-z])HIFZ(?![A-Za-z])", RegexOption.IGNORE_CASE) to "حفظ",
    Regex("(?<![A-Za-z])SARD(?![A-Za-z])", RegexOption.IGNORE_CASE) to "سرد",
    Regex("(?<![A-Za-z])TATHBIT(?![A-Za-z])", RegexOption.IGNORE_CASE) to "تثبيت",
    Regex("(?<![A-Za-z])REVIEW(?![A-Za-z])", RegexOption.IGNORE_CASE) to "مراجعة",
)

private fun localizePlanHistoryTitle(raw: String): String {
    var result = raw.trim()
    if (result.isBlank()) return "خطة"
    planHistoryTokenRules.forEach { (pattern, arabic) ->
        result = pattern.replace(result, arabic)
    }
    return result.replace("_", " ").replace(Regex("\\s{2,}"), " ").trim()
}

private fun localizePlanHistoryStatus(raw: String): Pair<String, String> = when (raw.trim().lowercase()) {
    "active", "فعالة", "نشطة" -> "فعالة" to "success"
    "completed", "done", "مكتملة" -> "مكتملة" to "primary"
    "paused", "موقفة", "متوقفة" -> "موقفة" to "warning"
    "archived", "مؤرشفة" -> "مؤرشفة" to "neutral"
    "draft", "مسودة" -> "مسودة" to "neutral"
    else -> raw.trim().ifBlank { "مؤرشفة" } to "neutral"
}

/** One line of an earlier month's plan: what the plan was and how it ended. */
@Composable
fun PlanHistoryLine(title: String, subtitle: String, status: String, modifier: Modifier = Modifier) {
    val localizedTitle = remember(title) { localizePlanHistoryTitle(title) }
    val (localizedStatus, statusTone) = remember(status) { localizePlanHistoryStatus(status) }
    val pillBg = when (statusTone) {
        "success" -> MaterialTheme.colorScheme.primaryContainer
        "primary" -> HalaqatiDesignColors.GoldSoft
        "warning" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val pillFg = when (statusTone) {
        "success" -> MaterialTheme.colorScheme.onPrimaryContainer
        "primary" -> HalaqatiDesignColors.Gold
        "warning" -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accentBar = when (statusTone) {
        "success" -> MaterialTheme.colorScheme.primary
        "primary" -> HalaqatiDesignColors.AntiqueGold
        "warning" -> HalaqatiDesignColors.Gold
        else -> MaterialTheme.colorScheme.outline
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.45f)),
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(34.dp)
                    .background(accentBar, RoundedCornerShape(999.dp)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    localizedTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = pillBg,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (statusTone == "primary") HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Text(
                    localizedStatus,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = pillFg,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}
