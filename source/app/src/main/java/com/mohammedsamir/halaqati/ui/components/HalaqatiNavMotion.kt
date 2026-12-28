package com.mohammedsamir.halaqati.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.navigation.NavBackStackEntry
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedAccelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate

/**
 * RC27.16: directional screen transitions. Four kinds of destination, distinct motion language:
 *  - Tab (primary bottom bar peers): calm crisp cross-fade with micro-scale (0.985 -> 1), no lateral slide.
 *  - Detail (student/{id}, session_today, quick_memorization): pushes in from the reading side with subtle scale parallax.
 *  - Section (drawer/management pages): glides gently from the reading side with lighter scale parallax.
 *  - Overlay (notifications, sync_center, settings, follow_up, quran, mushaf): rises from below while background recedes.
 * Everything is direction-aware (RTL safe) and collapses to a very short fade (<= 90ms) under reduced motion.
 */
internal enum class NavKind { Tab, Detail, Overlay, Section }

private val DETAIL_ROUTES = setOf("session_today", "quick_memorization")
private val OVERLAY_ROUTES = setOf("notifications", "sync_center", "settings", "follow_up", "quran", "mushaf")

/** RC82: management / drawer pages (accounts, structure, team, exams, support …) glide in from the reading side instead of a bare fade. */
private val SECTION_ROUTES = setOf(
    "users", "org", "team", "approvals", "observer_requests", "support", "donor_chats", "exams", "certificates", "plans", "reports",
    "insights", "awards", "supervision", "visits", "importexport", "rankings", "students", "halaqas", "contests", "contribute",
)

private val TAB_ROUTES = setOf(
    "home", "sessions", "community", "more",
    "guardian_profile", "guardian_achievements", "guardian_competition",
    "donor_awards", "donor_support", "donor_impact", "donor_stats",
)

internal fun navKindOf(route: String?): NavKind = when {
    route == null -> NavKind.Tab
    route.startsWith("student/") || route in DETAIL_ROUTES -> NavKind.Detail
    route in OVERLAY_ROUTES -> NavKind.Overlay
    route in SECTION_ROUTES -> NavKind.Section
    route in TAB_ROUTES || route.startsWith("guardian_") || route.startsWith("donor_") -> NavKind.Tab
    else -> NavKind.Tab
}

private const val REDUCED_ENTER_MS = 85
private const val REDUCED_EXIT_MS = 65
private const val SLIDE_ENTER_MS = 320
private const val SLIDE_EXIT_MS = 220
private const val OVERLAY_ENTER_MS = 340
private const val OVERLAY_EXIT_MS = 240
private const val FADE_IN_MS = 220
private const val FADE_OUT_MS = 160
private const val TAB_ENTER_MS = 200
private const val TAB_EXIT_MS = 120

@Suppress("UNUSED_PARAMETER")
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.navEnter(order: List<String>, reduced: Boolean): EnterTransition {
    if (reduced) return fadeIn(tween(REDUCED_ENTER_MS))
    return when (navKindOf(targetState.destination.route)) {
        NavKind.Overlay -> slideIntoContainer(SlideDirection.Up, tween(OVERLAY_ENTER_MS, easing = HalaqatiEmphasizedDecelerate)) { it / 6 } +
            scaleIn(tween(OVERLAY_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.98f) +
            fadeIn(tween(FADE_IN_MS, easing = HalaqatiEmphasizedDecelerate))
        NavKind.Detail -> slideIntoContainer(SlideDirection.Start, tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate)) { it / 4 } +
            scaleIn(tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.96f) +
            fadeIn(tween(FADE_IN_MS, easing = HalaqatiEmphasizedDecelerate))
        NavKind.Section -> slideIntoContainer(SlideDirection.Start, tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate)) { it / 10 } +
            scaleIn(tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.97f) +
            fadeIn(tween(FADE_IN_MS, delayMillis = 30, easing = HalaqatiEmphasizedDecelerate))
        // RC33: tabs are peers, so switching between them is a quiet cross-fade with subtle micro-scale (no sideways slide).
        NavKind.Tab -> scaleIn(tween(TAB_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.985f) +
            fadeIn(tween(TAB_ENTER_MS, delayMillis = 30, easing = HalaqatiEmphasizedDecelerate))
    }
}

