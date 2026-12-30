package com.mohammedsamir.halaqati.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

private data class QuickAction(
    val key: String,
    val title: String,
    val hint: String,
    val icon: ImageVector,
    val gradientColors: List<Color>,
    val goldBorder: Boolean = false,
)

/**
 * RC42: the "＋" button opens this sheet over whatever page is showing (no navigation, so the current page never flickers).
 * Only the chosen action navigates, and the destination page opens its own add dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    showQuickMemorization: Boolean,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    supervisor: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val primary = MaterialTheme.colorScheme.primary
    val emeraldHero = HalaqatiDesignColors.Hero
    val gold = HalaqatiDesignColors.Gold
    val antiqueGold = HalaqatiDesignColors.AntiqueGold
    val reduced = LocalReducedMotion.current
    val liftPx = with(LocalDensity.current) { 12.dp.toPx() }
    val cardShape = RoundedCornerShape(18.dp)

    val actions = remember(supervisor, showQuickMemorization, primary) {
        if (supervisor) listOf(
            QuickAction(
                key = "visit",
                title = "تسجيل زيارة",
                hint = "زيارة محفّظ أو حلقة، وتُحفظ بدون إنترنت",
                icon = Icons.Default.PlayArrow,
                gradientColors = listOf(emeraldHero, primary),
                goldBorder = true,
            ),
            QuickAction(
                key = "alert",
                title = "تنبيه محفّظ",
                hint = "أرسل تنبيهًا لمحفّظ من لوحة المتابعة",
                icon = Icons.Default.Campaign,
                gradientColors = listOf(gold, antiqueGold),
            ),
            QuickAction(
                key = "announcement",
                title = "إعلان جديد",
                hint = "ينشر لحلقاتك",
                icon = Icons.Default.Campaign,
                gradientColors = listOf(primary, emeraldHero),
            ),
        ) else buildList {
            add(
                QuickAction(
                    key = "session",
                    title = "جلسة جديدة",
                    hint = "اختر الحلقة والتاريخ والنوع",
                    icon = Icons.Default.CalendarMonth,
                    gradientColors = listOf(emeraldHero, primary),
                ),
            )
            add(
                QuickAction(
                    key = "today",
                    title = "فتح جلسة اليوم",
                    hint = "ابدأ رصد الحضور والتسميع الآن",
                    icon = Icons.Default.PlayArrow,
                    gradientColors = listOf(primary, emeraldHero),
                    goldBorder = true,
                ),
            )
            add(
                QuickAction(
                    key = "student",
                    title = "إضافة طالب",
                    hint = "بياناته وصورته وحلقته",
                    icon = Icons.Default.PersonAdd,
                    gradientColors = listOf(emeraldHero, primary),
                ),
            )
            add(
                QuickAction(
                    key = "announcement",
                    title = "إعلان جديد",
                    hint = "ينشر لحلقتك أو لكل الحلقات",
                    icon = Icons.Default.Campaign,
                    gradientColors = listOf(gold, antiqueGold),
                ),
            )
            if (showQuickMemorization) add(
                QuickAction(
                    key = "quick",
                    title = "التحفيظ السريع",
                    hint = "تسميع مباشر دون فتح جلسة",
                    icon = Icons.Default.EditNote,
                    gradientColors = listOf(emeraldHero, gold),
                ),
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(
            topStart = HalaqatiUiTokens.RadiusSheet,
            topEnd = HalaqatiUiTokens.RadiusSheet,
        ),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(level = PatternLevel.Subtle, color = antiqueGold)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HalaqatiDecoratedSheetHeader(
                title = "إضافة سريعة",
                subtitle = if (supervisor) "إجراءات الإشراف والمتابعة الفورية" else "ابدأ مهمتك التالية بلمسة واحدة",
                iconVector = Icons.Default.AddCircleOutline,
                onClose = onDismiss,
            )
            actions.forEachIndexed { index, action ->
                var shown by remember(reduced) { mutableStateOf(reduced) }
                LaunchedEffect(reduced) {
                    if (reduced) {
                        shown = true
                    } else {
                        delay(index * 35L)
                        shown = true
                    }
                }
                val alpha by animateFloatAsState(
                    targetValue = if (shown) 1f else 0f,
                    animationSpec = if (reduced) snap() else tween(durationMillis = 180, easing = HalaqatiEmphasizedDecelerate),
                    label = "quick-alpha-$index",
                )
                val scale by animateFloatAsState(
                    targetValue = if (shown) 1f else 0.95f,
                    animationSpec = if (reduced) snap() else tween(durationMillis = 220, easing = HalaqatiEmphasizedDecelerate),
                    label = "quick-scale-$index",
                )
                val lift by animateFloatAsState(
                    targetValue = if (shown) 0f else liftPx,
                    animationSpec = if (reduced) snap() else tween(durationMillis = 220, easing = HalaqatiEmphasizedDecelerate),
                    label = "quick-lift-$index",
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .graphicsLayer {
                            this.alpha = alpha
                            this.scaleX = scale
                            this.scaleY = scale
                            this.translationY = lift
                        }
                        .clip(cardShape)
                        .semantics { role = Role.Button }
                        .halaqatiPressable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPick(action.key)
                            },
                        ),
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (action.goldBorder) antiqueGold else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = action.gradientColors,
                            ringColor = antiqueGold,
                            iconTint = Color.White,
                            iconVector = action.icon,
                            sizeDp = 44.dp,
                            iconSizeDp = 22.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = action.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = action.hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
