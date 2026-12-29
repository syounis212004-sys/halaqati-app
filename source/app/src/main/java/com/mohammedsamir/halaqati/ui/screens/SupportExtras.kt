@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.documents.DocumentImageEncoder
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiDecoratedSheetHeader
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradients
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEffectsSpring
import com.mohammedsamir.halaqati.ui.theme.HalaqatiPressSpring
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

/** RC49: currencies, payment details and the transfer-proof dialog shared by the admin and donor support screens. */
internal val CURRENCIES = listOf("ILS" to "شيكل ₪", "USD" to "دولار أمريكي $", "JOD" to "دينار أردني")
internal val PAY_METHODS = listOf("bank" to "تحويل بنكي", "wallet" to "محفظة إلكترونية")

internal fun currencySymbol(code: String) = when (code) { "USD" -> "$"; "JOD" -> "د.أ"; else -> "₪" }

internal fun amountLabel(amount: Double, currency: String): String =
    (if (amount == Math.rint(amount)) amount.toLong().toString() else String.format(Locale.US, "%.2f", amount)) + " " + currencySymbol(currency)

internal fun JSONObject.amountOrNull(): String? {
    val a = optDouble("amount", Double.NaN)
    return if (a.isNaN()) null else amountLabel(a, optString("currency").ifBlank { "ILS" })
}

internal fun payMethodLabel(m: String) = PAY_METHODS.firstOrNull { it.first == m }?.second ?: ""

/** Reads `pay_<key>` first (as returned by rc49_support_defaults) and falls back to unprefixed `<key>`. */
internal fun JSONObject?.payField(key: String): String {
    if (this == null) return ""
    val prefixed = optString("pay_$key").takeIf { it.isNotBlank() && it != "null" }
    if (prefixed != null) return prefixed
    return optString(key).takeIf { it.isNotBlank() && it != "null" }.orEmpty()
}

internal class PaymentForm(initial: JSONObject?) {
    var method by mutableStateOf(initial.payField("method"))
    var provider by mutableStateOf(initial.payField("provider"))
    var account by mutableStateOf(initial.payField("account"))
    var holder by mutableStateOf(initial.payField("holder"))
    var note by mutableStateOf(initial.payField("note"))

    fun putInto(json: JSONObject): JSONObject = json
        .put("pay_method", method.trim())
        .put("pay_provider", provider.trim())
        .put("pay_account", account.trim())
        .put("pay_holder", holder.trim())
        .put("pay_note", note.trim())
}

