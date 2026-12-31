package com.mohammedsamir.halaqati.quran

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TilawahMarksFocusTest {

    private val word = "2:255:1"
    private val focusA = MushafEngine.InkFocus(index = 1, code = 0x0627, version = MushafEngine.DK_VERSION)
    private val focusB = MushafEngine.InkFocus(index = 3, code = 0x0644, version = MushafEngine.DK_VERSION)

    @Test
    fun twoLetterErrorsOnDifferentGlyphsDoNotCollide() {
        val withFirst = TilawahMarks.add(
            current = emptyList(),
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
            note = "أول",
            subtype = "حرف",
            focus = focusA,
        )
        val withBoth = TilawahMarks.add(
            current = withFirst,
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
            note = "ثان",
            subtype = "حرف",
            focus = focusB,
        )

        assertEquals(2, withBoth.size)
        val markA = withBoth.single { it.focus == focusA }
        val markB = withBoth.single { it.focus == focusB }
        assertNotEquals(markA.markId, markB.markId)
        assertEquals("$word:letter:${focusA.index}", markA.markId)
        assertEquals("$word:letter:${focusB.index}", markB.markId)
        assertEquals("أول", markA.note)
        assertEquals("ثان", markB.note)
        assertEquals(2, TilawahMarks.count(withBoth, TilawahCategory.LETTER))
    }

    @Test
    fun twoHarakahErrorsOnDifferentGlyphsDoNotCollide() {
        val first = TilawahMarks.add(
            current = emptyList(),
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.HARAKAH,
            focus = focusA,
        )
        val both = TilawahMarks.add(
            current = first,
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.HARAKAH,
            focus = focusB,
        )
        assertEquals(2, both.size)
        assertEquals(setOf("$word:harakah:1", "$word:harakah:3"), both.map { it.markId }.toSet())
    }

    @Test
    fun legacyMarkWithoutFocusKeepsLegacyMarkId() {
        val legacy = TilawahMarks.add(
            current = emptyList(),
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
        )
        assertEquals(1, legacy.size)
        assertEquals("$word:letter", legacy.single().markId)

        // Adding a focused letter mark alongside a legacy whole-word mark does not overwrite legacy.
        val combined = TilawahMarks.add(
            current = legacy,
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
            focus = focusA,
        )
        assertEquals(2, combined.size)
        assertEquals(setOf("$word:letter", "$word:letter:1"), combined.map { it.markId }.toSet())
    }

    @Test
    fun correctingOrRemovingOneGlyphMarkLeavesOtherUntouched() {
        val step1 = TilawahMarks.add(
            current = emptyList(),
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
            focus = focusA,
        )
        val both = TilawahMarks.add(
            current = step1,
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
            focus = focusB,
        )
        val idA = "$word:letter:${focusA.index}"
        val idB = "$word:letter:${focusB.index}"

        val correctedA = TilawahMarks.correct(both, idA)
        assertTrue(correctedA.single { it.markId == idA }.corrected)
        assertFalse(correctedA.single { it.markId == idB }.corrected)

        val removedA = TilawahMarks.remove(correctedA, idA)
        assertEquals(1, removedA.size)
        assertEquals(idB, removedA.single().markId)
        assertFalse(removedA.single().corrected)
    }

    @Test
    fun previousRefsPreserveFocusIdentityAndLegacyFallback() {
        val previous = listOf(
            TilawahMark(wordId = word, page = 42, category = TilawahCategory.LETTER, focus = focusA),
            TilawahMark(wordId = word, page = 42, category = TilawahCategory.LETTER, focus = focusB),
        )
        val refs = TilawahMarks.previousRefs("rec-1", previous)
        assertEquals("rec-1:$word:letter:1", refs["$word:letter:1"])
        assertEquals("rec-1:$word:letter:3", refs["$word:letter:3"])

        val next = TilawahMarks.add(
            current = emptyList(),
            ids = listOf(word),
            page = 42,
            category = TilawahCategory.LETTER,
            previousRefs = refs,
            focus = focusB,
        )
        assertEquals("rec-1:$word:letter:3", next.single().previousMarkId)
    }
}
