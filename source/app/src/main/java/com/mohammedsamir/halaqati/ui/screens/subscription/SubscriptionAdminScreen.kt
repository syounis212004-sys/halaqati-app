package com.mohammedsamir.halaqati.ui.screens.subscription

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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.subscription.ExemptionPrecedence
import com.mohammedsamir.halaqati.subscription.ExemptionScope
import com.mohammedsamir.halaqati.subscription.FeeExemption
import com.mohammedsamir.halaqati.subscription.SubscriptionDurations
import com.mohammedsamir.halaqati.subscription.SubscriptionRequest
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import com.mohammedsamir.halaqati.ui.theme.statusColors

/**
 * Dedicated platform-owner review & fee exemptions screen.
 *
 * Tabs:
 * 0. `طابور المراجعة`: approve / reject manual transfer requests with reason confirmation.
 * 1. `الإعفاءات`: filter chips (`الكل` / `حلقات` / `طلاب` / `أولياء أمور`), grant form
 *    (scope, target id, reason, optional expiry), and revoke confirmation dialog.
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
    onApprove: (requestId: String) -> Unit,
    onReject: (requestId: String, reason: String) -> Unit,
    onGrantExemption: (scope: ExemptionScope, targetId: String, reason: String, expiresAtIso: String?) -> Unit,
    onRevokeExemption: (exemptionId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeTab by remember { mutableIntStateOf(0) }
    var rejectingRequest by remember { mutableStateOf<SubscriptionRequest?>(null) }
    var rejectionReason by remember { mutableStateOf("") }
    var revokingExemption by remember { mutableStateOf<FeeExemption?>(null) }
    var showGrantDialog by remember { mutableStateOf(false) }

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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AdminTabButton(
                    label = "طابور المراجعة",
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

            if (activeTab == 0) {
                if (pendingRequests.isEmpty()) {
                    item(key = "queue-empty") {
                        EmptyAdminState("لا توجد طلبات اشتراك بانتظار المراجعة")
                    }
                } else {
                    items(items = pendingRequests, key = { it.id }) { req ->
                        PendingReviewCard(
                            request = req,
                            enabled = isOnline && !isBusy,
                            onApprove = { onApprove(req.id) },
                            onRejectClick = {
                                rejectionReason = ""
                                rejectingRequest = req
                            },
                        )
                    }
                }
            } else {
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

                if (exemptions.isEmpty()) {
                    item(key = "exemptions-empty") {
                        EmptyAdminState("لا توجد إعفاءات مطابقة للتصفية الحالية")
                    }
                } else {
                    items(items = exemptions, key = { it.id }) { exemption ->
                        ExemptionCard(
                            exemption = exemption,
                            enabled = isOnline && !isBusy && exemption.isActive,
                            onRevokeClick = { revokingExemption = exemption },
                        )
                    }
                }
            }

            item(key = "admin-bottom-spacer") {
                Spacer(modifier = Modifier.height(HalaqatiUiTokens.SpaceXl))
            }
        }
    }

    rejectingRequest?.let { req ->
        AlertDialog(
            onDismissRequest = { rejectingRequest = null },
            title = { Text("رفض طلب الاشتراك", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                    Text(
                        text = "الحساب: ${req.requesterName}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = { rejectionReason = it },
                        label = { Text("سبب الرفض", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = rejectionReason.trim()
                        if (trimmed.isNotEmpty()) {
                            onReject(req.id, trimmed)
                            rejectingRequest = null
                        }
                    },
                    enabled = rejectionReason.isNotBlank(),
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
                Text(
                    text = "هل تريد إلغاء إعفاء ${exemption.scope.arabicLabel}: ${exemption.targetLabel}؟",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRevokeExemption(exemption.id)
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
            onDismiss = { showGrantDialog = false },
            onConfirm = { scope, targetId, reason, expiresAt ->
                onGrantExemption(scope, targetId, reason, expiresAt)
                showGrantDialog = false
            },
        )
    }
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
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = " ($count)",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = fg,
                maxLines = 1,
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
    onApprove: () -> Unit,
    onRejectClick: () -> Unit,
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
                StatePill(state = request.status)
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
                    onClick = onApprove,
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
                    text = exemption.expiresAtIso?.let { "ينتهي: $it" } ?: "بدون تاريخ انتهاء",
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
    onDismiss: () -> Unit,
    onConfirm: (scope: ExemptionScope, targetId: String, reason: String, expiresAtIso: String?) -> Unit,
) {
    var selectedScope by remember { mutableStateOf(ExemptionScope.HALAQA) }
    var targetId by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var expiresAt by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("منح إعفاء من الرسوم", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HalaqatiUiTokens.SpaceSm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ExemptionScope.entries.forEach { scope ->
                        val selected = scope == selectedScope
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                .clickable(role = Role.RadioButton) { selectedScope = scope },
                            shape = RoundedCornerShape(HalaqatiUiTokens.RadiusSmall),
                            color = if (selected) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.surfaceContainer,
                            border = if (selected) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            ) {
                                Text(
                                    text = scope.arabicLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = targetId,
                    onValueChange = { targetId = it },
                    label = { Text("معرّف الجهة (UUID)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                    val trimmedId = targetId.trim()
                    val trimmedReason = reason.trim()
                    if (trimmedId.isNotEmpty() && trimmedReason.isNotEmpty()) {
                        onConfirm(
                            selectedScope,
                            trimmedId,
                            trimmedReason,
                            expiresAt.trim().takeIf { it.isNotEmpty() },
                        )
                    }
                },
                enabled = targetId.isNotBlank() && reason.isNotBlank(),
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
private fun EmptyAdminState(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = cardHairline(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(HalaqatiUiTokens.SpaceXl),
        )
    }
}
