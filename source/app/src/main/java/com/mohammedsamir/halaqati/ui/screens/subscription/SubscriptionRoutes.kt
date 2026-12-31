package com.mohammedsamir.halaqati.ui.screens.subscription

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mohammedsamir.halaqati.BuildConfig
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.SupabaseException
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.subscription.Cursor
import com.mohammedsamir.halaqati.subscription.CursorPage
import com.mohammedsamir.halaqati.subscription.ExemptionScope
import com.mohammedsamir.halaqati.subscription.ExemptionTarget
import com.mohammedsamir.halaqati.subscription.FeeExemption
import com.mohammedsamir.halaqati.subscription.SubscriptionApi
import com.mohammedsamir.halaqati.subscription.SubscriptionRequest
import com.mohammedsamir.halaqati.subscription.SubscriptionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

private const val RECEIPT_BUCKET = "subscription-receipts"
private const val MAX_RECEIPT_BYTES = 5 * 1024 * 1024
private const val OFFLINE_ERROR_AR = "العمليات المالية للاشتراك تتطلب اتصالاً بالإنترنت."
private const val INTENT_PREFS_NAME = "halaqati_sub_intent"
private const val INTENT_KEY_PREFIX = "intent_"

private data class PendingSubIntent(
    val ownerId: String,
    val idemUuid: String,
    val months: Int,
    val reference: String,
    val note: String,
    val receiptPath: String?,
)

