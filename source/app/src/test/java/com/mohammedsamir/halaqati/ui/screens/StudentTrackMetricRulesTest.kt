package com.mohammedsamir.halaqati.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StudentTrackMetricRulesTest {
    @Test
    fun tathbitStudentCardDisplaysOnlyTathbitAndAbsence() {
        val metrics = StudentTrackMetricRules.card(
            track = "tathbit",
            hifzPages = "11 ص",
            tathbitPages = "8 ص",
            reviewPages = "6 ص",
            absences = "2",
        )
        assertEquals(listOf("تثبيت", "غياب"), metrics.map { it.label })
        assertEquals(listOf("8 ص", "2"), metrics.map { it.value })
        assertFalse(metrics.any { it.label == "مراجعة" })
    }

    @Test
    fun tathbitStudentDetailsDisplaysTathbitButNotReviewOrSard() {
        val metrics = StudentTrackMetricRules.detail(
            track = "tathbit",
            hifzPages = "11 ص",
            tathbitPages = "8 ص",
            reviewPages = "6 ص",
            sardPages = "5 ص",
        )
        assertEquals(listOf(StudentTrackMetric("تثبيت الشهر", "8 ص")), metrics)
    }

    @Test
    fun generalHifzCardAndDetailsKeepTheirExistingMetrics() {
        val card = StudentTrackMetricRules.card("general_hifz", "11 ص", "8 ص", "6 ص", "2")
        val detail = StudentTrackMetricRules.detail("general_hifz", "11 ص", "8 ص", "6 ص", "5 ص")
        assertEquals(listOf("حفظ", "مراجعة", "غياب"), card.map { it.label })
        assertEquals(listOf("حفظ الشهر", "مراجعة", "سرد"), detail.map { it.label })
        assertEquals("11 ص", card.first().value)
        assertEquals("5 ص", detail.last().value)
    }
}
