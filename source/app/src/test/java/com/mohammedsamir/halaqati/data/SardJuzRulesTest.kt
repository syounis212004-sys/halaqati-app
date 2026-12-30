package com.mohammedsamir.halaqati.data

import com.mohammedsamir.halaqati.model.RecitationRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SardJuzRulesTest {
    private fun sardRow(startPage: Int?, endPage: Int?, activityType: String = "sard") = RecitationRow(
        id = "r-$startPage-$endPage-$activityType",
        sessionId = "s-1",
        studentId = "st-1",
        activityType = activityType,
        startPage = startPage,
        endPage = endPage,
        mistakes = 0,
        prompts = 0,
    )

    @Test fun standardMadaniJuzBoundariesCoverAll604Pages() {
        val covered = mutableSetOf<Int>()
        for (juz in 1..30) {
            val range = SardJuzRules.pageRangeOf(juz)!!
            for (p in range) {
                assertTrue("Duplicate page $p in juz $juz", covered.add(p))
            }
        }
        assertEquals(604, covered.size)
        assertEquals(1..21, SardJuzRules.pageRangeOf(1))
        assertEquals(582..604, SardJuzRules.pageRangeOf(30))
    }

    @Test fun suggestsFullJuzOnlyWhenAllPagesCoveredAndNotApproved() {
        val rows = listOf(
            sardRow(startPage = 582, endPage = 595),
            sardRow(startPage = 596, endPage = 604),
            sardRow(startPage = 1, endPage = 21, activityType = "hifz"),
        )
        assertEquals(listOf(30), SardJuzRules.readyForApproval(rows, approvedJuzs = emptySet()))
        assertEquals(emptyList<Int>(), SardJuzRules.readyForApproval(rows, approvedJuzs = setOf(30)))
    }

    @Test fun reverseOrderPageRangeIsNormalized() {
        val rows = listOf(sardRow(startPage = 604, endPage = 582))
        assertEquals(listOf(30), SardJuzRules.readyForApproval(rows, approvedJuzs = emptySet()))
    }
}
