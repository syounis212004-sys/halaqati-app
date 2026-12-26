package com.mohammedsamir.halaqati.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.CairoFamily
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion

/** Presentation only: the caller owns the exact count, floor, and persistence. */
@Composable
internal fun SpatialCounter(label: String, value: Int, canDecrease: Boolean,
                            decrement: () -> Unit, increment: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (value > 0) colors.secondaryContainer.copy(alpha = 0.55f) else colors.surface,
        animationSpec = if (reduced) snap() else tween(180), label = "counter surface"
    )
    val borderColor by animateColorAsState(
        if (value > 0) colors.primary.copy(alpha = 0.5f) else colors.outlineVariant,
        animationSpec = if (reduced) snap() else tween(180), label = "counter border"
    )
    Surface(
        color = container,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.onSurface)
            if (reduced) CounterValue(value) else AnimatedContent(value,
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInVertically(tween(175)) { direction * it } + fadeIn(tween(150)))
                        .togetherWith(slideOutVertically(tween(175)) { -direction * it } + fadeOut(tween(120)))
                }, label = "counter number") { count -> CounterValue(count) }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 104.dp) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CounterButton(label, true, value < Int.MAX_VALUE, increment)
                        CounterButton(label, false, canDecrease, decrement)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        CounterButton(label, true, value < Int.MAX_VALUE, increment)
                        CounterButton(label, false, canDecrease, decrement)
                    }
                }
            }
        }
    }
}

@Composable
private fun CounterValue(value: Int) {
    Text(value.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = CairoFamily),
        fontWeight = FontWeight.ExtraBold, maxLines = 1)
}

@Composable
private fun CounterButton(label: String, increase: Boolean, enabled: Boolean, action: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (!reduced && pressed) .88f else 1f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = .64f, stiffness = 650f), label = "counter pressure")
    val colors = MaterialTheme.colorScheme
    if (increase) {
        FilledIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                action()
            },
            enabled = enabled, interactionSource = interactions,
            modifier = Modifier.size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale },
            shape = RoundedCornerShape(16.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
        ) {
            Icon(Icons.Default.Add,
                contentDescription = "زيادة $label",
                modifier = Modifier.size(24.dp))
        }
    } else {
        OutlinedIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                action()
            },
            enabled = enabled, interactionSource = interactions,
            modifier = Modifier.size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale },
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant.copy(alpha = 0.5f)),
            colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = colors.surfaceVariant.copy(alpha = 0.45f), contentColor = colors.onSurface)
        ) {
            Icon(Icons.Default.Remove,
                contentDescription = "إنقاص $label",
                modifier = Modifier.size(24.dp))
        }
    }
}

/** The score is supplied by existing scoring code; animation never affects arithmetic. */
@Composable
internal fun SpatialScoreText(value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    if (LocalReducedMotion.current) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
    } else {
        AnimatedContent(value, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) },
            label = "evaluation result") { shown ->
            Text(shown, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
        }
    }
}
