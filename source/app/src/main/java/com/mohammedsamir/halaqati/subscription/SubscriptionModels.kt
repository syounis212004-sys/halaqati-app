package com.mohammedsamir.halaqati.subscription

/**
 * Compile-time feature gate for Subscription V2.
 * Activated against the live Supabase RPC schema (`20261231_subscription_v2_live_activation.sql`).
 */
object SubscriptionV2Feature {
    const val ENABLED: Boolean = true
}

/**
 * Effective subscription states returned by the server billing authority.
 *
 * Never inferred or mutated optimistically on the client.
 */
enum class SubscriptionState(val wireValue: String) {
    EXEMPT("exempt"),
    TRIAL("trial"),
    TRANSITION("transition"),
    ACTIVE("active"),
    GRACE("grace"),
    EXPIRED("expired"),
    PENDING("pending"),
    ACCOUNT_RESTRICTED("account_restricted");

    val arabicLabel: String
        get() = when (this) {
            EXEMPT -> "معفى من الرسوم"
            TRIAL -> "فترة تجريبية"
            TRANSITION -> "فترة انتقالية"
            ACTIVE -> "نشط"
            GRACE -> "فترة سماح"
            EXPIRED -> "منتهٍ"
            PENDING -> "قيد المراجعة"
            ACCOUNT_RESTRICTED -> "حساب مقيد"
        }

    val statusKind: String
        get() = when (this) {
            EXEMPT -> "info"
            TRIAL -> "info"
            TRANSITION -> "warning"
            ACTIVE -> "success"
            GRACE -> "warning"
            EXPIRED -> "danger"
            PENDING -> "warning"
            ACCOUNT_RESTRICTED -> "danger"
        }

    val isReadOnly: Boolean
        get() = this == EXPIRED || this == ACCOUNT_RESTRICTED

    companion object {
        fun fromWire(raw: String?): SubscriptionState {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == key } ?: EXPIRED
        }
    }
}

/**
 * Payment request workflow state returned by the server billing authority.
 *
 * Distinct from [SubscriptionState] so request review lifecycle never collides
 * with account entitlement state.
 */
enum class PaymentRequestState(val wireValue: String) {
    PENDING("pending"),
    APPROVED("approved"),
    REJECTED("rejected"),
    UNKNOWN("unknown");

    val arabicLabel: String
        get() = when (this) {
            PENDING -> "قيد المراجعة"
            APPROVED -> "معتمد"
            REJECTED -> "مرفوض"
            UNKNOWN -> "غير معروف"
        }

    val statusKind: String
        get() = when (this) {
            PENDING -> "warning"
            APPROVED -> "success"
            REJECTED -> "danger"
            UNKNOWN -> "neutral"
        }

    companion object {
        fun fromWire(raw: String?): PaymentRequestState {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it != UNKNOWN && it.wireValue == key } ?: UNKNOWN
        }
    }
}

/**
 * Account-based fee exemption scopes.
 *
 * Exemption resolution precedence (enforced server-side by `billing.resolve_account_exemption`):
 * 1. Direct account exemption (`guardian`, `student`, or `staff`).
 *    - Student accounts are independent: their exemption/subscription is evaluated on their own account.
 *    - Guardian exemption covers the guardian account without altering any linked student's independent account.
 * 2. Active halaqa exemption covering teachers assigned to that halaqa and students linked to it.
 * 3. Otherwise NULL (no exemption).
 */
enum class ExemptionScope(val wireValue: String) {
    HALAQA("halaqa"),
    STUDENT("student"),
    GUARDIAN("guardian"),
    STAFF("staff");

    val arabicLabel: String
        get() = when (this) {
            HALAQA -> "حلقة"
            STUDENT -> "طالب"
            GUARDIAN -> "ولي أمر"
            STAFF -> "محفظ / مشرف"
        }

