package com.mohammedsamir.halaqati.ui

import com.mohammedsamir.halaqati.ui.screens.MushafTurnStyle
import com.mohammedsamir.halaqati.ui.screens.OutsideScopeDebouncer
import com.mohammedsamir.halaqati.ui.screens.computeLensVerticalLayout
import com.mohammedsamir.halaqati.ui.screens.computeMushafPageTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MushafMotionTest {

    @Test fun settledPageIsNeutralWithoutShadow() {
        val t = computeMushafPageTurn(
            offset = 0f,
            pageWidthPx = 1080f,
            rtl = true,
            reducedMotion = false,
            interactionLocked = false,
            style = MushafTurnStyle.BOOK_FOLD,
        )
        assertEquals(0f, t.translationX, 0.001f)
        assertEquals(0f, t.rotationY, 0.001f)
        assertEquals(1f, t.scale, 0.001f)
        assertEquals(1f, t.alpha, 0.001f)
        assertEquals(0f, t.spineShadowAlpha, 0.001f)
    }

    @Test fun outgoingRtlPageFoldsAroundRightSpineWithinSpecBounds() {
        val t = computeMushafPageTurn(
            offset = -0.5f,
            pageWidthPx = 1000f,
            rtl = true,
            reducedMotion = false,
            interactionLocked = false,
            style = MushafTurnStyle.BOOK_FOLD,
        )
        assertEquals(1f, t.pivotX, 0.001f)
        assertEquals(-14f, t.rotationY, 0.01f)
        assertTrue(t.rotationY in -28f..0f)
        assertTrue(t.alpha in 0.75f..1f)
        assertTrue(t.spineShadowAlpha in 0.01f..0.28f)
        assertTrue(t.spineOnRight)
    }

    @Test fun incomingPageRisesFromDepthWithoutRotation() {
        val t = computeMushafPageTurn(
            offset = 0.5f,
            pageWidthPx = 1000f,
            rtl = true,
            reducedMotion = false,
            interactionLocked = false,
            style = MushafTurnStyle.BOOK_FOLD,
        )
        assertEquals(0f, t.rotationY, 0.001f)
        assertEquals(0.98f, t.scale, 0.001f)
        assertTrue(t.scale in 0.96f..1f)
        assertTrue(t.alpha in 0.65f..1f)
        assertTrue(t.spineShadowAlpha in 0.01f..0.22f)
    }

    @Test fun offscreenNeighbourStaysZeroAlphaAndZeroTranslation() {
        val t = computeMushafPageTurn(
            offset = 1f,
            pageWidthPx = 1000f,
            rtl = true,
            reducedMotion = false,
            interactionLocked = false,
            style = MushafTurnStyle.BOOK_FOLD,
        )
        assertEquals(0f, t.translationX, 0.001f)
        assertEquals(0f, t.alpha, 0.001f)
        assertEquals(0f, t.spineShadowAlpha, 0.001f)
    }

    @Test fun reducedMotionAndInteractionLockDisableBookFold() {
        val reduced = computeMushafPageTurn(
            offset = -0.4f,
            pageWidthPx = 1000f,
            rtl = true,
            reducedMotion = true,
            interactionLocked = false,
            style = MushafTurnStyle.BOOK_FOLD,
        )
        assertEquals(0f, reduced.rotationY, 0.001f)
        assertEquals(0f, reduced.spineShadowAlpha, 0.001f)

        val locked = computeMushafPageTurn(
            offset = -0.4f,
            pageWidthPx = 1000f,
            rtl = true,
            reducedMotion = false,
            interactionLocked = true,
            style = MushafTurnStyle.BOOK_FOLD,
        )
        assertEquals(0f, locked.rotationY, 0.001f)
        assertEquals(0f, locked.translationX, 0.001f)
        assertEquals(0f, locked.spineShadowAlpha, 0.001f)
    }

    @Test fun classicStyleUsesFadeWithout3dFold() {
        val classic = computeMushafPageTurn(
            offset = -0.5f,
            pageWidthPx = 1000f,
            rtl = true,
            reducedMotion = false,
            interactionLocked = false,
            style = MushafTurnStyle.CLASSIC,
        )
        assertEquals(0f, classic.rotationY, 0.001f)
        assertEquals(0f, classic.spineShadowAlpha, 0.001f)
        assertEquals(0.98f, classic.scale, 0.001f)
    }

    @Test fun outsideScopeDebouncerSuppressesRapidBursts() {
        val debouncer = OutsideScopeDebouncer(windowMs = 1_400L)
        assertTrue(debouncer.shouldEmit(1_000L))
        assertFalse(debouncer.shouldEmit(1_500L))
        assertFalse(debouncer.shouldEmit(2_399L))
        assertTrue(debouncer.shouldEmit(2_400L))
    }

    @Test fun lensPlacementRespectsBottomDockInsetOnCompactScreens() {
        // 800px container with 180px bottom dock leaves 620px usable height.
        // A word near y=540px must place the 220px lens ABOVE the word so it never overlaps the dock.
        val layout = computeLensVerticalLayout(
            containerHeightPx = 800,
            dockBottomInsetPx = 180,
            wordCenterYPx = 540f,
            wordHalfHeightPx = 24f,
            lensMeasuredHeightPx = 220,
        )
        assertTrue("lens bottom must stay above dock", layout.yPx + 220 <= 620)
        assertEquals(296, layout.yPx)
    }
}
