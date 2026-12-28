package com.mohammedsamir.halaqati.ui.theme

import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import android.provider.Settings
import android.os.Looper
import android.os.Handler
import android.database.ContentObserver
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed

/**
 * RC27.10: one switch for optional animations. When "الحركة: مخففة" is chosen in Settings every optional expand / fade /
 * scale animation in the app is skipped (navigation keeps only a very short fade).
 */
val LocalReducedMotion = compositionLocalOf { false }

/** Material 3 Emphasized easing curves shared across screen and component transitions. */
val HalaqatiEmphasizedDecelerate = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
val HalaqatiEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

/** Spatial springs: gentle settle for icons/elements, crisp tactile bounce on press release. */
val HalaqatiSpatialSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
val HalaqatiPressSpring = spring<Float>(dampingRatio = 0.62f, stiffness = 500f)
val HalaqatiEffectsSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)

/** animateContentSize that does nothing under reduced motion. */
fun Modifier.calmContentSize(): Modifier = composed { if (LocalReducedMotion.current) this else this.animateContentSize() }

@Composable
fun motionEnter(transition: EnterTransition): EnterTransition = if (LocalReducedMotion.current) EnterTransition.None else transition

@Composable
fun motionExit(transition: ExitTransition): ExitTransition = if (LocalReducedMotion.current) ExitTransition.None else transition

/** Duration for tween() calls: zero under reduced motion. */
@Composable
fun motionMillis(millis: Int): Int = if (LocalReducedMotion.current) 0 else millis

/** Observe the OS switch without overwriting the user's stored preference. */
@Composable
fun rememberSystemReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun readScale() = runCatching {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)
    var reduced by remember(resolver) { mutableStateOf(readScale()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduced = readScale() }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        }.isSuccess
        reduced = readScale()
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return reduced
}

/** Destination lifecycle also pauses an outgoing page retained by navigation. */
@Composable
fun motionIsForeground(): Boolean =
    LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
