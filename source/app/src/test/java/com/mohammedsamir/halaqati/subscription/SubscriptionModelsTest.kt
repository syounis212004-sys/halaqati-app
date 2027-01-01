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
        assertEquals("حساب مقيد", SubscriptionState.ACCOUNT_RESTRICTED.arabicLabel)
        SubscriptionState.entries.forEach { state ->
            assertTrue(state.arabicLabel.isNotBlank())
        }
    }

    @Test
    fun subscriptionStateFromWireHandlesCaseAndUnknown() {
        assertEquals(SubscriptionState.EXEMPT, SubscriptionState.fromWire(" EXEMPT "))
        assertEquals(SubscriptionState.ACTIVE, SubscriptionState.fromWire("active"))
        assertEquals(SubscriptionState.PENDING, SubscriptionState.fromWire("Pending"))
        assertEquals(SubscriptionState.ACCOUNT_RESTRICTED, SubscriptionState.fromWire("account_restricted"))
        assertEquals(SubscriptionState.ACCOUNT_RESTRICTED, SubscriptionState.fromWire(" ACCOUNT_RESTRICTED "))
        assertEquals(SubscriptionState.EXPIRED, SubscriptionState.fromWire("unknown_value"))
        assertEquals(SubscriptionState.EXPIRED, SubscriptionState.fromWire(null))
    }

    @Test
    fun accountRestrictedIsReadOnlyWithDangerKind() {
        assertTrue(SubscriptionState.ACCOUNT_RESTRICTED.isReadOnly)
        assertEquals("danger", SubscriptionState.ACCOUNT_RESTRICTED.statusKind)
        assertTrue(SubscriptionState.EXPIRED.isReadOnly)
        assertFalse(SubscriptionState.ACTIVE.isReadOnly)
        assertFalse(SubscriptionState.TRIAL.isReadOnly)
        assertFalse(SubscriptionState.EXEMPT.isReadOnly)
    }

    @Test
    fun paymentRequestStateParsingLabelsAndStatusKinds() {
        assertEquals(PaymentRequestState.PENDING, PaymentRequestState.fromWire("pending"))
        assertEquals(PaymentRequestState.PENDING, PaymentRequestState.fromWire(" PENDING "))
        assertEquals(PaymentRequestState.APPROVED, PaymentRequestState.fromWire("approved"))
        assertEquals(PaymentRequestState.REJECTED, PaymentRequestState.fromWire("Rejected"))
        assertEquals(PaymentRequestState.UNKNOWN, PaymentRequestState.fromWire("something_else"))
        assertEquals(PaymentRequestState.UNKNOWN, PaymentRequestState.fromWire(""))
        assertEquals(PaymentRequestState.UNKNOWN, PaymentRequestState.fromWire(null))

        assertEquals("قيد المراجعة", PaymentRequestState.PENDING.arabicLabel)
        assertEquals("معتمد", PaymentRequestState.APPROVED.arabicLabel)
        assertEquals("مرفوض", PaymentRequestState.REJECTED.arabicLabel)
        assertEquals("غير معروف", PaymentRequestState.UNKNOWN.arabicLabel)

        assertEquals("warning", PaymentRequestState.PENDING.statusKind)
        assertEquals("success", PaymentRequestState.APPROVED.statusKind)
        assertEquals("danger", PaymentRequestState.REJECTED.statusKind)
        assertEquals("neutral", PaymentRequestState.UNKNOWN.statusKind)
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
        assertFalse(status.scheduled)
        assertNull(status.trialStartIso)
        assertNull(status.trialEndIso)
        assertNull(status.transitionStartIso)
        assertNull(status.transitionEndIso)
        assertNull(status.paidStartIso)
        assertNull(status.paidEndIso)
        assertNull(status.latestRequest)
        assertNull(status.pendingRequest)
    }

    @Test
    fun subscriptionStatusScheduledAndWindowFields() {
        val rejected = SubscriptionRequest(
            id = "req-1",
            accountId = "acct-1",
            requesterName = "أحمد",
            requesterRoleLabel = "محفظ",
            months = 1,
            currency = "ILS",
            amountMinor = 2000L,
            referenceCode = "REF123",
            receiptObjectPath = null,
            status = PaymentRequestState.REJECTED,
            note = null,
            rejectionReason = "رقم المرجع غير مطابق",
            createdAtIso = "2026-12-30T10:00:00Z",
        )
        val status = SubscriptionStatus(
            accountId = "acct-1",
            state = SubscriptionState.TRIAL,
            trialStartIso = "2026-12-01T00:00:00Z",
            trialEndIso = "2027-01-01T00:00:00Z",
            transitionStartIso = "2027-01-01T00:00:00Z",
            transitionEndIso = "2027-01-08T00:00:00Z",
            paidStartIso = "2027-01-08T00:00:00Z",
            paidEndIso = "2027-04-08T00:00:00Z",
            scheduled = true,
            latestRequest = rejected,
        )
        assertTrue(status.scheduled)
        assertEquals(SubscriptionState.TRIAL, status.state)
        assertEquals("2027-01-08T00:00:00Z", status.paidStartIso)
        assertEquals(PaymentRequestState.REJECTED, status.latestRequest?.status)
        assertEquals("رقم المرجع غير مطابق", status.latestRequest?.rejectionReason)
    }

    @Test
    fun subscriptionStoreStatusFlowUpdatesAndClearsAtomically() {
        SubscriptionStore.clearAll()
        assertTrue(SubscriptionStore.statusFlow.value.isEmpty())

        val statusA = SubscriptionStatus(accountId = "owner-a", state = SubscriptionState.ACTIVE)
        val statusB = SubscriptionStatus(accountId = "owner-b", state = SubscriptionState.ACCOUNT_RESTRICTED)

        SubscriptionStore.putStatus("", statusA)
        assertTrue(SubscriptionStore.statusFlow.value.isEmpty())

        SubscriptionStore.putStatus("owner-a", statusA)
        SubscriptionStore.putStatus("owner-b", statusB)
        assertEquals(2, SubscriptionStore.statusFlow.value.size)
        assertEquals(statusA, SubscriptionStore.getStatus("owner-a"))
        assertEquals(statusB, SubscriptionStore.statusFlow.value["owner-b"])

        SubscriptionStore.invalidateOwner("owner-a")
        assertNull(SubscriptionStore.getStatus("owner-a"))
        assertNull(SubscriptionStore.statusFlow.value["owner-a"])
        assertEquals(statusB, SubscriptionStore.statusFlow.value["owner-b"])

        SubscriptionStore.clearAll()
        assertTrue(SubscriptionStore.statusFlow.value.isEmpty())
        assertNull(SubscriptionStore.getStatus("owner-b"))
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

    @Test
    fun receiptVerificationFieldsAndStorageLimits() {
        val pending = SubscriptionRequest(
            id = "req-verify-1",
            accountId = "acct-1",
            requesterName = "سعيد",
            requesterRoleLabel = "ولي أمر",
            months = 1,
            currency = "ILS",
            amountMinor = 500L,
            referenceCode = null,
            receiptObjectPath = "acct-1/key-1/receipt.jpg",
            status = PaymentRequestState.PENDING,
            note = null,
            rejectionReason = null,
            createdAtIso = "2026-12-31T10:00:00Z",
            receiptVerified = true,
            receiptDuplicateCount = 2,
            receiptSizeBytes = 15_360,
            receiptPurgedAtIso = null,
        )
        assertTrue(pending.receiptVerified)
        assertEquals(2, pending.receiptDuplicateCount)
        assertEquals(15_360, pending.receiptSizeBytes)
        assertNull(pending.receiptPurgedAtIso)

        val stats = ReceiptStorageStats(
            activeCount = 4,
            decidedActiveCount = 3,
            purgeable30dCount = 2,
            purgedCount = 7,
            totalBytes = 61_440L,
            purgeableBytes = 30_720L,
        )
        assertEquals(4, stats.activeCount)
        assertEquals(2, stats.purgeable30dCount)

        assertEquals(20 * 1024, ReceiptImageLimits.TARGET_MAX_BYTES)
        assertEquals(256 * 1024, ReceiptImageLimits.HARD_MAX_BYTES)
        assertEquals(30, ReceiptImageLimits.AUTO_PURGE_DAYS)
        assertEquals("0 ك.ب", ReceiptImageLimits.formatKbAr(0L))
        assertEquals("1 ك.ب", ReceiptImageLimits.formatKbAr(1L))
        assertEquals("15 ك.ب", ReceiptImageLimits.formatKbAr(15_360L))
        assertEquals("16 ك.ب", ReceiptImageLimits.formatKbAr(15_361L))
    }

    @Test
    fun paymentMethodsAndExemptionPresets() {
        val wallet = PaymentMethod(
            id = "pm-1",
            code = "jawwal_pay",
            kind = "wallet",
            titleAr = "محفظة جوال باي",
            accountName = "حلقاتي",
            accountValue = "0599000000",
        )
        assertFalse(wallet.isBank)
        assertTrue(wallet.isConfigured)

        val bank = PaymentMethod(
            id = "pm-2",
            code = "bank_of_palestine",
            kind = "bank",
            titleAr = "بنك فلسطين",
            accountValue = "",
        )
        assertTrue(bank.isBank)
        assertFalse(bank.isConfigured)

        assertTrue(ExemptionReasonPresets.ALL.contains(ExemptionReasonPresets.DEFAULT_OWNER_ORDER))
        assertTrue(ExemptionReasonPresets.ALL.any { it.contains("تبرع كريم") })
    }
}
