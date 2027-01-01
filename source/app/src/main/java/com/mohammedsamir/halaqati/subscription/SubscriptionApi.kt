package com.mohammedsamir.halaqati.subscription

import com.mohammedsamir.halaqati.data.AppGraph
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Thin, online-only RPC transport for Subscription V2.
 *
 * Security and durability invariants:
 * - Every call requires live connectivity (`AppGraph.repo.online()`) — never queued to the educational Outbox.
 * - Never mutates local entitlements optimistically; server responses are authoritative.
 * - Never uses `service_role`; all authorization is enforced server-side via authenticated JWT + RLS/RPC checks.
 * - Mutation calls accept a caller-preserved `UUID` idempotency key so retries never duplicate requests or grants.
 */
object SubscriptionApi {
    const val DEFAULT_PAGE_LIMIT: Int = 20
    const val MAX_PAGE_LIMIT: Int = 100

    private const val RPC_IS_OWNER = "sub_v2_is_owner"
    private const val RPC_STATUS = "sub_v2_status"
    private const val RPC_HISTORY = "sub_v2_history"
    private const val RPC_PENDING = "sub_v2_pending_requests"
    private const val RPC_SUBMIT = "sub_v2_submit_request"
    private const val RPC_APPROVE = "sub_v2_approve_request"
    private const val RPC_REJECT = "sub_v2_reject_request"
    private const val RPC_LIST_EXEMPTIONS = "sub_v2_list_exemptions"
    private const val RPC_SEARCH_TARGETS = "sub_v2_search_exemption_targets"
    private const val RPC_GRANT_EXEMPTION = "grant_exemption"
    private const val RPC_REVOKE_EXEMPTION = "revoke_exemption"
    private const val RPC_RECEIPT_STATS = "sub_v2_receipt_storage_stats"
    private const val RPC_DECIDED_RECEIPTS = "sub_v2_decided_requests_with_receipts"
    private const val RPC_PAYMENT_CONFIG = "sub_v2_payment_config"
    private const val RPC_PAYMENT_METHODS_ADMIN = "sub_v2_list_payment_methods_admin"
    private const val RPC_UPSERT_PAYMENT_METHOD = "sub_v2_upsert_payment_method"
    private const val RPC_SET_SUPPORT_WHATSAPP = "sub_v2_set_support_whatsapp"
    private const val FN_RECEIPT_VERIFY = "halaqati-receipt-verify"

    /** Generates a fresh UUID idempotency key to be retained by the caller across retries of the same intent. */
    fun newIdempotencyKey(): String = UUID.randomUUID().toString()

    private fun requireOnline() {
        require(AppGraph.repo.online()) { "العمليات المالية للاشتراك تتطلب اتصالاً بالإنترنت" }
    }

    private fun invokeRpc(name: String, args: JSONObject = JSONObject()): String {
        requireOnline()
        return AppGraph.repo.api.rpc(name, args)
    }

    private fun clampLimit(limit: Int): Int = limit.coerceIn(1, MAX_PAGE_LIMIT)

    fun isOwner(): Boolean {
        val raw = invokeRpc(RPC_IS_OWNER).trim().trim('"').lowercase()
        return raw == "true"
    }

    fun status(): SubscriptionStatus {
        val raw = invokeRpc(RPC_STATUS)
        return parseStatus(JSONObject(raw))
    }

    fun history(cursor: Cursor? = null, limit: Int = DEFAULT_PAGE_LIMIT): CursorPage<SubscriptionRequest> {
        val args = JSONObject().put("p_limit", clampLimit(limit))
        if (cursor != null && cursor.isValid()) {
            args.put("p_cursor_created_at", cursor.createdAtIso)
            args.put("p_cursor_id", cursor.id)
        }
        val raw = invokeRpc(RPC_HISTORY, args)
        return parseRequestPage(JSONObject(raw))
    }

    fun pending(cursor: Cursor? = null, limit: Int = DEFAULT_PAGE_LIMIT): CursorPage<SubscriptionRequest> {
        val args = JSONObject().put("p_limit", clampLimit(limit))
        if (cursor != null && cursor.isValid()) {
            args.put("p_cursor_created_at", cursor.createdAtIso)
            args.put("p_cursor_id", cursor.id)
        }
        val raw = invokeRpc(RPC_PENDING, args)
        return parseRequestPage(JSONObject(raw))
    }

