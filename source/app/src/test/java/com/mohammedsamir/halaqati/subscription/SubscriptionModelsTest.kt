package com.mohammedsamir.halaqati.subscription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionModelsTest {

    @Test
    fun featureFlagIsEnabled() {
        assertTrue(SubscriptionV2Feature.ENABLED)
    }

    @Test
    fun subscriptionStateArabicLabelsAreNonBlankAndAccurate() {
        assertEquals("معفى من الرسوم", SubscriptionState.EXEMPT.arabicLabel)
        assertEquals("فترة تجريبية", SubscriptionState.TRIAL.arabicLabel)
        assertEquals("فترة انتقالية", SubscriptionState.TRANSITION.arabicLabel)
        assertEquals("نشط", SubscriptionState.ACTIVE.arabicLabel)
        assertEquals("فترة سماح", SubscriptionState.GRACE.arabicLabel)
        assertEquals("منتهٍ", SubscriptionState.EXPIRED.arabicLabel)
        assertEquals("قيد المراجعة", SubscriptionState.PENDING.arabicLabel)
        SubscriptionState.entries.forEach { state ->
            assertTrue(state.arabicLabel.isNotBlank())
        }
    }

    @Test
    fun subscriptionStateFromWireHandlesCaseAndUnknown() {
        assertEquals(SubscriptionState.EXEMPT, SubscriptionState.fromWire(" EXEMPT "))
        assertEquals(SubscriptionState.ACTIVE, SubscriptionState.fromWire("active"))
        assertEquals(SubscriptionState.PENDING, SubscriptionState.fromWire("Pending"))
        assertEquals(SubscriptionState.EXPIRED, SubscriptionState.fromWire("unknown_value"))
        assertEquals(SubscriptionState.EXPIRED, SubscriptionState.fromWire(null))
    }

    @Test
    fun exemptionScopeParsingAndLabels() {
        assertEquals(ExemptionScope.HALAQA, ExemptionScope.fromWire("halaqa"))
        assertEquals(ExemptionScope.STUDENT, ExemptionScope.fromWire(" STUDENT "))
        assertEquals(ExemptionScope.GUARDIAN, ExemptionScope.fromWire("Guardian"))
        assertEquals(ExemptionScope.STAFF, ExemptionScope.fromWire("staff"))
        assertEquals(ExemptionScope.STAFF, ExemptionScope.fromWire(" STAFF "))
        assertNull(ExemptionScope.fromWire("teacher"))
        assertNull(ExemptionScope.fromWire(""))
        assertNull(ExemptionScope.fromWire(null))

        assertEquals("حلقة", ExemptionScope.HALAQA.arabicLabel)
        assertEquals("طالب", ExemptionScope.STUDENT.arabicLabel)
        assertEquals("ولي أمر", ExemptionScope.GUARDIAN.arabicLabel)
        assertEquals("محفظ / مشرف", ExemptionScope.STAFF.arabicLabel)
        assertEquals("حلقات", ExemptionScope.HALAQA.filterLabel)
        assertEquals("طلاب", ExemptionScope.STUDENT.filterLabel)
        assertEquals("أولياء أمور", ExemptionScope.GUARDIAN.filterLabel)
        assertEquals("الكادر", ExemptionScope.STAFF.filterLabel)
    }

    @Test
    fun exemptionTargetAndStatusDefaults() {
        val target = ExemptionTarget(
            id = "123e4567-e89b-12d3-a456-426614174000",
            label = "حلقة النور",
            subtitle = "حلقة",
        )
        assertEquals("123e4567-e89b-12d3-a456-426614174000", target.id)
        assertEquals("حلقة النور", target.label)
        assertEquals("حلقة", target.subtitle)

        val status = SubscriptionStatus(
            accountId = "acct-1",
            state = SubscriptionState.TRIAL,
        )
        assertEquals(0L, status.priceMinor)
        assertEquals("ILS", status.currency)
        assertTrue(status.quotes.isEmpty())
        assertFalse(status.isExempt)
    }

    @Test
    fun cursorValidationAcceptsIsoTimestampAndUuid() {
        val valid = Cursor.parseOrNull(
            createdAtIso = "2026-12-31T16:30:00Z",
            id = "123e4567-e89b-12d3-a456-426614174000",
        )
        assertNotNull(valid)
        assertTrue(valid?.isValid() == true)

        val validWithOffset = Cursor.parseOrNull(
            createdAtIso = "2026-12-31T16:30:00.123456+02:00",
            id = "550e8400-e29b-41d4-a716-446655440000",
        )
        assertNotNull(validWithOffset)

        assertNull(Cursor.parseOrNull("not-a-date", "123e4567-e89b-12d3-a456-426614174000"))
        assertNull(Cursor.parseOrNull("2026-12-31T16:30:00Z", "not-a-uuid"))
        assertNull(Cursor.parseOrNull("", "123e4567-e89b-12d3-a456-426614174000"))
        assertNull(Cursor.parseOrNull(null, null))
    }

    @Test
    fun durationsAndQuoteFormatting() {
        assertEquals(listOf(1, 3, 6, 12), SubscriptionDurations.SUPPORTED_MONTHS)
        assertEquals("شهر", SubscriptionDurations.monthsLabelAr(1))
        assertEquals("3 أشهر", SubscriptionDurations.monthsLabelAr(3))
        assertEquals("6 أشهر", SubscriptionDurations.monthsLabelAr(6))
        assertEquals("12 شهراً", SubscriptionDurations.monthsLabelAr(12))

        val quote = SubscriptionPlanQuote(
            months = 3,
            currency = "ILS",
            amountMinor = 4550L,
            labelAr = "3 أشهر",
        )
        assertEquals("45.50 ILS", quote.formattedAmount())

        val staffMonthly = SubscriptionPlanQuote(
            months = 1,
            currency = "ILS",
            amountMinor = 2000L,
            labelAr = "شهر",
        )
        assertEquals("20 ILS", staffMonthly.formattedAmount())

        val familyMonthly = SubscriptionPlanQuote(
            months = 1,
            currency = "ILS",
            amountMinor = 500L,
            labelAr = "شهر",
        )
        assertEquals("5 ILS", familyMonthly.formattedAmount())

        val paddedFraction = SubscriptionPlanQuote(
            months = 1,
            currency = "ILS",
            amountMinor = 505L,
            labelAr = "شهر",
        )
        assertEquals("5.05 ILS", paddedFraction.formattedAmount())
    }
}
