package com.mohammedsamir.halaqati.ui.screens

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkKind
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarkGroup
import com.mohammedsamir.halaqati.quran.TilawahMarks
import com.mohammedsamir.halaqati.quran.dk.DkGlyph
import com.mohammedsamir.halaqati.quran.dk.DkPage
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEffectsSpring
import com.mohammedsamir.halaqati.ui.theme.HalaqatiSpatialSpring
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion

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
    p: DkPrepared,
    id: String,
    saved: MushafEngine.InkFocus? = null,
    onApply: ((MarkKind, MushafEngine.InkFocus?) -> Unit)? = null,
    allowAyahStart: Boolean = true,
    markType: MushafEngine.MarkType? = null,
    palette: MushafPalette? = null,
    tilawahMode: Boolean = false,
    initialTilawahGroup: TilawahMarkGroup = TilawahMarkGroup.LAHN_JALI,
    tilawahWordMarks: List<TilawahMark> = emptyList(),
    tilawahBusy: Boolean = false,
    tilawahError: String? = null,
    onTilawahApply: ((MarkKind, MushafEngine.InkFocus?, TilawahMarkGroup, String) -> Unit)? = null,
    onTilawahCorrect: ((String) -> Unit)? = null,
    onTilawahRemove: ((String) -> Unit)? = null,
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

    val existingDominantGroup = remember(tilawahWordMarks) { TilawahMarks.dominantGroup(tilawahWordMarks) }
    val initialNote = remember(p, id) { tilawahWordMarks.firstOrNull { it.note.isNotBlank() }?.note.orEmpty() }
    var selectedTilawahGroup by remember(p, id) { mutableStateOf(existingDominantGroup ?: initialTilawahGroup) }
    var note by remember(p, id) { mutableStateOf(initialNote) }

    val editable = onApply != null || (tilawahMode && onTilawahApply != null)
    val canEdit by rememberUpdatedState(editable)
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val dark = palette?.dark ?: (colors.background.luminance() < 0.5f)
    val prompt = markType == MushafEngine.MarkType.Prompt
    val wordLocation = remember(id) { MushafEngine.parseWordId(id) }

    val shellBg = if (dark) Color(0xFF141E1A) else Color(0xFFFBFDFB)
    val headerBg = if (dark) Color(0xFF132620) else Color(0xFFEDF4EF)
    val headerPatternColor = if (dark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Hero
    val headerInk = if (dark) Color(0xFFF5F1E6) else HalaqatiDesignColors.Ink
    val canvasBg = if (dark) Color(0xFF1A2420) else Color(0xFFFFFCF5)
    val canvasBorder = if (dark) Color(0xFF344940) else HalaqatiDesignColors.Border
    val unselectedGlyphInk = if (dark) Color(0xFFF3EFE2) else Color(0xFF1E2D27)

    val inkColor = when {
        tilawahMode -> tilawahGroupColor(group = selectedTilawahGroup, dark = dark)
        markType == MushafEngine.MarkType.Prompt -> palette?.prompt ?: colors.primary
        markType == MushafEngine.MarkType.Mistake -> palette?.mistake ?: colors.error
        else -> if (dark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Hero
    }
    val selectedFill = remember(canvasBg, inkColor, dark) {
        lerp(start = canvasBg, stop = inkColor, fraction = if (dark) 0.28f else 0.16f)
    }

    val reducedMotion = LocalReducedMotion.current
    var entered by remember(p, id) { mutableStateOf(reducedMotion) }
    LaunchedEffect(p, id, reducedMotion) {
        entered = true
    }
    val entranceScale by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 0.95f,
        animationSpec = if (reducedMotion) snap() else HalaqatiSpatialSpring,
        label = "word-lens-scale",
    )
    val entranceAlpha by animateFloatAsState(
        targetValue = if (entered || reducedMotion) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else HalaqatiEffectsSpring,
        label = "word-lens-alpha",
    )

    val confirmEnabled = if (tilawahMode && onTilawahApply != null) {
        !tilawahBusy && (kind == MarkKind.AyahStart || selected in shapes.indices || kind == null)
    } else {
        kind == MarkKind.AyahStart || (selected in shapes.indices && kind != null)
    }

    BackHandler(onBack = { if (!tilawahBusy) close() })
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .graphicsLayer {
                scaleX = entranceScale
                scaleY = entranceScale
                alpha = entranceAlpha
            },
        shape = RoundedCornerShape(22.dp),
        color = shellBg,
        border = BorderStroke(width = 1.2.dp, color = HalaqatiDesignColors.AntiqueGold),
        shadowElevation = 8.dp,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(color = headerBg)
                    .nourPattern(level = PatternLevel.Subtle, color = headerPatternColor)
                    .padding(start = 14.dp, end = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "تكبير الكلمة",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = headerInk,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (wordLocation != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (dark) HalaqatiDesignColors.GoldCtaBg else HalaqatiDesignColors.GoldSoft,
                            border = BorderStroke(width = 0.8.dp, color = HalaqatiDesignColors.AntiqueGold),
                        ) {
                            Text(
                                text = "آية ${digits(wordLocation.second)} · ك${digits(wordLocation.third)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = HalaqatiDesignColors.GoldCtaInk,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = { if (!tilawahBusy) close() },
                        enabled = !tilawahBusy,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = headerInk,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = HalaqatiDesignColors.AntiqueGold)

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (saved != null && original < 0) {
                    Text(
                        text = "تعذّرت مطابقة الرمز المحفوظ",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
                if (!tilawahError.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.errorContainer,
                        border = BorderStroke(width = 1.dp, color = colors.error),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = colors.onErrorContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = tilawahError,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onErrorContainer,
                            )
                        }
                    }
                }
                if (paths.isEmpty()) {
                    Text(
                        text = "تعذّر عرض الكلمة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    Surface(
                        color = canvasBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(width = 1.dp, color = canvasBorder),
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .onSizeChanged { size = it }
                                .semantics {
                                    contentDescription = "الكلمة المكبّرة"
                                    stateDescription = if (selected < 0) {
                                        "دون تحديد"
                                    } else {
                                        "الرمز ${digits(selected + 1)} من ${digits(shapes.size)}"
                                    }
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
                                                    parts.getOrNull(next)?.let {
                                                        kind = suggestMarkKindForCodePoint(it.glyph.cp)
                                                    }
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
                                                if (hit != selected) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                selected = hit
                                                if (canEdit && (kind == null || kind == MarkKind.Word || kind == MarkKind.Harakah)) {
                                                    parts.getOrNull(hit)?.let {
                                                        kind = suggestMarkKindForCodePoint(it.glyph.cp)
                                                    }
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
                                                    parts.getOrNull(hit)?.let {
                                                        kind = suggestMarkKindForCodePoint(it.glyph.cp)
                                                    }
                                                }
                                            }
                                        },
                                    )
                                },
                        ) {
                            shapes.forEachIndexed { i, shape ->
                                if (selected == i) {
                                    val box = shape.first.getBounds()
                                    val pad = 4.dp.toPx()
                                    val topLeft = Offset(box.left - pad, box.top - pad)
                                    val rectSize = Size(box.width + pad * 2f, box.height + pad * 2f)
                                    val corner = CornerRadius(6.dp.toPx())
                                    drawRoundRect(
                                        color = selectedFill,
                                        topLeft = topLeft,
                                        size = rectSize,
                                        cornerRadius = corner,
                                    )
                                    drawRoundRect(
                                        color = inkColor,
                                        topLeft = topLeft,
                                        size = rectSize,
                                        cornerRadius = corner,
                                        style = Stroke(width = 1.6.dp.toPx()),
                                    )
                                }
                                drawPath(
                                    path = shape.first,
                                    color = if (selected == i) inkColor else unselectedGlyphInk,
                                )
                                if (selected == i) {
                                    val box = shape.first.getBounds()
                                    val stroke = 2.2.dp.toPx()
                                    val lineY = (box.bottom + 2.dp.toPx()).coerceAtMost(this.size.height - stroke)
                                    val dash = when {
                                        tilawahMode && selectedTilawahGroup == TilawahMarkGroup.LAHN_KHAFI ->
                                            PathEffect.dashPathEffect(floatArrayOf(stroke * 2.4f, stroke * 1.4f))
                                        tilawahMode && selectedTilawahGroup == TilawahMarkGroup.GHUNNAH_MADD ->
                                            PathEffect.dashPathEffect(floatArrayOf(stroke * 1.0f, stroke * 1.4f))
                                        !tilawahMode && prompt ->
                                            PathEffect.dashPathEffect(floatArrayOf(stroke * 2f, stroke))
                                        else -> null
                                    }
                                    drawLine(
                                        color = inkColor,
                                        start = Offset(box.left, lineY),
                                        end = Offset(box.right, lineY),
                                        strokeWidth = stroke,
                                        pathEffect = dash,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            modifier = Modifier.heightIn(min = 48.dp),
                            enabled = shapes.isNotEmpty(),
                            onClick = {
                                selected = if (selected <= 0) shapes.lastIndex else selected - 1
                            },
                        ) {
                            Text(text = "الرمز السابق", maxLines = 1, softWrap = false)
                        }
                        if (shapes.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (dark) Color(0xFF1F3029) else HalaqatiDesignColors.Soft,
                                border = BorderStroke(width = 1.dp, color = canvasBorder),
                            ) {
                                Text(
                                    text = if (selected < 0) {
                                        "٠/${digits(shapes.size)}"
                                    } else {
                                        "${digits(selected + 1)}/${digits(shapes.size)}"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = if (dark) Color(0xFFF3EFE2) else HalaqatiDesignColors.Ink,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        TextButton(
                            modifier = Modifier.heightIn(min = 48.dp),
                            enabled = shapes.isNotEmpty(),
                            onClick = {
                                selected = if (selected >= shapes.lastIndex) 0 else selected + 1
                            },
                        ) {
                            Text(text = "الرمز التالي", maxLines = 1, softWrap = false)
                        }
                    }

                    if (editable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(MarkKind.Word, MarkKind.Harakah, MarkKind.AyahStart).forEach { option ->
                                val isSelected = kind == option
                                FilterChip(
                                    enabled = !tilawahBusy && (option != MarkKind.AyahStart || allowAyahStart),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    selected = isSelected,
                                    onClick = { kind = option },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) inkColor else canvasBorder,
                                    ),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = if (dark) Color(0xFF1A2420) else Color.White,
                                        labelColor = colors.onSurface,
                                        selectedContainerColor = if (dark) Color(0xFF203A31) else HalaqatiDesignColors.Soft,
                                        selectedLabelColor = if (dark) Color(0xFFF5F1E6) else HalaqatiDesignColors.Ink,
                                    ),
                                    label = {
                                        Text(
                                            text = when (option) {
                                                MarkKind.Word -> "حرف"
                                                MarkKind.AyahStart -> "رأس آية"
                                                MarkKind.Harakah -> option.labelAr()
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }

                if (tilawahMode) {
                    if (editable && onTilawahApply != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TilawahMarkGroup.entries.forEach { group ->
                                val accent = tilawahGroupColor(group = group, dark = dark)
                                val isGroupSelected = selectedTilawahGroup == group
                                val rowBg = if (isGroupSelected) {
                                    lerp(start = shellBg, stop = accent, fraction = if (dark) 0.22f else 0.12f)
                                } else {
                                    if (dark) Color(0xFF1A2420) else Color.White
                                }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .semantics(mergeDescendants = true) {
                                            contentDescription = "${group.label} بخصم ${group.weight}"
                                            role = Role.RadioButton
                                            this.selected = isGroupSelected
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = rowBg,
                                    border = BorderStroke(
                                        width = if (isGroupSelected) 1.5.dp else 1.dp,
                                        color = if (isGroupSelected) accent else canvasBorder,
                                    ),
                                    onClick = { if (!tilawahBusy) selectedTilawahGroup = group },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        TilawahGroupBadge(
                                            group = group,
                                            color = accent,
                                            dark = dark,
                                            size = 26.dp,
                                        )
                                        Text(
                                            text = group.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isGroupSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (dark) Color(0xFF1F3029) else HalaqatiDesignColors.Soft,
                                            border = BorderStroke(width = 0.8.dp, color = canvasBorder),
                                        ) {
                                            Text(
                                                text = "-${group.weight}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                color = if (dark) Color(0xFFF3EFE2) else HalaqatiDesignColors.Ink,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it.take(500) },
                            label = {
                                Text(
                                    text = "ملاحظة مختصرة (اختياري)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            singleLine = true,
                            enabled = !tilawahBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (tilawahWordMarks.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            tilawahWordMarks.forEach { mark ->
                                val group = TilawahMarks.groupOf(mark.category)
                                val accent = tilawahGroupColor(group = group, dark = dark)
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (dark) Color(0xFF1A2420) else Color.White,
                                    border = BorderStroke(width = 1.dp, color = canvasBorder),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            TilawahGroupBadge(
                                                group = group,
                                                color = accent,
                                                dark = dark,
                                                size = 22.dp,
                                            )
                                            Text(
                                                text = group.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (mark.occurrences > 1) {
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = colors.secondaryContainer,
                                                ) {
                                                    Text(
                                                        text = "×${digits(mark.occurrences)}",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = colors.onSecondaryContainer,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = if (mark.corrected) colors.primaryContainer else HalaqatiDesignColors.GoldSoft,
                                            ) {
                                                Text(
                                                    text = if (mark.corrected) "صُحح" else "مفتوح",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (mark.corrected) colors.onPrimaryContainer else HalaqatiDesignColors.GoldCtaInk,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        if (mark.subtype.isNotBlank() || mark.note.isNotBlank()) {
                                            val extra = listOfNotNull(
                                                mark.subtype.takeIf { it.isNotBlank() },
                                                mark.note.takeIf { it.isNotBlank() },
                                            ).joinToString(" · ")
                                            Text(
                                                text = extra,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (editable && (onTilawahCorrect != null || onTilawahRemove != null)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                if (onTilawahCorrect != null) {
                                                    TextButton(
                                                        onClick = { onTilawahCorrect(mark.markId) },
                                                        enabled = !tilawahBusy,
                                                        modifier = Modifier.heightIn(min = 48.dp),
                                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = if (mark.corrected) Icons.Default.Replay else Icons.Default.CheckCircle,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = if (mark.corrected) "إعادة فتح" else "تم التصحيح",
                                                            maxLines = 1,
                                                            softWrap = false,
                                                        )
                                                    }
                                                }
                                                if (onTilawahRemove != null) {
                                                    TextButton(
                                                        onClick = { onTilawahRemove(mark.markId) },
                                                        enabled = !tilawahBusy,
                                                        modifier = Modifier.heightIn(min = 48.dp),
                                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.DeleteOutline,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(text = "حذف", maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = canvasBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = !tilawahBusy,
                    onClick = close,
                ) {
                    Text(
                        text = if (!editable) "إغلاق" else "إلغاء",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (editable) {
                    Button(
                        modifier = Modifier.heightIn(min = 48.dp),
                        enabled = confirmEnabled,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (dark) HalaqatiDesignColors.GoldCtaBg else HalaqatiDesignColors.Hero,
                            contentColor = if (dark) HalaqatiDesignColors.GoldCtaInk else Color.White,
                        ),
                        onClick = {
                            if (tilawahMode && onTilawahApply != null) {
                                val chosenKind = kind ?: MarkKind.Word
                                val focus = if (chosenKind != MarkKind.AyahStart && selected in shapes.indices) {
                                    MushafEngine.InkFocus(selected, parts[selected].glyph.cp)
                                } else {
                                    null
                                }
                                onTilawahApply(chosenKind, focus, selectedTilawahGroup, note.trim())
                            } else if (onApply != null) {
                                val chosen = kind
                                if (chosen != null) {
                                    val focus = if (chosen == MarkKind.AyahStart) {
                                        null
                                    } else {
                                        MushafEngine.InkFocus(selected, parts[selected].glyph.cp)
                                    }
                                    onApply(chosen, focus)
                                    close()
                                }
                            }
                        },
                    ) {
                        Text(
                            text = if (tilawahBusy) "جارٍ الحفظ…" else "اعتماد التحديد",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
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
