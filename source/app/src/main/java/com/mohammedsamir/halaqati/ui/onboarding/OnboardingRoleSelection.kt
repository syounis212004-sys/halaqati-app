package com.mohammedsamir.halaqati.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors

internal val roleIcons: List<ImageVector> = listOf(
    Icons.Default.School,
    Icons.Default.SupervisorAccount,
    Icons.Default.Person,
    Icons.Default.Groups,
    Icons.Default.Favorite,
    Icons.Default.AutoStories,
)

@Composable
internal fun RoleSelection(selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    val isDark = c.surface.luminance() < 0.5f
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        roleOrder.forEach { i ->
            val chosen = selected == i
            val iconBg = if (chosen) HalaqatiDesignColors.GoldCtaBg else HalaqatiDesignColors.Hero
            val iconFg = if (chosen) HalaqatiDesignColors.GoldCtaInk else Color.White
            val cardBg = if (chosen) {
                HalaqatiDesignColors.Hero
            } else {
                if (isDark) c.surfaceContainerLow else c.surface
            }
            val cardFg = if (chosen) Color.White else c.onSurface
            val subtitleFg = if (chosen) Color(0xFFE3ECE7) else c.onSurfaceVariant
            val borderColor = if (chosen) HalaqatiDesignColors.AntiqueGold else c.outlineVariant
            Surface(
                onClick = { onSelect(i) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .semantics { stateDescription = if (chosen) "محدد" else "غير محدد" },
                shape = RoundedCornerShape(20.dp),
                color = cardBg,
                contentColor = cardFg,
                border = BorderStroke(if (chosen) 1.5.dp else 1.dp, borderColor),
                shadowElevation = if (chosen) 3.dp else 1.dp,
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = iconBg,
                        contentColor = iconFg,
                    ) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .nourPattern(PatternLevel.Tile, iconFg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = roleIcons.getOrElse(i) { Icons.Default.Person },
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = roles.getOrElse(i) { "" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cardFg,
                        )
                        Text(
                            text = roleDescriptions.getOrElse(i) { "" },
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleFg,
                        )
                    }
                    if (chosen) {
                        Surface(
                            shape = CircleShape,
                            color = HalaqatiDesignColors.GoldCtaBg,
                            contentColor = HalaqatiDesignColors.GoldCtaInk,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