private fun loadPendingIntent(context: Context, expectedOwner: String): PendingSubIntent? {
    if (expectedOwner.isBlank()) return null
    val prefs = context.getSharedPreferences(INTENT_PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString("$INTENT_KEY_PREFIX$expectedOwner", null) ?: return null
    return try {
        val obj = JSONObject(raw)
        val ownerId = obj.optString("ownerId").trim()
        val idemUuid = obj.optString("idemUuid").trim().lowercase()
        if (ownerId != expectedOwner || idemUuid.isBlank()) return null
        val months = obj.optInt("months", 1)
        val reference = obj.optString("reference")
        val note = obj.optString("note")
        val receiptPath = if (obj.isNull("receiptPath")) null else obj.optString("receiptPath").trim().takeIf { it.isNotEmpty() }
        PendingSubIntent(
            ownerId = ownerId,
            idemUuid = idemUuid,
            months = months,
            reference = reference,
            note = note,
            receiptPath = receiptPath,
        )
    } catch (_: Throwable) {
        null
    }
}

private fun savePendingIntent(context: Context, intent: PendingSubIntent) {
    if (intent.ownerId.isBlank() || intent.idemUuid.isBlank()) return
    val obj = JSONObject()
        .put("ownerId", intent.ownerId)
        .put("idemUuid", intent.idemUuid.lowercase())
        .put("months", intent.months)
        .put("reference", intent.reference)
        .put("note", intent.note)
        .put("receiptPath", intent.receiptPath ?: JSONObject.NULL)
    context.getSharedPreferences(INTENT_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString("$INTENT_KEY_PREFIX${intent.ownerId}", obj.toString())
        .apply()
}

private fun clearPendingIntent(context: Context, expectedOwner: String) {
    if (expectedOwner.isBlank()) return
    context.getSharedPreferences(INTENT_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .remove("$INTENT_KEY_PREFIX$expectedOwner")
        .apply()
}

/**
 * Stateful route wrapper for [SubscriptionScreen], wired directly to live Supabase RPCs.
 *
 * Enforces:
 * - Strict online-only mutations (never queued into the educational Room outbox).
 * - Owner-scoped state updates guarded by `AppGraph.repo.currentUserId() == expectedOwner`.
 * - Persisted UUID idempotency keys and uploaded receipt paths across process deaths / retries.
 * - Best-effort server-side receipt verification on IO after submit.
 * - Clean `CancellationException` propagation and Arabic translation of server error codes.
 */
@Composable
fun SubscriptionRoute(
    profile: Profile,
    online: Boolean,
    onBack: () -> Unit,
    onOpenAdmin: (() -> Unit)? = null,
) {
    val expectedOwner = profile.id
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val persistedIntent = remember(expectedOwner) { loadPendingIntent(context, expectedOwner) }

    var status by remember(expectedOwner) { mutableStateOf(SubscriptionStore.getStatus(expectedOwner)) }
    var history by remember(expectedOwner) { mutableStateOf(SubscriptionStore.getHistory(expectedOwner)?.items.orEmpty()) }
    var nextCursor by remember(expectedOwner) { mutableStateOf<Cursor?>(SubscriptionStore.getHistory(expectedOwner)?.nextCursor) }
    var isOwner by remember(expectedOwner) { mutableStateOf(false) }
    var isLoading by remember(expectedOwner) { mutableStateOf(false) }
    var isSubmitting by remember(expectedOwner) { mutableStateOf(false) }
    var errorMessage by remember(expectedOwner) { mutableStateOf<String?>(null) }

    var selectedReceiptUri by remember(expectedOwner) { mutableStateOf<Uri?>(null) }
    var selectedReceiptLabel by remember(expectedOwner) {
        mutableStateOf(
            if (!persistedIntent?.receiptPath.isNullOrBlank()) "إيصال مرفق (جاهز لإعادة الإرسال)" else null,
        )
    }

    var submitIdemKey by remember(expectedOwner) {
        mutableStateOf(persistedIntent?.idemUuid ?: SubscriptionApi.newIdempotencyKey().lowercase())
    }
    var lastSubmitFingerprint by remember(expectedOwner) {
        mutableStateOf(
            persistedIntent?.let { "${it.months}|${it.reference.trim()}|${it.note.trim()}" },
        )
    }
    var uploadedReceiptPath by remember(expectedOwner) { mutableStateOf(persistedIntent?.receiptPath) }
    var uploadedReceiptKey by remember(expectedOwner) { mutableStateOf(persistedIntent?.idemUuid) }
    var uploadedReceiptUri by remember(expectedOwner) { mutableStateOf<Uri?>(null) }

    fun isStillOwner(): Boolean = AppGraph.repo.currentUserId() == expectedOwner

    fun resetPendingIntent() {
        clearPendingIntent(context, expectedOwner)
        submitIdemKey = SubscriptionApi.newIdempotencyKey().lowercase()
        lastSubmitFingerprint = null
        uploadedReceiptPath = null
        uploadedReceiptKey = null
        uploadedReceiptUri = null
    }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && isStillOwner()) {
            resetPendingIntent()
            selectedReceiptUri = uri
            selectedReceiptLabel = queryDisplayName(context, uri)
            errorMessage = null
        }
    }

    suspend fun refreshAll() {
        if (!online || !AppGraph.repo.online()) return
        if (!isStillOwner()) return
        isLoading = true
        errorMessage = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                coroutineScope {
                    val statusDeferred = async {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) { SubscriptionApi.status() }
                    }
                    val historyDeferred = async {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) { SubscriptionApi.history(cursor = null) }
                    }
                    val ownerDeferred = if (onOpenAdmin != null) {
                        async {
                            runCatching {
                                AppGraph.repo.api.withExpectedAccount(expectedOwner) { SubscriptionApi.isOwner() }
                            }.getOrDefault(false)
                        }
                    } else {
                        null
                    }
                    Triple(
                        statusDeferred.await(),
                        historyDeferred.await(),
                        ownerDeferred?.await() ?: false,
                    )
                }
            }
            if (!isStillOwner()) return
            val (freshStatus, freshHistory, freshIsOwner) = loaded
            SubscriptionStore.putStatus(expectedOwner, freshStatus)
            SubscriptionStore.putHistory(expectedOwner, freshHistory)
            status = freshStatus
            history = freshHistory.items
            nextCursor = freshHistory.nextCursor
            isOwner = freshIsOwner
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (isStillOwner()) {
                errorMessage = translateSubscriptionError(t)
            }
        } finally {
            if (isStillOwner()) {
                isLoading = false
            }
        }
    }

    LaunchedEffect(expectedOwner, online) {
        if (online) {
            refreshAll()
        }
    }

    SubscriptionScreen(
        status = status,
        quotes = status?.quotes.orEmpty(),
        history = history,
        nextCursor = nextCursor,
        isOnline = online,
        isLoading = isLoading,
        isSubmitting = isSubmitting,
        errorMessage = errorMessage,
        onBack = onBack,
        onRefresh = { scope.launch { refreshAll() } },
        onPickReceipt = {
            receiptPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
        },
        selectedReceiptLabel = selectedReceiptLabel,
        initialMonths = persistedIntent?.months,
        initialReferenceCode = persistedIntent?.reference.orEmpty(),
        initialNote = persistedIntent?.note.orEmpty(),
        onIntentFieldsChanged = {
            if (isStillOwner()) {
                resetPendingIntent()
                if (selectedReceiptUri == null) {
                    selectedReceiptLabel = null
                }
            }
        },
        onSubmitTransfer = { months, referenceCode, note ->
            if (!online || !AppGraph.repo.online()) {
                errorMessage = OFFLINE_ERROR_AR
                return@SubscriptionScreen
            }
            if (isSubmitting || !isStillOwner()) return@SubscriptionScreen

            val trimmedRef = referenceCode.trim()
            val trimmedNote = note.trim()
            val receiptUri = selectedReceiptUri
            val fingerprint = "$months|$trimmedRef|$trimmedNote"
            if (lastSubmitFingerprint != null && lastSubmitFingerprint != fingerprint) {
                resetPendingIntent()
            } else if (receiptUri != null && uploadedReceiptUri != null && uploadedReceiptUri != receiptUri) {
                resetPendingIntent()
            }
            lastSubmitFingerprint = fingerprint
            val idemKeyForAttempt = submitIdemKey

            savePendingIntent(
                context = context,
                intent = PendingSubIntent(
                    ownerId = expectedOwner,
                    idemUuid = idemKeyForAttempt,
                    months = months,
                    reference = trimmedRef,
                    note = trimmedNote,
                    receiptPath = uploadedReceiptPath?.takeIf { uploadedReceiptKey == idemKeyForAttempt },
                ),
            )

            scope.launch {
                isSubmitting = true
                errorMessage = null
                try {
                    val existingPath = uploadedReceiptPath?.takeIf {
                        uploadedReceiptKey == idemKeyForAttempt &&
                            (receiptUri == null || uploadedReceiptUri == receiptUri)
                    }
                    val receiptPath = if (existingPath != null) {
                        existingPath
                    } else if (receiptUri != null) {
                        val uploaded = withContext(Dispatchers.IO) {
                            uploadReceiptAuthenticated(
                                context = context,
                                expectedOwner = expectedOwner,
                                idemUuid = idemKeyForAttempt,
                                uri = receiptUri,
                            )
                        }
                        if (!isStillOwner()) return@launch
                        uploadedReceiptPath = uploaded
                        uploadedReceiptKey = idemKeyForAttempt
                        uploadedReceiptUri = receiptUri
                        savePendingIntent(
                            context = context,
                            intent = PendingSubIntent(
                                ownerId = expectedOwner,
                                idemUuid = idemKeyForAttempt,
                                months = months,
                                reference = trimmedRef,
                                note = trimmedNote,
                                receiptPath = uploaded,
                            ),
                        )
                        uploaded
                    } else {
                        null
                    }

                    val created = withContext(Dispatchers.IO) {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.submit(
                                months = months,
                                referenceCode = trimmedRef.takeIf { it.isNotEmpty() },
                                receiptObjectPath = receiptPath,
                                note = trimmedNote.takeIf { it.isNotEmpty() },
                                idempotencyKey = idemKeyForAttempt,
                            )
                        }
                    }
                    if (!isStillOwner()) return@launch

                    // Best-effort server-side receipt verification on IO without losing the submitted request.
                    val submittedReceiptPath = created.receiptObjectPath
                    if (!submittedReceiptPath.isNullOrBlank() && created.id.isNotBlank()) {
                        scope.launch(Dispatchers.IO) {
                            try {
                                AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                                    SubscriptionApi.verifyReceipt(
                                        requestId = created.id,
                                        receiptPath = submittedReceiptPath,
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                // Non-fatal: request is already durably recorded on the server.
                            }
                        }
                    }

                    // Reset persisted idempotency key and staged receipt only after server confirms success.
                    resetPendingIntent()
                    selectedReceiptUri = null
                    selectedReceiptLabel = null

                    val updatedHistory = listOf(created) + history.filterNot { it.id == created.id }
                    history = updatedHistory
                    SubscriptionStore.putHistory(
                        expectedOwner,
                        CursorPage(items = updatedHistory, nextCursor = nextCursor),
                    )
                    refreshAll()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (isStillOwner()) {
                        errorMessage = translateSubscriptionError(t)
                    }
                } finally {
                    if (isStillOwner()) {
                        isSubmitting = false
                    }
                }
            }
        },
        onLoadMoreHistory = {
            val cursor = nextCursor ?: return@SubscriptionScreen
            if (!online || !AppGraph.repo.online()) {
                errorMessage = OFFLINE_ERROR_AR
                return@SubscriptionScreen
            }
            if (isLoading || !isStillOwner()) return@SubscriptionScreen
            scope.launch {
                isLoading = true
                errorMessage = null
                try {
                    val page = withContext(Dispatchers.IO) {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.history(cursor = cursor)
                        }
                    }
                    if (!isStillOwner()) return@launch
                    val merged = (history + page.items).distinctBy { it.id }
                    history = merged
                    nextCursor = page.nextCursor
                    SubscriptionStore.putHistory(
                        expectedOwner,
                        CursorPage(items = merged, nextCursor = page.nextCursor),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (isStillOwner()) {
                        errorMessage = translateSubscriptionError(t)
                    }
                } finally {
                    if (isStillOwner()) {
                        isLoading = false
                    }
                }
            }
        },
        onOpenAdmin = if (isOwner && onOpenAdmin != null) onOpenAdmin else null,
    )
}

