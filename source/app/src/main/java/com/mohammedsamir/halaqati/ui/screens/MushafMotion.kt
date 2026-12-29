package com.mohammedsamir.halaqati.ui.screens

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Page-turn presentation mode for the Mushaf reader and marking viewer (2.91.59).
 * [BOOK_FOLD] applies a GPU-only 3D spine fold with a subtle spine shadow at 60fps;
 * [CLASSIC] keeps the 2.91.58 partial-travel fade.
 */
enum class MushafTurnStyle {
    BOOK_FOLD,
    CLASSIC,
}

/** Local device preference for the Mushaf page-turn animation style. */
object MushafMotionPrefs {
    private const val PREFS = "halaqati_mushaf_reader"
    private const val KEY_STYLE = "page_turn_style"

    fun style(ctx: Context): MushafTurnStyle {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STYLE, null)
        return MushafTurnStyle.values().firstOrNull { it.name == saved } ?: MushafTurnStyle.BOOK_FOLD
    }

    fun save(ctx: Context, style: MushafTurnStyle) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STYLE, style.name).apply()
    }

    fun toggle(ctx: Context): MushafTurnStyle {
        val next = if (style(ctx) == MushafTurnStyle.BOOK_FOLD) MushafTurnStyle.CLASSIC else MushafTurnStyle.BOOK_FOLD
        save(ctx, next)
        return next
    }
}

internal data class MushafPageTurnTransform(
    val translationX: Float,
    val rotationY: Float,
    val scale: Float,
    val alpha: Float,
    val pivotX: Float,
    val spineShadowAlpha: Float,
    val spineOnRight: Boolean,
)

/**
 * Pure GPU transform parameters for a single Mushaf page slot inside [androidx.compose.foundation.pager.HorizontalPager].
 *
 * Guarantees:
 * - Zero DkBitmaps redraws (graphicsLayer + drawWithContent overlay only).
 * - Preserves the off-screen touch-isolation guard (`abs(offset) < 0.999f`) so invisible neighbours never intercept touches.
 * - Automatically disables 3D fold when [reducedMotion] or [interactionLocked] (zoomed / active lens) is true.
 */
internal fun computeMushafPageTurn(
    offset: Float,
    pageWidthPx: Float,
    rtl: Boolean,
    reducedMotion: Boolean,
    interactionLocked: Boolean,
    style: MushafTurnStyle,
): MushafPageTurnTransform {
    val absOffset = abs(offset).coerceIn(0f, 1f)
    val moving = absOffset < 0.999f
    val travel = (if (rtl) -1f else 1f) * offset * pageWidthPx
    val spinePivotX = if (rtl) 1f else 0f

    if (interactionLocked) {
        return MushafPageTurnTransform(
            translationX = 0f,
            rotationY = 0f,
            scale = 1f,
            alpha = if (absOffset < 0.5f) 1f else 0f,
            pivotX = 0.5f,
            spineShadowAlpha = 0f,
            spineOnRight = rtl,
        )
    }

    if (reducedMotion) {
        return MushafPageTurnTransform(
            translationX = if (moving) -travel else 0f,
            rotationY = 0f,
            scale = 1f,
            alpha = if (absOffset < 0.5f) 1f else 0f,
            pivotX = 0.5f,
            spineShadowAlpha = 0f,
            spineOnRight = rtl,
        )
    }

    if (style == MushafTurnStyle.CLASSIC) {
        return MushafPageTurnTransform(
            translationX = if (moving) -travel * 0.6f else 0f,
            rotationY = 0f,
            scale = 0.96f + 0.04f * (1f - absOffset),
            alpha = (1.4f - 1.8f * absOffset).coerceIn(0f, 1f),
            pivotX = 0.5f,
            spineShadowAlpha = 0f,
            spineOnRight = rtl,
        )
    }

    if (!moving) {
        return MushafPageTurnTransform(
            translationX = 0f,
            rotationY = 0f,
            scale = 1f,
            alpha = 0f,
            pivotX = spinePivotX,
            spineShadowAlpha = 0f,
            spineOnRight = rtl,
        )
    }

    // Cohesive eased paper-sheet curve: tightly coupled adjacent velocities avoid gaps/tearing.
    val eased = HalaqatiEmphasizedDecelerate.transform(absOffset)
    val inMotion = absOffset > 0.005f

    return if (offset < 0f) {
        // Outgoing sheet gently folds around the book spine (<= 14 deg) while staying solid paper.
        val foldAngle = ((if (rtl) -1f else 1f) * eased * 14f).coerceIn(-14f, 14f)
        MushafPageTurnTransform(
            translationX = -travel * (0.06f + 0.04f * eased),
            rotationY = foldAngle,
            scale = (1f - 0.015f * eased).coerceIn(0.985f, 1f),
            alpha = (1f - 0.04f * eased).coerceIn(0.94f, 1f),
            pivotX = spinePivotX,
            spineShadowAlpha = if (inMotion) (0.18f * eased).coerceIn(0f, 0.18f) else 0f,
            spineOnRight = rtl,
        )
    } else {
        // Incoming sheet glides in lockstep beside the outgoing sheet with subtle crease shadow on the receiving edge.
        val depth = (1f - 0.025f * eased).coerceIn(0.975f, 1f)
        val shadow = if (inMotion) ((1f - eased) * 0.16f).coerceIn(0f, 0.16f) else 0f
        MushafPageTurnTransform(
            translationX = -travel * (0.08f + 0.06f * eased),
            rotationY = 0f,
            scale = depth,
            alpha = (1f - 0.06f * eased).coerceIn(0.94f, 1f),
            pivotX = spinePivotX,
            spineShadowAlpha = shadow,
            spineOnRight = rtl,
        )
    }
}

