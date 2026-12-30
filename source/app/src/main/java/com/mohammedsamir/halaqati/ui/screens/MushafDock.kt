package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkType
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarkGroup
import com.mohammedsamir.halaqati.quran.TilawahMarks
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlin.math.min

/**
 * The marking dock of the mushaf: a floating "squircle" tool dock (Material 3 Expressive look, built from the Compose Foundation
 * because the pinned material3 1.4.0 has no HorizontalFloatingToolbar). Portrait: a bottom dock. Landscape: a vertical side rail
 * (start edge) so the page keeps every pixel of height. Both collapse to a compact strip by tap or drag and expand back; every tool stays
 * reachable (collapsed keeps the mark type, the active tool, undo and redo).
 */
internal object DockSpec {
    /** Every touch target is at least this big (WCAG 2.5.8 / Material). */
    val Touch = 48.dp
    val ButtonCompact = 46.dp
    val ButtonRegular = 50.dp
    val ButtonWide = 54.dp
    val ContainerRadiusPortrait = 26.dp
    val ContainerRadiusRail = 24.dp
    val ButtonRadiusFraction = 0.32f    // 15–17dp for a 46–54dp button
    val MaxWidth = 540.dp
    const val CellsInRow = 7

    /** Width one cell gets in the single-row dock: container width minus its padding and the two dividers, shared by 7 cells. */
    fun cellWidth(containerWidth: Dp): Dp = ((containerWidth.value - 12f - 18f) / CellsInRow).dp
    /** Undo/redo stay in the same row only when each cell keeps a full 48dp touch width; otherwise they move to the strip above. */
    fun singleRow(containerWidth: Dp): Boolean = cellWidth(containerWidth) >= Touch
    fun buttonFor(cell: Dp): Dp = when {
        cell >= 62.dp -> ButtonWide
        cell >= 52.dp -> ButtonRegular
        else -> ButtonCompact
    }
}

/** Keeps the dock labels readable but never lets a huge system font break the row (labels are also the accessibility names). */
@Composable
private fun CappedFontScale(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(d.density, min(d.fontScale, 1.2f))) { content() }
}

/** Shared accessible colors for the 3 unified Tilawah word-mark groups (dock, score strip, page overlay). */
internal fun tilawahGroupColor(group: TilawahMarkGroup, dark: Boolean): Color = when (group) {
    TilawahMarkGroup.LAHN_JALI -> if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E)
    TilawahMarkGroup.LAHN_KHAFI -> if (dark) Color(0xFFFFD54F) else Color(0xFF9A6700)
    TilawahMarkGroup.GHUNNAH_MADD -> if (dark) Color(0xFFA5B4FC) else Color(0xFF3949AB)
}

internal fun tilawahGroupCount(marks: List<TilawahMark>, group: TilawahMarkGroup): Int {
    val c = TilawahMarks.counts(marks)
    return when (group) {
        TilawahMarkGroup.LAHN_JALI -> c.jali
        TilawahMarkGroup.LAHN_KHAFI -> c.khafi
        TilawahMarkGroup.GHUNNAH_MADD -> c.ghunnahMadd
    }
}

internal data class TilawahDockState(
    val group: TilawahMarkGroup,
    val marks: List<TilawahMark>,
    val busy: Boolean,
    val onGroup: (TilawahMarkGroup) -> Unit,
)

@Composable
internal fun MushafDock(
    side: Boolean,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    counts: Pair<Int, Int>,
    type: MarkType,
    tool: Tool,
    canUndo: Boolean,
    canRedo: Boolean,
    pal: MushafPalette,
    onType: (MarkType) -> Unit,
    onTool: (Tool) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier,
    tilawah: TilawahDockState? = null,
) {
    val haptics = LocalHapticFeedback.current
    val actions = DockActions(
        counts, type, tool, canUndo, canRedo, pal,
        onType = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onType(it) },
        onTool = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onTool(it) },
        onUndo = onUndo, onRedo = onRedo,
        toggle = { haptics.performHapticFeedback(HapticFeedbackType.ContextClick); onExpanded(it) },
        tilawah = tilawah?.let { state ->
            state.copy(onGroup = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); state.onGroup(it) })
        },
    )
    CappedFontScale {
        if (side) SideRail(expanded, actions, modifier) else BottomDock(expanded, actions, modifier)
    }
}