/**
 * Stateful route wrapper for [SubscriptionAdminScreen], reserved for the verified platform owner.
 */
@Composable
fun SubscriptionAdminRoute(
    profile: Profile,
    online: Boolean,
    onBack: () -> Unit,
) {
    val expectedOwner = profile.id
    val scope = rememberCoroutineScope()

    var selectedScopeFilter by remember(expectedOwner) { mutableStateOf<ExemptionScope?>(null) }
    var pendingRequests by remember(expectedOwner) {
        mutableStateOf<List<SubscriptionRequest>>(SubscriptionStore.getPending(expectedOwner)?.items.orEmpty())
    }
    var exemptions by remember(expectedOwner) {
        mutableStateOf<List<FeeExemption>>(SubscriptionStore.getExemptions(expectedOwner, null)?.items.orEmpty())
    }
    var isBusy by remember(expectedOwner) { mutableStateOf(false) }
    var errorMessage by remember(expectedOwner) { mutableStateOf<String?>(null) }
    val actionIdemKeys = remember(expectedOwner) { mutableStateMapOf<String, String>() }

    fun isStillOwner(): Boolean = AppGraph.repo.currentUserId() == expectedOwner

    fun keyForIntent(intent: String): String =
        actionIdemKeys.getOrPut(intent) { SubscriptionApi.newIdempotencyKey().lowercase() }

    suspend fun refreshAdmin(filterScope: ExemptionScope? = selectedScopeFilter) {
        if (!online || !AppGraph.repo.online()) return
        if (!isStillOwner()) return
        isBusy = true
        errorMessage = null
        try {
            val ownerAllowed = withContext(Dispatchers.IO) {
                AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                    SubscriptionApi.isOwner()
                }
            }
            if (!isStillOwner()) return
            if (!ownerAllowed) {
                pendingRequests = emptyList()
                exemptions = emptyList()
                errorMessage = translateSubscriptionErrorCode("OWNER_REQUIRED")
                return
            }

            val loaded = withContext(Dispatchers.IO) {
                coroutineScope {
                    val pendingDeferred = async {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) { SubscriptionApi.pending(cursor = null) }
                    }
                    val exemptionsDeferred = async {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.listExemptions(
                                scope = filterScope,
                                includeRevoked = false,
                                cursor = null,
                            )
                        }
                    }
                    pendingDeferred.await() to exemptionsDeferred.await()
                }
            }
            if (!isStillOwner()) return
            val (pendingPage, exemptionsPage) = loaded
            SubscriptionStore.putPending(expectedOwner, pendingPage)
            SubscriptionStore.putExemptions(expectedOwner, filterScope, exemptionsPage)
            pendingRequests = pendingPage.items
            exemptions = exemptionsPage.items
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (isStillOwner()) {
                errorMessage = translateSubscriptionError(t)
            }
        } finally {
            if (isStillOwner()) {
                isBusy = false
            }
        }
    }

    LaunchedEffect(expectedOwner, online) {
        if (online) {
            refreshAdmin(selectedScopeFilter)
        }
    }

    SubscriptionAdminScreen(
        pendingRequests = pendingRequests,
        exemptions = exemptions,
        selectedScopeFilter = selectedScopeFilter,
        isOnline = online,
        isBusy = isBusy,
        errorMessage = errorMessage,
        onBack = onBack,
        onRefresh = { scope.launch { refreshAdmin(selectedScopeFilter) } },
        onSelectScopeFilter = { newFilter ->
            if (!isStillOwner()) return@SubscriptionAdminScreen
            selectedScopeFilter = newFilter
            SubscriptionStore.getExemptions(expectedOwner, newFilter)?.let { cached ->
                exemptions = cached.items
            }
            if (online) {
                scope.launch { refreshAdmin(newFilter) }
            }
        },
        onApprove = { requestId, verifiedRef, receivedMinor, note ->
            if (!online || !AppGraph.repo.online()) {
                errorMessage = OFFLINE_ERROR_AR
                return@SubscriptionAdminScreen
            }
            if (isBusy || !isStillOwner()) return@SubscriptionAdminScreen
            val intentKey = "approve:$requestId:${verifiedRef.trim()}:$receivedMinor"
            val idemKey = keyForIntent(intentKey)
            scope.launch {
                isBusy = true
                errorMessage = null
                try {
                    withContext(Dispatchers.IO) {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.approve(
                                requestId = requestId,
                                verifiedRef = verifiedRef,
                                receivedMinor = receivedMinor,
                                note = note,
                                idempotencyKey = idemKey,
                            )
                        }
                    }
                    if (!isStillOwner()) return@launch
                    actionIdemKeys.remove(intentKey)
                    refreshAdmin(selectedScopeFilter)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (isStillOwner()) {
                        errorMessage = translateSubscriptionError(t)
                    }
                } finally {
                    if (isStillOwner()) {
                        isBusy = false
                    }
                }
            }
        },
        onReject = { requestId, reason ->
            if (!online || !AppGraph.repo.online()) {
                errorMessage = OFFLINE_ERROR_AR
                return@SubscriptionAdminScreen
            }
            if (isBusy || !isStillOwner()) return@SubscriptionAdminScreen
            val intentKey = "reject:$requestId:${reason.trim()}"
            val idemKey = keyForIntent(intentKey)
            scope.launch {
                isBusy = true
                errorMessage = null
                try {
                    withContext(Dispatchers.IO) {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.reject(
                                requestId = requestId,
                                reason = reason,
                                idempotencyKey = idemKey,
                            )
                        }
                    }
                    if (!isStillOwner()) return@launch
                    actionIdemKeys.remove(intentKey)
                    refreshAdmin(selectedScopeFilter)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (isStillOwner()) {
                        errorMessage = translateSubscriptionError(t)
                    }
                } finally {
                    if (isStillOwner()) {
                        isBusy = false
                    }
                }
            }
        },
        onSearchTargets = { targetScope, query ->
            if (!online || !AppGraph.repo.online()) {
                throw IllegalStateException(OFFLINE_ERROR_AR)
            }
            if (!isStillOwner()) {
                throw IllegalStateException("AUTH_REQUIRED")
            }
            withContext(Dispatchers.IO) {
                AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                    SubscriptionApi.searchExemptionTargets(scope = targetScope, query = query)
                }
            }
        },
        onGrantExemption = { targetScope, targetId, reason, expiresAtIso ->
            if (!online || !AppGraph.repo.online()) {
                errorMessage = OFFLINE_ERROR_AR
                return@SubscriptionAdminScreen
            }
            if (isBusy || !isStillOwner()) return@SubscriptionAdminScreen
            val intentKey = "grant:${targetScope.wireValue}:$targetId:${reason.trim()}:${expiresAtIso.orEmpty()}"
            val idemKey = keyForIntent(intentKey)
            scope.launch {
                isBusy = true
                errorMessage = null
                try {
                    withContext(Dispatchers.IO) {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.grantExemption(
                                scope = targetScope,
                                targetId = targetId,
                                reason = reason,
                                expiresAtIso = expiresAtIso,
                                idempotencyKey = idemKey,
                            )
                        }
                    }
                    if (!isStillOwner()) return@launch
                    actionIdemKeys.remove(intentKey)
                    refreshAdmin(selectedScopeFilter)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (isStillOwner()) {
                        errorMessage = translateSubscriptionError(t)
                    }
                } finally {
                    if (isStillOwner()) {
                        isBusy = false
                    }
                }
            }
        },
        onRevokeExemption = { exemptionId, reason ->
            if (!online || !AppGraph.repo.online()) {
                errorMessage = OFFLINE_ERROR_AR
                return@SubscriptionAdminScreen
            }
            if (isBusy || !isStillOwner()) return@SubscriptionAdminScreen
            val intentKey = "revoke:$exemptionId:${reason.orEmpty().trim()}"
            val idemKey = keyForIntent(intentKey)
            scope.launch {
                isBusy = true
                errorMessage = null
                try {
                    withContext(Dispatchers.IO) {
                        AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                            SubscriptionApi.revokeExemption(
                                exemptionId = exemptionId,
                                reason = reason,
                                idempotencyKey = idemKey,
                            )
                        }
                    }
                    if (!isStillOwner()) return@launch
                    actionIdemKeys.remove(intentKey)
                    refreshAdmin(selectedScopeFilter)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (isStillOwner()) {
                        errorMessage = translateSubscriptionError(t)
                    }
                } finally {
                    if (isStillOwner()) {
                        isBusy = false
                    }
                }
            }
        },
        onPreviewReceipt = { receiptPath ->
            if (!online || !AppGraph.repo.online()) {
                throw IllegalStateException(OFFLINE_ERROR_AR)
            }
            if (!isStillOwner()) {
                throw IllegalStateException("AUTH_REQUIRED")
            }
            val signedUrl = withContext(Dispatchers.IO) {
                AppGraph.repo.api.withExpectedAccount(expectedOwner) {
                    SubscriptionApi.receiptSignedUrl(receiptPath)
                }
            }
            if (!isStillOwner()) {
                throw IllegalStateException("AUTH_REQUIRED")
            }
            signedUrl
        },
        accountKey = expectedOwner,
    )
}

