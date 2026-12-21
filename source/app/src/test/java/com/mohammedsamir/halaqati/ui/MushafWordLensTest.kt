package com.mohammedsamir.halaqati.ui

import com.mohammedsamir.halaqati.quran.MushafEngine.MarkKind
import com.mohammedsamir.halaqati.quran.dk.DkGlyph
import com.mohammedsamir.halaqati.quran.dk.DkLine
import com.mohammedsamir.halaqati.quran.dk.DkPage
import com.mohammedsamir.halaqati.ui.screens.GesturePhase
import com.mohammedsamir.halaqati.ui.screens.GestureStateMachine
import com.mohammedsamir.halaqati.ui.screens.nearestInk
import com.mohammedsamir.halaqati.ui.screens.suggestMarkKindForCodePoint
import com.mohammedsamir.halaqati.ui.screens.wordInk
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class MushafWordLensTest {
    @Test fun pinchLocksEveryPhaseUntilTheNextGesture() {
        GesturePhase.values().forEach { initial ->
            val gesture = GestureStateMachine()
            gesture.state = initial
            gesture.pinch()
            gesture.drag(true, false)
            assertTrue(gesture.blocked)
            gesture.begin()
            assertFalse(gesture.blocked)
        }
    }
    @Test fun separateDragPanAndNavigation() {
        val gesture = GestureStateMachine()
        gesture.drag(true, false)
        assertEquals(GesturePhase.DRAG_RANGE_MARK, gesture.state)
        gesture.drag(false, true)
        assertEquals(GesturePhase.PAN_ZOOMED, gesture.state)
        gesture.drag(false, false)
        assertEquals(GesturePhase.PAGE_NAV, gesture.state)
    }
    @Test fun doNotGuessAtMidpoint() {
        val centres = listOf(Offset.Zero, Offset(10f, 0f))
        assertEquals(-1, nearestInk(Offset(5f, 0f), centres))
        assertEquals(1, nearestInk(Offset(9f, 1f), centres))
    }
    @Test fun suggestsHarakahForArabicDiacriticsAndWordForLetters() {
        assertEquals(MarkKind.Harakah, suggestMarkKindForCodePoint(0x064E)) // Fatha
        assertEquals(MarkKind.Harakah, suggestMarkKindForCodePoint(0x0651)) // Shadda
        assertEquals(MarkKind.Harakah, suggestMarkKindForCodePoint(0x0670)) // Superscript Alef
        assertEquals(MarkKind.Word, suggestMarkKindForCodePoint(0x0628)) // Ba
        assertEquals(MarkKind.Word, suggestMarkKindForCodePoint(0x0645)) // Meem
    }
    private fun glyph(cp: Int, advance: Float = 10f) = DkGlyph(cp, advance, 0f, 0f, 0f, 0f)
    private val space = glyph(32)
    private val page = DkPage(listOf(
        DkLine(1, 0f, 1f, listOf(glyph(8))),
        DkLine(0, 0f, 1f, listOf(glyph(1), space, glyph(2), glyph(1614, 0f), space, glyph(3)))
    ))
    @Test fun mergedWordsRetainMarksAndSpacingWithoutAdjacentInk() {
        val ink = wordInk(page, listOf("a", "b", "b"), "b")
        assertEquals(listOf(2, 1614, 3), ink.map { it.glyph.cp })
        assertEquals(listOf(-10f, -10f, -30f), ink.map { it.x })
    }
    @Test fun incompleteMappingDoesNotDisplayAnotherWord() {
        assertTrue(wordInk(page, listOf("a", "b"), "b").isEmpty())
    }
}
