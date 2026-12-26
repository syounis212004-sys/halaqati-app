package com.mohammedsamir.halaqati.ui.sessions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionDisplayRulesTest {

    @Test
    fun formatArabicSessionDate_formatsIsoWithWeekday() {
        assertEquals(
            "الخميس، 24 ديسمبر 2026",
            SessionDisplayRules.formatArabicSessionDate("2026-12-24", includeWeekday = true),
        )
    }

    @Test
    fun formatArabicSessionDate_normalizesReversedDayMonthYear() {
        assertEquals(
            "30 نوفمبر 2026",
            SessionDisplayRules.formatArabicSessionDate("30-11-2026", includeWeekday = false),
        )
    }

    @Test
    fun formatArabicSessionDate_fallsBackSafelyOnInvalidInput() {
        assertEquals("تاريخ غير معروف", SessionDisplayRules.formatArabicSessionDate("  تاريخ غير معروف  "))
        assertEquals("", SessionDisplayRules.formatArabicSessionDate(""))
    }

    @Test
    fun sessionStatusBadge_mapsOpenClosedAndArchived() {
        assertEquals("نشطة" to "success", SessionDisplayRules.sessionStatusBadge("open", archived = false))
        assertEquals("منتهية" to "warning", SessionDisplayRules.sessionStatusBadge("closed", archived = false))
        assertEquals("منتهية" to "warning", SessionDisplayRules.sessionStatusBadge("منتهية", archived = false))
        assertEquals("مؤرشفة" to "neutral", SessionDisplayRules.sessionStatusBadge("open", archived = true))
    }

    @Test
    fun studentTrackLabel_preservesExactlyTwoTracks() {
        assertEquals("مسار التثبيت", SessionDisplayRules.studentTrackLabel("tathbit"))
        assertEquals("مسار التثبيت", SessionDisplayRules.studentTrackLabel("تثبيت"))
        assertEquals("مسار الحفظ العام", SessionDisplayRules.studentTrackLabel("general_hifz"))
        assertEquals("مسار الحفظ العام", SessionDisplayRules.studentTrackLabel(null))
    }

    @Test
    fun structuredQuranRange_buildsTwoEndpointRangeAndReturnsNullWhenIncomplete() {
        val names = mapOf(51 to "الذاريات", 50 to "ق")
        val range = SessionDisplayRules.structuredQuranRange(51, 31, 50, 38) { names[it] ?: "سورة $it" }
        assertEquals(
            SessionDisplayRules.StructuredRange(
                fromSurah = "الذاريات",
                fromAyah = 31,
                toSurah = "ق",
                toAyah = 38,
            ),
            range,
        )
        assertNull(SessionDisplayRules.structuredQuranRange(null, 31, 50, 38) { "سورة $it" })
        assertNull(SessionDisplayRules.structuredQuranRange(51, 0, 50, 38) { "سورة $it" })
    }
}