private fun queryDisplayName(context: Context, uri: Uri): String = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
        } else {
            null
        }
    } ?: "إيصال مرفق"
} catch (_: Throwable) {
    "إيصال مرفق"
}

private fun uploadReceiptAuthenticated(
    context: Context,
    expectedOwner: String,
    idemUuid: String,
    uri: Uri,
): String {
    val mimeType = context.contentResolver.getType(uri)?.trim()?.lowercase().orEmpty()
    val ext = when (mimeType) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> throw IllegalArgumentException("نوع ملف الإيصال غير مدعوم. اختر JPEG أو PNG أو WEBP.")
    }
    val contentType = if (mimeType == "image/jpg") "image/jpeg" else mimeType

    val bytes = readBoundedBytes(context, uri, MAX_RECEIPT_BYTES)
    val objectPath = "$expectedOwner/${idemUuid.lowercase()}/receipt.$ext"

    return AppGraph.repo.api.withExpectedAccount(expectedOwner) {
        val accessToken = AppGraph.repo.api.currentAccessToken()
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("انتهت الجلسة. يرجى تسجيل الدخول مجدداً.")

        val endpoint = "${BuildConfig.SUPABASE_URL}/storage/v1/object/$RECEIPT_BUCKET/$objectPath"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 12_000
            readTimeout = 25_000
            doOutput = true
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", contentType)
            setRequestProperty("x-upsert", "false")
        }
        try {
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw SupabaseException("RECEIPT_UPLOAD_FAILED", status = code)
            }
            if (AppGraph.repo.currentUserId() != expectedOwner) {
                throw IllegalStateException("AUTH_REQUIRED")
            }
            objectPath
        } finally {
            conn.disconnect()
        }
    }
}