private class DockActions(
    val counts: Pair<Int, Int>, val type: MarkType, val tool: Tool, val canUndo: Boolean, val canRedo: Boolean, val pal: MushafPalette,
    val onType: (MarkType) -> Unit, val onTool: (Tool) -> Unit, val onUndo: () -> Unit, val onRedo: () -> Unit, val toggle: (Boolean) -> Unit,
    val tilawah: TilawahDockState? = null,
) {
    val busy: Boolean get() = tilawah?.busy == true
}

// ------------------------------------------------------------------ portrait: bottom dock

@Composable
private fun BottomDock(expanded: Boolean, a: DockActions, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val shape = RoundedCornerShape(DockSpec.ContainerRadiusPortrait)
    var drag by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val width = min(maxWidth.value, DockSpec.MaxWidth.value).dp
        val isTilawah = a.tilawah != null
        val single = !isTilawah && DockSpec.singleRow(width)
        val cell = DockSpec.cellWidth(width).coerceAtLeast(DockSpec.Touch)
        val btn = DockSpec.buttonFor(cell)
        Column(
            Modifier.width(width).padding(horizontal = 0.dp)
                .shadow(8.dp, shape, clip = false)
                .background(a.pal.dockBg, shape).border(1.dp, HalaqatiDesignColors.AntiqueGold, shape)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onVerticalDrag = { _, dy -> drag += dy },
                        onDragEnd = {
                            if (drag > 36f && expanded) a.toggle(false) else if (drag < -36f && !expanded) a.toggle(true)
                            drag = 0f
                        },
                        onDragCancel = { drag = 0f },
                    )
                }
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val enter = if (reduced) EnterTransition.None else fadeIn(tween(160)) + expandVertically(spring(0.8f, Spring.StiffnessMediumLow))
            val exit = if (reduced) ExitTransition.None else fadeOut(tween(110)) + shrinkVertically(spring(0.9f, Spring.StiffnessMedium))
            // the strip: the handle (tap / drag), and — when the row is too narrow for 48dp cells or in tilawah mode — undo, redo and the chevron
            DockStrip(expanded, single, a)
            AnimatedVisibility(visible = expanded, enter = enter, exit = exit, label = "dock-tools") {
                val tilawahState = a.tilawah
                if (tilawahState != null) {
                    val tCell = ((width.value - 12f - 9f) / 6f).dp.coerceAtLeast(DockSpec.Touch)
                    val tBtn = DockSpec.buttonFor(tCell)
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 3.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TilawahMarkGroup.entries.forEach { grp ->
                            TilawahGroupCell(
                                state = tilawahState,
                                group = grp,
                                tool = a.tool,
                                pal = a.pal,
                                btn = tBtn,
                                cell = tCell,
                            )
                        }
                        DockDivider(vertical = true)
                        ToolCells(a = a, btn = tBtn, cell = tCell)
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                        TypeCells(a, btn, cell)
                        DockDivider(vertical = true)
                        ToolCells(a, btn, cell)
                        if (single) {
                            DockDivider(vertical = true)
                            UndoRedoCells(a, btn, cell)
                        }
                    }
                }
            }
        }
    }
}

