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
    val paper: String = "A4",
    val showHeader: Boolean = true,
    val showFooter: Boolean = true,
) {
    // Closed, versioned preference format. Corrupt choices fall back as a unit.
    fun encode(): String = listOf("1", fontSize, bold, margins, table, accent, pattern, cover,
        includeDetails, organizationLogos, paper, showHeader, showFooter).joinToString("|")

    companion object {
        fun decode(raw: String?): LivePremiumStyle {
            val parts = raw?.split('|') ?: return LivePremiumStyle()
            if (parts.size != 13 || parts[0] != "1" ||
                parts[1] !in setOf("11", "12", "13") ||
                parts[3] !in setOf("narrow", "balanced", "wide") ||
                parts[4] !in setOf("striped", "grid", "ruled") ||
                parts[5] !in setOf("#07583d", "#17436b", "#663455") ||
                parts[10] !in setOf("A4", "A3", "Letter") ||
                listOf(2, 6, 7, 8, 9, 11, 12).any { parts[it].toBooleanStrictOrNull() == null }
            ) return LivePremiumStyle()
            return LivePremiumStyle(parts[1], parts[2].toBoolean(), parts[3], parts[4], parts[5],
                parts[6].toBoolean(), parts[7].toBoolean(), parts[8].toBoolean(), parts[9].toBoolean(),
                parts[10], parts[11].toBoolean(), parts[12].toBoolean())
        }
    }

    fun json(): String = ReportCanonicalHasherV2.canonicalizeJcs(mapOf(
        "fontSize" to fontSize, "fontWeight" to if (bold) "600" else "400",
        "paper" to paper, "margins" to margins, "tableStyle" to table, "accent" to accent,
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
                StyleChoices("حجم الورق", style.paper, listOf("A4" to "A4", "A3" to "A3", "Letter" to "Letter")) {
                    style = style.copy(paper = it)
                }
                FilterChip(style.showHeader, { style = style.copy(showHeader = !style.showHeader) }, { Text("ترويسة الجهة") })
                FilterChip(style.showFooter, { style = style.copy(showFooter = !style.showFooter) }, { Text("هوية حلقاتي في التذييل") })
                Text("تبقى علامة المسودة وأرقام الصفحات ظاهرة.", style = MaterialTheme.typography.bodySmall)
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
