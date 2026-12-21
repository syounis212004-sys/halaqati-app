package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkKind
import com.mohammedsamir.halaqati.quran.dk.DkGlyph
import com.mohammedsamir.halaqati.quran.dk.DkPage

internal data class WordInk(val glyph: DkGlyph, val x: Float, val scale: Float)

// Match the pack generator's whitespace boundaries, including pairs sharing one id.
internal fun wordInk(page: DkPage, ids: List<String>, id: String): List<WordInk> {
    val ink = mutableListOf<WordInk>()
    var index = -1
    var sourceLine = -1
    for ((lineNo, line) in page.lines.withIndex()) {
        if (line.type != 0) continue
        var start = true
        var x = 0f
        for (g in line.glyphs) {
            if (g.cp == 32) {
                start = true
                x -= g.adv
                continue
            }
            if (start) { index++; start = false }
            if (ids.getOrNull(index) != id) continue
            if (sourceLine == -1) { sourceLine = lineNo; x = 0f }
            if (sourceLine != lineNo) return emptyList()
            x -= g.adv
            ink += WordInk(g, x + g.xo, line.xscale)
        }
    }
    return if (index + 1 == ids.size) ink else emptyList()
}

@Composable
internal fun MushafWordLens(
    p: DkPrepared, id: String, saved: MushafEngine.InkFocus? = null,
    onApply: ((MarkKind, MushafEngine.InkFocus?) -> Unit)? = null,
    allowAyahStart: Boolean = true,
    markType: MushafEngine.MarkType? = null,
    palette: MushafPalette? = null,
    close: () -> Unit,
) {
    val parts = remember(p, id) { wordInk(p.dk, p.ids, id) }
    val paths = remember(p, id) {
        parts.mapNotNull { part ->
            val g = part.glyph
            p.data.path(g.cp, g.lt, g.rt)?.let { original ->
                val matrix = Matrix().apply {
                    setTranslate(part.x, g.yo)
                    postScale(part.scale, -1f)
                }
                Path().also { original.transform(matrix, it) }
            }
        }.takeIf { it.size == parts.size }.orEmpty()
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val shapes = remember(paths, size) {
        val bounds = RectF()
        paths.forEach { path -> bounds.union(RectF().also { path.computeBounds(it, true) }) }
        if (bounds.isEmpty || size.width == 0 || size.height == 0) emptyList() else {
            val target = RectF(0f, 0f, size.width.toFloat(), size.height.toFloat())
            val fit = Matrix().apply { setRectToRect(bounds, target, Matrix.ScaleToFit.CENTER) }
            val clip = Region(0, 0, size.width, size.height)
            paths.map { path ->
                val fitted = Path().also { path.transform(fit, it) }
                fitted.asComposePath() to Region().apply { setPath(fitted, clip) }
            }
        }
    }
    val original = saved?.takeIf { it.matchesGlyph(parts.getOrNull(it.index)?.glyph?.cp) }?.index ?: -1
    var selected by remember(p, id, original) { mutableIntStateOf(original) }
    var kind by remember(p, id) { mutableStateOf<MarkKind?>(null) }
    val canEdit by rememberUpdatedState(onApply != null)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val prompt = markType == MushafEngine.MarkType.Prompt
    val inkColor = when (markType) {
        MushafEngine.MarkType.Prompt -> palette?.prompt ?: colors.primary
        MushafEngine.MarkType.Mistake -> palette?.mistake ?: colors.error
        null -> colors.primary
    }
    BackHandler(onBack = close)
    Surface(shape = MaterialTheme.shapes.extraLarge, shadowElevation = 6.dp, tonalElevation = 4.dp) {
        Column(Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (onApply == null) Text("تكبير الكلمة", style = MaterialTheme.typography.titleSmall)
            if (saved != null && original < 0) Text("تعذّرت مطابقة الرمز المحفوظ")
            if (paths.isEmpty()) Text("تعذّر عرض الكلمة") else {
                Surface(color = colors.surfaceVariant, shape = MaterialTheme.shapes.large) {
                    Canvas(Modifier.fillMaxWidth().height(88.dp).padding(8.dp).onSizeChanged { size = it }
                        .semantics {
                            contentDescription = "الكلمة المكبّرة"
                            stateDescription = if (selected < 0) "دون تحديد" else "الرمز ${digits(selected + 1)} من ${digits(shapes.size)}"
                        }
                        .pointerInput(shapes, parts) {
                            detectTapGestures { point ->
                                val hit = resolveInkHit(point, shapes)
                                if (hit >= 0) {
                                    val next = if (hit == selected) -1 else hit
                                    selected = next
                                    if (next >= 0) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (canEdit && kind == null) {
                                            parts.getOrNull(next)?.let { kind = suggestMarkKindForCodePoint(it.glyph.cp) }
                                        }
                                    }
                                }
                            }
                        }
                        .pointerInput(shapes, parts) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val hit = resolveInkHit(start, shapes)
                                    if (hit >= 0) {
                                        if (hit != selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selected = hit
                                        if (canEdit && (kind == null || kind == MarkKind.Word || kind == MarkKind.Harakah)) {
                                            parts.getOrNull(hit)?.let { kind = suggestMarkKindForCodePoint(it.glyph.cp) }
                                        }
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val hit = resolveInkHit(change.position, shapes)
                                    if (hit >= 0 && hit != selected) {
                                        selected = hit
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (canEdit && (kind == null || kind == MarkKind.Word || kind == MarkKind.Harakah)) {
                                            parts.getOrNull(hit)?.let { kind = suggestMarkKindForCodePoint(it.glyph.cp) }
                                        }
                                    }
                                },
                            )
                        }) {
                        shapes.forEachIndexed { i, shape ->
                            if (selected == i) {
                                val box = shape.first.getBounds()
                                val pad = 3.dp.toPx()
                                drawRoundRect(
                                    color = inkColor.copy(alpha = 0.14f),
                                    topLeft = Offset(box.left - pad, box.top - pad),
                                    size = androidx.compose.ui.geometry.Size(box.width + pad * 2, box.height + pad * 2),
                                    cornerRadius = CornerRadius(4.dp.toPx()),
                                )
                            }
                            drawPath(shape.first, if (selected == i) inkColor else colors.onSurfaceVariant)
                            if (selected == i) {
                                val box = shape.first.getBounds()
                                val stroke = 2.dp.toPx()
                                val dash = if (prompt) PathEffect.dashPathEffect(floatArrayOf(stroke * 2, stroke)) else null
                                drawLine(inkColor, box.bottomLeft, box.bottomRight, stroke, pathEffect = dash)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(enabled = shapes.isNotEmpty(), onClick = {
                        selected = if (selected <= 0) shapes.lastIndex else selected - 1
                    }) { Text("الرمز السابق") }
                    TextButton(enabled = shapes.isNotEmpty(), onClick = {
                        selected = if (selected >= shapes.lastIndex) 0 else selected + 1
                    }) { Text("الرمز التالي") }
                }
                if (onApply != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(MarkKind.Word, MarkKind.Harakah, MarkKind.AyahStart).forEach { option ->
                            FilterChip(enabled = option != MarkKind.AyahStart || allowAyahStart, modifier = Modifier.heightIn(min = 48.dp), selected = kind == option, onClick = { kind = option },
                                label = { Text(if (option == MarkKind.Word) "حرف" else if (option == MarkKind.AyahStart) "رأس آية" else option.labelAr()) })
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = close) { Text(if (onApply == null) "إغلاق" else "إلغاء") }
                if (onApply != null) Button(
                    enabled = kind == MarkKind.AyahStart || (selected in shapes.indices && kind != null),
                    onClick = {
                        val chosen = kind
                        if (chosen != null) {
                            val focus = if (chosen == MarkKind.AyahStart) null
                                else MushafEngine.InkFocus(selected, parts[selected].glyph.cp)
                            onApply(chosen, focus)
                            close()
                        }
                    }) { Text("اعتماد التحديد") }
            }
        }
    }
}

private fun resolveInkHit(
    point: Offset,
    shapes: List<Pair<androidx.compose.ui.graphics.Path, Region>>,
): Int {
    if (shapes.isEmpty()) return -1
    val exact = shapes.indexOfLast { it.second.contains(point.x.toInt(), point.y.toInt()) }
    return if (exact >= 0) exact else nearestInk(point, shapes.map { it.first.getBounds().center })
}

// Suggests Harakah vs Word (letter) from the DigitalKhatt glyph codepoint for faster direct touch/drag selection.
// The teacher can always override the suggested chip before confirming.
internal fun suggestMarkKindForCodePoint(codePoint: Int): MarkKind =
    if (codePoint in 0x064B..0x065F || codePoint == 0x0670 || codePoint in 0x06D6..0x06ED) {
        MarkKind.Harakah
    } else {
        MarkKind.Word
    }

internal fun nearestInk(point: Offset, centres: List<Offset>): Int {
    val i = centres.indices.minByOrNull { (centres[it] - point).getDistance() } ?: return -1
    val separation = centres.indices.filter { it != i }.minOfOrNull { (centres[it] - centres[i]).getDistance() } ?: return -1
    return if ((centres[i] - point).getDistance() < separation * .48f) i else -1
}
