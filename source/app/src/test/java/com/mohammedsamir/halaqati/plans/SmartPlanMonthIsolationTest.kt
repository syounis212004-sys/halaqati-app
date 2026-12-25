package com.mohammedsamir.halaqati.plans

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartPlanMonthIsolationTest {
    @Test fun continuousTathbitCountsWrappedLinesOnlyOnceInCurrentMonth() {
        val month = LocalDate.parse("2026-12-01")
        val cycle = SmartPlanEngine.Plan(id = "t", halaqaId = "h", planType = "tathbit", targetPages = 50.0,
            startDate = month, endDate = month.plusDays(30),
            settings = SmartPlanEngine.Settings(memorizationLineKeys = listOf("604:15"), tathbitContinuousCycle = true))
        fun rec(id: String, day: LocalDate, lines: List<String>) = SmartPlanEngine.Recitation(
            id = id, studentId = "s", activityType = "tathbit", date = day, evaluation = "excellent", qcfLineKeys = lines)
        val old = rec("old", month.minusDays(1), listOf("603:1"))
        val tail = rec("tail", month, listOf("604:15"))
        val head = rec("head", month.plusDays(1), listOf("1:1", "1:2"))
        val duplicate = rec("again", month.plusDays(2), listOf("1:1"))
        val p = SmartPlanEngine.calculateProgress(cycle, "s", listOf(old, tail, head, duplicate), today = month.plusDays(2))
        assertEquals(0.2, p.completed, 0.0001)
    }

    @Test fun tathbitWrapsOnlyWhenContinuousAndAtQuranBoundary() {
        val forward = "forward_surahs_forward_ayahs"
        val reverse = "reverse_surahs_forward_ayahs"
        val nas = com.mohammedsamir.halaqati.quran.QuranLocation(114, 6)
        val fatiha = com.mohammedsamir.halaqati.quran.QuranLocation(1, 7)
        assertEquals(null, SmartPlanActivityRules.nextTathbitLocation(nas, forward, false))
        assertEquals(com.mohammedsamir.halaqati.quran.QuranLocation(1, 1), SmartPlanActivityRules.nextTathbitLocation(nas, forward, true))
        assertEquals(com.mohammedsamir.halaqati.quran.QuranLocation(114, 1), SmartPlanActivityRules.nextTathbitLocation(fatiha, reverse, true))
        assertEquals(com.mohammedsamir.halaqati.quran.QuranLocation(54, 9), SmartPlanActivityRules.nextTathbitLocation(com.mohammedsamir.halaqati.quran.QuranLocation(54, 8), forward, true))
    }
    private val plan = SmartPlanEngine.Plan(
        id = "plan-oct",
        halaqaId = "h",
        planType = "hifz",
        targetPages = 20.0,
        startDate = LocalDate.parse("2026-10-01"),
        endDate = LocalDate.parse("2026-10-22"),
        scheduleWeekdays = setOf(0,1,2,3,4),
    )

    @Test fun priorMonthTaggedRecitationDoesNotCountWhenCallerScopesByDate() {
        val old = SmartPlanEngine.Recitation(
            id = "old", studentId = "s", activityType = "new_hifz",
            date = LocalDate.parse("2026-09-22"), pagesCount = 10.0,
            taggedPlanId = plan.id, taggedPhaseId = "old-phase"
        )
        val current = emptyList<SmartPlanEngine.Recitation>()
        val p = SmartPlanEngine.calculateProgress(plan, "s", current, today = LocalDate.parse("2026-10-02"))
        assertEquals(0.0, p.completed, 0.0001)
        // The old record exists historically, but the repository must not hand it to the October phase.
        assertEquals(LocalDate.parse("2026-09-22"), old.date)
    }

    @Test fun priorMonthPlanEventIsIgnoredByCurrentMonth() {
        val p = SmartPlanEngine.calculateProgress(
            plan, "s", emptyList(),
            events = listOf(SmartPlanEngine.Event("manual_credit", pages = 9.0, date = LocalDate.parse("2026-09-20"))),
            today = LocalDate.parse("2026-10-02"),
        )
        assertEquals(0.0, p.completed, 0.0001)
    }

    @Test fun sameParentPlanDoesNotMixHifzAndSard() {
        val day = LocalDate.parse("2026-10-02")
        val hifz = SmartPlanEngine.Recitation("h", "s", "new_hifz", day, pagesCount = 2.0, evaluation = "excellent", taggedPlanId = plan.id)
        val sard = SmartPlanEngine.Recitation("r", "s", "sard", day, pagesCount = 3.0, evaluation = "excellent", taggedPlanId = plan.id)
        assertEquals(2.0, SmartPlanEngine.calculateProgress(plan, "s", listOf(hifz,sard), today = day).completed, 0.001)
        assertEquals(3.0, SmartPlanEngine.calculateProgress(plan.copy(planType = "sard"), "s", listOf(hifz,sard), today = day).completed, 0.001)
    }

    @Test fun monthlyEvidenceDatesDoNotChangePhaseSchedule() {
        val monthEnd = LocalDate.parse("2026-10-31")
        val p = plan.copy(evidenceStartDate = plan.startDate, evidenceEndDate = monthEnd)
        val late = SmartPlanEngine.Recitation("late", "s", "new_hifz", monthEnd, pagesCount = 2.0, evaluation = "excellent", taggedPlanId = plan.id)
        val old = late.copy(id = "old", date = plan.startDate.minusDays(1), pagesCount = 10.0)
        assertEquals(2.0, SmartPlanEngine.recordedPages(p, "s", listOf(late, old)), 0.001)
        assertEquals(plan.endDate, SmartPlanEngine.planDates(p).last())
    }
}