    val filterLabel: String
        get() = when (this) {
            HALAQA -> "حلقات"
            STUDENT -> "طلاب"
            GUARDIAN -> "أولياء أمور"
            STAFF -> "الكادر"
        }

    companion object {
        fun fromWire(raw: String?): ExemptionScope? {
            val key = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.wireValue == key }
        }
    }
}

/**
 * Search result returned by `sub_v2_search_exemption_targets` so the owner picks a real entity by name.
 */
data class ExemptionTarget(
    val id: String,
    val label: String,
    val subtitle: String,
)

/**
 * Resolution precedence note exposed for UI/documentation parity with the server RPC.
 */
object ExemptionPrecedence {
    const val SUMMARY_AR: String =
        "تُفحص الإعفاءات المباشرة على الحساب أولاً (ولي الأمر / الكادر / الطالب المستقل)، ثم إعفاء الحلقة النشط. " +
            "حساب الطالب مستقل، وإعفاء ولي الأمر لا يغيّر حالة حساب الطالب المستقل."
}

/**
 * Server-returned authoritative subscription status for the signed-in account.
 */
data class SubscriptionStatus(
    val accountId: String,
    val state: SubscriptionState,
    val activeUntilIso: String? = null,
    val graceUntilIso: String? = null,
    val daysRemaining: Int? = null,
    val exemptionScope: ExemptionScope? = null,
    val exemptionReason: String? = null,
    val exemptionExpiresAtIso: String? = null,
    val pendingRequestId: String? = null,
    val serverUpdatedAtIso: String? = null,
    val priceMinor: Long = 0L,
    val currency: String = "ILS",
    val quotes: List<SubscriptionPlanQuote> = emptyList(),
    val trialStartIso: String? = null,
    val trialEndIso: String? = null,
    val transitionStartIso: String? = null,
    val transitionEndIso: String? = null,
    val paidStartIso: String? = null,
    val paidEndIso: String? = null,
    val scheduled: Boolean = false,
    val latestRequest: SubscriptionRequest? = null,
    val pendingRequest: SubscriptionRequest? = null,
) {
    val isExempt: Boolean
        get() = state == SubscriptionState.EXEMPT || exemptionScope != null
}

/**
 * Server-calculated price quote for a given duration in months.
 */
data class SubscriptionPlanQuote(
    val months: Int,
    val currency: String,
    val amountMinor: Long,
    val labelAr: String,
) {
    fun formattedAmount(): String {
        val major = amountMinor / 100
        val minor = kotlin.math.abs(amountMinor % 100)
        val fraction = if (minor == 0L) "" else ".${minor.toString().padStart(2, '0')}"
        return "$major$fraction $currency"
    }
}

/**
 * Manual transfer subscription payment request (user history or owner review queue).
 */
data class SubscriptionRequest(
    val id: String,
    val accountId: String,
    val requesterName: String,
    val requesterRoleLabel: String,
    val months: Int,
    val currency: String,
    val amountMinor: Long,
    val referenceCode: String?,
    val receiptObjectPath: String?,
    val status: PaymentRequestState,
    val note: String?,
    val rejectionReason: String?,
    val createdAtIso: String,
    val reviewedAtIso: String? = null,
    val receiptVerified: Boolean = false,
    val receiptDuplicateCount: Int = 0,
    val receiptSizeBytes: Int? = null,
    val receiptPurgedAtIso: String? = null,
    val paymentMethodId: String? = null,
    val paymentMethodTitle: String? = null,
    val senderInfo: String? = null,
)

/**
 * Owner-managed payment destination (wallet or bank account) displayed in the transfer step.
 */
data class PaymentMethod(
    val id: String,
    val code: String,
    val kind: String, // "wallet" | "bank"
    val titleAr: String,
    val accountName: String = "",
    val accountValue: String = "",
    val branchOrNote: String = "",
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
) {
    val isBank: Boolean get() = kind.equals("bank", ignoreCase = true)
    val isConfigured: Boolean get() = accountValue.isNotBlank()
}

