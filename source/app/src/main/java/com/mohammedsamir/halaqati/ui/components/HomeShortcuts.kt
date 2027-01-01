package com.mohammedsamir.halaqati.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.navigation.AppDestination
import com.mohammedsamir.halaqati.ui.navigation.RoleNavigationPolicy

private data class Shortcut(val route: String, val label: String, @DrawableRes val tileRes: Int)

/**
 * Unified V3 emerald-gold octagonal WebP tiles for quick access; only routes the signed-in role can open are shown.
 * Support is presented as a full-width banner card below the grid so the 4-column layout stays balanced (3x4).
 */
@Composable
fun HomeShortcuts(showPlans: Boolean, navigate: (String) -> Unit, showAwards: Boolean = false, role: UserRole? = null) {
    fun allowed(d: AppDestination) = role == null || RoleNavigationPolicy.canOpen(role, d)
    val showSupportBanner = showAwards && allowed(AppDestination.Support)
    val items = buildList {
        if (allowed(AppDestination.Students)) add(Shortcut("students", "الطلاب", R.drawable.hq_tile_students))
        if (showPlans && allowed(AppDestination.Plans)) add(Shortcut("plans", "الخطط", R.drawable.hq_tile_plans))
        if (allowed(AppDestination.Sessions)) add(Shortcut("sessions", "الجلسات", R.drawable.hq_tile_calendar))
        if (allowed(AppDestination.Exams)) add(Shortcut("exams", "الاختبارات", R.drawable.hq_tile_quiz))
        if (allowed(AppDestination.Certificates)) add(Shortcut("certificates", "الشهادات", R.drawable.hq_tile_certificate))
        if (allowed(AppDestination.Reports)) add(Shortcut("reports", "التقارير", R.drawable.hq_tile_reports))
        if (allowed(AppDestination.Insights)) add(Shortcut("insights", "المتابعة", R.drawable.hq_tile_analytics))
        if (allowed(AppDestination.Rankings)) add(Shortcut("rankings", "الترتيب", R.drawable.hq_tile_trophy))
        if (com.mohammedsamir.halaqati.data.ContestsFeature.enabled && allowed(AppDestination.Contests)) {
            add(Shortcut(AppDestination.Contests.route, "المسابقات", R.drawable.hq_tile_trophy))
        }
        if (allowed(AppDestination.Mushaf)) add(Shortcut(AppDestination.Mushaf.route, "المصحف", R.drawable.hq_tile_book))
        if (allowed(AppDestination.Org)) add(Shortcut("org", "الهيكل", R.drawable.hq_tile_structure))
        if (allowed(AppDestination.Team)) add(Shortcut("team", "الكادر", R.drawable.hq_tile_staff))
        if (showAwards && allowed(AppDestination.Awards)) add(Shortcut("awards", "التكريم", R.drawable.hq_tile_honor))
    }
    val cs = MaterialTheme.colorScheme
    val goldBorder = com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.45f)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            androidx.compose.material3.HorizontalDivider(Modifier.weight(1f), color = goldBorder)
            Text("الوصول السريع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = cs.onSurface)
            androidx.compose.material3.HorizontalDivider(Modifier.weight(1f), color = goldBorder)
        }
        // Nour: 4 columns up to 1.3x font scale, 3 columns beyond it so labels never wrap or clip.
        val cols = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 3 else 4
        items.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val gap = (cols - row.size) / 2f
                if (gap > 0f) Spacer(Modifier.weight(gap))
                row.forEach { item ->
                    androidx.compose.material3.Surface(
                        modifier = Modifier.weight(1f).halaqatiEnter().halaqatiPressable { navigate(item.route) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        color = cs.surface,
                        shadowElevation = 1.dp,
                        border = androidx.compose.foundation.BorderStroke(1.dp, goldBorder),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(
                                painter = painterResource(id = item.tileRes),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(46.dp),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                item.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (gap > 0f) Spacer(Modifier.weight(gap))
            }
        }
        if (showSupportBanner) {
            androidx.compose.material3.Surface(
                modifier = Modifier.fillMaxWidth().halaqatiEnter().halaqatiPressable { navigate("support") },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                color = cs.surface,
                shadowElevation = 1.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, goldBorder),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.hq_tile_heart),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(44.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "الدعم",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            "متابعة الدعم والمساهمات والرعاية",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
