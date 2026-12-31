package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Paint
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ShortText
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkKind
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkType
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.TilawahMarkGroup
import com.mohammedsamir.halaqati.quran.TilawahMarks
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.quran.dk.DkBitmaps
import com.mohammedsamir.halaqati.quran.dk.DkColors
import com.mohammedsamir.halaqati.quran.dk.DkData
import com.mohammedsamir.halaqati.quran.dk.DkPage
import com.mohammedsamir.halaqati.quran.dk.DkRender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One page of the experimental DigitalKhatt viewer: its precomputed lines and the word id of every DK word (see DkPack.idsOf). */
internal class DkPrepared(val page: Int, val data: DkData, val dk: DkPage, val ids: List<String>) {
    /** Markable word ids in reading order (ayah-end markers are not markable, merged pairs appear once). */
    val wordIds: List<String> = ids.filter { !it.endsWith(":end") }.distinct()
    fun span(a: String, b: String): List<String> {
        val i = wordIds.indexOf(a); val j = wordIds.indexOf(b)
        return if (i < 0 || j < 0) emptyList() else if (i <= j) wordIds.subList(i,j+1) else wordIds.subList(j,i+1).asReversed()
    }
}

/**
 * The page drawn from DigitalKhatt outlines inside the app's own page frame, palette and marking tools. Same gestures and marks as the current viewer:
 * tap, long press (kind menu), drag to highlight or erase. The line pitch is the app's 15-row pitch (never wider than DigitalKhatt's own); glyphs are never stretched.
 */