    fun submit(
        months: Int,
        referenceCode: String?,
        receiptObjectPath: String?,
        note: String?,
        idempotencyKey: String,
        paymentMethodId: String? = null,
        senderInfo: String? = null,
    ): SubscriptionRequest {
        require(months in SubscriptionDurations.SUPPORTED_MONTHS) { "مدة الاشتراك غير مدعومة" }
        require(isValidUuid(idempotencyKey)) { "مفتاح عدم التكرار غير صالح" }
        val args = JSONObject()
            .put("p_months", months)
            .put("p_reference_code", referenceCode?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_receipt_object_path", receiptObjectPath?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_note", note?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_idempotency_key", idempotencyKey.trim())
            .put("p_payment_method_id", paymentMethodId?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_sender_info", senderInfo?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
        val raw = invokeRpc(RPC_SUBMIT, args)
        return parseRequest(JSONObject(raw))
    }

    fun approve(
        requestId: String,
        verifiedRef: String,
        receivedMinor: Int,
        note: String? = null,
        idempotencyKey: String,
    ): SubscriptionRequest {
        require(requestId.isNotBlank()) { "معرّف الطلب مطلوب" }
        require(verifiedRef.trim().isNotEmpty()) { "رقم المرجع المؤكد مطلوب" }
        require(receivedMinor > 0) { "المبلغ المستلم يجب أن يكون أكبر من صفر" }
        require(isValidUuid(idempotencyKey)) { "مفتاح عدم التكرار غير صالح" }
        val args = JSONObject()
            .put("p_request_id", requestId.trim())
            .put("p_verified_ref", verifiedRef.trim())
            .put("p_received_minor", receivedMinor)
            .put("p_note", note?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_idempotency_key", idempotencyKey.trim())
        val raw = invokeRpc(RPC_APPROVE, args)
        return parseRequest(JSONObject(raw))
    }

    fun reject(
        requestId: String,
        reason: String,
        idempotencyKey: String,
    ): SubscriptionRequest {
        require(requestId.isNotBlank()) { "معرّف الطلب مطلوب" }
        require(reason.trim().length in 3..500) { "سبب الرفض يجب أن يكون بين 3 و500 حرف" }
        require(isValidUuid(idempotencyKey)) { "مفتاح عدم التكرار غير صالح" }
        val args = JSONObject()
            .put("p_request_id", requestId.trim())
            .put("p_reason", reason.trim())
            .put("p_idempotency_key", idempotencyKey.trim())
        val raw = invokeRpc(RPC_REJECT, args)
        return parseRequest(JSONObject(raw))
    }

    fun listExemptions(
        scope: ExemptionScope? = null,
        includeRevoked: Boolean = false,
        cursor: Cursor? = null,
        limit: Int = DEFAULT_PAGE_LIMIT,
    ): CursorPage<FeeExemption> {
        val args = JSONObject()
            .put("p_scope", scope?.wireValue ?: JSONObject.NULL)
            .put("p_include_revoked", includeRevoked)
            .put("p_limit", clampLimit(limit))
        if (cursor != null && cursor.isValid()) {
            args.put("p_cursor_created_at", cursor.createdAtIso)
            args.put("p_cursor_id", cursor.id)
        }
        val raw = invokeRpc(RPC_LIST_EXEMPTIONS, args)
        return parseExemptionPage(JSONObject(raw))
    }

    fun searchExemptionTargets(
        scope: ExemptionScope,
        query: String = "",
    ): List<ExemptionTarget> {
        val args = JSONObject()
            .put("p_scope", scope.wireValue)
            .put("p_query", query.trim())
        val raw = invokeRpc(RPC_SEARCH_TARGETS, args)
        return parseTargets(JSONArray(raw))
    }

    fun grantExemption(
        scope: ExemptionScope,
        targetId: String,
        reason: String,
        expiresAtIso: String? = null,
        idempotencyKey: String,
    ): FeeExemption {
        require(targetId.isNotBlank()) { "معرّف الجهة المستهدفة مطلوب" }
        require(reason.trim().isNotEmpty()) { "سبب الإعفاء مطلوب" }
        require(isValidUuid(idempotencyKey)) { "مفتاح عدم التكرار غير صالح" }
        val args = JSONObject()
            .put("p_scope", scope.wireValue)
            .put("p_target_id", targetId.trim())
            .put("p_reason", reason.trim())
            .put("p_expires_at", expiresAtIso?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_idempotency_key", idempotencyKey.trim())
        val raw = invokeRpc(RPC_GRANT_EXEMPTION, args)
        return parseExemption(JSONObject(raw))
    }

    fun revokeExemption(
        exemptionId: String,
        reason: String? = null,
        idempotencyKey: String,
    ): FeeExemption {
        require(exemptionId.isNotBlank()) { "معرّف الإعفاء مطلوب" }
        require(isValidUuid(idempotencyKey)) { "مفتاح عدم التكرار غير صالح" }
        val args = JSONObject()
            .put("p_exemption_id", exemptionId.trim())
            .put("p_reason", reason?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
            .put("p_idempotency_key", idempotencyKey.trim())
        val raw = invokeRpc(RPC_REVOKE_EXEMPTION, args)
        return parseExemption(JSONObject(raw))
    }

    fun verifyReceipt(requestId: String): JSONObject {
        requireOnline()
        require(isValidUuid(requestId)) { "معرّف الطلب غير صالح" }
        val args = JSONObject()
            .put("action", "verify")
            .put("request_id", requestId.trim())
        return JSONObject(AppGraph.repo.api.function(FN_RECEIPT_VERIFY, args))
    }

    fun receiptSignedUrl(requestId: String): String {
        requireOnline()
        require(isValidUuid(requestId)) { "معرّف الطلب غير صالح" }
        val args = JSONObject()
            .put("action", "signed_url")
            .put("request_id", requestId.trim())
        val response = JSONObject(AppGraph.repo.api.function(FN_RECEIPT_VERIFY, args))
        return response.optStringOrNull("signed_url")
            ?: response.optStringOrNull("signedUrl")
            ?: throw IllegalStateException("RECEIPT_NOT_FOUND")
    }

    fun receiptStorageStats(): ReceiptStorageStats {
        val obj = JSONObject(invokeRpc(RPC_RECEIPT_STATS))
        return ReceiptStorageStats(
            activeCount = obj.optInt("active_count", 0),
            decidedActiveCount = obj.optInt("decided_active_count", 0),
            purgeable30dCount = obj.optInt("purgeable_30d_count", 0),
            purgedCount = obj.optInt("purged_count", 0),
            totalBytes = obj.optLong("total_bytes", 0L),
            purgeableBytes = obj.optLong("purgeable_bytes", 0L),
        )
    }

    fun decidedRequestsWithReceipts(limit: Int = 30): List<SubscriptionRequest> {
        val args = JSONObject().put("p_limit", clampLimit(limit))
        val obj = JSONObject(invokeRpc(RPC_DECIDED_RECEIPTS, args))
        val arr = obj.optJSONArray("items") ?: JSONArray()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                add(parseRequest(item))
            }
        }
    }

    fun purgeReceipt(requestId: String): JSONObject {
        requireOnline()
        require(isValidUuid(requestId)) { "معرّف الطلب غير صالح" }
        val args = JSONObject()
            .put("action", "purge_receipt")
            .put("request_id", requestId.trim())
        return JSONObject(AppGraph.repo.api.function(FN_RECEIPT_VERIFY, args))
    }

    fun purgeExpiredReceipts(
        olderThanDays: Int = ReceiptImageLimits.AUTO_PURGE_DAYS,
        limit: Int = 50,
    ): JSONObject {
        requireOnline()
        val args = JSONObject()
            .put("action", "purge_expired_receipts")
            .put("older_than_days", olderThanDays.coerceIn(1, 3650))
            .put("limit", limit.coerceIn(1, 200))
        return JSONObject(AppGraph.repo.api.function(FN_RECEIPT_VERIFY, args))
    }

    fun paymentConfig(): PaymentConfig {
        val obj = JSONObject(invokeRpc(RPC_PAYMENT_CONFIG))
        return parsePaymentConfig(obj)
    }

    fun listPaymentMethodsAdmin(): PaymentConfig {
        val obj = JSONObject(invokeRpc(RPC_PAYMENT_METHODS_ADMIN))
        return parsePaymentConfig(obj)
    }

    fun upsertPaymentMethod(
        code: String,
        kind: String,
        titleAr: String,
        accountName: String,
        accountValue: String,
        branchOrNote: String,
        sortOrder: Int = 0,
        enabled: Boolean = true,
    ): PaymentMethod {
        val args = JSONObject()
            .put("p_code", code.trim().lowercase())
            .put("p_kind", kind.trim().lowercase())
            .put("p_title_ar", titleAr.trim())
            .put("p_account_name", accountName.trim())
            .put("p_account_value", accountValue.trim())
            .put("p_branch_or_note", branchOrNote.trim())
            .put("p_sort_order", sortOrder)
            .put("p_enabled", enabled)
        return parsePaymentMethod(JSONObject(invokeRpc(RPC_UPSERT_PAYMENT_METHOD, args)))
    }

    fun setSupportWhatsapp(whatsapp: String?): String? {
        val args = JSONObject()
            .put("p_whatsapp", whatsapp?.trim().takeUnless { it.isNullOrEmpty() } ?: JSONObject.NULL)
        return JSONObject(invokeRpc(RPC_SET_SUPPORT_WHATSAPP, args)).optStringOrNull("support_whatsapp")
    }

    private fun parsePaymentConfig(obj: JSONObject): PaymentConfig {
        val arr = obj.optJSONArray("payment_methods") ?: JSONArray()
        val methods = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                add(parsePaymentMethod(item))
            }
        }
        return PaymentConfig(
            methods = methods,
            supportWhatsapp = obj.optStringOrNull("support_whatsapp"),
        )
    }

    private fun parsePaymentMethod(obj: JSONObject): PaymentMethod = PaymentMethod(
        id = obj.optString("id"),
        code = obj.optString("code"),
        kind = obj.optStringOrNull("kind") ?: "wallet",
        titleAr = obj.optString("title_ar"),
        accountName = obj.optString("account_name"),
        accountValue = obj.optString("account_value"),
        branchOrNote = obj.optString("branch_or_note"),
        sortOrder = obj.optInt("sort_order", 0),
        enabled = obj.optBoolean("enabled", true),
    )

    private fun isValidUuid(value: String): Boolean = try {
        UUID.fromString(value.trim())
        true
    } catch (_: IllegalArgumentException) {
        false
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)

    private fun parseQuotes(arr: JSONArray?): List<SubscriptionPlanQuote> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val months = item.optInt("months", 0)
                if (months <= 0) continue
                add(
                    SubscriptionPlanQuote(
                        months = months,
                        currency = item.optStringOrNull("currency") ?: "ILS",
                        amountMinor = item.optLong("amount_minor", 0L),
                        labelAr = item.optStringOrNull("label_ar") ?: SubscriptionDurations.monthsLabelAr(months),
                    )
                )
            }
        }
    }

    private fun parseTargets(arr: JSONArray): List<ExemptionTarget> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optStringOrNull("id") ?: continue
            add(
                ExemptionTarget(
                    id = id,
                    label = item.optStringOrNull("label") ?: id,
                    subtitle = item.optStringOrNull("subtitle").orEmpty(),
                )
            )
        }
    }

    private fun parseStatus(obj: JSONObject): SubscriptionStatus = SubscriptionStatus(
        accountId = obj.optString("account_id"),
        state = SubscriptionState.fromWire(obj.optStringOrNull("state")),
        activeUntilIso = obj.optStringOrNull("active_until"),
        graceUntilIso = obj.optStringOrNull("grace_until"),
        daysRemaining = obj.optIntOrNull("days_remaining"),
        exemptionScope = ExemptionScope.fromWire(obj.optStringOrNull("exemption_scope")),
        exemptionReason = obj.optStringOrNull("exemption_reason"),
        exemptionExpiresAtIso = obj.optStringOrNull("exemption_expires_at"),
        pendingRequestId = obj.optStringOrNull("pending_request_id"),
        serverUpdatedAtIso = obj.optStringOrNull("server_updated_at"),
        priceMinor = obj.optLong("price_minor", 0L),
        currency = obj.optStringOrNull("currency") ?: "ILS",
        quotes = parseQuotes(obj.optJSONArray("quotes")),
        trialStartIso = obj.optStringOrNull("trial_start"),
        trialEndIso = obj.optStringOrNull("trial_end"),
        transitionStartIso = obj.optStringOrNull("transition_start"),
        transitionEndIso = obj.optStringOrNull("transition_end"),
        paidStartIso = obj.optStringOrNull("paid_start"),
        paidEndIso = obj.optStringOrNull("paid_end"),
        scheduled = obj.optBoolean("scheduled", false),
        latestRequest = obj.optJSONObject("latest_request")?.let(::parseRequest),
        pendingRequest = obj.optJSONObject("pending_request")?.let(::parseRequest),
    )

    private fun parseRequest(obj: JSONObject): SubscriptionRequest = SubscriptionRequest(
        id = obj.optString("id"),
        accountId = obj.optString("account_id"),
        requesterName = obj.optString("requester_name"),
        requesterRoleLabel = obj.optString("requester_role_label"),
        months = obj.optInt("months", 1),
        currency = obj.optStringOrNull("currency") ?: "ILS",
        amountMinor = obj.optLong("amount_minor", 0L),
        referenceCode = obj.optStringOrNull("reference_code"),
        receiptObjectPath = obj.optStringOrNull("receipt_object_path"),
        status = PaymentRequestState.fromWire(obj.optStringOrNull("status")),
        note = obj.optStringOrNull("note"),
        rejectionReason = obj.optStringOrNull("rejection_reason"),
        createdAtIso = obj.optString("created_at"),
        reviewedAtIso = obj.optStringOrNull("reviewed_at"),
        receiptVerified = obj.optBoolean("receipt_verified", false),
        receiptDuplicateCount = obj.optInt("receipt_duplicate_count", 0),
        receiptSizeBytes = obj.optIntOrNull("receipt_size_bytes"),
        receiptPurgedAtIso = obj.optStringOrNull("receipt_purged_at"),
        paymentMethodId = obj.optStringOrNull("payment_method_id"),
        paymentMethodTitle = obj.optStringOrNull("payment_method_title"),
        senderInfo = obj.optStringOrNull("sender_info"),
    )

    private fun parseRequestPage(obj: JSONObject): CursorPage<SubscriptionRequest> {
        val arr = obj.optJSONArray("items") ?: JSONArray()
        val items = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                add(parseRequest(item))
            }
        }
        val nextObj = obj.optJSONObject("next_cursor")
        val nextCursor = Cursor.parseOrNull(
            createdAtIso = nextObj?.optStringOrNull("created_at"),
            id = nextObj?.optStringOrNull("id"),
        )
        return CursorPage(items = items, nextCursor = nextCursor)
    }

    private fun parseExemption(obj: JSONObject): FeeExemption = FeeExemption(
        id = obj.optString("id"),
        scope = ExemptionScope.fromWire(obj.optStringOrNull("scope")) ?: ExemptionScope.HALAQA,
        targetId = obj.optString("target_id"),
        targetLabel = obj.optString("target_label"),
        reason = obj.optString("reason"),
        expiresAtIso = obj.optStringOrNull("expires_at"),
        grantedAtIso = obj.optString("granted_at"),
        grantedBy = obj.optStringOrNull("granted_by"),
        revokedAtIso = obj.optStringOrNull("revoked_at"),
    )

    private fun parseExemptionPage(obj: JSONObject): CursorPage<FeeExemption> {
        val arr = obj.optJSONArray("items") ?: JSONArray()
        val items = buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                add(parseExemption(item))
            }
        }
        val nextObj = obj.optJSONObject("next_cursor")
        val nextCursor = Cursor.parseOrNull(
            createdAtIso = nextObj?.optStringOrNull("created_at"),
            id = nextObj?.optStringOrNull("id"),
        )
        return CursorPage(items = items, nextCursor = nextCursor)
    }
}
