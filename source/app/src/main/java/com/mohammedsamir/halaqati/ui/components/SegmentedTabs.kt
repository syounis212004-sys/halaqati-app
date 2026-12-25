package com.mohammedsamir.halaqati.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * RC52: segmented control with a sliding indicator and a clear border. The chosen pill glides to the new segment
 * (spring) instead of jumping, the track has a visible outline, and every segment has a 48dp minimum touch height.
 */
@Composable
fun SegmentedTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val track = RoundedCornerShape(16.dp)
    val pill = RoundedCornerShape(12.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, track)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .45f), track)
            .padding(4.dp),
    ) {
        val count = options.size.coerceAtLeast(1)
        val segment = maxWidth / count
        val reduced = LocalReducedMotion.current
        val target = segment * selected.coerceIn(0, count - 1)
        val x = animateDpAsState(target, if (reduced) snap() else spring(dampingRatio = .82f, stiffness = 520f), label = "seg-x")
        if (options.isNotEmpty()) Box(Modifier.matchParentSize()) {
            Box(
                Modifier.offset { IntOffset((if (reduced) target else x.value).roundToPx(), 0) }
                    .width(segment).fillMaxHeight()
                    .shadow(2.dp, pill)
                    .background(MaterialTheme.colorScheme.surface, pill)
                    .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = .55f), pill),
            )
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            options.forEachIndexed { index, label ->
                val on = index == selected
                val targetTint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                val tint by animateColorAsState(targetTint, animationSpec = if (reduced) snap() else spring(), label = "seg-tint")
                Box(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = HalaqatiUiTokens.TouchTarget)
                        .clip(pill)
                        .selectable(selected = on, role = androidx.compose.ui.semantics.Role.Tab) { onSelect(index) }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (reduced) targetTint else tint,
                    )
                }
            }
        }
    }
}

/** RC52: content that fades and slides in the direction of the chosen tab; the old content fades out first. */
@Composable
fun <T> TabContentTransition(target: T, order: (T) -> Int, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val reduced = LocalReducedMotion.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    androidx.compose.animation.AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            val dir = (if (order(targetState) >= order(initialState)) 1 else -1) * (if (rtl) 1 else -1)
            if (reduced) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            else (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, delayMillis = 60)) +
                androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280)) { it / 10 * -dir }) togetherWith
                (androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                    androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(160)) { it / 14 * dir })
        },
        label = "tab-content",
    ) { content(it) }
}

/** RC50: a light selectable pill (no outline) for month and period pickers. */
@Composable
fun PillChip(selected: Boolean, onClick: () -> Unit, label: String, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val targetBg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val bg by animateColorAsState(targetBg, animationSpec = if (reduced) snap() else spring(), label = "pill")
    Box(
        modifier.heightIn(min = HalaqatiUiTokens.TouchTarget).background(if (reduced) targetBg else bg, RoundedCornerShape(999.dp)).selectable(selected = selected, onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
