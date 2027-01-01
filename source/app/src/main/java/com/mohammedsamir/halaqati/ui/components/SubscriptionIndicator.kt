package com.mohammedsamir.halaqati.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.subscription.SubscriptionState
import com.mohammedsamir.halaqati.subscription.SubscriptionV2Feature
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens

/**
 * Tiny compact header pill/icon for emerald headers (`HalaqatiEmeraldHeaderSurface`).
 *
 * Designed so Home screens never carry bulky subscription cards: zero card chrome,
 * no wasted vertical height, 48dp accessible touch target, and hidden completely when
 * [SubscriptionV2Feature.ENABLED] is false unless explicitly forced for preview.
 */
@Composable
fun SubscriptionHeaderBadge(
    state: SubscriptionState?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    daysRemaining: Int? = null,
    forceVisibleForPreview: Boolean = false,
) {
    if (!SubscriptionV2Feature.ENABLED && !forceVisibleForPreview) return
    val resolvedState = state ?: return

    val icon = when (resolvedState) {
        SubscriptionState.EXEMPT,
        SubscriptionState.ACTIVE,
        SubscriptionState.TRIAL,
        -> Icons.Outlined.Verified
        SubscriptionState.PENDING,
        SubscriptionState.TRANSITION,
        -> Icons.Outlined.HourglassTop
        SubscriptionState.GRACE,
        SubscriptionState.EXPIRED,
        SubscriptionState.ACCOUNT_RESTRICTED,
        -> Icons.Outlined.WarningAmber
    }

    val compactLabel = when (resolvedState) {
        SubscriptionState.EXEMPT -> "معفى"
        SubscriptionState.TRIAL -> "تجريبي"
        SubscriptionState.ACTIVE ->
            if (daysRemaining != null && daysRemaining in 0..7) "${daysRemaining}ي" else "نشط"
        SubscriptionState.TRANSITION -> "انتقالي"
        SubscriptionState.PENDING -> "مراجعة"
        SubscriptionState.GRACE ->
            if (daysRemaining != null && daysRemaining in 0..7) "${daysRemaining}ي" else "سماح"
        SubscriptionState.EXPIRED -> "منتهٍ"
        SubscriptionState.ACCOUNT_RESTRICTED -> "مقيّد"
    }

    val borderTint = when (resolvedState) {
        SubscriptionState.EXPIRED,
        SubscriptionState.ACCOUNT_RESTRICTED,
        -> MaterialTheme.colorScheme.error
        SubscriptionState.GRACE,
        SubscriptionState.TRANSITION,
        SubscriptionState.PENDING,
        -> HalaqatiDesignColors.AntiqueGold
        SubscriptionState.EXEMPT,
        SubscriptionState.ACTIVE,
        SubscriptionState.TRIAL,
        -> HalaqatiDesignColors.AntiqueGold
    }

    val containerColor = when (resolvedState) {
        SubscriptionState.EXPIRED,
        SubscriptionState.ACCOUNT_RESTRICTED,
        -> MaterialTheme.colorScheme.errorContainer
        else -> HalaqatiDesignColors.Hero
    }

    val contentColor = when (resolvedState) {
        SubscriptionState.EXPIRED,
        SubscriptionState.ACCOUNT_RESTRICTED,
        -> MaterialTheme.colorScheme.onErrorContainer
        else -> HalaqatiDesignColors.AntiqueGold
    }

    val accessibilityLabel = "حالة الاشتراك: ${resolvedState.arabicLabel}"

    Box(
        modifier = modifier
            .sizeIn(minWidth = HalaqatiUiTokens.TouchTarget, minHeight = HalaqatiUiTokens.TouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = accessibilityLabel },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderTint),
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 28.dp)
                    .padding(horizontal = if (compactLabel != null) 8.dp else 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp),
                )
                if (compactLabel != null) {
                    val isErrorBadge = resolvedState == SubscriptionState.EXPIRED ||
                        resolvedState == SubscriptionState.ACCOUNT_RESTRICTED
                    Text(
                        text = compactLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isErrorBadge) contentColor else Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