@Composable
internal fun DkReadyPage(
    p: DkPrepared, page: Int, pal: MushafPalette, tick: Int, tool: Tool, marksById: Map<String, MushafEngine.Mark>, preview: Set<String>, inRange: (Int, Int, Int) -> Boolean,
    onTapWord: (String) -> Unit, onLongWord: ((String, Offset) -> Unit)?, onPreview: (Set<String>) -> Unit, onSpan: (List<String>) -> Unit,
    kindMenuFor: Pair<String, Offset>?, onKind: (String, MarkKind, MushafEngine.InkFocus?) -> Unit, onDismissKind: () -> Unit,
    isCurrent: Boolean = true, onZoomChanged: (Boolean) -> Unit = {},
    tilawahById: Map<String, List<com.mohammedsamir.halaqati.quran.TilawahMark>> = emptyMap(),
    lensType: MarkType = MarkType.Mistake,
    dockBottomInsetPx: Int = 0,
    onEmptyTap: (() -> Unit)? = null,
    expandLinePitch: Boolean = false,
    tilawahMode: Boolean = false,
    tilawahGroup: TilawahMarkGroup = TilawahMarkGroup.LAHN_JALI,
    tilawahBusy: Boolean = false,
    tilawahError: String? = null,
    onTilawahApply: ((String, MarkKind, MushafEngine.InkFocus?, TilawahMarkGroup, String) -> Unit)? = null,
    onTilawahCorrect: ((String) -> Unit)? = null,
    onTilawahRemove: ((String) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val shared = LocalMushafGestures.current
    var lensId by remember(p,shared) { mutableStateOf<String?>(null) }
    val activeId by androidx.compose.runtime.rememberUpdatedState(kindMenuFor?.first ?: lensId)
    val dismiss by androidx.compose.runtime.rememberUpdatedState(onDismissKind)
    fun cancelLens() { lensId = null; dismiss() }
    androidx.compose.runtime.LaunchedEffect(tool, isCurrent, p) { lensId = null }
    val latestTap by androidx.compose.runtime.rememberUpdatedState(onTapWord)
    val latestLong by androidx.compose.runtime.rememberUpdatedState(onLongWord)
    val latestSpan by androidx.compose.runtime.rememberUpdatedState(onSpan)
    val latestPreview by androidx.compose.runtime.rememberUpdatedState(onPreview)
    val first = p.wordIds.firstOrNull()?.let { MushafEngine.parseWordId(it) }
    val inside = remember(p, tick) { p.wordIds.count { id -> MushafEngine.parseWordId(id)?.let { inRange(it.first, it.second, page) } == true } }
    val juz = (1..30).firstOrNull { page in com.mohammedsamir.halaqati.quran.MushafOfflinePlan.juzPages(it) }
    val missingMarks = remember(p, marksById) {
        val words = p.wordIds.toHashSet()
        marksById.values.count { it.page == page && it.id !in words }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                first?.let { "سورة " + QuranMetadata.surahName(it.first) } ?: "",
                color = pal.frame,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
            )
            if (p.wordIds.isNotEmpty() && inside > 0) {
                Text(
                    if (inside == p.wordIds.size) "ضمن المقرر" else "جزء من المقرر",
                    color = if (pal.dark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            Text(
                juz?.let { "الجزء ${digits(it)}" } ?: "",
                color = pal.frame,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        if (missingMarks > 0) Text("تعذر مطابقة $missingMarks علامة مع نسخة المصحف الحالية", modifier = Modifier.padding(horizontal = 6.dp), color = pal.frame, fontSize = 11.sp)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // Reclaim inner whitespace safely inside the frame without clipping glyphs
            val areaW = constraints.maxWidth * 0.985f; val areaH = constraints.maxHeight * 0.975f
            val rowsPitch = areaH / 15f
            val wPx = min(areaW, rowsPitch / 0.11f)
            val naturalPitch = DkRender.lineHeight(wPx)
            // Expand only line-to-line spacing on tall standalone phones; wPx (glyph scale) stays identical.
            val pitch = if (expandLinePitch) min(rowsPitch, naturalPitch * 1.24f) else min(rowsPitch, naturalPitch)
            val pageHpx = pitch * p.dk.lines.size
            val ink = pal.pageInk.toArgb()
            val colors = remember(pal) { DkColors(ink = ink, header = pal.frame.toArgb(), ayah = pal.frame.toArgb(), sign = pal.rule.toArgb()) }
            // the page bitmap: from the cache at once, otherwise drawn on the render pool. A draw that takes too long is retried (never a silent blank page).
            val bmpKey = DkBitmaps.key(page, wPx.toInt(), pitch.toInt(), colors)
            var bitmap by remember(bmpKey) { mutableStateOf(DkBitmaps.peek(bmpKey)) }
            var drawFailed by remember(bmpKey) { mutableStateOf(false) }
            var drawAttempt by remember(bmpKey) { androidx.compose.runtime.mutableIntStateOf(0) }
            androidx.compose.runtime.LaunchedEffect(bmpKey, drawAttempt) {
                drawFailed = false
                var tries = 0
                while (bitmap == null && tries < 3) {
                    val got = try {
                        withTimeoutOrNull(10_000L) { DkBitmaps.get(bmpKey, p.data, p.dk, wPx.toInt(), pitch, colors) }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                    if (got != null) bitmap = got else { tries++; kotlinx.coroutines.delay(250L * tries) }
                }
                if (bitmap == null) drawFailed = true
            }
            val rects = remember(p, wPx, pitch) { DkRender.rectsById(p.ids, DkRender.wordRects(p.dk, wPx.toInt().toFloat(), pitch)).mapValues { Rect(it.value.left, it.value.top, it.value.right, it.value.bottom) } }
            val wDp = with(density) { wPx.toInt().toDp() }; val hDp = with(density) { pageHpx.toInt().toDp() }

            var zoom by remember(p) { androidx.compose.runtime.mutableFloatStateOf(1f) }
            var pan by remember(p) { mutableStateOf(Offset.Zero) }
            val zoomedNow = zoom > 1.02f
            androidx.compose.runtime.LaunchedEffect(zoomedNow) { onZoomChanged(zoomedNow) }
            androidx.compose.runtime.LaunchedEffect(isCurrent) { if (!isCurrent) { zoom = 1f; pan = Offset.Zero } }
            val permitted = remember(p, inRange) { rects.keys.filter { id ->
                MushafEngine.parseWordId(id)?.let { inRange(it.first, it.second, page) } == true
            }.toSet() }
            val pageWords = remember(p, rects) { p.wordIds.filter { it in rects } }
            val firstPermittedIdx = remember(pageWords, permitted) { pageWords.indexOfFirst { it in permitted } }
            val lastPermittedIdx = remember(pageWords, permitted) { pageWords.indexOfLast { it in permitted } }
            val hasPartialRange = onLongWord != null && permitted.isNotEmpty() && pageWords.any { it !in permitted }
            val showStartBracket = hasPartialRange && firstPermittedIdx > 0
            val showEndBracket = hasPartialRange && lastPermittedIdx in 0 until pageWords.lastIndex
            val permittedLineStrips = remember(rects, permitted, hasPartialRange, pitch) {
                if (!hasPartialRange) emptyList()
                else {
                    val rowTolerance = pitch * 0.45f
                    val sortedPermitted = permitted.mapNotNull { rects[it] }.sortedBy { it.center.y }
                    val lines = mutableListOf<MutableList<Rect>>()
                    for (rect in sortedPermitted) {
                        val match = lines.lastOrNull { group ->
                            abs(rect.center.y - group.first().center.y) <= rowTolerance
                        }
                        if (match != null) match.add(rect) else lines.add(mutableListOf(rect))
                    }
                    lines.map { group ->
                        Rect(
                            left = group.minOf { it.left },
                            top = group.minOf { it.top },
                            right = group.maxOf { it.right },
                            bottom = group.maxOf { it.bottom },
                        )
                    }
                }
            }
            val latestEmptyTap by androidx.compose.runtime.rememberUpdatedState(onEmptyTap)
            val multi = shared ?: remember(p) { GestureStateMachine() }
            Box(Modifier.fillMaxSize().clipToBounds().pointerInput(p, tool, isCurrent, multi) {
                awaitEachGesture {
                    awaitFirstDown(false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (shared == null) multi.begin()
                    do {
                        val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        if (e.changes.size > 1) {
                            multi.pinch()
                            cancelLens()
                            latestPreview(emptySet())
                            e.changes.forEach { it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }.zoomPinch(enabled = isCurrent, tapToolOnly = tool == Tool.Tap, zoom = { zoom }, pan = { pan }) { z, pn -> zoom = z; pan = pn }, contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(wDp, hDp)
                    .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }
                    .semantics { contentDescription = "صفحة ${digits(page)}" }
                    .drawBehind {
                        // the sura-name cartouche behind the sura-name line (DigitalKhatm draws the name only)
                        p.dk.lines.forEachIndexed { i, line -> if (line.type == 1) drawSuraOrnament(i * pitch + pitch * 0.06f, pitch * 0.88f, pal) }
                        if (permittedLineStrips.isNotEmpty()) {
                            val stripFill = pal.accent.copy(alpha = if (pal.dark) 0.14f else 0.08f)
                            val hairlineColor = pal.accent.copy(alpha = if (pal.dark) 0.30f else 0.20f)
                            val hairlineStroke = 0.75.dp.toPx()
                            val padX = 2.5.dp.toPx()
                            for (strip in permittedLineStrips) {
                                val left = (strip.left - padX).coerceAtLeast(0f)
                                val right = (strip.right + padX).coerceAtMost(size.width)
                                val width = (right - left).coerceAtLeast(0f)
                                if (width <= 0f) continue
                                val cornerR = min(strip.height * 0.16f, width / 2f)
                                val corner = CornerRadius(cornerR, cornerR)
                                drawRoundRect(
                                    color = stripFill,
                                    topLeft = Offset(left, strip.top),
                                    size = Size(width, strip.height),
                                    cornerRadius = corner,
                                )
                                val inset = min(cornerR, width / 2f)
                                if (right - inset > left + inset) {
                                    drawLine(
                                        color = hairlineColor,
                                        start = Offset(left + inset, strip.top),
                                        end = Offset(right - inset, strip.top),
                                        strokeWidth = hairlineStroke,
                                    )
                                    drawLine(
                                        color = hairlineColor,
                                        start = Offset(left + inset, strip.bottom),
                                        end = Offset(right - inset, strip.bottom),
                                        strokeWidth = hairlineStroke,
                                    )
                                }
                            }
                        }
                        for ((id, r) in rects) {
                            val mark = marksById[id]
                            val corrections = tilawahById[id].orEmpty()
                            val wholeWordCorrections = corrections.filter { it.focus == null }
                            val prev = id in preview
                            val dominant = TilawahMarks.dominantGroup(wholeWordCorrections)
                            val allCorrected = wholeWordCorrections.isNotEmpty() && wholeWordCorrections.all { it.corrected }
                            val bg = when {
                                mark?.takeIf { it.kind == MarkKind.Word && it.focus == null }?.type == MarkType.Mistake -> pal.mistakeBg.copy(alpha = .10f)
                                mark?.takeIf { it.kind == MarkKind.Word && it.focus == null }?.type == MarkType.Prompt -> pal.promptBg.copy(alpha = .10f)
                                dominant != null -> {
                                    val c = if (allCorrected) {
                                        if (pal.dark) Color(0xFF81C784) else Color(0xFF237A37)
                                    } else {
                                        tilawahGroupColor(group = dominant, dark = pal.dark)
                                    }
                                    c.copy(alpha = if (pal.dark) 0.18f else 0.12f)
                                }
                                prev -> pal.rangeBg
                                else -> Color.Transparent
                            }
                            val corner = CornerRadius(r.height * 0.12f)
                            if (bg != Color.Transparent) drawRoundRect(bg, r.topLeft, r.size, corner)
                            if (prev) drawRoundRect(pal.accent, r.topLeft, r.size, corner, style = Stroke(1.5f * density.density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
                            if (wholeWordCorrections.isNotEmpty()) {
                                val openGroups = wholeWordCorrections
                                    .filterNot { it.corrected }
                                    .map { TilawahMarks.groupOf(it.category) }
                                    .distinct()
                                    .sortedByDescending { it.weight }
                                val colors = openGroups.map { tilawahGroupColor(group = it, dark = pal.dark) }.toMutableList()
                                if (wholeWordCorrections.any { it.corrected }) colors.add(if (pal.dark) Color(0xFF81C784) else Color(0xFF237A37))
                                val step = r.width / colors.size.coerceAtLeast(1)
                                colors.forEachIndexed { index, color ->
                                    val t = max(2f, r.height * .06f)
                                    val y = r.bottom - r.height * .08f
                                    val grp = openGroups.getOrNull(index)
                                    val effect = when (grp) {
                                        TilawahMarkGroup.LAHN_KHAFI -> PathEffect.dashPathEffect(floatArrayOf(t * 2.5f, t * 1.6f))
                                        TilawahMarkGroup.GHUNNAH_MADD -> PathEffect.dashPathEffect(floatArrayOf(t * 1.1f, t * 1.4f))
                                        else -> null
                                    }
                                    drawLine(
                                        color = color,
                                        start = Offset(r.left + index * step, y),
                                        end = Offset(r.left + (index + 1) * step, y),
                                        strokeWidth = t,
                                        pathEffect = effect,
                                    )
                                }
                            }
                        }
                    }
                    .pointerInput(p, tool, rects, isCurrent, bitmap != null, multi, onEmptyTap != null) {
                        if (!isCurrent || bitmap == null) return@pointerInput
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            fun hit(pos: Offset): String? = rects.entries.firstOrNull { it.value.contains(pos) }?.key
                            val anchor = hit(down.position)
                            if (anchor == null) {
                                val emptyCallback = latestEmptyTap ?: return@awaitEachGesture
                                if (multi.blocked) return@awaitEachGesture
                                var movedEmpty = false
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (multi.blocked || ev.changes.size > 1) break
                                    val ch = ev.changes.firstOrNull() ?: break
                                    if (!ch.pressed) {
                                        if (!movedEmpty && !ch.isConsumed) emptyCallback()
                                        break
                                    }
                                    if (hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > slop) {
                                        movedEmpty = true
                                    }
                                }
                                return@awaitEachGesture
                            }
                            var current = anchor; var moved = false; var long = false
                            val t0 = down.uptimeMillis
                            if (activeId != null && !multi.blocked) { cancelLens(); return@awaitEachGesture }
                            if (multi.blocked) return@awaitEachGesture
                            if (tool != Tool.Tap) latestPreview(setOf(anchor))
                            var finished = false
                            while (!finished) {
                                val waitForLong = tool == Tool.Tap && !moved && !long
                                val ev = if (waitForLong) withTimeoutOrNull((LONG_PRESS_MS - (currentEvent.changes.first().uptimeMillis - t0)).coerceAtLeast(1L)) { awaitPointerEvent() } else awaitPointerEvent()
                                if (multi.blocked) break
                                if (ev == null) {
                                    multi.state = GesturePhase.LENS_ACTIVE
                                    long = true
                                    val handler = latestLong
                                    if (handler == null) lensId = anchor else handler(anchor, down.position)
                                    continue
                                }
                                if (ev.changes.size > 1) break
                                val ch = ev.changes.firstOrNull() ?: break
                                if (!ch.pressed) {
                                    if (ch.isConsumed) { cancelLens(); break }
                                    finished = true
                                    when {
                                        long -> Unit
                                        tool == Tool.Tap -> if (!moved) latestTap(anchor)
                                        else -> latestSpan(p.span(anchor, current ?: anchor))
                                    }
                                } else {
                                    if (!moved && hypot(ch.position.x - down.position.x, ch.position.y - down.position.y) > slop) { moved = true; multi.drag(tool != Tool.Tap, zoomedNow) }
                                    if (tool != Tool.Tap && moved) {
                                        ch.consume()
                                        hit(ch.position)?.let { w -> current = w; latestPreview(p.span(anchor, w).toSet()) }
                                    }
                                }
                            }
                            if (tool != Tool.Tap && !finished) latestPreview(emptySet())
                        }
                    },
            ) {
                bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize()) }
                if (bitmap == null) {
                    if (drawFailed) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("تعذّر رسم الصفحة", color = pal.pageInk, fontWeight = FontWeight.Bold)
                        androidx.compose.material3.TextButton(onClick = { drawAttempt++ }) { Text("إعادة المحاولة") }
                    } else Text("جارٍ رسم الصفحة…", color = pal.pageInk.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.Center))
                }
                if (bitmap != null && isCurrent) {
                    val scale = DkRender.scaleFor(p.dk, wPx.toInt().toFloat())
                    val focused = remember(p, marksById, rects) {
                        marksById.values.filter { it.page == page && it.focus != null }.associate { mark ->
                            val focus = requireNotNull(mark.focus)
                            val r = rects[mark.id]
                            val part = wordInk(p.dk,p.ids,mark.id).getOrNull(focus.index)
                            val g = part?.glyph
                            val path = if (r != null && part != null && g != null && focus.version == MushafEngine.DK_VERSION && focus.matchesGlyph(g.cp))
                                p.data.path(g.cp,g.lt,g.rt)?.let { src ->
                                    val matrix = android.graphics.Matrix().apply {
                                        setScale(scale * part.scale, -scale)
                                        postTranslate(r.right + part.x * scale * part.scale, r.top + pitch * .72f - g.yo * scale)
                                    }
                                    android.graphics.Path().also { src.transform(matrix,it) }.asComposePath()
                                } else null
                            mark.id to path
                        }
                    }
                    val tilawahFocused = remember(p, tilawahById, rects) {
                        tilawahById.values.flatten().filter { it.page == page && it.focus != null }.associate { tm ->
                            val focus = requireNotNull(tm.focus)
                            val r = rects[tm.wordId]
                            val part = wordInk(p.dk, p.ids, tm.wordId).getOrNull(focus.index)
                            val g = part?.glyph
                            val path = if (r != null && part != null && g != null && focus.version == MushafEngine.DK_VERSION && focus.matchesGlyph(g.cp))
                                p.data.path(g.cp, g.lt, g.rt)?.let { src ->
                                    val matrix = android.graphics.Matrix().apply {
                                        setScale(scale * part.scale, -scale)
                                        postTranslate(r.right + part.x * scale * part.scale, r.top + pitch * .72f - g.yo * scale)
                                    }
                                    android.graphics.Path().also { src.transform(matrix, it) }.asComposePath()
                                } else null
                            tm.markId to path
                        }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val badge = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = pitch * .29f }
                        for ((id,r) in rects) {
                            if (onLongWord != null && id !in permitted) drawRect(pal.pageBg.copy(alpha = 0.62f), r.topLeft, r.size)
                            val mark = marksById[id]
                            if (mark == null) {
                                val tMarks = tilawahById[id].orEmpty()
                                val tStroke = max(2f, r.height * .05f)
                                val tY = r.bottom - r.height * .08f
                                val focusedMarks = tMarks.filter { it.focus != null }
                                focusedMarks.forEach { tm ->
                                    val grp = TilawahMarks.groupOf(tm.category)
                                    val tc = if (tm.corrected) {
                                        if (pal.dark) Color(0xFF81C784) else Color(0xFF237A37)
                                    } else {
                                        tilawahGroupColor(group = grp, dark = pal.dark)
                                    }
                                    val path = tilawahFocused[tm.markId]
                                    if (path != null) {
                                        drawPath(path, tc)
                                        val bounds = path.getBounds()
                                        val isHarakah = tm.category == com.mohammedsamir.halaqati.quran.TilawahCategory.HARAKAH || tm.subtype == "حركة"
                                        if (isHarakah) {
                                            drawCircle(
                                                color = tc,
                                                radius = max(bounds.width, bounds.height) * .55f + tStroke,
                                                center = bounds.center,
                                                style = Stroke(tStroke * .65f),
                                            )
                                        } else {
                                            drawLine(tc, Offset(bounds.left, tY), Offset(bounds.right, tY), tStroke)
                                        }
                                        badge.color = tc.toArgb()
                                        val glyph = if (tm.corrected) "✓" else grp.shortBadge
                                        drawContext.canvas.nativeCanvas.drawText(glyph, bounds.left, r.top + badge.textSize, badge)
                                    } else {
                                        val halfDash = min(r.width * 0.22f, tStroke * 2.5f).coerceAtLeast(tStroke)
                                        drawLine(
                                            color = tc,
                                            start = Offset(r.center.x - halfDash, tY),
                                            end = Offset(r.center.x + halfDash, tY),
                                            strokeWidth = tStroke,
                                        )
                                        drawCircle(
                                            color = tc,
                                            radius = tStroke * 0.7f,
                                            center = Offset(r.center.x, tY),
                                        )
                                        badge.color = tc.toArgb()
                                        val glyph = if (tm.corrected) "✓" else grp.shortBadge
                                        drawContext.canvas.nativeCanvas.drawText(glyph, r.center.x - badge.textSize * 0.3f, r.top + badge.textSize, badge)
                                    }
                                }
                                val wholeWordMarks = tMarks.filter { it.focus == null }
                                val dom = TilawahMarks.dominantGroup(wholeWordMarks)
                                if (dom != null) {
                                    val allCorrected = wholeWordMarks.all { it.corrected }
                                    val tc = if (allCorrected) {
                                        if (pal.dark) Color(0xFF81C784) else Color(0xFF237A37)
                                    } else {
                                        tilawahGroupColor(group = dom, dark = pal.dark)
                                    }
                                    badge.color = tc.toArgb()
                                    val glyph = if (allCorrected) "✓" else dom.shortBadge
                                    drawContext.canvas.nativeCanvas.drawText(glyph, r.left, r.top + badge.textSize, badge)
                                }
                                continue
                            }
                            val mistake = mark.type == MarkType.Mistake
                            val c = if (mistake) pal.mistake else pal.prompt
                            val t = max(2f,r.height*.05f)
                            val dash = if (mistake) null else PathEffect.dashPathEffect(floatArrayOf(t*2.5f,t*1.6f))
                            val y = r.bottom - r.height*.08f
                            val path = focused[id]
                            when {
                                mark.kind == MarkKind.AyahStart -> drawLine(c, r.topRight, r.bottomRight, 3.dp.toPx(), pathEffect=dash)
                                path != null -> {
                                    drawPath(path,c)
                                    val bounds = path.getBounds()
                                    if (mark.kind == MarkKind.Harakah) drawCircle(c, max(bounds.width,bounds.height)*.55f+t, bounds.center, style=Stroke(t*.65f,pathEffect=dash))
                                    else drawLine(c,Offset(bounds.left,y),Offset(bounds.right,y),t,pathEffect=dash)
                                }
                                mark.focus != null || mark.kind == MarkKind.Harakah -> {
                                    val wave = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(r.left,y)
                                        for (i in 1..16) lineTo(r.left+r.width*i/16f,y+if(i%2==0) t*.55f else -t*.55f)
                                    }
                                    drawPath(wave,c.copy(alpha=.75f),style=Stroke(t*.6f,pathEffect=dash))
                                }
                                else -> {
                                    drawLine(c, Offset(r.left,y),Offset(r.right,y),t,pathEffect=dash)
                                    badge.color = c.toArgb()
                                    drawContext.canvas.nativeCanvas.drawText(if(mistake) "×" else "ت",r.left,r.top+badge.textSize,badge)
                                }
                            }
                        }
                        if (hasPartialRange) {
                            val barW = 2.5.dp.toPx()
                            val barGap = 1.5.dp.toPx()
                            val capR = 3.5.dp.toPx()
                            val barColor = pal.accent
                            val capColor = if (pal.dark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Gold
                            fun drawBoundaryBracket(edgeX: Float, rect: Rect, isStart: Boolean) {
                                val x = edgeX.coerceIn(barW / 2f + 0.5f, size.width - barW / 2f - 0.5f)
                                val top = rect.top.coerceAtLeast(capR)
                                val bottom = rect.bottom.coerceAtMost(size.height - capR)
                                val barHeight = (bottom - top).coerceAtLeast(barW)
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(x - barW / 2f, top),
                                    size = Size(barW, barHeight),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                                )
                                val capY = if (isStart) top else bottom
                                val diamond = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(x, capY - capR)
                                    lineTo(x + capR, capY)
                                    lineTo(x, capY + capR)
                                    lineTo(x - capR, capY)
                                    close()
                                }
                                drawPath(diamond, color = capColor)
                            }
                            if (showStartBracket) {
                                rects[pageWords[firstPermittedIdx]]?.let { r ->
                                    drawBoundaryBracket(r.right + barGap, r, isStart = true)
                                }
                            }
                            if (showEndBracket) {
                                rects[pageWords[lastPermittedIdx]]?.let { r ->
                                    drawBoundaryBracket(r.left - barGap, r, isStart = false)
                                }
                            }
                        }
                    }
                }
            }
            if (isCurrent && bitmap != null) activeId?.let { selectedId -> rects[selectedId]?.let { r ->
                var measured by remember(activeId) { mutableStateOf(IntSize.Zero) }
                val h = this@BoxWithConstraints.constraints.maxHeight
                val w = this@BoxWithConstraints.constraints.maxWidth
                val middle = h / 2f + pan.y + (r.center.y - pageHpx / 2) * zoom
                val half = pitch * zoom / 2 + 4 * density.density
                val vertical = computeLensVerticalLayout(
                    containerHeightPx = h,
                    dockBottomInsetPx = dockBottomInsetPx,
                    wordCenterYPx = middle,
                    wordHalfHeightPx = half,
                    lensMeasuredHeightPx = measured.height,
                )
                Box(Modifier.align(Alignment.TopCenter).absoluteOffset {
                    val x = w / 2f + pan.x + (r.center.x - wPx / 2) * zoom - measured.width / 2
                    IntOffset(
                        x.toInt().coerceIn(0, max(0, w - measured.width)) - (w - measured.width) / 2,
                        vertical.yPx,
                    )
                }.heightIn(max = with(density) { vertical.availableHeightPx.toDp() }).onSizeChanged { measured = it }) {
                    val wordTilawahMarks = tilawahById[selectedId].orEmpty()
                    val lensTilawahMode = if (onLongWord == null) wordTilawahMarks.isNotEmpty() else tilawahMode
                    MushafWordLens(
                        p = p,
                        id = selectedId,
                        saved = marksById[selectedId]?.focus,
                        onApply = if (onLongWord == null || lensTilawahMode) {
                            null
                        } else {
                            { kind, focus ->
                                val target = if (kind == MarkKind.AyahStart) selectedId.substringBeforeLast(':') + ":1" else selectedId
                                if (target in rects && !multi.blocked) onKind(target, kind, focus)
                            }
                        },
                        allowAyahStart = selectedId.substringBeforeLast(':') + ":1" in rects,
                        markType = if (onLongWord == null) marksById[selectedId]?.type else lensType,
                        palette = pal,
                        tilawahMode = lensTilawahMode,
                        initialTilawahGroup = tilawahGroup,
                        tilawahWordMarks = wordTilawahMarks,
                        tilawahBusy = tilawahBusy,
                        tilawahError = tilawahError,
                        onTilawahApply = if (onLongWord == null || !lensTilawahMode || onTilawahApply == null) {
                            null
                        } else {
                            { kind, focus, group, note ->
                                val target = if (kind == MarkKind.AyahStart) selectedId.substringBeforeLast(':') + ":1" else selectedId
                                if (target in rects && !multi.blocked) onTilawahApply(target, kind, focus, group, note)
                            }
                        },
                        onTilawahCorrect = if (onLongWord == null || !lensTilawahMode) null else onTilawahCorrect,
                        onTilawahRemove = if (onLongWord == null || !lensTilawahMode) null else onTilawahRemove,
                        close = { cancelLens() },
                    )
                }
            }
            }
            if (zoomedNow && activeId == null) androidx.compose.material3.FilledTonalButton(
                onClick = { zoom = 1f; pan = Offset.Zero }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            ) { Text("إعادة الحجم") }
            }
        }
    }
}

