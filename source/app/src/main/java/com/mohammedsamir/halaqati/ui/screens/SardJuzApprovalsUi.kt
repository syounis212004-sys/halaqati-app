package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.SardJuzApproval
import com.mohammedsamir.halaqati.data.SardJuzRules
import com.mohammedsamir.halaqati.model.RecitationRow
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.halaqatiPressable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared emerald+gold card for full-Juz Sard certifications.
 * Used in both the Sard student session sheet (with compactStrip = true for single-screen fit)
 * and StudentProfileScreen (visible to teachers, supervisors, admins, and guardians).
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SardJuzApprovalsCard(
    studentId: String,
    halaqaId: String?,
    sardRecitations: List<RecitationRow>,
    canApprove: Boolean,
    modifier: Modifier = Modifier,
    todayIso: String = LocalDate.now().toString(),
    refreshKey: Any? = null,
    onChanged: (() -> Unit)? = null,
    onStartFullJuzSard: ((juz: Int, pageRange: IntRange) -> Unit)? = null,
    compactStrip: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    var approvals by remember(studentId) { mutableStateOf<List<SardJuzApproval>>(emptyList()) }
    var loaded by remember(studentId) { mutableStateOf(false) }
    var showSheet by remember(studentId) { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pickerJuz by remember { mutableIntStateOf(30) }
    var approvalNote by remember { mutableStateOf("") }
    var revokeTarget by remember { mutableStateOf<SardJuzApproval?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(studentId, refreshKey) {
        if (studentId.isBlank()) return@LaunchedEffect
        val local = try {
            withContext(Dispatchers.IO) {
                AppGraph.repo.sardJuzApprovals(studentId = studentId, allowNetwork = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        approvals = local
        loaded = true
        val remote = try {
            withContext(Dispatchers.IO) {
                AppGraph.repo.sardJuzApprovals(studentId = studentId, allowNetwork = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (remote != null) approvals = remote
    }

    val approvedSet = remember(approvals) { approvals.map { it.juz }.toSet() }
    val suggestedJuzs = remember(sardRecitations, approvedSet) {
        SardJuzRules.readyForApproval(recitations = sardRecitations, approvedJuzs = approvedSet)
    }
    if (!loaded && approvals.isEmpty() && !canApprove) {
        return
    }

    val launchFullJuz: ((Int, IntRange) -> Unit)? = onStartFullJuzSard?.let { callback ->
        { juz, range ->
            showPicker = false
            showSheet = false
            callback(juz, range)
        }
    }

    fun approve(juz: Int, note: String?) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    AppGraph.repo.approveSardJuz(
                        studentId = studentId,
                        halaqaId = halaqaId,
                        juz = juz,
                        approvedOn = todayIso,
                        note = note,
                    )
                }
                approvals = withContext(Dispatchers.IO) {
                    AppGraph.repo.sardJuzApprovals(studentId = studentId, allowNetwork = false)
                }
                statusMessage = "تم اعتماد سرد الجزء $juz كاملًا"
                showPicker = false
                approvalNote = ""
                onChanged?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusMessage = e.message ?: "تعذر اعتماد الجزء"
            }
        }
    }

    val fullCardBody: @Composable (Modifier) -> Unit = { cardModifier ->
        Surface(
            modifier = cardModifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 420f),
                ),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconVector = Icons.Default.Verified,
                            sizeDp = 36.dp,
                            iconSizeDp = 20.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "الأجزاء المسردة المعتمدة",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${approvals.size} من 30 جزءًا معتمدًا",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (canApprove) {
                        FilledTonalButton(
                            onClick = {
                                pickerJuz = suggestedJuzs.firstOrNull()
                                    ?: (30 downTo 1).firstOrNull { it !in approvedSet }
                                    ?: 30
                                showPicker = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = HalaqatiUiTokens.TouchTarget),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = HalaqatiDesignColors.GoldSoft,
                                contentColor = HalaqatiDesignColors.Ink,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "اعتماد جزء",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }

            if (canApprove && suggestedJuzs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = HalaqatiDesignColors.GoldSoft,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "جاهز لسرد الجزء كاملًا",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = HalaqatiDesignColors.Ink,
                        )
                        suggestedJuzs.forEach { juz ->
                            val range = SardJuzRules.pageRangeOf(juz)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (range != null) {
                                    Text(
                                        text = "الجزء $juz (صفحات ${range.first}–${range.last})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = HalaqatiDesignColors.Ink,
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (launchFullJuz != null && range != null) {
                                        Button(
                                            onClick = { launchFullJuz(juz, range) },
                                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = HalaqatiDesignColors.Hero,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MenuBook,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "سرد الجزء $juz كاملًا بالمصحف",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                        TextButton(
                                            onClick = { approve(juz = juz, note = null) },
                                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = HalaqatiDesignColors.Hero,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "اعتماد مباشرة",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = HalaqatiDesignColors.Ink,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = 4.dp),
                                            )
                                        }
                                    } else {
                                        Button(
                                            onClick = { approve(juz = juz, note = null) },
                                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = HalaqatiDesignColors.Hero,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                            ),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "اعتماد مباشرة",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (approvals.isEmpty()) {
                Text(
                    text = if (canApprove) {
                        "لا توجد أجزاء سرد معتمدة بعد — يمكنك فتح أي جزء بالمصحف أو اعتماده مباشرةً مستقلًا عن المقرر اليومي."
                    } else {
                        "لا توجد أجزاء سرد معتمدة حتى الآن."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    approvals.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, HalaqatiDesignColors.Hero),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = if (canApprove) 2.dp else 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = null,
                                    tint = HalaqatiDesignColors.Hero,
                                    modifier = Modifier.size(16.dp),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = "الجزء ${item.juz} · معتمد",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.approvedOn.isNotBlank() || !item.note.isNullOrBlank()) {
                                        val detail = listOfNotNull(
                                            item.approvedOn.takeIf { it.isNotBlank() },
                                            item.note?.takeIf { it.isNotBlank() },
                                        ).joinToString(" · ")
                                        Text(
                                            text = detail,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (canApprove) {
                                    IconButton(
                                        onClick = { revokeTarget = item },
                                        modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "إلغاء اعتماد الجزء ${item.juz}",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = HalaqatiDesignColors.Hero,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
    }

    if (compactStrip) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .halaqatiPressable { showSheet = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconVector = Icons.Default.Verified,
                    sizeDp = 32.dp,
                    iconSizeDp = 18.dp,
                )
                Text(
                    text = "أجزاء السرد المعتمدة",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = "${approvals.size}/30",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (canApprove && suggestedJuzs.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = HalaqatiDesignColors.GoldSoft,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                    ) {
                        Text(
                            text = "جاهز ${suggestedJuzs.size}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = HalaqatiDesignColors.Ink,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = "عرض",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showSheet) {
            ModalBottomSheet(onDismissRequest = { showSheet = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding(),
                ) {
                    fullCardBody(Modifier)
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    } else {
        fullCardBody(modifier)
    }

    if (showPicker) {
        val selectedRange = SardJuzRules.pageRangeOf(pickerJuz)
        HalaqatiAlertDialog(
            onDismissRequest = { showPicker = false },
            icon = { Icon(imageVector = Icons.Default.Verified, contentDescription = null, tint = HalaqatiDesignColors.Hero) },
            title = { Text("اعتماد سرد جزء كامل") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { pickerJuz = if (pickerJuz <= 1) 30 else pickerJuz - 1 },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) { Text("-", maxLines = 1, softWrap = false) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "الجزء $pickerJuz",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                            if (selectedRange != null) {
                                Text(
                                    text = "صفحات ${selectedRange.first}–${selectedRange.last}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { pickerJuz = if (pickerJuz >= 30) 1 else pickerJuz + 1 },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) { Text("+", maxLines = 1, softWrap = false) }
                    }
                    OutlinedTextField(
                        value = approvalNote,
                        onValueChange = { approvalNote = it.take(120) },
                        label = { Text("ملاحظة اختيارية") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (launchFullJuz != null && selectedRange != null) {
                        FilledTonalButton(
                            onClick = { launchFullJuz(pickerJuz, selectedRange) },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = HalaqatiDesignColors.GoldSoft,
                                contentColor = HalaqatiDesignColors.Ink,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "فتح الجزء بالمصحف",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    Button(
                        onClick = { approve(juz = pickerJuz, note = approvalNote) },
                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                        colors = ButtonDefaults.buttonColors(containerColor = HalaqatiDesignColors.Hero),
                    ) {
                        Text(
                            text = "اعتماد",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPicker = false },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text(
                        text = "إلغاء",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
    }

    revokeTarget?.let { target ->
        HalaqatiAlertDialog(
            onDismissRequest = { revokeTarget = null },
            title = { Text("إلغاء اعتماد الجزء ${target.juz}") },
            text = { Text("سيُزال وسم الاعتماد عن الجزء ${target.juz} ويمكنك إعادة اعتماده في أي وقت.") },
            confirmButton = {
                Button(
                    onClick = {
                        revokeTarget = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    AppGraph.repo.revokeSardJuz(studentId = studentId, juz = target.juz)
                                }
                                approvals = withContext(Dispatchers.IO) {
                                    AppGraph.repo.sardJuzApprovals(studentId = studentId, allowNetwork = false)
                                }
                                statusMessage = "تم إلغاء اعتماد الجزء ${target.juz}"
                                onChanged?.invoke()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                statusMessage = e.message ?: "تعذر إلغاء الاعتماد"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("إلغاء الاعتماد") }
            },
            dismissButton = {
                TextButton(onClick = { revokeTarget = null }) { Text("تراجع") }
            },
        )
    }
}
