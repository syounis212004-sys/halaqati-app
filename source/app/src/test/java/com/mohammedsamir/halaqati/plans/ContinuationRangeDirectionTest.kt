package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuationRangeDirectionTest {

    @Test
    fun descendingContinuationFromSajdahNeverOverlapsAhzab() {
        val start = QuranLocation(surah = 32, ayah = 1)
        val result = proposedContinuationRange(
            startLoc = start,
            spanPages = 10,
            routeDirection = "reverse_surahs_forward_ayahs",
        )

        val ahzabStartPage = QuranMetadata.pageFor(33, 1)
        assertEquals(start, result.startLoc)
        assertEquals(10, result.pageCount)
        assertTrue(
            "Expected descending continuation to stay below surah 33 (الأحزاب), got surah ${result.endLoc.surah}",
            result.endLoc.surah < 33,
        )
        assertTrue(
            "Expected endPage (${result.endPage}) to stay before surah 33 start page ($ahzabStartPage)",
            result.endPage < ahzabStartPage,
        )
        assertTrue(
            "Expected startPage (${result.startPage}) to stay before surah 33 start page ($ahzabStartPage)",
            result.startPage < ahzabStartPage,
        )
        assertTrue(
            "Expected descending endPage (${result.endPage}) <= startPage (${result.startPage})",
            result.endPage <= result.startPage,
        )
    }

    @Test
    fun ascendingContinuationAdvancesForwardBySpanPages() {
        val start = QuranLocation(surah = 32, ayah = 1)
        val startPage = QuranMetadata.pageFor(start.surah, start.ayah)
        val result = proposedContinuationRange(
            startLoc = start,
            spanPages = 10,
            routeDirection = "forward_surahs_forward_ayahs",
        )

        assertEquals(start, result.startLoc)
        assertEquals(startPage, result.startPage)
        assertEquals(startPage + 9, result.endPage)
        assertEquals(10, result.pageCount)
        assertEquals(QuranMetadata.pageEnd(startPage + 9), result.endLoc)
        assertTrue(
            "Expected ascending continuation to move forward into surah 33+, got ${result.endLoc.surah}",
            result.endLoc.surah >= 33,
        )
    }

    @Test
    fun descendingContinuationAtFatihahStopsCleanlyAtSurahEnd() {
        val start = QuranLocation(surah = 1, ayah = 1)
        val result = proposedContinuationRange(
            startLoc = start,
            spanPages = 5,
            routeDirection = "reverse_surahs_forward_ayahs",
        )

        assertEquals(start, result.startLoc)
        assertEquals(QuranLocation(surah = 1, ayah = QuranMetadata.maxAyah(1)), result.endLoc)
        assertEquals(1, result.pageCount)
    }
}
