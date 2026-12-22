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
        if (value > 0) colors.secondaryContainer else colors.surfaceVariant,
        animationSpec = if (reduced) snap() else tween(180), label = "counter surface"
    )
    Surface(
        color = container, shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (reduced) CounterValue(value) else AnimatedContent(value,
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInVertically(tween(175)) { direction * it } + fadeIn(tween(150)))
                        .togetherWith(slideOutVertically(tween(175)) { -direction * it } + fadeOut(tween(120)))
                }, label = "counter number") { count -> CounterValue(count) }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 104.dp) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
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
    val background = if (increase) colors.primary else colors.surface
    val foreground = if (increase) colors.onPrimary else colors.onSurface
    FilledIconButton(
        onClick = {
            haptic.performHapticFeedback(if (increase) HapticFeedbackType.SegmentTick else HapticFeedbackType.ContextClick)
            action()
        },
        enabled = enabled, interactionSource = interactions,
        modifier = Modifier.size(48.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(if (increase) 17.dp else 24.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = background, contentColor = foreground)
    ) {
        Icon(if (increase) Icons.Default.Add else Icons.Default.Remove,
            contentDescription = if (increase) "زيادة $label" else "إنقاص $label",
            modifier = Modifier.size(25.dp))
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
