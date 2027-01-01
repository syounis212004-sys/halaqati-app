package com.mohammedsamir.halaqati.ui.screens.subscription

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.subscription.ExemptionPrecedence
import com.mohammedsamir.halaqati.subscription.ExemptionScope
import com.mohammedsamir.halaqati.subscription.ExemptionTarget
import com.mohammedsamir.halaqati.subscription.FeeExemption
import com.mohammedsamir.halaqati.subscription.ReceiptImageLimits
import com.mohammedsamir.halaqati.subscription.ReceiptStorageStats
import com.mohammedsamir.halaqati.subscription.SubscriptionDurations
import com.mohammedsamir.halaqati.subscription.SubscriptionRequest
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedAccelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import com.mohammedsamir.halaqati.ui.theme.statusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL

private const val MAX_PREVIEW_RECEIPT_BYTES = ReceiptImageLimits.HARD_MAX_BYTES

/**
 * Dedicated platform-owner review & fee exemptions screen.
 *
 * Tabs:
 * 0. `طابور المراجعة`: approve (with verified reference & received amount dialog) / reject requests.
 * 1. `الإعفاءات`: filter chips (`الكل` / `حلقات` / `طلاب` / `أولياء أمور` / `الكادر`), live-search
 *    grant dialog picking real targets by name, and revoke confirmation dialog.
 */
