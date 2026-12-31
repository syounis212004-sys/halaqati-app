package com.mohammedsamir.halaqati.ui.sessions

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VoiceOverOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.StatusPill
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import com.mohammedsamir.halaqati.ui.theme.motionMillis

/**
 * Compact emerald Islamic header for the dedicated single-student session page ("جلسة الطالب").
 * Reuses the shared HalaqatiEmeraldHeaderSurface so every header in the app shares one identity.
 */
@Composable
internal fun SessionStudentPremiumHeader(
    sessionDate: String,
    sessionTypeLabel: String,
    statusLabel: String,
    statusKind: String,
    enabled: Boolean,
    onBack: () -> Unit,
) {
    val formattedDate = remember(sessionDate) {
        SessionDisplayRules.formatArabicSessionDate(sessionDate, includeWeekday = true)
    }
    HalaqatiEmeraldHeaderSurface(
        style = HalaqatiHeaderStyle.Session,
        modifier = Modifier.testTag("session-roster-toolbar"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = enabled,
                    modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "رجوع",
                        tint = Color.White,
                    )
                }
                Image(
                    painter = painterResource(id = R.drawable.hq_quran_gold),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "جلسة الطالب",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(text = statusLabel, kind = statusKind)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarToday,
                    contentDescription = null,
                    tint = HalaqatiDesignColors.AntiqueGold,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "$formattedDate · $sessionTypeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = HalaqatiDesignColors.GoldSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Themed header banner for the Today Smart Plan card — derives its color from MaterialTheme.colorScheme.primary
 * via nourHeroFill so it always harmonizes with the action button below it across all theme presets.
 */
@Composable
internal fun SmartPlanPremiumBanner(
    title: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .nourHeroFill(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.hq_quran_gold),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Image(
            painter = painterResource(id = R.drawable.hq_divider_gold),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth(0.50f)
                .height(8.dp),
        )
    }
}

/**
 * Structured two-column Quran range block (من سورة ... ← إلى سورة ...) with ayah pills.
 */
@Composable
internal fun StructuredQuranRangeBlock(
    range: SessionDisplayRules.StructuredRange,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        QuranEndpointTile(
            label = "من سورة",
            surah = range.fromSurah,
            ayah = range.fromAyah,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        QuranEndpointTile(
            label = "إلى سورة",
            surah = range.toSurah,
            ayah = range.toAyah,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuranEndpointTile(
    label: String,
    surah: String,
    ayah: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = surah,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = RoundedCornerShape(999.dp),
        ) {
            Text(
                text = "الآية $ayah",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 1.dp),
                maxLines = 1,
            )
        }
    }
}

/**
 * Compact secondary strip showing the student's latest recitation with unified Arabic date.
 */
@Composable
internal fun LastRecitationSummaryStrip(
    title: String,
    rawDate: String,
    summaryText: String,
    modifier: Modifier = Modifier,
) {
    val formattedDate = remember(rawDate) {
        SessionDisplayRules.formatArabicSessionDate(rawDate, includeWeekday = false)
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(30.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = "$title · $formattedDate",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Primary or secondary recitation CTA with subtle, reduced-motion-safe press feedback.
 */
@Composable
internal fun SessionReciteActionButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.97f else 1f,
        animationSpec = tween(durationMillis = motionMillis(130)),
        label = "session-recite-press-scale",
    )
    val scaleModifier = Modifier.graphicsLayer {
        scaleX = pressScale
        scaleY = pressScale
    }

    if (primary) {
        Button(
            onClick = onClick,
            interactionSource = interactionSource,
            shape = RoundedCornerShape(999.dp),
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = HalaqatiUiTokens.TouchTarget)
                .then(scaleModifier),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    } else {
        TextButton(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier
                .heightIn(min = HalaqatiUiTokens.TouchTarget)
                .then(scaleModifier),
        ) {
            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/**
 * 4-tile quick action bar replacing the lone boxed button at the bottom of the student card.
 */
@Composable
internal fun StudentSessionQuickActionBar(
    usesRecitation: Boolean,
    canMarkNotRecited: Boolean,
    notRecitedLabel: String,
    hasProfileAction: Boolean,
    onNote: () -> Unit,
    onNotRecited: () -> Unit,
    onOpenProfile: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = "إجراءات الطالب السريعة",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QuickActionTile(
                icon = Icons.Default.EditNote,
                label = "ملاحظة",
                enabled = true,
                onClick = onNote,
                modifier = Modifier.weight(1f),
            )
            if (usesRecitation) {
                val compactNotRecitedLabel = when (notRecitedLabel) {
                    "لم يسجل نشاطًا" -> "بلا نشاط"
                    "بانتظار التقييم" -> "بانتظار"
                    else -> notRecitedLabel
                }
                QuickActionTile(
                    icon = Icons.Default.VoiceOverOff,
                    label = compactNotRecitedLabel,
                    enabled = canMarkNotRecited,
                    onClick = onNotRecited,
                    modifier = Modifier.weight(1f),
                )
            }
            if (hasProfileAction) {
                QuickActionTile(
                    icon = Icons.Default.Person,
                    label = "الملف",
                    enabled = true,
                    onClick = onOpenProfile,
                    modifier = Modifier.weight(1f),
                )
            }
            QuickActionTile(
                icon = Icons.Default.GridView,
                label = "المزيد",
                enabled = true,
                onClick = onMore,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reducedMotion) 0.96f else 1f,
        animationSpec = tween(durationMillis = motionMillis(120)),
        label = "quick-action-tile-scale",
    )
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) colors.surface else colors.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) colors.outlineVariant else colors.outline,
        ),
        modifier = modifier
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
