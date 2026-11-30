package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.quran.TilawahCategory
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarks

/** Shared course-only color semantics for toolbar and word overlays. */
internal fun tilawahCategoryColor(category: TilawahCategory, dark: Boolean): Color = when (category) {
    TilawahCategory.WORD -> if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
    TilawahCategory.LETTER -> if (dark) Color(0xFFFFCC80) else Color(0xFF965300)
    TilawahCategory.HARAKAH -> if (dark) Color(0xFFC9ADFF) else Color(0xFF6942B5)
    else -> if (dark) Color(0xFF80CBC4) else Color(0xFF006B62)
}

@Composable
internal fun TilawahMushafTools(
    side: Boolean, tool: Tool, busy: Boolean, canUndo: Boolean, canRedo: Boolean,
    onTool: (Tool) -> Unit, onUndo: () -> Unit, onRedo: () -> Unit,
    category: TilawahCategory, onCategory: (TilawahCategory) -> Unit,
    marks: List<TilawahMark>, dark: Boolean,
) {
    val categories = TilawahCategory.entries.filter { it.major }
    val categoryCell: @Composable (TilawahCategory, Modifier) -> Unit = { item, modifier ->
        val color = tilawahCategoryColor(item, dark)
        FilterChip(
            selected = category == item && tool != Tool.Erase, onClick = { onCategory(item) }, enabled = !busy,
            modifier = modifier.heightIn(min = 48.dp),
            label = { Text("${item.label} · ${TilawahMarks.count(marks, item)}", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium) },
            leadingIcon = { Box(Modifier.size(8.dp).background(color, CircleShape)) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = color.copy(alpha = .16f), selectedLabelColor = color),
        )
    }
    val toolCell: @Composable (Tool, String, Modifier) -> Unit = { value, label, modifier ->
        FilterChip(selected = tool == value, onClick = { onTool(value) }, enabled = !busy, modifier = modifier.heightIn(min = 48.dp),
            label = { Text(label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium) })
    }
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        if (side) Column(Modifier.width(112.dp).verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            categories.forEach { categoryCell(it, Modifier.fillMaxWidth()) }
            HorizontalDivider()
            toolCell(Tool.Tap, "كلمة", Modifier.fillMaxWidth())
            toolCell(Tool.Highlight, "نطاق", Modifier.fillMaxWidth())
            toolCell(Tool.Erase, "محو", Modifier.fillMaxWidth())
            TextButton(onClick = onUndo, enabled = !busy && canUndo, modifier = Modifier.fillMaxWidth()) { Text("تراجع") }
            TextButton(onClick = onRedo, enabled = !busy && canRedo, modifier = Modifier.fillMaxWidth()) { Text("إعادة") }
        } else Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                categories.forEach { categoryCell(it, Modifier.weight(1f)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                toolCell(Tool.Tap, "لمس", Modifier.weight(1f))
                toolCell(Tool.Highlight, "نطاق", Modifier.weight(1f))
                toolCell(Tool.Erase, "محو", Modifier.weight(1f))
                TextButton(onClick = onUndo, enabled = !busy && canUndo, modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("تراجع", maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                TextButton(onClick = onRedo, enabled = !busy && canRedo, modifier = Modifier.weight(1f), contentPadding = PaddingValues(2.dp)) { Text("إعادة", maxLines = 1, style = MaterialTheme.typography.labelMedium) }
            }
            Text("المس لإضافة أو إزالة العلامة · مطولًا للتكرار والتفاصيل", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
internal fun TilawahWordEditor(
    ids: List<String>, marks: List<TilawahMark>, busy: Boolean, error: String?,
    onAdd: (TilawahCategory, String, String) -> Unit, onCorrect: (String) -> Unit,
    onRemove: (String) -> Unit, onSetOccurrences: (String, Int) -> Unit, onDismiss: () -> Unit,
) {
    var note by remember(ids) { mutableStateOf("") }
    var subtype by remember(ids) { mutableStateOf("") }
    var details by remember(ids) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (ids.size == 1) "تحديد موضع الخطأ" else "تحديد ${ids.size} كلمة") },
        text = {
            Column(Modifier.heightIn(max = 410.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("سجّل خطأ إضافيًا هنا فقط إذا تكرر فعليًا أثناء القراءة.", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TilawahCategory.entries.filter { it.major }.forEach { category ->
                        FilledTonalButton(onClick = { onAdd(category, note, subtype) }, enabled = !busy, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
                            Text("+ ${category.label}", maxLines = 1, softWrap = false)
                        }
                    }
                }
                TextButton(onClick = { details = !details }) { Text(if (details) "إخفاء التفاصيل" else "إضافة تصنيف أو ملاحظة") }
                if (details) {
                    OutlinedTextField(value = subtype, onValueChange = { subtype = it.take(80) }, label = { Text("التصنيف الفرعي") }, modifier = Modifier.fillMaxWidth(), enabled = !busy, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it.take(500) }, label = { Text("ملاحظة") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                }
                val selected = marks.filter { it.wordId in ids }
                if (selected.isNotEmpty()) {
                    Text("العلامات المسجلة", fontWeight = FontWeight.Bold)
                    selected.forEach { mark ->
                        Text("${mark.wordId} · ${mark.category.label} × ${mark.occurrences} · ${if (mark.corrected) "صُحح" else "مفتوح"}")
                        Row {
                            TextButton(onClick = { onCorrect(mark.markId) }, enabled = !busy) { Text(if (mark.corrected) "إعادة فتح" else "تم التصحيح") }
                            TextButton(onClick = { onRemove(mark.markId) }, enabled = !busy) { Text("حذف") }
                        }
                        if (mark.occurrences > 1) Row {
                            TextButton(onClick = { onSetOccurrences(mark.markId, mark.occurrences - 1) }, enabled = !busy) { Text("إنقاص تكرار") }
                            TextButton(onClick = { onSetOccurrences(mark.markId, 1) }, enabled = !busy) { Text("اعتماد خطأ واحد") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(if (busy) "جارٍ الحفظ…" else "تم") } },
    )
}