private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalArgumentException("تعذر قراءة ملف الإيصال المحدد.")
    return input.use { stream ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("حجم صورة الإيصال يتجاوز الحد الأقصى (5 ميجابايت).")
            }
            out.write(buf, 0, read)
        }
        val result = out.toByteArray()
        if (result.isEmpty()) {
            throw IllegalArgumentException("ملف الإيصال فارغ.")
        }
        result
    }
}

internal fun translateSubscriptionError(error: Throwable): String {
    val msg = error.message.orEmpty()
    val sqlState = (error as? SupabaseException)?.sqlState
    val errorCode = (error as? SupabaseException)?.errorCode

    val byCode = translateSubscriptionErrorCode(msg)
        ?: errorCode?.let(::translateSubscriptionErrorCode)
    if (byCode != null) return byCode

    if (sqlState == "23505") {
        return when {
            msg.contains("uq_billing_fee_exemptions_active_target", ignoreCase = true) ->
                "يوجد إعفاء نشط بالفعل لهذه الجهة."
            msg.contains("verified_ref", ignoreCase = true) ->
                "رقم المرجع المؤكد مستخدم مسبقاً في عملية اعتماد أخرى."
            else -> "تم تسجيل هذه العملية مسبقاً."
        }
    }

    if (msg.isNotBlank() && msg.any { it in '\u0600'..'\u06FF' }) {
        return msg
    }
    return "تعذر إتمام العملية حالياً. تحقق من الاتصال بالإنترنت وحاول مجدداً."
}

