package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
internal fun MushafWordLens(p: DkPrepared, id: String, close: () -> Unit) {
    val paths = remember(p, id) {
        val parts = wordInk(p.dk, p.ids, id)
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
    var selected by remember(p, id) { mutableIntStateOf(-1) }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = close,
        title = { Text("تكبير الكلمة") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (paths.isEmpty()) Text("تعذّر عرض الكلمة") else {
                    Text("المس حرفًا أو حركة لتمييزها. المعاينة لا تغيّر التسميع.")
                    Canvas(Modifier.fillMaxWidth().height(152.dp).onSizeChanged { size = it }
                        .semantics {
                            contentDescription = "الكلمة المكبّرة"
                            stateDescription = if (selected < 0) "دون تحديد" else "الرمز ${digits(selected + 1)} من ${digits(shapes.size)}"
                        }
                        .pointerInput(shapes) {
                            detectTapGestures { point ->
                                val hit = shapes.indexOfLast { it.second.contains(point.x.toInt(), point.y.toInt()) }
                                selected = if (hit == selected) -1 else hit
                            }
                        }) {
                        shapes.forEachIndexed { i, shape ->
                            drawPath(shape.first, if (selected == i) colors.error else colors.onSurface)
                            if (selected == i) {
                                val box = shape.first.getBounds()
                                drawLine(colors.error, box.bottomLeft, box.bottomRight, 2.dp.toPx())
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
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("إغلاق") } },
    )
}