/**
 * Applies the GPU-accelerated Mushaf page-turn transform and dynamic spine shadow gradient.
 */
internal fun Modifier.mushafPageTurn(
    pagerState: PagerState,
    pageIndex: Int,
    rtl: Boolean,
    reducedMotion: Boolean,
    interactionLocked: Boolean,
    style: MushafTurnStyle,
): Modifier = this
    .graphicsLayer {
        val offset = pagerState.getOffsetDistanceInPages(pageIndex)
        val t = computeMushafPageTurn(
            offset = offset,
            pageWidthPx = size.width,
            rtl = rtl,
            reducedMotion = reducedMotion,
            interactionLocked = interactionLocked,
            style = style,
        )
        cameraDistance = 16f * density
        transformOrigin = TransformOrigin(t.pivotX, 0.5f)
        translationX = t.translationX
        rotationY = t.rotationY
        scaleX = t.scale
        scaleY = t.scale
        alpha = t.alpha
    }
    .drawWithContent {
        drawContent()
        if (reducedMotion || interactionLocked || style != MushafTurnStyle.BOOK_FOLD) return@drawWithContent
        val offset = pagerState.getOffsetDistanceInPages(pageIndex)
        if (abs(offset) <= 0.005f) return@drawWithContent
        val t = computeMushafPageTurn(
            offset = offset,
            pageWidthPx = size.width,
            rtl = rtl,
            reducedMotion = false,
            interactionLocked = false,
            style = style,
        )
        if (t.spineShadowAlpha <= 0.005f) return@drawWithContent
        val bandWidth = size.width * 0.14f
        val startX = if (t.spineOnRight) size.width - bandWidth else 0f
        val colors = if (t.spineOnRight) {
            listOf(Color.Transparent, Color.Black.copy(alpha = t.spineShadowAlpha))
        } else {
            listOf(Color.Black.copy(alpha = t.spineShadowAlpha), Color.Transparent)
        }
        drawRect(
            brush = Brush.horizontalGradient(colors = colors, startX = startX, endX = startX + bandWidth),
            topLeft = Offset(startX, 0f),
            size = Size(bandWidth, size.height),
        )
    }

/** Subtle 180ms cover-open progress when entering the Mushaf viewer; instant under reduced motion. */
@Composable
internal fun rememberMushafBookEntrance(reducedMotion: Boolean = LocalReducedMotion.current): Float {
    val progress = remember(reducedMotion) { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing))
        }
    }
    return progress.value
}

internal fun Modifier.mushafBookEntranceLayer(progress: Float): Modifier = graphicsLayer {
    val clamped = progress.coerceIn(0f, 1f)
    val scale = 0.985f + 0.015f * clamped
    scaleX = scale
    scaleY = scale
    alpha = 0.92f + 0.08f * clamped
}

/** Prevents rapid repeated outside-scope alerts when tapping near the student's assignment boundary. */
internal class OutsideScopeDebouncer(private val windowMs: Long = 1_400L) {
    private var lastShownMs: Long = Long.MIN_VALUE

    fun shouldEmit(nowMs: Long): Boolean {
        if (lastShownMs != Long.MIN_VALUE && nowMs - lastShownMs < windowMs) return false
        lastShownMs = nowMs
        return true
    }

    fun reset() {
        lastShownMs = Long.MIN_VALUE
    }
}

internal data class LensVerticalLayout(
    val yPx: Int,
    val availableHeightPx: Float,
)

/**
 * Computes safe vertical placement for [MushafWordLens] while explicitly reserving [dockBottomInsetPx]
 * so the lens never collides with the bottom MushafDock on compact phones.
 */
internal fun computeLensVerticalLayout(
    containerHeightPx: Int,
    dockBottomInsetPx: Int,
    wordCenterYPx: Float,
    wordHalfHeightPx: Float,
    lensMeasuredHeightPx: Int,
): LensVerticalLayout {
    val usableHeight = (containerHeightPx - dockBottomInsetPx.coerceAtLeast(0)).coerceAtLeast(1)
    val above = wordCenterYPx - wordHalfHeightPx
    val belowStart = wordCenterYPx + wordHalfHeightPx
    val belowSpace = (usableHeight - belowStart).coerceAtLeast(0f)
    val minAvailable = (usableHeight * 0.42f).coerceAtMost(usableHeight.toFloat())
    val available = max(above.coerceAtLeast(0f), belowSpace).coerceIn(minAvailable, usableHeight.toFloat())
    val preferAbove = above >= lensMeasuredHeightPx || above > belowSpace
    val rawY = if (preferAbove) above - lensMeasuredHeightPx else belowStart
    val maxY = (usableHeight - lensMeasuredHeightPx).coerceAtLeast(0)
    return LensVerticalLayout(
        yPx = rawY.roundToInt().coerceIn(0, maxY),
        availableHeightPx = available,
    )
}
