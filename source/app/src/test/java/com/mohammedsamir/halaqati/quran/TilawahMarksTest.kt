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

    @Test fun mapsAllLegacyCategoriesToThreeGroupsWithExactWeights() {
        assertEquals(1.0, TilawahMarkGroup.LAHN_JALI.weight, 0.0)
        assertEquals(0.5, TilawahMarkGroup.LAHN_KHAFI.weight, 0.0)
        assertEquals(0.25, TilawahMarkGroup.GHUNNAH_MADD.weight, 0.0)

        assertEquals(TilawahMarkGroup.LAHN_JALI, TilawahMarks.groupOf(TilawahCategory.WORD))
        assertEquals(TilawahMarkGroup.LAHN_JALI, TilawahMarks.groupOf(TilawahCategory.LETTER))
        assertEquals(TilawahMarkGroup.LAHN_JALI, TilawahMarks.groupOf(TilawahCategory.HARAKAH))

        assertEquals(TilawahMarkGroup.GHUNNAH_MADD, TilawahMarks.groupOf(TilawahCategory.GHUNNAH))
        assertEquals(TilawahMarkGroup.GHUNNAH_MADD, TilawahMarks.groupOf(TilawahCategory.MADD))

        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.groupOf(TilawahCategory.MAKHARIJ))
        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.groupOf(TilawahCategory.IKHFA_IDGHAM))
        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.groupOf(TilawahCategory.QALQALAH))
        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.groupOf(TilawahCategory.WAQF))
        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.groupOf(TilawahCategory.TAFKHIM))
    }

    @Test fun computesLiveScoreFromWeightedDeductionsAndPages() {
        val empty = TilawahMarks.computeScore(emptyList(), pages = 1.0)
        assertEquals(100.0, empty.percent, 0.001)
        assertEquals("excellent", empty.gradeKey)
        assertEquals("ممتاز", empty.gradeLabel)
        assertEquals(0.0, empty.totalDeduction, 0.001)

        val oneJali = TilawahMarks.add(emptyList(), listOf("2:181:1"), 27, TilawahMarkGroup.LAHN_JALI.primaryCategory)
        val jaliScore = TilawahMarks.computeScore(oneJali, pages = 1.0)
        assertEquals(92.0, jaliScore.percent, 0.001)
        assertEquals(1.0, jaliScore.totalDeduction, 0.001)
        assertEquals(1, jaliScore.counts.jali)

        val oneKhafi = TilawahMarks.add(emptyList(), listOf("2:181:2"), 27, TilawahMarkGroup.LAHN_KHAFI.primaryCategory)
        val khafiScore = TilawahMarks.computeScore(oneKhafi, pages = 1.0)
        assertEquals(96.0, khafiScore.percent, 0.001)
        assertEquals(0.5, khafiScore.totalDeduction, 0.001)
        assertEquals(1, khafiScore.counts.khafi)

        val oneGhunnah = TilawahMarks.add(emptyList(), listOf("2:181:3"), 27, TilawahMarkGroup.GHUNNAH_MADD.primaryCategory)
        val ghunnahScore = TilawahMarks.computeScore(oneGhunnah, pages = 1.0)
        assertEquals(98.0, ghunnahScore.percent, 0.001)
        assertEquals(0.25, ghunnahScore.totalDeduction, 0.001)
        assertEquals(1, ghunnahScore.counts.ghunnahMadd)

        val mixed = oneJali + oneKhafi +
            TilawahMarks.add(emptyList(), listOf("2:181:3", "2:181:4"), 27, TilawahMarkGroup.GHUNNAH_MADD.primaryCategory)
        val mixedScore = TilawahMarks.computeScore(mixed, pages = 1.0)
        assertEquals(2.0, mixedScore.totalDeduction, 0.001)
        assertEquals(84.0, mixedScore.percent, 0.001)
        assertEquals("very_good", mixedScore.gradeKey)
        assertEquals("جيد جدًا", mixedScore.gradeLabel)

        val twoPages = TilawahMarks.computeScore(mixed, pages = 2.0)
        assertEquals(92.0, twoPages.percent, 0.001)
        assertEquals("excellent", twoPages.gradeKey)

        // Short/zero pages clamp effectivePages to 1.0
        val shortPage = TilawahMarks.computeScore(oneJali, pages = 0.0)
        assertEquals(92.0, shortPage.percent, 0.001)

        // Grade boundaries: good and repeat
        val threeJali = TilawahMarks.add(emptyList(), listOf("2:181:1", "2:181:2", "2:181:3"), 27, TilawahCategory.WORD)
        assertEquals("good", TilawahMarks.computeScore(threeJali, pages = 1.0).gradeKey)
        val fourJali = TilawahMarks.add(threeJali, listOf("2:181:4"), 27, TilawahCategory.WORD)
        assertEquals("repeat", TilawahMarks.computeScore(fourJali, pages = 1.0).gradeKey)
        assertEquals(68.0, TilawahMarks.computeScore(fourJali, pages = 1.0).percent, 0.001)
    }

    @Test fun setWordGroupReplacesLegacyCategoriesOnWord() {
        val word = "2:181:5"
        val other = "2:181:6"
        val initial = TilawahMarks.add(emptyList(), listOf(word), 27, TilawahCategory.LETTER)
        val withExtra = TilawahMarks.add(initial, listOf(word), 27, TilawahCategory.MADD)
        val withOther = TilawahMarks.add(withExtra, listOf(other), 27, TilawahCategory.WAQF)

        val updated = TilawahMarks.setWordGroup(withOther, word, 27, TilawahMarkGroup.GHUNNAH_MADD)
        val forWord = updated.filter { it.wordId == word }
        assertEquals(1, forWord.size)
        assertEquals(TilawahMarkGroup.GHUNNAH_MADD.primaryCategory, forWord.single().category)
        assertEquals(1, updated.count { it.wordId == other })

        assertTrue(runCatching { TilawahMarks.setWordGroup(updated, word, 28, TilawahMarkGroup.LAHN_JALI) }.isFailure)
    }

    @Test fun markSpanGroupIsNoOpWhenGroupAlreadyPresentOnWord() {
        val a = "2:181:1"; val b = "2:181:2"; val c = "2:181:3"
        val legacy = TilawahMarks.add(emptyList(), listOf(a), 27, TilawahCategory.LETTER)
        val span = TilawahMarks.markSpanGroup(legacy, listOf(a, b), 27, TilawahMarkGroup.LAHN_JALI)
        assertEquals(2, span.size)
        assertEquals(TilawahCategory.LETTER, span.first { it.wordId == a }.category)
        assertEquals(TilawahCategory.WORD, span.first { it.wordId == b }.category)
        assertEquals(span, TilawahMarks.markSpanGroup(span, listOf(a, b), 27, TilawahMarkGroup.LAHN_JALI))
        val extended = TilawahMarks.markSpanGroup(span, listOf(b, c), 27, TilawahMarkGroup.LAHN_JALI)
        assertEquals(3, TilawahMarks.counts(extended).jali)
    }

    @Test fun dominantGroupPrefersOpenMarksAndHighestWeight() {
        val word = "2:181:5"
        val marks = TilawahMarks.add(
            TilawahMarks.add(emptyList(), listOf(word), 27, TilawahCategory.GHUNNAH),
            listOf(word), 27, TilawahCategory.MAKHARIJ,
        )
        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.dominantGroup(marks))
        val jaliCorrected = TilawahMarks.correct(
            TilawahMarks.add(marks, listOf(word), 27, TilawahCategory.WORD),
            "$word:${TilawahCategory.WORD.key}",
        )
        // Open LAHN_KHAFI takes precedence over corrected LAHN_JALI
        assertEquals(TilawahMarkGroup.LAHN_KHAFI, TilawahMarks.dominantGroup(jaliCorrected))
        val allCorrected = jaliCorrected.map { it.copy(corrected = true) }
        assertEquals(TilawahMarkGroup.LAHN_JALI, TilawahMarks.dominantGroup(allCorrected))
        assertNull(TilawahMarks.dominantGroup(emptyList()))
    }
}