@Composable
internal fun PaymentFormFields(form: PaymentForm) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PAY_METHODS.forEach { (k, l) -> ProFilterChip(form.method == k, { form.method = k }, l, showCheckIcon = false) }
        }
        OutlinedTextField(form.provider, { form.provider = it }, label = { Text("اسم البنك أو المحفظة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(form.account, { form.account = it }, label = { Text("رقم الحساب أو المحفظة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(form.holder, { form.holder = it }, label = { Text("اسم صاحب الحساب") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(form.note, { form.note = it }, label = { Text("ملاحظة للمانح (اختياري)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
    }
}

@Composable
internal fun DefaultsDialog(initial: JSONObject?, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    var currency by remember(initial) {
        mutableStateOf(initial?.optString("currency")?.takeIf { it.isNotBlank() && it != "null" } ?: "ILS")
    }
    val form = remember(initial) { PaymentForm(initial) }
    val hasSavedAccount = remember(initial) {
        listOf("method", "provider", "account", "holder", "note").any { initial.payField(it).isNotBlank() }
    }
    var confirmClear by remember { mutableStateOf(false) }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiDecoratedSheetHeader(
                    title = "حساب الدعم الافتراضي",
                    subtitle = "يُعتمد تلقائيًا لكل بطاقة دون حساب مخصّص",
                    iconVector = Icons.Default.AccountBalance,
                    badgeText = if (initial.payField("account").isNotBlank()) "مضبوط" else "غير مضبوط",
                    onClose = onDismiss,
                )
                Text(
                    "يظهر للمانح في كل بطاقة لا تحدّد حسابًا خاصًا بها.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CURRENCIES.forEach { (k, l) -> ProFilterChip(currency == k, { currency = k }, l, showCheckIcon = false) }
                }
                PaymentFormFields(form)
                if (hasSavedAccount) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("مسح الحساب الافتراضي")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("إلغاء") }
                    TextButton(
                        onClick = { onSave(form.putInto(JSONObject().put("currency", currency))) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("حفظ", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }

    if (confirmClear) {
        HalaqatiAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("تأكيد مسح الحساب الافتراضي") },
            text = {
                Text(
                    "سيُزال رقم الحساب وتفاصيل التحويل الافتراضية من كل البطاقات التي تعتمد عليه حتى تُدخل حسابًا جديدًا.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onSave(
                            JSONObject()
                                .put("currency", currency)
                                .put("pay_method", "")
                                .put("pay_provider", "")
                                .put("pay_account", "")
                                .put("pay_holder", "")
                                .put("pay_note", ""),
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("نعم، امسح الحساب") }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClear = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("تراجع") }
            },
        )
    }
}

/** What the donor needs in order to transfer: where to, how much, and a copy button with animated feedback. */
@Composable
internal fun PaymentInfoCard(pay: JSONObject?, amount: String?, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    val reducedMotion = LocalReducedMotion.current
    val account = pay.payField("account")
    val method = payMethodLabel(pay.payField("method"))
    val provider = pay.payField("provider")
    val holder = pay.payField("holder")
    val note = pay.payField("note")
    var copied by remember(account) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }

    val copyScale by animateFloatAsState(
        targetValue = if (copied) 1.06f else 1f,
        animationSpec = HalaqatiPressSpring,
        label = "copy_scale",
    )
    val copyContainer by animateColorAsState(
        targetValue = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = 500f,
        ),
        label = "copy_container",
    )
    val copyContent by animateColorAsState(
        targetValue = if (copied) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = 500f,
        ),
        label = "copy_content",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiGradients.Emerald.a, HalaqatiGradients.Emerald.b),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconTint = Color.White,
                    iconVector = Icons.Default.AccountBalance,
                    sizeDp = 34.dp,
                    iconSizeDp = 18.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("بيانات التحويل", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val subtitle = listOf(method, provider).filter { it.isNotBlank() }.joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (account.isBlank()) {
                Text(
                    "لم يحدّد المدير بيانات الدفع بعد. تواصل معه لأخذ رقم الحساب.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                amount?.let {
                    Text(
                        "المبلغ: $it",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            account,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(account))
                                copied = true
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .graphicsLayer {
                                    val s = if (reducedMotion) 1f else copyScale
                                    scaleX = s
                                    scaleY = s
                                },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = copyContainer,
                                contentColor = copyContent,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = if (copied) "تم النسخ" else "نسخ رقم الحساب",
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (copied) "تم النسخ" else "نسخ", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (holder.isNotBlank()) {
                    Text("باسم: $holder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                }
                if (note.isNotBlank()) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun TransferDialog(onDismiss: () -> Unit, onSubmit: (String, String?) -> Unit) {
    val context = LocalContext.current
    var ref by remember { mutableStateOf("") }
    var image by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) image = DocumentImageEncoder.uriJpeg(context, uri, maxDimension = 1024, quality = 70)
    }
    HalaqatiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إثبات التحويل") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("أرسل رقم الحوالة أو صورة الإشعار (يكفي أحدهما).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(ref, { ref = it }, label = { Text("رقم الحوالة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (image == null) "إرفاق صورة الإشعار" else "تغيير الصورة")
                }
                if (image != null) Text("أُرفقت صورة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            TextButton(
                enabled = ref.trim().length >= 2 || image != null,
                onClick = { onSubmit(ref.trim(), image) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("إرسال") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء") }
        },
    )
}
