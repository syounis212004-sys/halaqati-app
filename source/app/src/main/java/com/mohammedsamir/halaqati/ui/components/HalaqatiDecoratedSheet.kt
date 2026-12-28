package com.mohammedsamir.halaqati.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens

/**
 * Circular gradient icon badge framed with an antique-gold ring, matching Halaqati's
 * ornate emerald-and-gold identity across decorated sheets and action rows.
 */
@Composable
fun HalaqatiGradientIconMedallion(
    gradientColors: List<Color>,
    ringColor: Color = HalaqatiDesignColors.AntiqueGold,
    iconTint: Color = Color.White,
    iconVector: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    sizeDp: Dp = 32.dp,
    iconSizeDp: Dp = 18.dp,
    modifier: Modifier = Modifier,
) {
    val stops = if (gradientColors.size >= 2) gradientColors else listOf(
        gradientColors.firstOrNull() ?: MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.primary,
    )
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(Brush.linearGradient(stops)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, ringColor),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    iconRes != null -> Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizeDp),
                    )
                    iconVector != null -> Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizeDp),
                    )
                }
            }
        }
    }
}

/**
 * Compact ornate emerald+gold header for bottom sheets (behavior note, student quick actions, etc.).
 * Reuses [nourHeroFill] (theme-aware gradient + cached girih lattice), [StudentAvatar], and [R.drawable.hq_divider_gold].
 */
@Composable
fun HalaqatiDecoratedSheetHeader(
    title: String,
    subtitle: String? = null,
    iconVector: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    badgeText: String? = null,
    avatarPath: String? = null,
    avatarName: String? = null,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val headerShape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = headerShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(headerShape)
                .nourHeroFill(primary = primary),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    avatarName != null -> Box(
                        modifier = Modifier
                            .size(44.dp)
                            .border(1.5.dp, HalaqatiDesignColors.AntiqueGold, CircleShape)
                            .padding(2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StudentAvatar(
                            photoPath = avatarPath,
                            name = avatarName,
                            size = 40.dp,
                        )
                    }
                    iconVector != null || iconRes != null -> HalaqatiGradientIconMedallion(
                        gradientColors = listOf(HalaqatiDesignColors.Hero, primary),
                        ringColor = HalaqatiDesignColors.AntiqueGold,
                        iconTint = Color.White,
                        iconVector = iconVector,
                        iconRes = iconRes,
                        sizeDp = 38.dp,
                        iconSizeDp = 20.dp,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = HalaqatiDesignColors.GoldSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = HalaqatiDesignColors.GoldCtaBg,
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = HalaqatiDesignColors.GoldCtaInk,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                }
                if (onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = Color.White,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.hq_divider_gold),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(8.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(HalaqatiDesignColors.AntiqueGold),
            )
        }
    }
}

/**
 * Full-width balanced action row for decorated sheets with an ornate gradient medallion,
 * crisp RTL typography, optional numeric/status badge, and 48dp+ touch target.
 */
@Composable
fun HalaqatiDecoratedActionRow(
    title: String,
    subtitle: String? = null,
    iconVector: ImageVector,
    gradientColors: List<Color>,
    badgeText: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    val containerColor = if (enabled) colors.surfaceContainerLow else colors.surfaceVariant
    val titleColor = if (enabled) colors.onSurface else colors.onSurfaceVariant
    val chevronColor = if (enabled) colors.primary else colors.onSurfaceVariant
    val medallionColors = if (enabled) gradientColors else listOf(colors.surfaceVariant, colors.outlineVariant)
    val medallionTint = if (enabled) Color.White else colors.onSurfaceVariant
    val medallionRing = if (enabled) HalaqatiDesignColors.AntiqueGold else colors.outline

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .semantics {
                role = Role.Button
                if (!enabled) disabled()
            }
            .halaqatiPressable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, if (enabled) colors.outlineVariant else colors.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HalaqatiGradientIconMedallion(
                gradientColors = medallionColors,
                ringColor = medallionRing,
                iconTint = medallionTint,
                iconVector = iconVector,
                sizeDp = 36.dp,
                iconSizeDp = 19.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (enabled) colors.secondaryContainer else colors.surfaceContainerHighest,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = chevronColor,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