@Composable
fun SubscriptionAdminScreen(
    pendingRequests: List<SubscriptionRequest>,
    exemptions: List<FeeExemption>,
    selectedScopeFilter: ExemptionScope?,
    isOnline: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectScopeFilter: (ExemptionScope?) -> Unit,
    onApprove: (requestId: String, verifiedRef: String, receivedMinor: Int, note: String?) -> Unit,
    onReject: (requestId: String, reason: String) -> Unit,
    onSearchTargets: suspend (scope: ExemptionScope, query: String) -> List<ExemptionTarget>,
    onGrantExemption: (scope: ExemptionScope, targetId: String, reason: String, expiresAtIso: String?) -> Unit,
    onRevokeExemption: (exemptionId: String, reason: String?) -> Unit,
    onPreviewReceipt: (suspend (requestId: String) -> String)? = null,
    decidedReceipts: List<SubscriptionRequest> = emptyList(),
    storageStats: ReceiptStorageStats? = null,
    infoMessage: String? = null,
    onVerifyReceipt: ((requestId: String) -> Unit)? = null,
    onPurgeReceipt: ((requestId: String) -> Unit)? = null,
    onPurgeExpiredReceipts: ((olderThanDays: Int) -> Unit)? = null,
    paymentMethods: List<com.mohammedsamir.halaqati.subscription.PaymentMethod> = emptyList(),
    supportWhatsapp: String? = null,
    onSavePaymentMethod: ((com.mohammedsamir.halaqati.subscription.PaymentMethod) -> Unit)? = null,
    onSaveSupportWhatsapp: ((String?) -> Unit)? = null,
    accountKey: String = "",
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    var activeTab by remember { mutableIntStateOf(0) }
    var approvingRequest by remember(accountKey) { mutableStateOf<SubscriptionRequest?>(null) }
    var rejectingRequest by remember(accountKey) { mutableStateOf<SubscriptionRequest?>(null) }
    var rejectionReason by remember(accountKey) { mutableStateOf("") }
    var revokingExemption by remember(accountKey) { mutableStateOf<FeeExemption?>(null) }
    var revokeReason by remember(accountKey) { mutableStateOf("") }
    var showGrantDialog by remember(accountKey) { mutableStateOf(false) }
    var previewRequestId by remember(accountKey) { mutableStateOf<String?>(null) }
    var purgingRequest by remember(accountKey) { mutableStateOf<SubscriptionRequest?>(null) }
    var showPurgeExpiredDialog by remember(accountKey) { mutableStateOf(false) }
    var editingMethod by remember(accountKey) { mutableStateOf<com.mohammedsamir.halaqati.subscription.PaymentMethod?>(null) }
    var exemptionQuery by remember(accountKey) { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.sizeIn(
                        minWidth = HalaqatiUiTokens.TouchTarget,
                        minHeight = HalaqatiUiTokens.TouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "رجوع",
                        tint = Color.White,
                    )
                }
                Text(
                    text = "إدارة الاشتراكات",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onRefresh,
                    enabled = !isBusy,
                    modifier = Modifier.sizeIn(
                        minWidth = HalaqatiUiTokens.TouchTarget,
                        minHeight = HalaqatiUiTokens.TouchTarget,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "تحديث",
                        tint = HalaqatiDesignColors.AntiqueGold,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AdminTabButton(
                    label = "المراجعة",
                    count = pendingRequests.size,
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.weight(1f),
                )
                AdminTabButton(
                    label = "الإعفاءات",
                    count = exemptions.size,
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.weight(1f),
                )
                AdminTabButton(
                    label = "الإيصالات",
                    count = decidedReceipts.size,
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AnimatedContent(
            targetState = activeTab,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(200, easing = HalaqatiEmphasizedDecelerate)) togetherWith
                        fadeOut(tween(150, easing = HalaqatiEmphasizedAccelerate))
                }
            },
            label = "subscription_admin_tab",
        ) { tab ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = HalaqatiUiTokens.ScreenHorizontal,
                    vertical = HalaqatiUiTokens.SpaceLg,
                ),
                verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceMd),
            ) {
                if (!infoMessage.isNullOrBlank()) {
                    item(key = "admin-info") {
                        val (bg, fg) = statusColors("success")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            color = bg,
                        ) {
                            Text(
                                text = infoMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = fg,
                                modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
                            )
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    item(key = "admin-error") {
                        val (bg, fg) = statusColors("danger")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            color = bg,
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = fg,
                                modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
                            )
                        }
                    }
                }

                when (tab) {
                    0 -> {
                        if (pendingRequests.isEmpty()) {
                            item(key = "queue-empty") {
                                EmptyAdminState(
                                    message = "لا توجد طلبات اشتراك بانتظار المراجعة",
                                    icon = Icons.Outlined.ReceiptLong,
                                )
                            }
                        } else {
                            items(items = pendingRequests, key = { it.id }) { req ->
                                PendingReviewCard(
                                    request = req,
                                    enabled = isOnline && !isBusy,
                                    onApproveClick = { approvingRequest = req },
                                    onRejectClick = {
                                        rejectionReason = ""
                                        rejectingRequest = req
                                    },
                                    onPreviewReceiptClick = if (onPreviewReceipt != null && !req.receiptObjectPath.isNullOrBlank() && req.receiptPurgedAtIso.isNullOrBlank()) {
                                        { previewRequestId = req.id }
                                    } else {
                                        null
                                    },
                                    onVerifyReceiptClick = if (onVerifyReceipt != null && !req.receiptObjectPath.isNullOrBlank() && !req.receiptVerified) {
                                        { onVerifyReceipt(req.id) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }

                    1 -> {
                        item(key = "exemption-precedence-note") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
                            ) {
                                Text(
                                    text = ExemptionPrecedence.SUMMARY_AR,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
                                )
                            }
                        }

                        item(key = "exemption-filters") {
                            ExemptionFilterRow(
                                selectedScope = selectedScopeFilter,
                                onSelectScope = onSelectScopeFilter,
                            )
                        }

                        item(key = "exemption-search") {
                            OutlinedTextField(
                                value = exemptionQuery,
                                onValueChange = { exemptionQuery = it },
                                singleLine = true,
                                label = { Text("بحث في المعفيين (الاسم أو السبب)") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                    )
                                },
                                trailingIcon = {
                                    if (exemptionQuery.isNotBlank()) {
                                        IconButton(onClick = { exemptionQuery = "" }) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "مسح البحث",
                                            )
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        item(key = "grant-exemption-cta") {
                            Button(
                                onClick = { showGrantDialog = true },
                                enabled = isOnline && !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HalaqatiDesignColors.GoldCtaBg,
                                    contentColor = HalaqatiDesignColors.GoldCtaInk,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                )
                                Text(
                                    text = "منح إعفاء جديد",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                        }

                        val q = exemptionQuery.trim()
                        val shownExemptions = if (q.isBlank()) {
                            exemptions
                        } else {
                            exemptions.filter { ex ->
                                ex.targetLabel.contains(q, ignoreCase = true) ||
                                    ex.reason.contains(q, ignoreCase = true) ||
                                    ex.scope.arabicLabel.contains(q, ignoreCase = true)
                            }
                        }

                        if (shownExemptions.isEmpty()) {
                            item(key = "exemptions-empty") {
                                EmptyAdminState(
                                    message = if (q.isBlank()) {
                                        "لا توجد إعفاءات مطابقة للتصفية الحالية"
                                    } else {
                                        "لا توجد نتائج مطابقة للبحث «$q»"
                                    },
                                    icon = Icons.Outlined.Verified,
                                )
                            }
                        } else {
                            items(items = shownExemptions, key = { it.id }) { exemption ->
                                ExemptionCard(
                                    exemption = exemption,
                                    enabled = isOnline && !isBusy && exemption.isActive,
                                    onRevokeClick = {
                                        revokeReason = ""
                                        revokingExemption = exemption
                                    },
                                )
                            }
                        }
                    }

                    else -> {
                        if (onSavePaymentMethod != null || onSaveSupportWhatsapp != null) {
                            item(key = "payment-methods-settings") {
                                PaymentMethodsSettingsCard(
                                    methods = paymentMethods,
                                    supportWhatsapp = supportWhatsapp,
                                    enabled = isOnline && !isBusy,
                                    onEditMethod = { editingMethod = it },
                                    onSaveWhatsapp = { wa -> onSaveSupportWhatsapp?.invoke(wa) },
                                )
                            }
                        }

                        item(key = "receipt-storage-summary") {
                            ReceiptStorageSummaryCard(
                                stats = storageStats,
                                enabled = isOnline && !isBusy && onPurgeExpiredReceipts != null,
                                onPurgeExpiredClick = { showPurgeExpiredDialog = true },
                            )
                        }

                        if (decidedReceipts.isEmpty()) {
                            item(key = "decided-receipts-empty") {
                                EmptyAdminState(
                                    message = "لا توجد صور إيصالات محسومة قابلة للحذف حالياً",
                                    icon = Icons.Outlined.CleaningServices,
                                )
                            }
                        } else {
                            items(items = decidedReceipts, key = { "decided-${it.id}" }) { req ->
                                DecidedReceiptCard(
                                    request = req,
                                    enabled = isOnline && !isBusy,
                                    onPreviewClick = if (onPreviewReceipt != null) {
                                        { previewRequestId = req.id }
                                    } else {
                                        null
                                    },
                                    onDeleteClick = if (onPurgeReceipt != null) {
                                        { purgingRequest = req }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "admin-bottom-spacer") {
                    Spacer(modifier = Modifier.height(HalaqatiUiTokens.SpaceXl))
                }
            }
        }
    }

    approvingRequest?.let { req ->
        ApproveRequestDialog(
            request = req,
            onDismiss = { approvingRequest = null },
            onConfirm = { verifiedRef, receivedMinor, note ->
                onApprove(req.id, verifiedRef, receivedMinor, note)
                approvingRequest = null
            },
        )
    }

    rejectingRequest?.let { req ->
        val trimmed = rejectionReason.trim()
        val isReasonValid = trimmed.length in 3..500
        AlertDialog(
            onDismissRequest = { rejectingRequest = null },
            title = { Text("رفض طلب الاشتراك", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                    Text(
                        text = "الحساب: ${req.requesterName.ifBlank { req.accountId }}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = { rejectionReason = it },
                        label = { Text("سبب الرفض", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingText = {
                            if (trimmed.isNotEmpty() && !isReasonValid) {
                                Text("أدخل سبباً بين 3 و500 حرف.")
                            }
                        },
                        isError = trimmed.isNotEmpty() && !isReasonValid,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isReasonValid) {
                            onReject(req.id, trimmed)
                            rejectingRequest = null
                        }
                    },
                    enabled = isReasonValid,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("تأكيد الرفض", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { rejectingRequest = null },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("إلغاء")
                }
            },
        )
    }

    revokingExemption?.let { exemption ->
        AlertDialog(
            onDismissRequest = { revokingExemption = null },
            title = { Text("تأكيد إلغاء الإعفاء", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                    Text(
                        text = "هل تريد إلغاء إعفاء ${exemption.scope.arabicLabel}: ${exemption.targetLabel.ifBlank { exemption.targetId }}؟",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = revokeReason,
                        onValueChange = { revokeReason = it },
                        label = { Text("سبب الإلغاء (اختياري)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRevokeExemption(
                            exemption.id,
                            revokeReason.trim().takeIf { it.isNotEmpty() },
                        )
                        revokingExemption = null
                    },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("إلغاء الإعفاء", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { revokingExemption = null },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("تراجع")
                }
            },
        )
    }

    if (showGrantDialog) {
        GrantExemptionDialog(
            isOnline = isOnline,
            onSearchTargets = onSearchTargets,
            onDismiss = { showGrantDialog = false },
            onConfirm = { scope, targetId, reason, expiresAt ->
                onGrantExemption(scope, targetId, reason, expiresAt)
                showGrantDialog = false
            },
        )
    }

    editingMethod?.let { method ->
        EditPaymentMethodDialog(
            method = method,
            onDismiss = { editingMethod = null },
            onSave = { updated ->
                onSavePaymentMethod?.invoke(updated)
                editingMethod = null
            },
        )
    }

    val activePreviewId = previewRequestId
    if (activePreviewId != null && onPreviewReceipt != null) {
        ReceiptPreviewDialog(
            requestId = activePreviewId,
            isOnline = isOnline,
            onFetchSignedUrl = onPreviewReceipt,
            onDismiss = { previewRequestId = null },
        )
    }

    purgingRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { purgingRequest = null },
            title = { Text("حذف صورة الإيصال", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Text(
                    text = "سيتم حذف ملف الصورة فقط للطلب المحسوم (${req.requesterName.ifBlank { req.accountId }}) لتوفير المساحة. تبقى البصمة الرقمية والسجل المالي محفوظَين بالكامل.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onPurgeReceipt?.invoke(req.id)
                        purgingRequest = null
                    },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("حذف الصورة", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { purgingRequest = null },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("إلغاء")
                }
            },
        )
    }

    if (showPurgeExpiredDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeExpiredDialog = false },
            title = { Text("تنظيف الإيصالات القديمة", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Text(
                    text = "سيتم حذف صور الإيصالات الخاصة بالطلبات المحسومة الأقدم من ${ReceiptImageLimits.AUTO_PURGE_DAYS} يوماً فقط. الطلبات قيد المراجعة والبصمات الرقمية والسجل المالي لن تتأثر.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onPurgeExpiredReceipts?.invoke(ReceiptImageLimits.AUTO_PURGE_DAYS)
                        showPurgeExpiredDialog = false
                    },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("بدء التنظيف", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPurgeExpiredDialog = false },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("إلغاء")
                }
            },
        )
    }
}

@Composable
private fun ApproveRequestDialog(
    request: SubscriptionRequest,
    onDismiss: () -> Unit,
    onConfirm: (verifiedRef: String, receivedMinor: Int, note: String?) -> Unit,
) {
    var verifiedRef by remember(request.id) { mutableStateOf(request.referenceCode.orEmpty()) }
    var receivedAmountText by remember(request.id) { mutableStateOf(formatEditableAmount(request.amountMinor)) }
    var note by remember(request.id) { mutableStateOf("") }

    val parsedMinor = remember(receivedAmountText) { parseAmountToMinor(receivedAmountText) }
    val amountValid = parsedMinor != null && parsedMinor > 0
    val amountMatches = parsedMinor != null && parsedMinor.toLong() == request.amountMinor
    val refValid = verifiedRef.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تأكيد اعتماد الطلب", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                Text(
                    text = "الحساب: ${request.requesterName.ifBlank { request.accountId }}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "المبلغ المتوقع: ${formatMinorAmount(request.amountMinor, request.currency)} (${SubscriptionDurations.monthsLabelAr(request.months)})",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = verifiedRef,
                    onValueChange = { verifiedRef = it },
                    label = { Text("رقم المرجع المؤكد", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = receivedAmountText,
                    onValueChange = { receivedAmountText = it },
                    label = { Text("المبلغ المستلم (${request.currency})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = receivedAmountText.isNotBlank() && !amountMatches,
                    supportingText = {
                        when {
                            receivedAmountText.isNotBlank() && !amountValid -> Text("أدخل مبلغاً رقمياً صحيحاً.")
                            receivedAmountText.isNotBlank() && !amountMatches -> Text("تنبيه: يختلف عن المبلغ المتوقع للطلب.")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("ملاحظة إدارية (اختياري)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val minor = parsedMinor
                    val trimmedRef = verifiedRef.trim()
                    if (minor != null && minor > 0 && trimmedRef.isNotEmpty()) {
                        onConfirm(
                            trimmedRef,
                            minor,
                            note.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                },
                enabled = refValid && amountValid,
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                Text("اعتماد وتفعيل", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                Text("إلغاء")
            }
        },
    )
}

@Composable
private fun AdminTabButton(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) HalaqatiDesignColors.GoldCtaBg else HalaqatiDesignColors.Hero
    val fg = if (selected) HalaqatiDesignColors.GoldCtaInk else Color.White
    Surface(
        modifier = modifier
            .heightIn(min = HalaqatiUiTokens.TouchTarget)
            .clickable(role = Role.Tab, onClick = onClick),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
        color = bg,
        border = if (selected) null else BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = " ($count)",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun ExemptionFilterRow(
    selectedScope: ExemptionScope?,
    onSelectScope: (ExemptionScope?) -> Unit,
) {
    val options: List<Pair<ExemptionScope?, String>> = listOf(
        null to "الكل",
        ExemptionScope.HALAQA to ExemptionScope.HALAQA.filterLabel,
        ExemptionScope.STUDENT to ExemptionScope.STUDENT.filterLabel,
        ExemptionScope.GUARDIAN to ExemptionScope.GUARDIAN.filterLabel,
        ExemptionScope.STAFF to ExemptionScope.STAFF.filterLabel,
    )
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
    ) {
        items(items = options, key = { it.second }) { (scope, label) ->
            val selected = selectedScope == scope
            Surface(
                modifier = Modifier
                    .heightIn(min = HalaqatiUiTokens.TouchTarget)
                    .clickable(role = Role.Tab) { onSelectScope(scope) },
                shape = RoundedCornerShape(999.dp),
                color = if (selected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingReviewCard(
    request: SubscriptionRequest,
    enabled: Boolean,
    onApproveClick: () -> Unit,
    onRejectClick: () -> Unit,
    onPreviewReceiptClick: (() -> Unit)? = null,
    onVerifyReceiptClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceMd),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.requesterName.ifBlank { request.accountId },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${request.requesterRoleLabel} • ${SubscriptionDurations.monthsLabelAr(request.months)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))
                StatePill(state = request.status)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatMinorAmount(request.amountMinor, request.currency),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = formatShortIsoDate(request.createdAtIso),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            if (!request.paymentMethodTitle.isNullOrBlank()) {
                Text(
                    text = "الوسيلة: ${request.paymentMethodTitle}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!request.senderInfo.isNullOrBlank()) {
                Text(
                    text = "المحوِّل: ${request.senderInfo}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!request.referenceCode.isNullOrBlank()) {
                Text(
                    text = "مرجع التحويل: ${request.referenceCode}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!request.receiptObjectPath.isNullOrBlank()) {
                val (vBg, vFg) = if (request.receiptVerified) statusColors("success") else statusColors("warning")
                val sizeLabel = request.receiptSizeBytes?.let { " · ${ReceiptImageLimits.formatKbAr(it.toLong())}" }.orEmpty()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceXs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = vBg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (request.receiptVerified) Icons.Outlined.Verified else Icons.Outlined.HourglassTop,
                                contentDescription = null,
                                tint = vFg,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (request.receiptVerified) "إيصال متحقق$sizeLabel" else "بانتظار فحص الإيصال",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = vFg,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (request.receiptDuplicateCount > 0) {
                        val (dBg, dFg) = statusColors("danger")
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = dBg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = dFg,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "مكرر (${request.receiptDuplicateCount})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = dFg,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (onPreviewReceiptClick != null || onVerifyReceiptClick != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                    ) {
                        if (onPreviewReceiptClick != null) {
                            OutlinedButton(
                                onClick = onPreviewReceiptClick,
                                enabled = enabled,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceXs))
                                Text(
                                    text = "معاينة الإيصال",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (onVerifyReceiptClick != null) {
                            OutlinedButton(
                                onClick = onVerifyReceiptClick,
                                enabled = enabled,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Verified,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceXs))
                                Text(
                                    text = "فحص الإيصال",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (!request.note.isNullOrBlank()) {
                Text(
                    text = "ملاحظة: ${request.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
            ) {
                OutlinedButton(
                    onClick = onRejectClick,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                ) {
                    Text(
                        text = "رفض",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onApproveClick,
                    enabled = enabled,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "اعتماد",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReceiptStorageSummaryCard(
    stats: ReceiptStorageStats?,
    enabled: Boolean,
    onPurgeExpiredClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceMd),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
        ) {
            Text(
                text = "مساحة صور الإيصالات",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "تُضغط كل صورة إلى نحو 10–20 ك.ب عند الرفع. حذف صور الطلبات المحسومة يبقي البصمة الرقمية والسجل المالي دائماً.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
            ) {
                StorageStatBox(
                    label = "محفوظة",
                    value = "${stats?.activeCount ?: 0}",
                    modifier = Modifier.weight(1f),
                )
                StorageStatBox(
                    label = "أقدم من ${ReceiptImageLimits.AUTO_PURGE_DAYS} يوم",
                    value = "${stats?.purgeable30dCount ?: 0}",
                    modifier = Modifier.weight(1f),
                )
                StorageStatBox(
                    label = "المساحة",
                    value = ReceiptImageLimits.formatKbAr(stats?.totalBytes ?: 0L),
                    modifier = Modifier.weight(1f),
                )
            }
            if ((stats?.purgedCount ?: 0) > 0) {
                Text(
                    text = "تم تنظيف ${stats?.purgedCount ?: 0} صورة سابقاً مع حفظ البصمات.",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onPurgeExpiredClick,
                enabled = enabled && (stats?.purgeable30dCount ?: 0) > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HalaqatiDesignColors.GoldCtaBg,
                    contentColor = HalaqatiDesignColors.GoldCtaInk,
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CleaningServices,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceXs))
                Text(
                    text = "تنظيف الإيصالات الأقدم من ${ReceiptImageLimits.AUTO_PURGE_DAYS} يوماً",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StorageStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DecidedReceiptCard(
    request: SubscriptionRequest,
    enabled: Boolean,
    onPreviewClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceMd),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.requesterName.ifBlank { request.accountId },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val dateText = formatShortIsoDate(request.reviewedAtIso ?: request.createdAtIso)
                    val sizeText = request.receiptSizeBytes?.let { " • ${ReceiptImageLimits.formatKbAr(it.toLong())}" }.orEmpty()
                    Text(
                        text = "${request.requesterRoleLabel} • $dateText$sizeText",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))
                StatePill(state = request.status)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
            ) {
                if (onPreviewClick != null) {
                    OutlinedButton(
                        onClick = onPreviewClick,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceXs))
                        Text(
                            text = "معاينة",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onDeleteClick != null) {
                    OutlinedButton(
                        onClick = onDeleteClick,
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceXs))
                        Text(
                            text = "حذف الصورة",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptPreviewDialog(
    requestId: String,
    isOnline: Boolean,
    onFetchSignedUrl: suspend (requestId: String) -> String,
    onDismiss: () -> Unit,
) {
    var bitmap by remember(requestId) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(requestId) { mutableStateOf(false) }
    var errorMessage by remember(requestId) { mutableStateOf<String?>(null) }
    var retryTick by remember(requestId) { mutableIntStateOf(0) }

    DisposableEffect(requestId) {
        onDispose {
            bitmap = null
        }
    }

    LaunchedEffect(requestId, isOnline, retryTick) {
        bitmap = null
        if (!isOnline) {
            isLoading = false
            errorMessage = "يلزم اتصال بالإنترنت لمعاينة الإيصال."
            return@LaunchedEffect
        }
        isLoading = true
        errorMessage = null
        try {
            val signedUrl = onFetchSignedUrl(requestId)
            val decoded = withContext(Dispatchers.IO) {
                val bytes = downloadReceiptImageBytes(signedUrl)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    ?: throw IllegalStateException("INVALID_IMAGE_CONTENT")
            }
            bitmap = decoded
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            errorMessage = translateSubscriptionError(t)
        } finally {
            isLoading = false
        }
    }

    Dialog(
        onDismissRequest = {
            bitmap = null
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusLarge),
            color = MaterialTheme.colorScheme.surface,
            border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(HalaqatiUiTokens.SpaceLg),
                verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceMd),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "معاينة الإيصال",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            bitmap = null
                            onDismiss()
                        },
                        modifier = Modifier.sizeIn(
                            minWidth = HalaqatiUiTokens.TouchTarget,
                            minHeight = HalaqatiUiTokens.TouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "إغلاق",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp, max = 520.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val loadedBitmap = bitmap
                    when {
                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = HalaqatiDesignColors.AntiqueGold,
                                )
                                Text(
                                    text = "جارٍ تحميل صورة الإيصال...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        !errorMessage.isNullOrBlank() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                            ) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                OutlinedButton(
                                    onClick = { retryTick += 1 },
                                    enabled = isOnline,
                                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                                ) {
                                    Text("إعادة المحاولة")
                                }
                            }
                        }

                        loadedBitmap != null -> {
                            Image(
                                bitmap = loadedBitmap,
                                contentDescription = "صورة إيصال التحويل",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 520.dp),
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        bitmap = null
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                ) {
                    Text(
                        text = "إغلاق",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun downloadReceiptImageBytes(signedUrl: String): ByteArray {
    val conn = (URL(signedUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        instanceFollowRedirects = false
        useCaches = false
        connectTimeout = 12_000
        readTimeout = 20_000
        setRequestProperty("Cache-Control", "no-store")
    }
    return try {
        val code = conn.responseCode
        if (code !in 200..299) {
            throw IllegalStateException("RECEIPT_NOT_FOUND")
        }
        conn.inputStream.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_PREVIEW_RECEIPT_BYTES) {
                    throw IllegalStateException("INVALID_IMAGE_CONTENT")
                }
                out.write(buf, 0, read)
            }
            val result = out.toByteArray()
            if (result.isEmpty()) {
                throw IllegalStateException("INVALID_IMAGE_CONTENT")
            }
            result
        }
    } finally {
        conn.disconnect()
    }
}

@Composable
private fun ExemptionCard(
    exemption: FeeExemption,
    enabled: Boolean,
    onRevokeClick: () -> Unit,
) {
    val (badgeBg, badgeFg) = if (exemption.isActive) statusColors("info") else statusColors("neutral")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceMd),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceXs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = exemption.targetLabel.ifBlank { exemption.targetId },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                ) {
                    Text(
                        text = exemption.scope.arabicLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                text = "السبب: ${exemption.reason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = exemption.expiresAtIso?.let { "ينتهي: ${formatShortIsoDate(it)}" } ?: "بدون تاريخ انتهاء",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = onRevokeClick,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text(
                        text = if (exemption.isActive) "إلغاء الإعفاء" else "ملغى",
                        color = if (exemption.isActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GrantExemptionDialog(
    isOnline: Boolean,
    onSearchTargets: suspend (scope: ExemptionScope, query: String) -> List<ExemptionTarget>,
    onDismiss: () -> Unit,
    onConfirm: (scope: ExemptionScope, targetId: String, reason: String, expiresAtIso: String?) -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var selectedScope by remember { mutableStateOf(ExemptionScope.HALAQA) }
    var searchQuery by remember { mutableStateOf("") }
    var targets by remember { mutableStateOf<List<ExemptionTarget>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var selectedTarget by remember { mutableStateOf<ExemptionTarget?>(null) }
    var reason by remember { mutableStateOf("") }
    var expiresAt by remember { mutableStateOf("") }

    LaunchedEffect(selectedScope, searchQuery, isOnline) {
        if (!isOnline) {
            targets = emptyList()
            isSearching = false
            searchError = "يلزم اتصال بالإنترنت للبحث عن الجهات."
            return@LaunchedEffect
        }
        if (searchQuery.isNotBlank()) {
            delay(250)
        }
        isSearching = true
        searchError = null
        try {
            val result = onSearchTargets(selectedScope, searchQuery.trim())
            targets = result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            targets = emptyList()
            searchError = "تعذر تحميل قائمة النتائج. حاول مجدداً."
        } finally {
            isSearching = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("منح إعفاء من الرسوم", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                // 2x2 scope grid keeps all Arabic labels crisp on a single line.
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExemptionScope.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            pair.forEach { scope ->
                                val selected = scope == selectedScope
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                        .clickable(role = Role.RadioButton) {
                                            if (selectedScope != scope) {
                                                selectedScope = scope
                                                selectedTarget = null
                                                searchQuery = ""
                                            }
                                        },
                                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                                    color = if (selected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainer,
                                    border = if (selected) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                    ) {
                                        Text(
                                            text = scope.arabicLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("ابحث بالاسم (${selectedScope.arabicLabel})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = 180.dp),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    when {
                        isSearching -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(HalaqatiUiTokens.SpaceMd),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = HalaqatiDesignColors.AntiqueGold,
                                )
                                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))
                                Text(
                                    text = "جارٍ البحث...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        searchError != null -> {
                            Text(
                                text = searchError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
                            )
                        }

                        targets.isEmpty() -> {
                            Text(
                                text = "لا توجد نتائج مطابقة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
                            )
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                items(items = targets, key = { it.id }) { target ->
                                    val isSelected = selectedTarget?.id == target.id
                                    val rowBg = when {
                                        isSelected && isDark -> HalaqatiDesignColors.Hero
                                        isSelected -> HalaqatiDesignColors.GoldSoft
                                        else -> Color.Transparent
                                    }
                                    val labelColor = if (isSelected && isDark) Color.White else MaterialTheme.colorScheme.onSurface
                                    val subColor = if (isSelected && isDark) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.onSurfaceVariant
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                            .background(rowBg)
                                            .clickable(role = Role.RadioButton) { selectedTarget = target }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = target.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = labelColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (target.subtitle.isNotBlank()) {
                                                Text(
                                                    text = target.subtitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = subColor,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "محدد",
                                                tint = if (isDark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }

                selectedTarget?.let { picked ->
                    Text(
                        text = "الجهة المختارة: ${picked.label}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceXs),
                ) {
                    items(items = com.mohammedsamir.halaqati.subscription.ExemptionReasonPresets.ALL, key = { it }) { preset ->
                        val selected = reason.trim() == preset
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (selected) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clickable(role = Role.Button) { reason = preset },
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("سبب الإعفاء", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = expiresAt,
                    onValueChange = { expiresAt = it },
                    label = { Text("تاريخ انتهاء اختياري (ISO)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val picked = selectedTarget
                    val trimmedReason = reason.trim()
                    if (picked != null && trimmedReason.isNotEmpty()) {
                        onConfirm(
                            selectedScope,
                            picked.id,
                            trimmedReason,
                            expiresAt.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                },
                enabled = selectedTarget != null && reason.isNotBlank(),
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                Text("حفظ الإعفاء", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                Text("إلغاء")
            }
        },
    )
}

@Composable
private fun EmptyAdminState(
    message: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceXl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
        ) {
            HalaqatiGradientIconMedallion(
                gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                ringColor = HalaqatiDesignColors.AntiqueGold,
                iconTint = HalaqatiDesignColors.AntiqueGold,
                iconVector = icon,
                sizeDp = 44.dp,
                iconSizeDp = 22.dp,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatEditableAmount(amountMinor: Long): String {
    val major = amountMinor / 100
    val minor = kotlin.math.abs(amountMinor % 100)
    return if (minor == 0L) major.toString() else "$major.${minor.toString().padStart(2, '0')}"
}

internal fun parseAmountToMinor(raw: String): Int? {
    val normalized = buildString(raw.length) {
        raw.trim().forEach { ch ->
            when (ch) {
                in '٠'..'٩' -> append('0' + (ch - '٠'))
                in '۰'..'۹' -> append('0' + (ch - '۰'))
                ',' -> append('.')
                else -> append(ch)
            }
        }
    }
    if (normalized.isEmpty()) return null
    return try {
        val bd = BigDecimal(normalized)
        if (bd <= BigDecimal.ZERO) return null
        val scaled = bd.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY)
        scaled.intValueExact()
    } catch (_: NumberFormatException) {
        null
    } catch (_: ArithmeticException) {
        null
    }
}

@Composable
private fun PaymentMethodsSettingsCard(
    methods: List<com.mohammedsamir.halaqati.subscription.PaymentMethod>,
    supportWhatsapp: String?,
    enabled: Boolean,
    onEditMethod: (com.mohammedsamir.halaqati.subscription.PaymentMethod) -> Unit,
    onSaveWhatsapp: (String?) -> Unit,
) {
    var whatsappText by remember(supportWhatsapp) { mutableStateOf(supportWhatsapp.orEmpty()) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceMd),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "وسائل الدفع وواتساب الدعم",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = {
                        onEditMethod(
                            com.mohammedsamir.halaqati.subscription.PaymentMethod(
                                id = "",
                                code = "",
                                kind = "wallet",
                                titleAr = "",
                                accountName = "",
                                accountValue = "",
                                branchOrNote = "",
                                sortOrder = methods.size + 1,
                                enabled = true,
                            ),
                        )
                    },
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" إضافة وسيلة", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            if (methods.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "لم تُحمَّل وسائل الدفع بعد. اضغط زر التحديث أعلى الشاشة أو «إضافة وسيلة» لإضافة جوال باي أو بال باي أو بنك فلسطين.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            methods.forEach { method ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = method.titleAr,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (method.isConfigured) method.accountValue else "غير مُعدّ بعد — اضغط تعديل لإضافة الرقم",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = { onEditMethod(method) },
                            enabled = enabled,
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) {
                            Text("تعديل", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = whatsappText,
                    onValueChange = { whatsappText = it },
                    label = { Text("واتساب الدعم", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onSaveWhatsapp(whatsappText.trim().takeIf { it.isNotEmpty() }) },
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("حفظ", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EditPaymentMethodDialog(
    method: com.mohammedsamir.halaqati.subscription.PaymentMethod,
    onDismiss: () -> Unit,
    onSave: (com.mohammedsamir.halaqati.subscription.PaymentMethod) -> Unit,
) {
    val isNew = method.id.isBlank() && method.code.isBlank()
    var kind by remember(method.id, method.code) { mutableStateOf(if (method.isBank) "bank" else "wallet") }
    var titleAr by remember(method.id, method.code) { mutableStateOf(method.titleAr) }
    var accountName by remember(method.id, method.code) { mutableStateOf(method.accountName) }
    var accountValue by remember(method.id, method.code) { mutableStateOf(method.accountValue) }
    var branchOrNote by remember(method.id, method.code) { mutableStateOf(method.branchOrNote) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "إضافة وسيلة دفع" else "تعديل وسيلة الدفع", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                if (isNew) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceXs),
                    ) {
                        listOf("wallet" to "محفظة إلكترونية", "bank" to "حساب بنكي").forEach { (k, label) ->
                            val selected = kind == k
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                    .clickable(role = Role.RadioButton) { kind = k },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = titleAr,
                    onValueChange = { titleAr = it },
                    label = { Text("اسم الوسيلة", maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = accountName,
                    onValueChange = { accountName = it },
                    label = { Text("اسم المستلم / صاحب الحساب", maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = accountValue,
                    onValueChange = { accountValue = it },
                    label = { Text(if (kind == "bank") "رقم الحساب / IBAN" else "رقم الجوال / المحفظة", maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = branchOrNote,
                    onValueChange = { branchOrNote = it },
                    label = { Text("ملاحظة للمشترك", maxLines = 1) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedTitle = titleAr.trim()
                    if (trimmedTitle.length >= 2) {
                        val generatedCode = method.code.ifBlank {
                            "custom_${System.currentTimeMillis() % 100_000_000}"
                        }
                        onSave(
                            method.copy(
                                code = generatedCode,
                                kind = kind,
                                titleAr = trimmedTitle,
                                accountName = accountName.trim(),
                                accountValue = accountValue.trim(),
                                branchOrNote = branchOrNote.trim(),
                            ),
                        )
                    }
                },
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                Text(if (isNew) "إضافة الوسيلة" else "حفظ التغييرات", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) {
                Text("إلغاء")
            }
        },
    )
}
