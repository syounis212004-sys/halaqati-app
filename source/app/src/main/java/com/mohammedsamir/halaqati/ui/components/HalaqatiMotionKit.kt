package com.mohammedsamir.halaqati.ui.components

import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiPressSpring
import com.mohammedsamir.halaqati.ui.theme.HalaqatiSpatialSpring
import com.mohammedsamir.halaqati.ui.theme.motionIsForeground
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * RC27.15: small shared motion helpers used across the app. All of them respect "الحركة: مخففة"
 * ([LocalReducedMotion]) and never change layout size, so they are safe to add to any card or row.
 */

/**
 * Hands out a growing delay to elements that appear in the same instant, so a screenful of cards rises one after
 * another (a soft cascade) without anyone passing an index. Calls more than 90 ms apart start a new cascade.
 */
internal object HalaqatiEnterClock {
    private var last = 0L
    private var step = 0

    @Volatile private var openedAt = 0L

    /** Called when a destination opens: only elements that appear in the next moments animate in. */
    fun screenOpened() { openedAt = SystemClock.uptimeMillis() }

    /** Nour: items that scroll into view later, or appear after data loads, show instantly (no replay while scrolling). */
    fun recentlyOpened(): Boolean = SystemClock.uptimeMillis() - openedAt <= 600L

    fun nextDelayMillis(): Long {
        val now = SystemClock.uptimeMillis()
        step = if (now - last > 90L) 0 else minOf(step + 1, 8)
        last = now
        return step * 20L
    }
}

/** Fade + short spring-settled rise on first composition. Elements that appear together cascade (see [HalaqatiEnterClock]). */
@Composable
fun Modifier.halaqatiEnter(): Modifier {
    val reduced = LocalReducedMotion.current
    val animate = remember { !reduced && HalaqatiEnterClock.recentlyOpened() }
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    val lift = remember { Animatable(if (animate) 1f else 0f) }
    val startDelay = remember { if (animate) HalaqatiEnterClock.nextDelayMillis() else 0L }
    LaunchedEffect(reduced) {
        if (reduced) {
            progress.snapTo(1f)
            lift.snapTo(0f)
        } else if (animate && (progress.value < 1f || lift.value > 0f)) {
            delay(startDelay)
            coroutineScope {
                launch { progress.animateTo(1f, tween(220, easing = HalaqatiEmphasizedDecelerate)) }
                launch { lift.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 380f)) }
            }
        }
    }
    return this.graphicsLayer {
        alpha = if (reduced) 1f else progress.value.coerceIn(0f, 1f)
        translationY = if (reduced) 0f else lift.value * 10.dp.toPx()
    }
}

/** Counts a whole number up from 0 the first time it is shown, and between values when it changes. Other text is returned as is. */
@Composable
fun animatedCountText(value: String): String {
    // Operational numbers must be readable immediately, including after refresh and navigation.
    return value
}

/** RC27.16: clickable with a snappy spring press-in (scale .96) and gentle release bounce. Same hit area, no layout change. */
@Composable
fun Modifier.halaqatiPressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val reduced = LocalReducedMotion.current
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed = source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed.value && !reduced) 0.96f else 1f,
        animationSpec = when {
            reduced || !enabled -> snap()
            pressed.value -> spring(dampingRatio = 0.8f, stiffness = 700f)
            else -> HalaqatiPressSpring
        },
        label = "press-scale",
    )
    return this
        .graphicsLayer {
            val s = if (reduced || !enabled) 1f else scale
            scaleX = s
            scaleY = s
        }
        .clickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current, enabled = enabled, onClick = onClick)
}

/** One subtle spring scale bump (1f -> 1.12f -> 1f) whenever [active] flips from false to true. No infinite loop. */
@Composable
fun Modifier.halaqatiIconPulse(active: Boolean): Modifier {
    val reduced = LocalReducedMotion.current
    val scale = remember { Animatable(1f) }
    var wasActive by remember { mutableStateOf(active) }
    LaunchedEffect(active, reduced) {
        if (reduced) {
            scale.snapTo(1f)
        } else if (active && !wasActive) {
            scale.animateTo(1.12f, spring(dampingRatio = 0.72f, stiffness = 620f))
            scale.animateTo(1f, HalaqatiSpatialSpring)
        } else if (!active) {
            scale.animateTo(1f, HalaqatiSpatialSpring)
        }
        wasActive = active
    }
    return this.graphicsLayer {
        val s = if (reduced) 1f else scale.value
        scaleX = s
        scaleY = s
    }
}

/** Crisp active-icon micro-motion for navigation tabs: subtle spring lift + single bump on selection. */
@Composable
fun Modifier.halaqatiTabBump(selected: Boolean): Modifier {
    val reduced = LocalReducedMotion.current
    val bump = remember { Animatable(1f) }
    var wasSelected by remember { mutableStateOf(selected) }
    val liftY by animateFloatAsState(
        targetValue = if (selected && !reduced) -1.5f else 0f,
        animationSpec = if (reduced) snap() else HalaqatiSpatialSpring,
        label = "tab-lift",
    )
    LaunchedEffect(selected, reduced) {
        if (reduced) {
            bump.snapTo(1f)
        } else if (selected && !wasSelected) {
            bump.animateTo(1.12f, spring(dampingRatio = 0.68f, stiffness = 640f))
            bump.animateTo(1.04f, HalaqatiSpatialSpring)
        } else {
            bump.animateTo(if (selected) 1.04f else 1f, HalaqatiSpatialSpring)
        }
        wasSelected = selected
    }
    return this.graphicsLayer {
        val s = if (reduced) 1f else bump.value
        scaleX = s
        scaleY = s
        translationY = if (reduced) 0f else liftY.dp.toPx()
    }
}

/** One gentle swing (like a bell) every time [trigger] changes to a positive value. */
@Composable
fun Modifier.halaqatiRing(trigger: Int): Modifier {
    val reduced = LocalReducedMotion.current
    val angle = remember { Animatable(0f) }
    LaunchedEffect(trigger, reduced) {
        if (reduced || trigger <= 0) angle.snapTo(0f)
        else {
            for (target in floatArrayOf(14f, -11f, 7f, -4f, 0f)) angle.animateTo(target, tween(110, easing = FastOutSlowInEasing))
        }
    }
    return this.graphicsLayer {
        rotationZ = if (reduced) 0f else angle.value
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.1f)
    }
}

/** Slow continuous turn while [active] (the sync icon when work is waiting to sync). Stops in place otherwise. */
@Composable
fun Modifier.halaqatiSpin(active: Boolean): Modifier {
    val reduced = LocalReducedMotion.current
    val foreground = motionIsForeground()
    if (!active || reduced || !foreground) return this
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            tween(2400, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "spin-angle",
    )
    return this.graphicsLayer { rotationZ = angle.value }
}