/** The always-visible top part of the bottom dock. Expanded it is a slim handle; collapsed it is the whole compact bar. */
@Composable
private fun DockStrip(expanded: Boolean, single: Boolean, a: DockActions) {
    val label = if (expanded) "طي شريط الأدوات" else "توسيع شريط الأدوات"
    if (expanded && single) {
        Box(
            Modifier.fillMaxWidth().height(24.dp).clickable(role = Role.Button, onClickLabel = label) { a.toggle(false) }.semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { HandlePill(a.pal) }
        return
    }
    val tilawahState = a.tilawah
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (!expanded) {
            if (tilawahState != null) {
                TilawahMarkGroup.entries.forEach { grp ->
                    MiniTilawahGroup(
                        state = tilawahState,
                        group = grp,
                        tool = a.tool,
                        pal = a.pal,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                MiniType(a, MarkType.Mistake)
                MiniType(a, MarkType.Prompt)
            }
            MiniTool(a)
            if (tilawahState == null) Spacer(Modifier.weight(1f))
        }
        MiniAction("تراجع", Icons.AutoMirrored.Filled.Undo, !a.busy && a.canUndo, a.pal, onClick = a.onUndo)
        MiniAction("إعادة", Icons.AutoMirrored.Filled.Redo, !a.busy && a.canRedo, a.pal, onClick = a.onRedo)
        if (expanded) {
            Box(Modifier.weight(1f).heightIn(min = DockSpec.Touch).clickable(role = Role.Button, onClickLabel = label) { a.toggle(false) }, contentAlignment = Alignment.Center) { HandlePill(a.pal) }
        }
        MiniAction(label, if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp, true, a.pal) { a.toggle(!expanded) }
    }
}

@Composable
private fun HandlePill(pal: MushafPalette) {
    val pillColor = if (pal.dark) HalaqatiDesignColors.AntiqueGold else pal.chromeAccent
    Box(Modifier.width(40.dp).height(4.dp).background(pillColor, RoundedCornerShape(2.dp)))
}

// ------------------------------------------------------------------ landscape: side rail

@Composable
private fun SideRail(expanded: Boolean, a: DockActions, modifier: Modifier) {
    val reduced = LocalReducedMotion.current
    val shape = RoundedCornerShape(DockSpec.ContainerRadiusRail)
    var drag by remember { mutableFloatStateOf(0f) }
    val tilawahState = a.tilawah
    val cellCount = if (tilawahState != null) 8 else DockSpec.CellsInRow
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val rowH = 76.dp   // 46dp plate + label (+ padding) + the 4dp gap between rows
        // fewest columns whose rows fit in the height we were given (chevron + padding take 60dp); the rail scrolls only as a last resort
        val cols = (1..3).firstOrNull { c -> rowH * ((cellCount + c - 1) / c) + 64.dp <= maxHeight } ?: 3
        val twoCols = expanded && cols > 1
        val cell = 56.dp
        val w = if (!expanded) 60.dp else cell * cols + 8.dp
        val animW by animateDpAsState(w, if (reduced) tween(0) else spring(0.82f, Spring.StiffnessMediumLow), label = "rail-width")
        Column(
            Modifier.width(animW).fillMaxHeight().shadow(8.dp, shape, clip = false)
                .background(a.pal.dockBg, shape).border(1.dp, HalaqatiDesignColors.AntiqueGold, shape)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onHorizontalDrag = { _, dx -> drag += dx },
                        // the rail sits on the right edge (start in Arabic): dragging toward that edge folds it, away from it opens it
                        onDragEnd = {
                            if (drag > 36f && expanded) a.toggle(false) else if (drag < -36f && !expanded) a.toggle(true)
                            drag = 0f
                        },
                        onDragCancel = { drag = 0f },
                    )
                }
                .verticalScroll(rememberScrollState()).padding(vertical = 4.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MiniAction(if (expanded) "طي شريط الأدوات" else "توسيع شريط الأدوات", if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp, true, a.pal, rotate = true) { a.toggle(!expanded) }
            if (expanded) {
                val btn = DockSpec.ButtonCompact
                val cells: List<@Composable () -> Unit> = if (tilawahState != null) {
                    val groups = TilawahMarkGroup.entries.map { grp ->
                        val fn: @Composable () -> Unit = { TilawahGroupCell(tilawahState, grp, a.tool, a.pal, btn, cell) }
                        fn
                    }
                    groups + listOf(
                        { ToolCell(a, Tool.Tap, "لمس", Icons.Default.TouchApp, a.pal.chromeInk, btn, cell) },
                        { ToolCell(a, Tool.Highlight, "تظليل", Icons.Default.BorderColor, a.pal.highlight, btn, cell) },
                        { ToolCell(a, Tool.Erase, "ممحاة", Icons.Default.AutoFixNormal, a.pal.chromeInk, btn, cell) },
                        { ActionCell("تراجع", Icons.AutoMirrored.Filled.Undo, !a.busy && a.canUndo, a.pal, btn, cell, a.onUndo) },
                        { ActionCell("إعادة", Icons.AutoMirrored.Filled.Redo, !a.busy && a.canRedo, a.pal, btn, cell, a.onRedo) },
                    )
                } else {
                    listOf(
                        { TypeCell(a, MarkType.Mistake, btn, cell) }, { TypeCell(a, MarkType.Prompt, btn, cell) },
                        { ToolCell(a, Tool.Tap, "لمس", Icons.Default.TouchApp, a.pal.chromeInk, btn, cell) },
                        { ToolCell(a, Tool.Highlight, "تظليل", Icons.Default.BorderColor, a.pal.highlight, btn, cell) },
                        { ToolCell(a, Tool.Erase, "ممحاة", Icons.Default.AutoFixNormal, a.pal.chromeInk, btn, cell) },
                        { ActionCell("تراجع", Icons.AutoMirrored.Filled.Undo, a.canUndo, a.pal, btn, cell, a.onUndo) },
                        { ActionCell("إعادة", Icons.AutoMirrored.Filled.Redo, a.canRedo, a.pal, btn, cell, a.onRedo) },
                    )
                }
                val div1 = if (tilawahState != null) 2 else 1
                val div2 = if (tilawahState != null) 5 else 4
                if (twoCols) cells.chunked(cols).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) { group.forEach { it() }; repeat(cols - group.size) { Spacer(Modifier.width(cell)) } } }
                else cells.forEachIndexed { i, c -> c(); if (i == div1 || i == div2) DockDivider(vertical = false) }
            } else {
                if (tilawahState != null) {
                    TilawahMarkGroup.entries.forEach { grp ->
                        MiniTilawahGroup(
                            state = tilawahState,
                            group = grp,
                            tool = a.tool,
                            pal = a.pal,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    MiniType(a, MarkType.Mistake)
                    MiniType(a, MarkType.Prompt)
                }
                MiniTool(a)
                MiniAction("تراجع", Icons.AutoMirrored.Filled.Undo, !a.busy && a.canUndo, a.pal, onClick = a.onUndo)
                MiniAction("إعادة", Icons.AutoMirrored.Filled.Redo, !a.busy && a.canRedo, a.pal, onClick = a.onRedo)
            }
        }
    }
}

