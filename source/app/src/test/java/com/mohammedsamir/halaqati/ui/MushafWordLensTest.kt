package com.mohammedsamir.halaqati.ui

import com.mohammedsamir.halaqati.quran.dk.DkGlyph
import com.mohammedsamir.halaqati.quran.dk.DkLine
import com.mohammedsamir.halaqati.quran.dk.DkPage
import com.mohammedsamir.halaqati.ui.screens.wordInk
import org.junit.Assert.*
import org.junit.Test

class MushafWordLensTest {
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
