package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.quran.TilawahCategory
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.ui.components.HalaqatiDecoratedSheetHeader
import com.mohammedsamir.halaqati.ui.components.halaqatiPressable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors

/** Shared course-only color semantics for toolbar and word overlays. */
internal fun tilawahCategoryColor(category: TilawahCategory, dark: Boolean): Color = when (category) {
    TilawahCategory.WORD -> if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
    TilawahCategory.LETTER -> if (dark) Color(0xFFFFCC80) else Color(0xFF965300)
    TilawahCategory.HARAKAH -> if (dark) Color(0xFFC9ADFF) else Color(0xFF6942B5)
    else -> if (dark) Color(0xFF80CBC4) else Color(0xFF006B62)
}

@Composable
internal fun TilawahWordEditor(
    ids: List<String>,
    marks: List<TilawahMark>,
    busy: Boolean,
    error: String?,
    onAdd: (TilawahCategory, String, String) -> Unit,
    onCorrect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSetOccurrences: (String, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = cs.background.red * 0.299f + cs.background.green * 0.587f + cs.background.blue * 0.114f < 0.5f
    var note by remember(ids) { mutableStateOf("") }
    var subtype by remember(ids) { mutableStateOf("") }
    var details by remember(ids) { mutableStateOf(false) }
    val selectedMarks = marks.filter { it.wordId in ids }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(24.dp),
            color = cs.surface,
            border = BorderStroke(width = 1.dp, color = HalaqatiDesignColors.AntiqueGold),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiDecoratedSheetHeader(
                    title = if (ids.size == 1) "تحديد موضع الخطأ" else "تحديد ${digits(ids.size)} كلمة",
                    subtitle = "إضافة أو تعديل علامات التلاوة لهذا الموضع",
                    iconVector = Icons.Default.MenuBook,
                    badgeText = if (selectedMarks.isNotEmpty()) "${digits(selectedMarks.size)} مسجل" else null,
                    onClose = { if (!busy) onDismiss() },
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "سجّل خطأ إضافيًا هنا فقط إذا تكرر فعليًا أثناء القراءة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    if (!error.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = cs.errorContainer,
                            border = BorderStroke(width = 1.dp, color = cs.error),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = cs.onErrorContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = error,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onErrorContainer,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TilawahCategory.entries.filter { it.major }.forEach { category ->
                            val accent = tilawahCategoryColor(category = category, dark = dark)
                            val btnShape = RoundedCornerShape(14.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(btnShape)
                                    .background(color = accent.copy(alpha = if (dark) 0.22f else 0.12f), shape = btnShape)
                                    .border(width = 1.dp, color = accent, shape = btnShape)
                                    .halaqatiPressable(enabled = !busy) { onAdd(category, note, subtype) }
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "إضافة خطأ ${category.label}"
                                        role = Role.Button
                                    }
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .background(color = accent, shape = CircleShape),
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        tint = cs.onSurface,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = category.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                    TextButton(
                        onClick = { details = !details },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.EditNote,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (details) "إخفاء التفاصيل" else "إضافة تصنيف أو ملاحظة",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (details) {
                        OutlinedTextField(
                            value = subtype,
                            onValueChange = { subtype = it.take(80) },
                            label = { Text("التصنيف الفرعي") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it.take(500) },
                            label = { Text("ملاحظة") },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy,
                        )
                    }
                    if (selectedMarks.isNotEmpty()) {
                        Text(
                            text = "العلامات المسجلة",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        selectedMarks.forEach { mark ->
                            val accent = tilawahCategoryColor(category = mark.category, dark = dark)
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(width = 1.dp, color = cs.outlineVariant),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .background(color = accent, shape = CircleShape),
                                        )
                                        Text(
                                            text = "${mark.wordId} · ${mark.category.label}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = cs.secondaryContainer,
                                        ) {
                                            Text(
                                                text = "× ${digits(mark.occurrences)}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.ExtraBold,
                                                color = cs.onSecondaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (mark.corrected) cs.primaryContainer else HalaqatiDesignColors.GoldSoft,
                                        ) {
                                            Text(
                                                text = if (mark.corrected) "صُحح" else "مفتوح",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (mark.corrected) cs.onPrimaryContainer else HalaqatiDesignColors.GoldCtaInk,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        TextButton(
                                            onClick = { onCorrect(mark.markId) },
                                            enabled = !busy,
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (mark.corrected) Icons.Default.Replay else Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (mark.corrected) "إعادة فتح" else "تم التصحيح", maxLines = 1)
                                        }
                                        TextButton(
                                            onClick = { onRemove(mark.markId) },
                                            enabled = !busy,
                                            modifier = Modifier.heightIn(min = 48.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp),
                                            colors = ButtonDefaults.textButtonColors(contentColor = cs.error),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text("حذف", maxLines = 1)
                                        }
                                    }
                                    if (mark.occurrences > 1) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            TextButton(
                                                onClick = { onSetOccurrences(mark.markId, mark.occurrences - 1) },
                                                enabled = !busy,
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Remove,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("إنقاص تكرار", maxLines = 1)
                                            }
                                            TextButton(
                                                onClick = { onSetOccurrences(mark.markId, 1) },
                                                enabled = !busy,
                                                modifier = Modifier.heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp),
                                            ) {
                                                Text("اعتماد خطأ واحد", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = onDismiss,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.primary,
                        contentColor = cs.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (busy) "جارٍ الحفظ…" else "تم",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
