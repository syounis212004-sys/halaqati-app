package com.mohammedsamir.halaqati.ui.screens.subscription

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.subscription.Cursor
import com.mohammedsamir.halaqati.subscription.ExemptionPrecedence
import com.mohammedsamir.halaqati.subscription.ExemptionReasonPresets
import com.mohammedsamir.halaqati.subscription.PaymentMethod
import com.mohammedsamir.halaqati.subscription.PaymentRequestState
import com.mohammedsamir.halaqati.subscription.SubscriptionDurations
import com.mohammedsamir.halaqati.subscription.SubscriptionPlanQuote
import com.mohammedsamir.halaqati.subscription.SubscriptionRequest
import com.mohammedsamir.halaqati.subscription.SubscriptionState
import com.mohammedsamir.halaqati.subscription.SubscriptionStatus
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedAccelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import com.mohammedsamir.halaqati.ui.theme.statusColors

/**
 * Dedicated Halaqati-native subscription screen.
 *
 * Mount behind [com.mohammedsamir.halaqati.subscription.SubscriptionV2Feature.ENABLED].
 * All amounts come from server-calculated [quotes]; client never computes pricing or
 * mutates entitlement state optimistically.
 */
@Composable
fun SubscriptionScreen(
    status: SubscriptionStatus?,
    quotes: List<SubscriptionPlanQuote>,
    history: List<SubscriptionRequest>,
    nextCursor: Cursor?,
    isOnline: Boolean,
    isLoading: Boolean,
    isSubmitting: Boolean,
    errorMessage: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPickReceipt: () -> Unit,
    selectedReceiptLabel: String?,
    onSubmitTransfer: (months: Int, referenceCode: String, note: String, paymentMethodId: String?, senderInfo: String?) -> Unit,
    onLoadMoreHistory: () -> Unit,
    paymentMethods: List<PaymentMethod> = emptyList(),
    supportWhatsapp: String? = null,
    onOpenAdmin: (() -> Unit)? = null,
    initialMonths: Int? = null,
    initialReferenceCode: String = "",
    initialNote: String = "",
    onIntentFieldsChanged: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val pendingRequest = remember(history, status?.pendingRequest) {
        status?.pendingRequest ?: history.firstOrNull { it.status == PaymentRequestState.PENDING }
    }
    var activeStep by remember { mutableIntStateOf(0) }
    var selectedMonths by remember(quotes, initialMonths) {
        val defaultMonths = initialMonths
            ?.takeIf { it in SubscriptionDurations.SUPPORTED_MONTHS }
            ?: quotes.firstOrNull()?.months
            ?: SubscriptionDurations.SUPPORTED_MONTHS.first()
        mutableIntStateOf(defaultMonths)
    }
    var selectedMethodId by remember(paymentMethods) {
        mutableStateOf(paymentMethods.firstOrNull()?.id)
    }
    var senderInfo by remember { mutableStateOf("") }
    var referenceCode by remember(initialReferenceCode) { mutableStateOf(initialReferenceCode) }
    var transferNote by remember(initialNote) { mutableStateOf(initialNote) }

    // Move smoothly to tracking once the server actually records a pending request.
    LaunchedEffect(pendingRequest?.id, status?.pendingRequestId) {
        if (pendingRequest != null || !status?.pendingRequestId.isNullOrBlank()) {
            activeStep = 2
        }
    }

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
                    text = "حالة الاشتراك",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onOpenAdmin != null) {
                    IconButton(
                        onClick = onOpenAdmin,
                        modifier = Modifier.sizeIn(
                            minWidth = HalaqatiUiTokens.TouchTarget,
                            minHeight = HalaqatiUiTokens.TouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AdminPanelSettings,
                            contentDescription = "إدارة الاشتراكات",
                            tint = HalaqatiDesignColors.AntiqueGold,
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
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
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = HalaqatiUiTokens.ScreenHorizontal,
                vertical = HalaqatiUiTokens.SpaceLg,
            ),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceMd),
        ) {
            if (!isOnline) {
                item(key = "offline-banner") {
                    OfflineNoticeBanner()
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item(key = "error-banner") {
                    ErrorNoticeBanner(message = errorMessage)
                }
            }

            item(key = "status-card") {
                CalmSubscriptionStatusCard(status = status, isLoading = isLoading)
            }

            if (status?.state != SubscriptionState.ACCOUNT_RESTRICTED && status?.isExempt != true) {
                item(key = "guided-payment-card") {
                    GuidedPaymentFlowCard(
                        activeStep = activeStep,
                        onSelectStep = { activeStep = it },
                        quotes = quotes,
                        selectedMonths = selectedMonths,
                        onSelectMonths = { newMonths ->
                            if (newMonths != selectedMonths) {
                                selectedMonths = newMonths
                                onIntentFieldsChanged?.invoke()
                            }
                        },
                        paymentMethods = paymentMethods,
                        selectedMethodId = selectedMethodId,
                        onSelectMethodId = { newId ->
                            if (newId != selectedMethodId) {
                                selectedMethodId = newId
                                onIntentFieldsChanged?.invoke()
                            }
                        },
                        senderInfo = senderInfo,
                        onSenderInfoChange = { newSender ->
                            if (newSender != senderInfo) {
                                senderInfo = newSender
                                onIntentFieldsChanged?.invoke()
                            }
                        },
                        supportWhatsapp = supportWhatsapp,
                        referenceCode = referenceCode,
                        onReferenceCodeChange = { newRef ->
                            if (newRef != referenceCode) {
                                referenceCode = newRef
                                onIntentFieldsChanged?.invoke()
                            }
                        },
                        transferNote = transferNote,
                        onTransferNoteChange = { newNote ->
                            if (newNote != transferNote) {
                                transferNote = newNote
                                onIntentFieldsChanged?.invoke()
                            }
                        },
                        selectedReceiptLabel = selectedReceiptLabel,
                        onPickReceipt = onPickReceipt,
                        pendingRequest = pendingRequest,
                        hasServerPending = !status?.pendingRequestId.isNullOrBlank(),
                        isOnline = isOnline,
                        isSubmitting = isSubmitting,
                        onSubmit = {
                            onSubmitTransfer(
                                selectedMonths,
                                referenceCode.trim(),
                                transferNote.trim(),
                                selectedMethodId,
                                senderInfo.trim().takeIf { it.isNotEmpty() },
                            )
                        },
                    )
                }
            }

            item(key = "history-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = HalaqatiUiTokens.SpaceXs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "سجل الطلبات والمدفوعات",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${history.size}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            if (history.isEmpty() && !isLoading) {
                item(key = "history-empty") {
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
                                iconVector = Icons.Outlined.ReceiptLong,
                                sizeDp = 44.dp,
                                iconSizeDp = 22.dp,
                            )
                            Text(
                                text = "لا توجد طلبات اشتراك سابقة",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                items(items = history, key = { it.id }) { request ->
                    SubscriptionHistoryRow(request = request)
                }
            }

            if (nextCursor != null) {
                item(key = "load-more") {
                    OutlinedButton(
                        onClick = onLoadMoreHistory,
                        enabled = isOnline && !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                    ) {
                        Text(
                            text = "تحميل المزيد",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            item(key = "bottom-spacer") {
                Spacer(modifier = Modifier.height(HalaqatiUiTokens.SpaceXl))
            }
        }
    }
}

@Composable
private fun OfflineNoticeBanner() {
    val (bg, fg) = statusColors("warning")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
        color = bg,
    ) {
        Text(
            text = "وضع عدم الاتصال: يلزم اتصال بالإنترنت لإرسال الطلبات أو تحديث الحالة.",
            style = MaterialTheme.typography.bodySmall,
            color = fg,
            modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
        )
    }
}

@Composable
private fun ErrorNoticeBanner(message: String) {
    val (bg, fg) = statusColors("danger")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
        color = bg,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = fg,
            modifier = Modifier.padding(HalaqatiUiTokens.SpaceMd),
        )
    }
}

@Composable
private fun CalmSubscriptionStatusCard(
    status: SubscriptionStatus?,
    isLoading: Boolean,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .calmContentSize(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusLarge),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                ) {
                    HalaqatiGradientIconMedallion(
                        gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                        ringColor = HalaqatiDesignColors.AntiqueGold,
                        iconTint = HalaqatiDesignColors.AntiqueGold,
                        iconVector = Icons.Outlined.Verified,
                        sizeDp = 42.dp,
                        iconSizeDp = 22.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ملخص الاشتراك",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        status?.serverUpdatedAtIso?.let { updated ->
                            Text(
                                text = "آخر تحديث: ${formatShortIsoDate(updated)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))

                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = HalaqatiDesignColors.AntiqueGold,
                    )
                } else if (status != null) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StatePill(state = status.state)
                        if (status.scheduled) {
                            val (infoBg, infoFg) = statusColors("success")
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = infoBg,
                            ) {
                                Text(
                                    text = "مدفوع ومجدول",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = infoFg,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (status == null && !isLoading) {
                Text(
                    text = "لم يتم تحميل حالة الاشتراك بعد.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (status != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (status.state == SubscriptionState.ACCOUNT_RESTRICTED) {
                    val (bg, fg) = statusColors("danger")
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                        color = bg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "هذا الحساب مقيّد حالياً (مجمّد أو بانتظار اعتماد الإدارة). تبقى بياناتك واشتراكك محفوظة ولا يمكنك إجراء تعديلات حتى يتم تفعيل الحساب.",
                                style = MaterialTheme.typography.bodySmall,
                                color = fg,
                            )
                        }
                    }
                    val savedPaidStart = status.paidStartIso
                    val savedPaidEnd = status.paidEndIso
                    if (!savedPaidStart.isNullOrBlank() || !savedPaidEnd.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (!savedPaidStart.isNullOrBlank()) {
                                StatusMetricColumn(
                                    label = "بداية الفترة المدفوعة المحفوظة",
                                    value = formatShortIsoDate(savedPaidStart),
                                )
                            }
                            if (!savedPaidEnd.isNullOrBlank()) {
                                StatusMetricColumn(
                                    label = "نهاية الفترة المدفوعة المحفوظة",
                                    value = formatShortIsoDate(savedPaidEnd),
                                )
                            }
                        }
                    } else {
                        val savedActiveUntil = status.activeUntilIso
                        if (!savedActiveUntil.isNullOrBlank()) {
                            StatusMetricColumn(
                                label = "آخر صلاحية محفوظة",
                                value = formatShortIsoDate(savedActiveUntil),
                            )
                        }
                    }
                } else if (status.isExempt) {
                    val scopeLabel = status.exemptionScope?.arabicLabel ?: "الحساب"
                    val displayReason = status.exemptionReason
                        ?.takeIf { it.isNotBlank() && !it.contains("V2", ignoreCase = true) }
                        ?: ExemptionReasonPresets.DEFAULT_OWNER_ORDER
                    Text(
                        text = displayReason,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "نطاق الإعفاء: $scopeLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    status.exemptionExpiresAtIso?.let { expiry ->
                        Text(
                            text = "صالح حتى: ${formatShortIsoDate(expiry)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StatusMetricColumn(
                            label = "الأيام المتبقية",
                            value = status.daysRemaining?.toString() ?: "—",
                        )
                        StatusMetricColumn(
                            label = "ينتهي في",
                            value = status.activeUntilIso?.let(::formatShortIsoDate) ?: "—",
                        )
                        StatusMetricColumn(
                            label = "الرسم الشهري",
                            value = if (status.priceMinor > 0L) {
                                formatMinorAmount(status.priceMinor, status.currency)
                            } else {
                                status.graceUntilIso?.let(::formatShortIsoDate) ?: "—"
                            },
                        )
                    }
                    val scheduledPaidStart = status.paidStartIso
                    if (status.scheduled && !scheduledPaidStart.isNullOrBlank()) {
                        val (bg, fg) = statusColors("success")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            color = bg,
                        ) {
                            val endSuffix = status.paidEndIso?.let { " حتى ${formatShortIsoDate(it)}" }.orEmpty()
                            Text(
                                text = "اشتراكك المدفوع مجدول ليبدأ في ${formatShortIsoDate(scheduledPaidStart)}$endSuffix.",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = fg,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                    val latestRejected = status.latestRequest?.takeIf {
                        it.status == PaymentRequestState.REJECTED && !it.rejectionReason.isNullOrBlank()
                    }
                    if (latestRejected != null) {
                        val (bg, fg) = statusColors("danger")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            color = bg,
                        ) {
                            Text(
                                text = "سبب رفض آخر طلب: ${latestRejected.rejectionReason}",
                                style = MaterialTheme.typography.labelMedium,
                                color = fg,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            )
                        }
                    }
                    if (!status.pendingRequestId.isNullOrBlank() || status.pendingRequest != null) {
                        val (bg, fg) = statusColors("warning")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            color = bg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.HourglassTop,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "لديك طلب تفعيل قيد المراجعة لدى إدارة المنصة.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMetricColumn(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GuidedPaymentFlowCard(
    activeStep: Int,
    onSelectStep: (Int) -> Unit,
    quotes: List<SubscriptionPlanQuote>,
    selectedMonths: Int,
    onSelectMonths: (Int) -> Unit,
    paymentMethods: List<PaymentMethod>,
    selectedMethodId: String?,
    onSelectMethodId: (String) -> Unit,
    senderInfo: String,
    onSenderInfoChange: (String) -> Unit,
    supportWhatsapp: String?,
    referenceCode: String,
    onReferenceCodeChange: (String) -> Unit,
    transferNote: String,
    onTransferNoteChange: (String) -> Unit,
    selectedReceiptLabel: String?,
    onPickReceipt: () -> Unit,
    pendingRequest: SubscriptionRequest?,
    hasServerPending: Boolean,
    isOnline: Boolean,
    isSubmitting: Boolean,
    onSubmit: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    val steps = listOf("اختر المدة", "التحويل والإيصال", "تتبع الحالة")
    val selectedQuote = quotes.firstOrNull { it.months == selectedMonths }
    val selectedMethod = paymentMethods.firstOrNull { it.id == selectedMethodId } ?: paymentMethods.firstOrNull()
    val hasProof = referenceCode.isNotBlank() || !selectedReceiptLabel.isNullOrBlank()
    val hasPending = pendingRequest != null || hasServerPending

    fun openWhatsApp(message: String) {
        val raw = supportWhatsapp?.replace(Regex("[^0-9]"), "").orEmpty()
        if (raw.isEmpty()) return
        val uri = Uri.parse("https://wa.me/$raw?text=${Uri.encode(message)}")
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .calmContentSize(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusLarge),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, HalaqatiDesignColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HalaqatiUiTokens.SpaceLg),
            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceMd),
        ) {
            Text(
                text = "تجديد الاشتراك",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceXs),
            ) {
                steps.forEachIndexed { index, title ->
                    StepChip(
                        index = index + 1,
                        title = title,
                        selected = activeStep == index,
                        onClick = { onSelectStep(index) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            AnimatedContent(
                targetState = activeStep,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val forward = targetState >= initialState
                        val enter = fadeIn(
                            animationSpec = tween(220, easing = HalaqatiEmphasizedDecelerate),
                        ) + slideInHorizontally(
                            animationSpec = tween(220, easing = HalaqatiEmphasizedDecelerate),
                            initialOffsetX = { fullWidth -> if (forward) fullWidth / 10 else -fullWidth / 10 },
                        )
                        val exit = fadeOut(
                            animationSpec = tween(160, easing = HalaqatiEmphasizedAccelerate),
                        ) + slideOutHorizontally(
                            animationSpec = tween(160, easing = HalaqatiEmphasizedAccelerate),
                            targetOffsetX = { fullWidth -> if (forward) -fullWidth / 12 else fullWidth / 12 },
                        )
                        enter togetherWith exit
                    }
                },
                label = "subscription_step_transition",
            ) { step ->
                Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceMd)) {
                    when (step) {
                        0 -> {
                            Text(
                                text = "الأسعار تُحسب مباشرة من الخادم:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DurationPillsGrid(
                                quotes = quotes,
                                selectedMonths = selectedMonths,
                                onSelectMonths = onSelectMonths,
                            )
                            Button(
                                onClick = { onSelectStep(1) },
                                enabled = selectedQuote != null && !hasPending,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HalaqatiDesignColors.GoldCtaBg,
                                    contentColor = HalaqatiDesignColors.GoldCtaInk,
                                ),
                            ) {
                                Text(
                                    text = if (hasPending) "يوجد طلب قيد المراجعة" else "متابعة إلى التحويل",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        1 -> {
                            if (selectedQuote != null) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = HalaqatiUiTokens.SpaceMd, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = selectedQuote.labelAr,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = selectedQuote.formattedAmount(),
                                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                            )
                                            IconButton(
                                                onClick = {
                                                    val plainAmt = (selectedQuote.amountMinor / 100).toString()
                                                    clipboard.setText(AnnotatedString(plainAmt))
                                                    copiedLabel = "تم نسخ المبلغ"
                                                },
                                                modifier = Modifier.sizeIn(minWidth = HalaqatiUiTokens.TouchTarget, minHeight = HalaqatiUiTokens.TouchTarget),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.ContentCopy,
                                                    contentDescription = "نسخ المبلغ",
                                                    tint = HalaqatiDesignColors.AntiqueGold,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (paymentMethods.isNotEmpty()) {
                                Text(
                                    text = "اختر طريقة التحويل الرسمية:",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceXs),
                                ) {
                                    items(items = paymentMethods, key = { it.id }) { method ->
                                        val isSelected = method.id == selectedMethod?.id
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (isSelected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainer,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                                .clickable(role = Role.RadioButton) { onSelectMethodId(method.id) },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (method.isBank) Icons.Outlined.AccountBalance else Icons.Outlined.AccountBalanceWallet,
                                                    contentDescription = null,
                                                    tint = if (isSelected) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = method.titleAr,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }

                                selectedMethod?.let { method ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(HalaqatiUiTokens.SpaceMd),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = method.titleAr,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            if (method.isConfigured) {
                                                if (method.accountName.isNotBlank()) {
                                                    Text(
                                                        text = "اسم المستلم: ${method.accountName}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = method.accountValue,
                                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    OutlinedButton(
                                                        onClick = {
                                                            clipboard.setText(AnnotatedString(method.accountValue))
                                                            copiedLabel = "تم نسخ بيانات التحويل"
                                                        },
                                                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                                                    ) {
                                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.size(4.dp))
                                                        Text("نسخ", maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            } else {
                                                Text(
                                                    text = "بيانات هذه الوسيلة قيد الإعداد من مسؤول النظام. يمكنك التواصل عبر واتساب إذا توفّر.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            if (method.branchOrNote.isNotBlank()) {
                                                Text(
                                                    text = method.branchOrNote,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            copiedLabel?.let { lbl ->
                                                val (okBg, okFg) = statusColors("success")
                                                Surface(shape = RoundedCornerShape(999.dp), color = okBg) {
                                                    Text(
                                                        text = lbl,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = okFg,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = senderInfo,
                                onValueChange = onSenderInfoChange,
                                label = { Text("رقم الجوال أو اسم المحوِّل (لتأكيد الإشعار)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            OutlinedTextField(
                                value = referenceCode,
                                onValueChange = onReferenceCodeChange,
                                label = { Text("رقم المرجع / الحوالة", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            OutlinedButton(
                                onClick = onPickReceipt,
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))
                                Text(
                                    text = selectedReceiptLabel?.takeIf { it.isNotBlank() } ?: "إرفاق إيصال التحويل (اختياري)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Text(
                                text = "أدخل رقم المرجع أو أرفق صورة الإيصال (تُضغط تلقائياً إلى نحو 10–20 ك.ب للحفاظ على المساحة).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            OutlinedTextField(
                                value = transferNote,
                                onValueChange = onTransferNoteChange,
                                label = { Text("ملاحظة اختيارية", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Button(
                                onClick = onSubmit,
                                enabled = isOnline && !isSubmitting && !hasPending && selectedQuote != null && hasProof,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HalaqatiDesignColors.Hero,
                                    contentColor = Color.White,
                                ),
                            ) {
                                if (isSubmitting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = HalaqatiDesignColors.AntiqueGold,
                                    )
                                } else {
                                    Text(
                                        text = if (hasPending) "يوجد طلب قيد المراجعة" else "إرسال طلب التفعيل للمراجعة",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            if (!supportWhatsapp.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        val amountText = selectedQuote?.formattedAmount().orEmpty()
                                        val methodText = selectedMethod?.titleAr.orEmpty()
                                        openWhatsApp("مرحباً، أستفسر عن تحويل اشتراك حلقاتي بمبلغ $amountText عبر $methodText.")
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                                ) {
                                    Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(HalaqatiUiTokens.SpaceSm))
                                    Text("مراسلة الدعم عبر واتساب", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        else -> {
                            if (pendingRequest != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                                ) {
                                    HalaqatiGradientIconMedallion(
                                        gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                                        ringColor = HalaqatiDesignColors.AntiqueGold,
                                        iconTint = HalaqatiDesignColors.AntiqueGold,
                                        iconVector = Icons.Outlined.HourglassTop,
                                        sizeDp = 38.dp,
                                        iconSizeDp = 20.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "طلبك قيد المراجعة لدى إدارة المنصة",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "${SubscriptionDurations.monthsLabelAr(pendingRequest.months)} • ${formatMinorAmount(pendingRequest.amountMinor, pendingRequest.currency)} • ${formatShortIsoDate(pendingRequest.createdAtIso)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else if (hasServerPending) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                                ) {
                                    HalaqatiGradientIconMedallion(
                                        gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                                        ringColor = HalaqatiDesignColors.AntiqueGold,
                                        iconTint = HalaqatiDesignColors.AntiqueGold,
                                        iconVector = Icons.Outlined.HourglassTop,
                                        sizeDp = 38.dp,
                                        iconSizeDp = 20.dp,
                                    )
                                    Text(
                                        text = "لديك طلب تفعيل قيد المراجعة حالياً.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Text(
                                        text = "لا يوجد طلب معلق حالياً. يمكنك اختيار المدة وإرسال طلب جديد.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepChip(
    index: Int,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainer
    val fg = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = modifier
            .heightIn(min = HalaqatiUiTokens.TouchTarget)
            .clickable(role = Role.Tab, onClick = onClick),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
        color = bg,
        border = if (selected) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "$index",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (selected) HalaqatiDesignColors.AntiqueGold else fg,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DurationPillsGrid(
    quotes: List<SubscriptionPlanQuote>,
    selectedMonths: Int,
    onSelectMonths: (Int) -> Unit,
) {
    val ordered = if (quotes.isNotEmpty()) {
        quotes
    } else {
        SubscriptionDurations.SUPPORTED_MONTHS.map { months ->
            SubscriptionPlanQuote(
                months = months,
                currency = "ILS",
                amountMinor = 0L,
                labelAr = SubscriptionDurations.monthsLabelAr(months),
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
        ordered.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
            ) {
                pair.forEach { quote ->
                    val isSelected = quote.months == selectedMonths
                    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    val container = when {
                        isSelected && isDark -> HalaqatiDesignColors.Hero
                        isSelected -> HalaqatiDesignColors.GoldSoft
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }
                    val titleColor = if (isSelected && isDark) Color.White else MaterialTheme.colorScheme.onSurface
                    val priceColor = when {
                        isSelected && isDark -> HalaqatiDesignColors.AntiqueGold
                        isSelected -> HalaqatiDesignColors.Gold
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val border = if (isSelected) {
                        BorderStroke(1.5.dp, HalaqatiDesignColors.AntiqueGold)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.RadioButton) { onSelectMonths(quote.months) },
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMedium),
                        color = container,
                        border = border,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = quote.labelAr,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = titleColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (quote.amountMinor > 0L) quote.formattedAmount() else "بانتظار السعر",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = priceColor,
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
}

@Composable
private fun SubscriptionHistoryRow(request: SubscriptionRequest) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline() ?: BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    text = "${SubscriptionDurations.monthsLabelAr(request.months)} • ${formatMinorAmount(request.amountMinor, request.currency)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.size(HalaqatiUiTokens.SpaceSm))
                StatePill(state = request.status)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatShortIsoDate(request.createdAtIso),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!request.referenceCode.isNullOrBlank()) {
                    Text(
                        text = "مرجع: ${request.referenceCode}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!request.rejectionReason.isNullOrBlank()) {
                val (bg, fg) = statusColors("danger")
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = bg,
                ) {
                    Text(
                        text = "سبب الرفض: ${request.rejectionReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = fg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun StatePill(state: SubscriptionState) {
    StatusPill(label = state.arabicLabel, statusKind = state.statusKind)
}

@Composable
internal fun StatePill(state: PaymentRequestState) {
    StatusPill(label = state.arabicLabel, statusKind = state.statusKind)
}

@Composable
private fun StatusPill(label: String, statusKind: String) {
    val (bg, fg) = statusColors(statusKind)
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

internal fun formatMinorAmount(amountMinor: Long, currency: String = "ILS"): String =
    SubscriptionPlanQuote(
        months = 1,
        currency = currency.ifBlank { "ILS" },
        amountMinor = amountMinor,
        labelAr = "",
    ).formattedAmount()

internal fun formatShortIsoDate(iso: String): String {
    val trimmed = iso.trim()
    return if (trimmed.length >= 10 && trimmed[4] == '-' && trimmed[7] == '-') {
        trimmed.substring(0, 10)
    } else {
        trimmed
    }
}
