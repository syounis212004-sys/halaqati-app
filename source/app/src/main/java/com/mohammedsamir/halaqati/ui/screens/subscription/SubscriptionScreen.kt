package com.mohammedsamir.halaqati.ui.screens.subscription

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Verified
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.subscription.Cursor
import com.mohammedsamir.halaqati.subscription.ExemptionPrecedence
import com.mohammedsamir.halaqati.subscription.SubscriptionDurations
import com.mohammedsamir.halaqati.subscription.SubscriptionPlanQuote
import com.mohammedsamir.halaqati.subscription.SubscriptionRequest
import com.mohammedsamir.halaqati.subscription.SubscriptionState
import com.mohammedsamir.halaqati.subscription.SubscriptionStatus
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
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
    onSubmitTransfer: (months: Int, referenceCode: String, note: String) -> Unit,
    onLoadMoreHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeStep by remember { mutableIntStateOf(0) }
    var selectedMonths by remember(quotes) {
        mutableIntStateOf(quotes.firstOrNull()?.months ?: SubscriptionDurations.SUPPORTED_MONTHS.first())
    }
    var referenceCode by remember { mutableStateOf("") }
    var transferNote by remember { mutableStateOf("") }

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

            if (status?.isExempt != true) {
                item(key = "guided-payment-card") {
                    GuidedPaymentFlowCard(
                        activeStep = activeStep,
                        onSelectStep = { activeStep = it },
                        quotes = quotes,
                        selectedMonths = selectedMonths,
                        onSelectMonths = { selectedMonths = it },
                        referenceCode = referenceCode,
                        onReferenceCodeChange = { referenceCode = it },
                        transferNote = transferNote,
                        onTransferNoteChange = { transferNote = it },
                        selectedReceiptLabel = selectedReceiptLabel,
                        onPickReceipt = onPickReceipt,
                        pendingRequest = history.firstOrNull { it.status == SubscriptionState.PENDING },
                        isOnline = isOnline,
                        isSubmitting = isSubmitting,
                        onSubmit = {
                            onSubmitTransfer(selectedMonths, referenceCode.trim(), transferNote.trim())
                            activeStep = 2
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
                        border = cardHairline(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(HalaqatiUiTokens.SpaceXl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) HalaqatiDesignColors.Hero else HalaqatiDesignColors.GoldSoft,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = null,
                                tint = if (isDark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column {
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
                                text = "آخر تحديث: $updated",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = HalaqatiDesignColors.AntiqueGold,
                    )
                } else if (status != null) {
                    StatePill(state = status.state)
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
                if (status.isExempt) {
                    val scopeLabel = status.exemptionScope?.arabicLabel ?: "الحساب"
                    Text(
                        text = "معفى من الرسوم ضمن نطاق: $scopeLabel",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    status.exemptionReason?.let { reason ->
                        Text(
                            text = "السبب: $reason",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    status.exemptionExpiresAtIso?.let { expiry ->
                        Text(
                            text = "صالح حتى: $expiry",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = ExemptionPrecedence.SUMMARY_AR,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                            value = status.activeUntilIso ?: "—",
                        )
                        StatusMetricColumn(
                            label = "نهاية السماح",
                            value = status.graceUntilIso ?: "—",
                        )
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
    referenceCode: String,
    onReferenceCodeChange: (String) -> Unit,
    transferNote: String,
    onTransferNoteChange: (String) -> Unit,
    selectedReceiptLabel: String?,
    onPickReceipt: () -> Unit,
    pendingRequest: SubscriptionRequest?,
    isOnline: Boolean,
    isSubmitting: Boolean,
    onSubmit: () -> Unit,
) {
    val steps = listOf("اختر المدة", "التحويل ورفع الإيصال", "تتبع الحالة")
    val selectedQuote = quotes.firstOrNull { it.months == selectedMonths }

    Surface(
        modifier = Modifier.fillMaxWidth(),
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

            when (activeStep) {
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
                        enabled = selectedQuote != null,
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
                            text = "متابعة إلى التحويل",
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
                                    .padding(HalaqatiUiTokens.SpaceMd),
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
                                Text(
                                    text = selectedQuote.formattedAmount(),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = referenceCode,
                        onValueChange = onReferenceCodeChange,
                        label = { Text("رقم المرجع / الحوالة", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedButton(
                        onClick = onPickReceipt,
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
                            text = selectedReceiptLabel?.takeIf { it.isNotBlank() } ?: "إرفاق إيصال التحويل",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedTextField(
                        value = transferNote,
                        onValueChange = onTransferNoteChange,
                        label = { Text("ملاحظة اختيارية", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = onSubmit,
                        enabled = isOnline && !isSubmitting && selectedQuote != null && referenceCode.isNotBlank(),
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
                                text = "إرسال طلب التفعيل للمراجعة",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                            Icon(
                                imageVector = Icons.Outlined.HourglassTop,
                                contentDescription = null,
                                tint = HalaqatiDesignColors.AntiqueGold,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "طلبك قيد المراجعة لدى إدارة المنصة",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "المدة: ${SubscriptionDurations.monthsLabelAr(pendingRequest.months)} • ${pendingRequest.createdAtIso}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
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
                currency = "",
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
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (quote.amountMinor > 0L) quote.formattedAmount() else "بانتظار السعر",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = if (isSelected && !isDark) HalaqatiDesignColors.Gold else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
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
                    text = SubscriptionDurations.monthsLabelAr(request.months),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatePill(state = request.status)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = request.createdAtIso,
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
    val (bg, fg) = statusColors(state.statusKind)
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
    ) {
        Text(
            text = state.arabicLabel,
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
