package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mohammedsamir.halaqati.domain.report.v2.ReportCanonicalHasherV2

// Only schema-backed options consumed by the recovered renderer. Never accept raw CSS or JS.
internal data class LivePremiumStyle(
    val fontSize: String = "11",
    val bold: Boolean = false,
    val margins: String = "balanced",
    val table: String = "striped",
    val accent: String = "#07583d",
    val pattern: Boolean = true,
    val cover: Boolean = true,
    val includeDetails: Boolean = false,
    val organizationLogos: Boolean = true,
) {
    fun json(): String = ReportCanonicalHasherV2.canonicalizeJcs(mapOf(
        "fontSize" to fontSize, "fontWeight" to if (bold) "600" else "400",
        "margins" to margins, "tableStyle" to table, "accent" to accent,
        "header" to accent, "footer" to accent, "pattern" to pattern,
    ))
}

@Composable
internal fun PremiumStyleDialog(initial: LivePremiumStyle, dismiss: () -> Unit, apply: (LivePremiumStyle) -> Unit) {
    var style by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Text("تخصيص صفحات التقرير", style = MaterialTheme.typography.titleLarge)
                StyleChoices("حجم خط Cairo", style.fontSize, listOf("11" to "11", "12" to "12", "13" to "13")) {
                    style = style.copy(fontSize = it)
                }
                StyleChoices("هوامش الصفحة", style.margins, listOf("narrow" to "ضيقة", "balanced" to "متوازنة", "wide" to "واسعة")) {
                    style = style.copy(margins = it)
                }
                StyleChoices("الجدول", style.table, listOf("striped" to "متناوب", "grid" to "شبكة", "ruled" to "سطور")) {
                    style = style.copy(table = it)
                }
                StyleChoices("لون العناوين", style.accent, listOf("#07583d" to "أخضر", "#17436b" to "أزرق", "#663455" to "أرجواني")) {
                    style = style.copy(accent = it)
                }
                FilterChip(style.bold, { style = style.copy(bold = !style.bold) }, { Text("خط عريض") })
                FilterChip(style.pattern, { style = style.copy(pattern = !style.pattern) }, { Text("زخرفة الورق الملوّن") })
                FilterChip(style.organizationLogos, { style = style.copy(organizationLogos = !style.organizationLogos) }, { Text("شعارات الجهات المرتبطة") })
                FilterChip(style.cover, { style = style.copy(cover = !style.cover) }, { Text("صفحة غلاف") })
                FilterChip(style.includeDetails, { style = style.copy(includeDetails = !style.includeDetails) }, { Text("إرفاق السجلات التفصيلية في الشامل") })
                TextButton({ style = LivePremiumStyle() }) { Text("استعادة الإعدادات الأصلية") }
                Button({ apply(style) }, Modifier.fillMaxWidth()) { Text("تطبيق على المعاينة وملفات PDF والصور") }
            }
        }
    }
}

@Composable
private fun StyleChoices(label: String, current: String, options: List<Pair<String,String>>, select: (String) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    ChipLine(items = options) { option, modifier ->
        ProFilterChip(selected = option.first == current, onClick = { select(option.first) },
            label = option.second, modifier = modifier.fillMaxWidth(), showCheckIcon = false)
    }
}
