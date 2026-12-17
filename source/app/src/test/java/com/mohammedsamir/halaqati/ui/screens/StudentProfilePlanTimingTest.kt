package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.model.PlanRow
import com.mohammedsamir.halaqati.model.Student
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class StudentProfilePlanTimingTest {
    private val today = LocalDate.of(2026, 12, 17)
    private val student = Student(
        id = "st-1", fullName = "Test Student",
        track = "tathbit", halaqaId = "h-1"
    )

    private fun plan(
        id: String, start: String, end: String, status: String = "active",
        type: String = "tathbit", studentId: String? = "st-1"
    ) = PlanRow(
        id = id, halaqaId = "h-1", scopeType = "student", studentId = studentId,
        categoryId = null, parentPlanId = null, type = type, reviewTier = "none",
        target = 604.0, status = status, startDate = start, endDate = end,
        title = "Test"
    )

    @Test fun futureTathbitPlanRemainsVisibleBeforeStartDate() {
        val original = plan("original", "2026-12-20", "2027-03-01")
        assertEquals(original, StudentProfilePlanTiming.nextUpcoming(listOf(original), student, today))
    }

    @Test fun archivedMonthlyDuplicateIsIgnored() {
        val original = plan("original", "2026-12-20", "2027-03-01")
        val duplicate = plan("rollover", "2026-12-01", "2026-12-31", status = "archived")
        assertEquals(original, StudentProfilePlanTiming.nextUpcoming(listOf(duplicate, original), student, today))
    }

    @Test fun noFuturePlanFromWrongStudentOrTrack() {
        val others = listOf(
            plan("wrong-owner", "2026-12-20", "2027-03-01", studentId = "st-2"),
            plan("hifz", "2026-12-20", "2027-03-01", type = "hifz"),
        )
        assertNull(StudentProfilePlanTiming.nextUpcoming(others, student, today))
    }

    @Test fun upcomingPlanStopsBeingUpcomingOnStart() {
        val original = plan("original", "2026-12-20", "2027-03-01")
        assertNull(StudentProfilePlanTiming.nextUpcoming(listOf(original), student, LocalDate.of(2026,12,20)))
    }
}
