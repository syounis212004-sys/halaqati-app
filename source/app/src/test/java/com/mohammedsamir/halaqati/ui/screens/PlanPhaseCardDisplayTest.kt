package com.mohammedsamir.halaqati.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanPhaseCardDisplayTest {
    @Test fun sardDatesAreIndependentOfHifzEnd() {
        assertEquals("من \u206623/12\u2069 إلى \u206631/12\u2069",
            PlanPhaseCardDisplay.dateLabel("2026-12-23", "2026-12-31", null, null))
        assertEquals("من \u206601/12\u2069 إلى \u206622/12\u2069",
            PlanPhaseCardDisplay.dateLabel("2026-12-01", "2026-12-22", null, null))
    }

    @Test fun respectsIndividualOverridesAndCrossYearDates() {
        assertEquals("من \u206625/12/2026\u2069 إلى \u206605/01/2027\u2069",
            PlanPhaseCardDisplay.dateLabel("2026-12-23", "2026-12-31", "2026-12-25", "2027-01-05"))
    }

    @Test fun serializedNullOverridesUseTheConfiguredPhaseDates() {
        assertEquals("من \u206601/12\u2069 إلى \u206622/12\u2069",
            PlanPhaseCardDisplay.dateLabel("2026-12-01", "2026-12-22", "null", "null"))
        assertEquals("من \u206623/12\u2069 إلى \u206631/12\u2069",
            PlanPhaseCardDisplay.dateLabel("2026-12-23", "2026-12-31", "", "null"))
    }

    @Test fun oneValidOverrideRemainsEffective() {
        assertEquals("من \u206625/12\u2069 إلى \u206631/12\u2069",
            PlanPhaseCardDisplay.dateLabel("2026-12-23", "2026-12-31", "2026-12-25", "null"))
    }

    @Test fun invalidDatesDoNotInventARange() {
        assertEquals("تواريخ غير متاحة", PlanPhaseCardDisplay.dateLabel("2026-12-23", "2026-12-22", null, null))
    }

    @Test fun phaseTargetUsesRealConfiguredGoalAndOverride() {
        assertEquals(50.0, PlanPhaseCardDisplay.targetPages(50.0, null, "pages", 50.0, null)!!, .001)
        assertEquals(32.0, PlanPhaseCardDisplay.targetPages(25.0, 30.0, "pages", null, 2.0)!!, .001)
        assertNull(PlanPhaseCardDisplay.targetPages(null, null, "open", null, null))
    }
}
