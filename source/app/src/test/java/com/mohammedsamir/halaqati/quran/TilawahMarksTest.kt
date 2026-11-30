package com.mohammedsamir.halaqati.quran

import org.junit.Assert.*
import org.junit.Test

class TilawahMarksTest {
    @Test fun independentCategoriesAndRepeats() {
        val word = "2:181:5"
        val first = TilawahMarks.add(emptyList(), listOf(word), 27, TilawahCategory.WORD)
        val both = TilawahMarks.add(first, listOf(word), 27, TilawahCategory.GHUNNAH)
        val repeated = TilawahMarks.add(both, listOf(word, word), 27, TilawahCategory.WORD)
        assertEquals(2, repeated.size)
        assertEquals(2, TilawahMarks.count(repeated, TilawahCategory.WORD))
        assertEquals(3, TilawahMarks.total(1, repeated, TilawahCategory.WORD))
        assertEquals(1, TilawahMarks.count(repeated, TilawahCategory.GHUNNAH))
        val corrected = TilawahMarks.correct(repeated, repeated.first().markId)
        assertTrue(corrected.first().corrected)
        assertEquals(2, TilawahMarks.count(corrected, TilawahCategory.WORD))
        assertEquals(1, TilawahMarks.remove(corrected, corrected.first().markId).size)
        assertTrue(TilawahMarks.eraseWords(repeated, listOf(word)).isEmpty())
        assertEquals(1, first.size)
    }

    @Test fun directTapTogglesWithoutAccumulatingEvenAfterManyTaps() {
        val id = "2:181:5"
        var marks = emptyList<TilawahMark>()
        repeat(100) {
            marks = TilawahMarks.toggleWord(marks, id, 27, TilawahCategory.HARAKAH)
            assertEquals(1, TilawahMarks.count(marks, TilawahCategory.HARAKAH))
            marks = TilawahMarks.toggleWord(marks, id, 27, TilawahCategory.HARAKAH)
            assertTrue(marks.isEmpty())
        }
    }

    @Test fun reselectingOverlappingRangeDoesNotRepeatOrOverwriteExistingMarks() {
        val a = "2:181:5"; val b = "2:181:6"; val c = "2:181:7"
        val previous = TilawahMarks.add(emptyList(), listOf(a), 27, TilawahCategory.WORD, "note")
        val repeated = TilawahMarks.add(previous, listOf(a), 27, TilawahCategory.WORD)
        val corrected = TilawahMarks.correct(repeated, repeated.single().markId)
        val range = TilawahMarks.markSpan(corrected, listOf(a, b, b), 27, TilawahCategory.WORD)
        assertEquals(3, TilawahMarks.count(range, TilawahCategory.WORD))
        assertEquals(corrected.single(), range.first())
        assertEquals(range, TilawahMarks.markSpan(range, listOf(a, b), 27, TilawahCategory.WORD))
        val overlap = TilawahMarks.markSpan(range, listOf(b, c), 27, TilawahCategory.WORD)
        assertEquals(4, TilawahMarks.count(overlap, TilawahCategory.WORD))
        val independent = TilawahMarks.toggleWord(overlap, a, 27, TilawahCategory.LETTER)
        assertEquals(1, TilawahMarks.count(independent, TilawahCategory.LETTER))
        assertEquals(overlap, TilawahMarks.toggleWord(independent, a, 27, TilawahCategory.LETTER))
        assertEquals(5, TilawahMarks.total(1, overlap, TilawahCategory.WORD))
        assertEquals(1, TilawahMarks.eraseWords(independent, listOf(a)).count { it.wordId == b })
    }

    @Test fun deliberateRepeatAndCountRepairPreserveOtherCategoriesAndMetadata() {
        val id = "2:181:5"
        val original = TilawahMarks.add(emptyList(), listOf(id), 27, TilawahCategory.WORD, "note", "subtype")
        val repeat = TilawahMarks.add(original, listOf(id), 27, TilawahCategory.WORD)
        val both = TilawahMarks.add(repeat, listOf(id), 27, TilawahCategory.LETTER)
        val repaired = TilawahMarks.setOccurrences(both, repeat.single().markId, 1)
        assertEquals(original.single(), repaired.first())
        assertEquals(both.last(), repaired.last())
        assertEquals(2, TilawahMarks.count(repeat, TilawahCategory.WORD))
        assertTrue(runCatching { TilawahMarks.setOccurrences(both, repeat.single().markId, 0) }.isFailure)
        assertTrue(runCatching { TilawahMarks.toggleWord(both, id, 28, TilawahCategory.WORD) }.isFailure)
        assertTrue(runCatching { TilawahMarks.markSpan(both, listOf(id), 28, TilawahCategory.WORD) }.isFailure)
    }

    @Test fun rejectsInvalidLocation() {
        assertTrue(runCatching { TilawahMarks.add(emptyList(), listOf("invalid"), 1, TilawahCategory.LETTER) }.isFailure)
        assertTrue(runCatching { TilawahMarks.add(emptyList(), listOf("2:1:1"), 605, TilawahCategory.LETTER) }.isFailure)
    }
}
