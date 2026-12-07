package com.mohammedsamir.halaqati.quran

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranRangeEngineTest {
    private val layout = object : QuranLineLayout {
        override val source = "test"
        override val lineModel = 15
        override fun firstLine(globalAyah: Int) = when (globalAyah) {
            QuranMetadata.globalAyah(1, 1) -> 2
            QuranMetadata.globalAyah(1, 2) -> 3
            QuranMetadata.globalAyah(1, 3) -> 3
            else -> 1
        }
        override fun lastLine(globalAyah: Int) = when (globalAyah) {
            QuranMetadata.globalAyah(1, 1) -> 2
            QuranMetadata.globalAyah(1, 2) -> 4
            QuranMetadata.globalAyah(1, 3) -> 5
            else -> 1
        }
    }
    private val engine = QuranRangeEngine(layout)

    @Test fun partialAyahRangeCountsUniqueQcfLines() {
        val result = engine.calculate(
            QuranRangeRequest("tathbit", "sard", QuranSelection.Ayahs(QuranLocation(1, 1), QuranLocation(1, 3)))
        )
        assertEquals(4.0 / 15.0, result.exactPages, 0.0000001)
        assertEquals(3, result.ayahCount)
    }

    @Test fun generalHifzMovesDownSurahNumbersButUpInsideEachSurah() {
        val result = engine.calculate(
            QuranRangeRequest("general_hifz", "new_hifz", QuranSelection.Ayahs(QuranLocation(42, 27), QuranLocation(41, 18)))
        )
        assertEquals(QuranResolvedTraversal.REVERSE_SURAH_ORDER, result.resolvedTraversal)
        assertEquals(QuranLocation(42, 27), result.orderedSegments[0].start)
        assertEquals(QuranLocation(42, 53), result.orderedSegments[0].end)
        assertEquals(QuranLocation(41, 1), result.orderedSegments[1].start)
        assertEquals(QuranLocation(41, 18), result.orderedSegments[1].end)
        assertTrue(result.orderedSegments.all { it.ayahDirection == QuranAyahDirection.ASCENDING })
    }

    @Test fun sardDescendingInsideOneSurahPreservesUserOrder() {
        val result = engine.calculate(
            QuranRangeRequest("tathbit", "sard", QuranSelection.Ayahs(QuranLocation(42, 53), QuranLocation(42, 27)))
        )
        assertEquals(QuranResolvedTraversal.REVERSE_WITHIN_SURAH, result.resolvedTraversal)
        assertEquals(QuranLocation(42, 53), result.start)
        assertEquals(QuranLocation(42, 27), result.end)
    }

    @Test fun generalHifzJuzThirtyStartsFromAnNas() {
        val result = engine.calculate(
            QuranRangeRequest("general_hifz", "new_hifz", QuranSelection.Juz(listOf(30)))
        )
        assertEquals(114, result.orderedSegments.first().start.surah)
        assertEquals(78, result.orderedSegments.last().start.surah)
        assertTrue(result.orderedSegments.all { it.ayahDirection == QuranAyahDirection.ASCENDING })
    }

    @Test fun generalHifzDirectPagesPreserveExplicitForwardOrder() {
        val result = engine.calculate(
            QuranRangeRequest("general_hifz", "new_hifz", QuranSelection.Pages(486, 488))
        )
        assertEquals(QuranResolvedTraversal.PAGE_ORDER_FORWARD, result.resolvedTraversal)
        assertEquals(3.0, result.exactPages, 0.0)
        assertEquals(486, result.startPage)
        assertEquals(488, result.endPage)
    }

    @Test fun directPagesPreserveDescendingInputOutsideGeneralHifz() {
        val result = engine.calculate(
            QuranRangeRequest("tathbit", "review_near", QuranSelection.Pages(550, 549))
        )
        assertEquals(QuranResolvedTraversal.PAGE_ORDER_REVERSE, result.resolvedTraversal)
        assertEquals(550, result.startPage)
        assertEquals(549, result.endPage)
        assertEquals(2.0, result.exactPages, 0.0)
        assertEquals(30, result.qcfLineKeys.size)
    }
    @Test fun sardPreviewPagesRespectsReverseSurahOrderAndAscendingAyahs() {
        val result = engine.previewPagesFrom(
            start = QuranLocation(114, 6),
            targetPages = 2.0 / 15.0,
            track = "general_hifz",
            activityType = "sard",
            direction = QuranTraversalDirection.REVERSE_SURAH_ORDER,
        )
        assertEquals(QuranLocation(114, 6), result.start)
        assertEquals(QuranLocation(111, 1), result.end)
        assertEquals(QuranResolvedTraversal.REVERSE_SURAH_ORDER, result.resolvedTraversal)
        assertTrue(result.orderedSegments.all { it.ayahDirection == QuranAyahDirection.ASCENDING })
    }

    @Test fun markMembershipUsesCanonicalWordCountAndSelectedAyah() {
        val asset = java.io.File("src/main/assets/quran")
        val realEngine = QuranRangeEngine(
            PackedQcf4LineLayout(java.io.File(asset, "qcf4-layout-v2.bin").readBytes()),
            java.io.File(asset, "mushaf-word-counts-v1.bin").readBytes(),
        )
        val explicit = listOf(QuranSegment(QuranLocation(2, 1), QuranLocation(2, 1)))
        val keys = setOf("2:3", "2:4")
        assertTrue(realEngine.containsMarkedWord("2:1:1", 2, keys, explicit))
        assertTrue(!realEngine.containsMarkedWord("2:1:999", 2, keys, explicit))
        assertTrue(!realEngine.containsMarkedWord("1:1:1", 2, keys, explicit))
        assertTrue(!realEngine.containsMarkedWord("2:2:1", 2, keys, explicit))
        assertTrue(!realEngine.containsMarkedWord("2:1:1", 2, setOf("2:15"), explicit))
        val saved = listOf("114:1-114:6:ascending", "2:1-2:1:ascending", "1:7-1:7:ascending")
        val segments = saved.map { requireNotNull(QuranSegment.parseCompact(it)) }
        assertEquals(saved, segments.map { it.compactKey() })
        assertTrue(realEngine.containsMarkedWord("2:1:1", 2, setOf("604:12", "2:3", "1:8"), segments))
        assertTrue(!realEngine.containsMarkedWord("18:1:1", 293, setOf("604:12", "2:3", "1:8"), segments))
        assertEquals(null, QuranSegment.parseCompact("2:999-2:999:ascending"))

    }
}