// ------------------------------------------------------------------ groups

/** Non-color badge cue matching the underline style drawn on the Mushaf page for each Tilawah group. */
@Composable
internal fun TilawahGroupBadge(
    group: TilawahMarkGroup,
    color: Color,
    dark: Boolean,
    size: Dp,
) {
    val solid = group == TilawahMarkGroup.LAHN_JALI
    val dashed = group == TilawahMarkGroup.LAHN_KHAFI
    Box(
        modifier = Modifier
            .size(size)
            .drawBehind {
                val w = this.size.minDimension
                if (solid) {
                    drawCircle(color = color)
                } else {
                    val dash = if (dashed) {
                        androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * 0.18f, w * 0.12f))
                    } else {
                        androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * 0.08f, w * 0.10f))
                    }
                    drawCircle(
                        color = color,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.10f, pathEffect = dash),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val textColor = if (solid) {
            if (dark) Color(0xFF1A1A1A) else Color.White
        } else {
            color
        }
        Text(
            text = group.shortBadge,
            color = textColor,
            fontWeight = FontWeight.ExtraBold,
            fontSize = with(LocalDensity.current) { (size * 0.50f).toSp() },
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TilawahGroupCell(
    state: TilawahDockState,
    group: TilawahMarkGroup,
    tool: Tool,
    pal: MushafPalette,
    btn: Dp,
    cell: Dp,
) {
    val accent = tilawahGroupColor(group = group, dark = pal.dark)
    val count = tilawahGroupCount(marks = state.marks, group = group)
    val active = state.group == group && tool != Tool.Erase
    val shortLabel = when (group) {
        TilawahMarkGroup.LAHN_JALI -> "جلي"
        TilawahMarkGroup.LAHN_KHAFI -> "خفي"
        TilawahMarkGroup.GHUNNAH_MADD -> "غُنّة/مد"
    }
    SquircleCell(
        label = shortLabel,
        selected = active,
        enabled = !state.busy,
        accent = accent,
        pal = pal,
        btn = btn,
        cellW = cell,
        description = "${group.label}، خصم ${digits(group.weight)}، العدد ${digits(count)}",
        selectable = true,
        badge = count,
        onClick = { state.onGroup(group) },
    ) {
        TilawahGroupBadge(
            group = group,
            color = accent,
            dark = pal.dark,
            size = btn * 0.58f,
        )
    }
}

@Composable
private fun MiniTilawahGroup(
    state: TilawahDockState,
    group: TilawahMarkGroup,
    tool: Tool,
    pal: MushafPalette,
    modifier: Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val accent = tilawahGroupColor(group = group, dark = pal.dark)
    val count = tilawahGroupCount(marks = state.marks, group = group)
    val active = state.group == group && tool != Tool.Erase
    val shortLabel = when (group) {
        TilawahMarkGroup.LAHN_JALI -> "جلي"
        TilawahMarkGroup.LAHN_KHAFI -> "خفي"
        TilawahMarkGroup.GHUNNAH_MADD -> "غُنّة/مد"
    }
    val chipShape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .heightIn(min = DockSpec.Touch)
            .clip(chipShape)
            .background(if (active) cs.surfaceContainerHighest else cs.surfaceContainerLow, chipShape)
            .border(if (active) 1.5.dp else 1.dp, if (active) accent else cs.outlineVariant, chipShape)
            .clickable(enabled = !state.busy, role = Role.RadioButton) { state.onGroup(group) }
            .semantics(mergeDescendants = true) {
                contentDescription = "${group.label}، العدد ${digits(count)}"
                role = Role.RadioButton
                selected = active
            }
            .padding(horizontal = 3.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(Modifier.size(7.dp).background(accent, CircleShape))
                Text(
                    text = digits(count),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Text(
                text = shortLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) cs.onSurface else cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TypeCells(a: DockActions, btn: Dp, cell: Dp) {
    TypeCell(a, MarkType.Mistake, btn, cell)
    TypeCell(a, MarkType.Prompt, btn, cell)
}

@Composable
private fun ToolCells(a: DockActions, btn: Dp, cell: Dp) {
    ToolCell(a, Tool.Tap, "لمس", Icons.Default.TouchApp, a.pal.chromeInk, btn, cell)
    ToolCell(a, Tool.Highlight, "تظليل", Icons.Default.BorderColor, a.pal.highlight, btn, cell)
    ToolCell(a, Tool.Erase, "ممحاة", Icons.Default.AutoFixNormal, a.pal.chromeInk, btn, cell)
}

@Composable
private fun UndoRedoCells(a: DockActions, btn: Dp, cell: Dp) {
    ActionCell("تراجع", Icons.AutoMirrored.Filled.Undo, a.canUndo, a.pal, btn, cell, a.onUndo)
    ActionCell("إعادة", Icons.AutoMirrored.Filled.Redo, a.canRedo, a.pal, btn, cell, a.onRedo)
}

@Composable
private fun DockDivider(vertical: Boolean) {
    if (vertical) Box(Modifier.padding(horizontal = 4.dp, vertical = 8.dp).width(1.dp).height(40.dp).background(MaterialTheme.colorScheme.outlineVariant))
    else Box(Modifier.padding(vertical = 2.dp).width(32.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
private fun TypeCell(a: DockActions, t: MarkType, btn: Dp, cell: Dp) {
    val mistake = t == MarkType.Mistake
    val color = if (mistake) a.pal.chromeMistake else a.pal.chromePrompt
    val n = if (mistake) a.counts.first else a.counts.second
    val name = if (mistake) "خطأ" else "تلقين"
    SquircleCell(
        label = name, selected = a.type == t, enabled = true, accent = color, pal = a.pal, btn = btn, cellW = cell,
        description = "$name، العدد $n", selectable = true, badge = n, onClick = { a.onType(t) },
    ) { MarkBadge(mistake, color, btn * 0.6f) }
}

@Composable
private fun ToolCell(a: DockActions, t: Tool, label: String, icon: ImageVector, accent: Color, btn: Dp, cell: Dp) {
    SquircleCell(
        label = label, selected = a.tool == t, enabled = !a.busy, accent = accent, pal = a.pal, btn = btn, cellW = cell,
        description = label, selectable = true, badge = null, onClick = { a.onTool(t) },
    ) { tint -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp)) }
}

@Composable
private fun ActionCell(label: String, icon: ImageVector, enabled: Boolean, pal: MushafPalette, btn: Dp, cell: Dp, onClick: () -> Unit) {
    SquircleCell(
        label = label, selected = false, enabled = enabled, accent = pal.chromeInk, pal = pal, btn = btn, cellW = cell,
        description = label, selectable = false, badge = null, onClick = onClick,
    ) { tint -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp)) }
}

/**
 * One squircle tool button: a rounded-square plate (radius ≈ 32% of the side), the icon inside, the Arabic label under it.
 * The selected plate takes the tool's semantic colour with a ring; pressing shrinks it with a spring. The cell is at least 48dp wide
 * and tall, whatever the plate size, so the touch target never gets smaller than the guideline.
 */
/**
 * One dock control built from Material 3 parts: a tonal icon toggle whose corner morphs from round (off) to a softer rounded square (on), and a standard
 * Badge for counts. The label sits under it. Name kept for the callers; it is no longer a custom squircle with a hand-made badge.
 */
@Composable
private fun SquircleCell(
    label: String, selected: Boolean, enabled: Boolean, accent: Color, pal: MushafPalette, btn: Dp, cellW: Dp,
    description: String, selectable: Boolean, badge: Int?, onClick: () -> Unit, icon: @Composable (Color) -> Unit,
) {
    val reduced = LocalReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val isMarkType = badge != null
    val isMistake = isMarkType && accent == pal.chromeMistake
    val isPrompt = isMarkType && accent == pal.chromePrompt
    val isCategory = isMarkType && !isMistake && !isPrompt
    val shapeCorner by animateDpAsState(if (selected) btn * 0.30f else btn / 2, if (reduced) tween(0) else tween(160), label = "dock-corner")
    val shape = RoundedCornerShape(shapeCorner)
    val labelTint = if (selected) accent else pal.chromeInk
    val plateBrush = when {
        selected && isMistake -> Brush.linearGradient(
            listOf(cs.errorContainer, cs.surfaceContainerHigh),
        )
        selected && isPrompt -> Brush.linearGradient(
            listOf(pal.prompt.copy(alpha = if (pal.dark) 0.28f else 0.16f), cs.surfaceContainerHigh),
        )
        selected && isCategory -> Brush.linearGradient(
            listOf(cs.surfaceContainerHighest, cs.surfaceContainerHigh),
        )
        selected -> Brush.linearGradient(
            listOf(cs.primary, HalaqatiDesignColors.Gold),
        )
        else -> Brush.linearGradient(
            listOf(cs.surfaceContainerLow, cs.surfaceContainerLow),
        )
    }
    val plateBorder = when {
        selected && isMarkType -> accent
        selected -> HalaqatiDesignColors.AntiqueGold
        else -> cs.outlineVariant
    }
    val iconTint = when {
        selected && !isMarkType -> Color.White
        selected -> accent
        else -> pal.chromeInk
    }
    Column(
        Modifier.width(cellW).heightIn(min = DockSpec.Touch).padding(vertical = 2.dp).alpha(if (enabled) 1f else 0.38f),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BadgedBox(badge = {
            if (badge != null) Badge(
                containerColor = accent,
                contentColor = if (pal.dark && isCategory) Color(0xFF1A1A1A) else Color.White,
            ) {
                Text(
                    text = digits(badge),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }) {
            Box(
                modifier = Modifier
                    .size(btn)
                    .clip(shape)
                    .background(plateBrush, shape)
                    .border(if (selected) 1.5.dp else 1.dp, plateBorder, shape)
                    .clickable(enabled = enabled, onClick = onClick)
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                        role = if (selectable) Role.RadioButton else Role.Button
                        if (selectable) this.selected = selected
                    },
                contentAlignment = Alignment.Center,
            ) {
                icon(iconTint)
            }
        }
        Text(label, color = labelTint, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

// ------------------------------------------------------------------ collapsed pieces (icon only, 48dp touch)

@Composable
private fun MiniType(a: DockActions, t: MarkType) {
    val mistake = t == MarkType.Mistake
    val color = if (mistake) a.pal.chromeMistake else a.pal.chromePrompt
    val n = if (mistake) a.counts.first else a.counts.second
    val name = if (mistake) "خطأ" else "تلقين"
    SquircleCell(
        label = name, selected = a.type == t, enabled = true, accent = color, pal = a.pal, btn = 40.dp, cellW = DockSpec.Touch,
        description = "$name، العدد $n", selectable = true, badge = n, onClick = { a.onType(t) },
    ) { MarkBadge(mistake, color, 24.dp) }
}

@Composable
private fun MiniTool(a: DockActions) {
    val (label, icon, accent) = when (a.tool) {
        Tool.Tap -> Triple("لمس", Icons.Default.TouchApp, a.pal.chromeInk)
        Tool.Highlight -> Triple("تظليل", Icons.Default.BorderColor, a.pal.highlight)
        Tool.Erase -> Triple("ممحاة", Icons.Default.AutoFixNormal, a.pal.chromeInk)
    }
    SquircleCell(
        label = label, selected = true, enabled = !a.busy, accent = accent, pal = a.pal, btn = 40.dp, cellW = DockSpec.Touch,
        description = "الأداة الحالية: $label. اضغط لتوسيع الأدوات", selectable = false, badge = null, onClick = { a.toggle(true) },
    ) { tint -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun MiniAction(label: String, icon: ImageVector, enabled: Boolean, pal: MushafPalette, rotate: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(13.dp)
    Box(
        Modifier.size(DockSpec.Touch).alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp)
                .background(cs.surfaceContainerLow, shape)
                .border(1.dp, cs.outlineVariant, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = pal.chromeInk, modifier = Modifier.size(22.dp).graphicsLayer { if (rotate) rotationZ = 0f })
        }
    }
}