@Suppress("UNUSED_PARAMETER")
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.navExit(order: List<String>, reduced: Boolean): ExitTransition {
    if (reduced) return fadeOut(tween(REDUCED_EXIT_MS))
    val from = navKindOf(initialState.destination.route)
    val to = navKindOf(targetState.destination.route)
    return when {
        // Opening an overlay or detail over any page (including Detail/Section) keeps the background receding smoothly.
        to == NavKind.Overlay -> scaleOut(tween(OVERLAY_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.96f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        to == NavKind.Detail -> slideOutOfContainer(SlideDirection.Start, tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 8 } +
            scaleOut(tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.96f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        // Leaving an overlay / detail / section to a peer tab or section.
        from == NavKind.Overlay -> slideOutOfContainer(SlideDirection.Down, tween(OVERLAY_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 6 } +
            scaleOut(tween(OVERLAY_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.98f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        from == NavKind.Detail -> slideOutOfContainer(SlideDirection.End, tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 4 } +
            scaleOut(tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.96f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        to == NavKind.Section -> slideOutOfContainer(SlideDirection.Start, tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 10 } +
            scaleOut(tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.97f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        from == NavKind.Section -> slideOutOfContainer(SlideDirection.End, tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 10 } +
            scaleOut(tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.97f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        else -> fadeOut(tween(TAB_EXIT_MS, easing = HalaqatiEmphasizedAccelerate))
    }
}

/** Back stack pops (system back, back arrow, predictive back): the page below returns, the top page leaves. */
internal fun AnimatedContentTransitionScope<NavBackStackEntry>.navPopEnter(reduced: Boolean): EnterTransition {
    if (reduced) return fadeIn(tween(REDUCED_ENTER_MS))
    val from = navKindOf(initialState.destination.route)
    val to = navKindOf(targetState.destination.route)
    return when {
        from == NavKind.Overlay -> scaleIn(tween(OVERLAY_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.96f) +
            fadeIn(tween(FADE_IN_MS, easing = HalaqatiEmphasizedDecelerate))
        from == NavKind.Detail -> slideIntoContainer(SlideDirection.End, tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate)) { it / 8 } +
            scaleIn(tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.96f) +
            fadeIn(tween(FADE_IN_MS, easing = HalaqatiEmphasizedDecelerate))
        from == NavKind.Section -> slideIntoContainer(SlideDirection.End, tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate)) { it / 10 } +
            scaleIn(tween(SLIDE_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.97f) +
            fadeIn(tween(FADE_IN_MS, easing = HalaqatiEmphasizedDecelerate))
        to == NavKind.Tab -> scaleIn(tween(TAB_ENTER_MS, easing = HalaqatiEmphasizedDecelerate), initialScale = 0.985f) +
            fadeIn(tween(TAB_ENTER_MS, delayMillis = 30, easing = HalaqatiEmphasizedDecelerate))
        else -> fadeIn(tween(FADE_IN_MS, delayMillis = 30, easing = HalaqatiEmphasizedDecelerate))
    }
}

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.navPopExit(reduced: Boolean): ExitTransition {
    if (reduced) return fadeOut(tween(REDUCED_EXIT_MS))
    return when (navKindOf(initialState.destination.route)) {
        NavKind.Overlay -> slideOutOfContainer(SlideDirection.Down, tween(OVERLAY_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 6 } +
            scaleOut(tween(OVERLAY_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.98f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        NavKind.Detail -> slideOutOfContainer(SlideDirection.End, tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 4 } +
            scaleOut(tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.96f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        NavKind.Section -> slideOutOfContainer(SlideDirection.End, tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate)) { it / 10 } +
            scaleOut(tween(SLIDE_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.97f) +
            fadeOut(tween(FADE_OUT_MS, easing = HalaqatiEmphasizedAccelerate))
        NavKind.Tab -> scaleOut(tween(TAB_EXIT_MS, easing = HalaqatiEmphasizedAccelerate), targetScale = 0.985f) +
            fadeOut(tween(TAB_EXIT_MS, easing = HalaqatiEmphasizedAccelerate))
    }
}