/**
 * Public payer-facing payment configuration fetched from server.
 */
data class PaymentConfig(
    val methods: List<PaymentMethod> = emptyList(),
    val supportWhatsapp: String? = null,
)

/**
 * Quick preset exemption reasons shown to platform owner in GrantExemptionDialog.
 */
object ExemptionReasonPresets {
    const val DEFAULT_OWNER_ORDER = "معفى من الرسوم بأمر من مسؤول النظام"
    val ALL: List<String> = listOf(
        DEFAULT_OWNER_ORDER,
        "معفى بسبب تبرع كريم",
        "كفالة طالب / حالة خاصة",
        "كادر متطوع في الحلقات",
    )
}

/**
 * Storage utilization summary for subscription receipt images (owner-only).
 */
data class ReceiptStorageStats(
    val activeCount: Int = 0,
    val decidedActiveCount: Int = 0,
    val purgeable30dCount: Int = 0,
    val purgedCount: Int = 0,
    val totalBytes: Long = 0L,
    val purgeableBytes: Long = 0L,
)

/**
 * Shared client/server receipt image budget constants.
 */
object ReceiptImageLimits {
    /** Target upper bound for compressed receipt JPEG uploads (20 KB). */
    const val TARGET_MAX_BYTES: Int = 20 * 1024

    /** Hard cap matching Storage bucket & Edge Function policy (256 KB). */
    const val HARD_MAX_BYTES: Int = 256 * 1024

    /** Default retention period before decided receipt images become eligible for cleanup. */
    const val AUTO_PURGE_DAYS: Int = 30

    /** Formats a byte count concisely in Arabic KB (minimum 1 KB for non-empty files). */
    fun formatKbAr(bytes: Long): String {
        if (bytes <= 0L) return "0 ك.ب"
        val kb = ((bytes + 1023L) / 1024L).coerceAtLeast(1L)
        return "$kb ك.ب"
    }
}

/**
 * Fee exemption row managed exclusively by the platform owner.
 */
data class FeeExemption(
    val id: String,
    val scope: ExemptionScope,
    val targetId: String,
    val targetLabel: String,
    val reason: String,
    val expiresAtIso: String? = null,
    val grantedAtIso: String,
    val grantedBy: String? = null,
    val revokedAtIso: String? = null,
) {
    val isActive: Boolean
        get() = revokedAtIso.isNullOrBlank()
}

/**
 * Keyset pagination cursor returned by server billing RPCs.
 */
data class Cursor(
    val createdAtIso: String,
    val id: String,
) {
    fun isValid(): Boolean =
        createdAtIso.isNotBlank() &&
            id.isNotBlank() &&
            ISO_TIMESTAMP_PATTERN.matches(createdAtIso.trim()) &&
            UUID_PATTERN.matches(id.trim())

    companion object {
        private val ISO_TIMESTAMP_PATTERN = Regex(
            "^\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?(Z|[+-]\\d{2}:?\\d{2})?$"
        )
        private val UUID_PATTERN = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
        )

        fun parseOrNull(createdAtIso: String?, id: String?): Cursor? {
            if (createdAtIso.isNullOrBlank() || id.isNullOrBlank()) return null
            val candidate = Cursor(createdAtIso = createdAtIso.trim(), id = id.trim())
            return if (candidate.isValid()) candidate else null
        }
    }
}

/**
 * Generic keyset-paginated response from billing list RPCs.
 */
data class CursorPage<T>(
    val items: List<T>,
    val nextCursor: Cursor?,
)

/**
 * Allowed subscription durations requested in the 3-step guided payment flow.
 */
object SubscriptionDurations {
    val SUPPORTED_MONTHS: List<Int> = listOf(1, 3, 6, 12)

    fun monthsLabelAr(months: Int): String = when (months) {
        1 -> "شهر"
        2 -> "شهران"
        in 3..10 -> "$months أشهر"
        else -> "$months شهراً"
    }
}