/**
 * Two-finger pinch zoom (1x to 4x) with pan. A single finger pans only while zoomed and only in the tap tool, after it has clearly moved, so taps,
 * long presses and highlighting keep working. Runs in the Initial pass so a pinch never reaches the marking gestures underneath.
 */
internal fun Modifier.zoomPinch(
    enabled: Boolean, tapToolOnly: Boolean, zoom: () -> Float, pan: () -> Offset, onChange: (Float, Offset) -> Unit,
): Modifier = if (!enabled) this else pointerInput(tapToolOnly) {
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
        var travelled = 0f
        do {
            val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val multi = ev.changes.count { it.pressed } >= 2
            val z0 = zoom()
            if (multi || (z0 > 1.02f && tapToolOnly)) {
                val zc = if (multi) ev.calculateZoom() else 1f
                val pc = ev.calculatePan()
                travelled += hypot(pc.x, pc.y)
                if (multi || travelled > slop) {
                    val z1 = (z0 * zc).coerceIn(1f, 4f)
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    val c = if (multi) ev.calculateCentroid(useCurrent = false) else centre
                    var p1 = (c - centre) * (1f - z1 / z0) + pan() * (z1 / z0) + pc
                    val maxX = (z1 - 1f) * size.width / 2f; val maxY = (z1 - 1f) * size.height / 2f
                    p1 = Offset(p1.x.coerceIn(-maxX, maxX), p1.y.coerceIn(-maxY, maxY))
                    if (z1 <= 1.001f) p1 = Offset.Zero
                    onChange(z1, p1)
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        } while (ev.changes.any { it.pressed })
    }
}


internal val LocalMushafGestures = androidx.compose.runtime.staticCompositionLocalOf<GestureStateMachine?> { null }
internal const val LONG_PRESS_MS = 320L
internal enum class GesturePhase { IDLE, LONG_PRESS_PENDING, LENS_ACTIVE, DRAG_RANGE_MARK, PINCH_ZOOM, PAN_ZOOMED, PAGE_NAV }
internal class GestureStateMachine {
    var state = GesturePhase.IDLE
    val blocked get() = state == GesturePhase.PINCH_ZOOM
    fun begin() { state = GesturePhase.LONG_PRESS_PENDING }
    fun pinch() { state = GesturePhase.PINCH_ZOOM }
    fun drag(range: Boolean, zoomed: Boolean) {
        if (!blocked) state = when {
            range -> GesturePhase.DRAG_RANGE_MARK
            zoomed -> GesturePhase.PAN_ZOOMED
            else -> GesturePhase.PAGE_NAV
        }
    }
}