private fun translateSubscriptionErrorCode(raw: String): String? {
    val upper = raw.uppercase()
    return when {
        "DECISION_CONFLICT" in upper ->
            "تعارض في قرار المراجعة: تمت معالجة هذا الطلب مسبقاً بقرار مختلف."
        "TARGET_NOT_FOUND_OR_ROLE_MISMATCH" in upper ->
            "تعذر العثور على الجهة المستهدفة أو أن دور الحساب لا يطابق نطاق الإعفاء."
        "EXEMPTION_ALREADY_REVOKED" in upper ->
            "تم إلغاء هذا الإعفاء مسبقاً."
        "CANNOT_ANONYMIZE_OWNER" in upper ->
            "لا يمكن إخفاء هوية حساب مالك المنصة."
        "INVALID_IMAGE_CONTENT" in upper ->
            "محتوى ملف الصورة غير صالح. يرجى اختيار صورة إيصال صحيحة (JPEG أو PNG أو WEBP)."
        "ACCOUNT_EXEMPT" in upper ->
            "هذا الحساب معفى من الرسوم حالياً ولا يحتاج إلى إرسال طلب دفع."
        "PENDING_ALREADY_EXISTS" in upper ->
            "لديك طلب اشتراك قيد المراجعة بالفعل. يرجى انتظار البتّ فيه."
        "VERIFIED_REFERENCE_REQUIRED" in upper ->
            "رقم المرجع المؤكد غير صالح أو غير مكتمل."
        "AMOUNT_MISMATCH" in upper ->
            "المبلغ المستلم لا يطابق قيمة الطلب المسجّلة على الخادم."
        "ROLE_CHANGED" in upper ->
            "تغيّر دور الحساب بعد إرسال الطلب. يجب رفض هذا الطلب وإرسال طلب جديد."
        "OWNER_REQUIRED" in upper ->
            "هذا الإجراء متاح لمالك المنصة فقط."
        "INVALID_REFERENCE" in upper ->
            "صيغة رقم المرجع غير صالحة (4 أحرف أو أرقام إنجليزية على الأقل)."
        "PROOF_REQUIRED" in upper ->
            "يرجى إدخال رقم المرجع أو إرفاق صورة إيصال التحويل."
        "INVALID_RECEIPT_PATH" in upper ->
            "مسار ملف الإيصال غير صالح."
        "RECEIPT_NOT_FOUND" in upper ->
            "تعذر التحقق من رفع صورة الإيصال على الخادم. يرجى إعادة المحاولة."
        "RECEIPT_UPLOAD_FAILED" in upper ->
            "تعذر رفع صورة الإيصال. تحقق من نوع الملف وحجمه ثم حاول مجدداً."
        "IDEMPOTENCY_CONFLICT" in upper ->
            "تم إرسال بيانات مختلفة بنفس مفتاح العملية. يرجى إعادة المحاولة."
        "REQUEST_NOT_FOUND" in upper ->
            "تعذر العثور على طلب الاشتراك."
        "REQUEST_NOT_PENDING" in upper ->
            "تمت معالجة هذا الطلب مسبقاً."
        "INVALID_REASON" in upper ->
            "سبب الرفض يجب أن يكون بين 3 و500 حرف."
        "EXPIRY_MUST_BE_FUTURE" in upper ->
            "تاريخ انتهاء الإعفاء يجب أن يكون في المستقبل."
        "EXEMPTION_NOT_FOUND" in upper ->
            "تعذر العثور على الإعفاء المطلوب."
        "ACCOUNT_NOT_ELIGIBLE" in upper ->
            "هذا الحساب غير مؤهل لإرسال طلب اشتراك مدفوع."
        "AUTH_REQUIRED" in upper ->
            "انتهت الجلسة. يرجى تسجيل الدخول مجدداً."
        else -> null
    }
}
