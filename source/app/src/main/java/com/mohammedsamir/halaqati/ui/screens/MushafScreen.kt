package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.graphicsLayer
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.TilawahCategory
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarkGroup
import com.mohammedsamir.halaqati.quran.TilawahMarks
import com.mohammedsamir.halaqati.ui.components.HalaqatiDecoratedSheetHeader
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkKind
import com.mohammedsamir.halaqati.quran.MushafEngine.MarkType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The printed page is 14 wide by 20 high; the page box always keeps this shape (never stretched). */
internal const val MUSHAF_ASPECT_W = 14f
internal const val MUSHAF_ASPECT_H = 20f

/** What the recitation form already knows, so the mushaf can show the official V7 estimate next to the page. */
data class MushafScore(val safety: Double, val label: String, val pages: Double)

internal enum class Tool { Tap, Highlight, Erase }

/**
 * Every colour comes from the app theme the user chose in Settings (light, dark or system), so the mushaf matches all other screens:
 * paper = warm paper in the light theme and the theme's surface in the dark one; ink, frame and rule follow the scheme; a mistake is the
 * scheme's error colour and a prompt a blue tuned for contrast against the page.
 */
internal class MushafPalette(scheme: ColorScheme, info: Color) {
    val dark = scheme.background.luminance() < 0.5f
    // paper
    val pageBg = if (dark) scheme.surface else Color(0xFFFFFCF3)
    val pageInk = scheme.onSurface
    val frame = scheme.primary
    val rule = scheme.tertiary
    val mistake = scheme.error
    val mistakeBg = mistake.copy(alpha = if (dark) 0.22f else 0.16f)
    val prompt = if (dark) Color(0xFF64B5F6) else Color(0xFF1565C0)
    val promptBg = prompt.copy(alpha = if (dark) 0.24f else 0.14f)
    val rangeBg = scheme.primary.copy(alpha = 0.10f)
    val accent = scheme.primary
    /** Highlighter: the app's identity green (the theme primary). */
    val highlight = scheme.primary
    val dockBg = scheme.surfaceContainerHigh
    // chrome around the page
    val chromeBg = scheme.surface
    val chromeInk = scheme.onSurface
    val chromeLine = scheme.outlineVariant
    val chromeAccent = scheme.primary
    val chromeMistake = scheme.error
    val chromePrompt = info
}

@Composable
private fun rememberMushafPalette(): MushafPalette {
    val scheme = MaterialTheme.colorScheme
    val info = com.mohammedsamir.halaqati.ui.theme.statusColors("info").first
    return remember(scheme, info) { MushafPalette(scheme, info) }
}

internal fun digits(n: Any?): String = n.toString().map { if (it in '0'..'9') "٠١٢٣٤٥٦٧٨٩"[it - '0'] else it }.joinToString("")

internal sealed interface PageState {
    data object Loading : PageState
    data class Error(val message: String) : PageState
    data class Dk(val page: DkPrepared) : PageState
}

/**
 * Full-screen interactive mushaf: a printed 15-line page (QCF V2 glyphs) the teacher marks word by word.
 * Marks live in [session] (kept by the caller while the recitation form is open); counter changes are reported through [onMark].
 */
@Composable
fun MushafMarkingDialog(
    session: MushafEngine.Session,
    rangeStartPage: Int?,
    counters: () -> Pair<Int, Int>,
    score: () -> MushafScore?,
    inRange: (surah: Int, ayah: Int, page: Int) -> Boolean,
    onMark: (mist: Int, prompt: Int) -> Unit,
    onDismiss: () -> Unit,
    rangeEndPage: Int? = null,
    tilawahMarks: List<TilawahMark>? = null,
    previousTilawahRefs: Map<String, String> = emptyMap(),
    wordAllowed: ((String, Int) -> Boolean)? = null,
    onTilawahMarksChange: suspend (List<TilawahMark>) -> Unit = {},
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        dismissOnBackPress = tilawahMarks == null, dismissOnClickOutside = tilawahMarks == null)) {
        MushafScreenContent(session, rangeStartPage, counters, score, inRange, onMark, onDismiss, rangeEndPage = rangeEndPage,
            wordAllowed = wordAllowed, tilawahMarks = tilawahMarks, previousTilawahRefs = previousTilawahRefs, onTilawahMarksChange = onTilawahMarksChange)
    }
}

/** Last page read in the stand-alone reader (kept on this device only). */
object MushafReaderPrefs {
    private const val PREFS = "halaqati_mushaf_reader"
    fun lastPage(ctx: android.content.Context): Int = ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getInt("last_page", 1).coerceIn(1, 604)
    fun save(ctx: android.content.Context, page: Int) = ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putInt("last_page", page.coerceIn(1, 604)).apply()
}

/** Bookmarked pages (kept on this device only); the same list serves the reader and the marking mushaf. */
object MushafBookmarks {
    private const val PREFS = "halaqati_mushaf_reader"
    private const val KEY = "bookmarks"
    fun all(ctx: android.content.Context): List<Int> =
        ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getString(KEY, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.filter { it in 1..604 }.distinct().sorted()
    /** Adds the page when absent, removes it when present; returns the new list. */
    fun toggle(ctx: android.content.Context, page: Int): List<Int> {
        val next = if (page in all(ctx)) all(ctx) - page else (all(ctx) + page).sorted()
        ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit().putString(KEY, next.joinToString(",")).apply()
        return next
    }
}

/** The mushaf for reading only (no marking tools, no score), opened from the main menu; remembers the last page. */
@Composable
fun MushafReaderDialog(
    startPage: Int,
    onDismiss: () -> Unit,
    overlayMarks: List<MushafEngine.Mark> = emptyList(),
    overlayTilawahMarks: List<TilawahMark>? = null,
    overlayDetails: Map<String, String> = emptyMap(),
    overlayCounts: Map<String, Int> = emptyMap(),
    overlayHeader: (@Composable () -> Unit)? = null,
) {
    val session = remember(startPage, overlayMarks) {
        MushafEngine.Session(startPage).apply {
            if (overlayMarks.isNotEmpty()) restore(overlayMarks)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MushafScreenContent(
            session = session,
            rangeStartPage = null,
            counters = { 0 to 0 },
            score = { null },
            inRange = { _, _, _ -> false },
            onMark = { _, _ -> },
            onDismiss = onDismiss,
            readOnly = true,
            tilawahMarks = overlayTilawahMarks,
            persistReaderPage = overlayMarks.isEmpty() && overlayTilawahMarks == null,
            followupDetails = overlayDetails,
            followupCounts = overlayCounts,
            followupHeader = overlayHeader,
        )
    }
}

@Composable
internal fun MushafScreenContent(
    session: MushafEngine.Session,
    rangeStartPage: Int?,
    counters: () -> Pair<Int, Int>,
    score: () -> MushafScore?,
    inRange: (surah: Int, ayah: Int, page: Int) -> Boolean,
    onMark: (mist: Int, prompt: Int) -> Unit,
    onDismiss: () -> Unit,
    rangeEndPage: Int? = null,
    readOnly: Boolean = false,
    tilawahMarks: List<TilawahMark>? = null,
    previousTilawahRefs: Map<String, String> = emptyMap(),
    demoMode: Boolean = false,
    wordAllowed: ((String, Int) -> Boolean)? = null,
    onTilawahMarksChange: suspend (List<TilawahMark>) -> Unit = {},
    persistReaderPage: Boolean = false,
    followupDetails: Map<String, String> = emptyMap(),
    followupCounts: Map<String, Int> = emptyMap(),
    followupHeader: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val pal = rememberMushafPalette()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val turnStyle = remember(context) { MushafMotionPrefs.style(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val outsideDebouncer = remember { OutsideScopeDebouncer() }

    var page by remember { mutableIntStateOf(session.page) }
    var zoomed by remember { mutableStateOf(false) }
    var bookmarks by remember(demoMode) { mutableStateOf(if (demoMode) emptyList() else MushafBookmarks.all(context)) }
    val tilawah = tilawahMarks != null
    var tool by rememberSaveable(tilawah, readOnly) { mutableStateOf(Tool.Tap) }
    LaunchedEffect(readOnly) { if (readOnly) tool = Tool.Tap }
    var followupDetail by remember { mutableStateOf<String?>(null) }
    var showFollowupIndex by remember { mutableStateOf(false) }
    val followupMarks = remember(session) { session.marksSnapshot().sortedWith(compareBy<MushafEngine.Mark> { it.page }.thenBy { MushafEngine.parseWordId(it.id)?.first ?: 0 }.thenBy { MushafEngine.parseWordId(it.id)?.second ?: 0 }.thenBy { it.word }) }
    var followupIndex by remember(session) { mutableIntStateOf(if (followupMarks.isEmpty()) -1 else 0) }
    var type by rememberSaveable { mutableStateOf(MarkType.Mistake) }
    var dockOpen by rememberSaveable { mutableStateOf(true) }
    val canToggleChrome = readOnly && followupHeader == null
    var chromeVisible by rememberSaveable(canToggleChrome) { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }            // marks live outside Compose state: bump to repaint
    val focusedMark = followupMarks.getOrNull(followupIndex)?.takeIf { followupHeader != null && readOnly }
    fun inspectWord(id: String) {
        followupDetail = followupDetails[id]
        val index = followupMarks.indexOfFirst { it.id == id }
        if (index >= 0) followupIndex = index
    }
    LaunchedEffect(page, session) {
        if (followupHeader != null && focusedMark?.page != page) {
            followupIndex = followupMarks.indexOfFirst { it.page == page }
        }
    }
    val marksById = remember(session, tick) { session.marksSnapshot().associateBy { it.id } }
    var preview by remember { mutableStateOf<Set<String>>(emptySet()) }
    var kindMenu by remember { mutableStateOf<Pair<String, Offset>?>(null) }
    var jumpDialog by remember { mutableStateOf(false) }
    var announce by remember { mutableStateOf("") }
    val tilawahById = remember(tilawahMarks) { tilawahMarks.orEmpty().groupBy { it.wordId } }
    var tilawahEditWord by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var tilawahGroup by rememberSaveable { mutableStateOf(TilawahMarkGroup.LAHN_JALI) }
    var tilawahPast by remember { mutableStateOf<List<List<TilawahMark>>>(emptyList()) }
    var tilawahFuture by remember { mutableStateOf<List<List<TilawahMark>>>(emptyList()) }
    var tilawahBusy by remember { mutableStateOf(false) }
    var tilawahError by remember { mutableStateOf<String?>(null) }

    fun selectTilawah(ids: List<String>, pg: Int): List<String> {
        val allowed = if (tool == Tool.Erase && ids.size == 1) ids else MushafEngine.clipped(ids.distinct()) { id ->
            wordAllowed?.invoke(id, pg) ?: (MushafEngine.parseWordId(id)?.let { inRange(it.first, it.second, pg) } == true)
        }
        if (allowed.isEmpty()) tilawahError = "اختر كلمة ضمن نطاق القراءة"
        return allowed
    }
    fun changeTilawah(next: List<TilawahMark>, undo: Boolean = false, redo: Boolean = false) {
        if (tilawahBusy || next == tilawahMarks.orEmpty()) return
        val current = tilawahMarks.orEmpty()
        tilawahBusy = true
        tilawahError = null
        scope.launch {
            try {
                onTilawahMarksChange(next)
                when {
                    undo -> { tilawahPast = tilawahPast.dropLast(1); tilawahFuture = (tilawahFuture + listOf(current)).takeLast(50) }
                    redo -> { tilawahFuture = tilawahFuture.dropLast(1); tilawahPast = (tilawahPast + listOf(current)).takeLast(50) }
                    else -> { tilawahPast = (tilawahPast + listOf(current)).takeLast(50); tilawahFuture = emptyList() }
                }
                tick++
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val c = TilawahMarks.counts(next)
                announce = "تم تحديث علامات التلاوة. جلي ${c.jali}، خفي ${c.khafi}، غنة ومد ${c.ghunnahMadd}"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { tilawahError = e.message ?: "تعذر حفظ العلامات محليًا" }
            finally { tilawahBusy = false }
        }
    }

    fun applyTilawah(ids: List<String>, pg: Int) {
        if (tilawahBusy) return
        val allowed = selectTilawah(ids, pg)
        if (allowed.isEmpty()) return
        try {
            val current = tilawahMarks.orEmpty()
            val next = when (tool) {
                Tool.Erase -> TilawahMarks.eraseWords(current, allowed)
                Tool.Tap -> TilawahMarks.toggleWord(
                    current = current,
                    id = allowed.single(),
                    page = pg,
                    category = tilawahGroup.primaryCategory,
                    previousRefs = previousTilawahRefs,
                )
                Tool.Highlight -> TilawahMarks.markSpanGroup(
                    current = current,
                    ids = allowed,
                    page = pg,
                    group = tilawahGroup,
                    previousRefs = previousTilawahRefs,
                )
            }
            changeTilawah(next)
        } catch (e: IllegalArgumentException) {
            tilawahError = e.message ?: "تعذر إضافة العلامة"
        }
    }

    val pagerState = rememberPagerState(initialPage = page - 1) { MushafEngine.TOTAL_PAGES }
    val reducedMotion = LocalReducedMotion.current
    val entranceProgress = rememberMushafBookEntrance(reducedMotion)
    LaunchedEffect(page) {
        session.setPage(page)
        if (persistReaderPage && !demoMode) MushafReaderPrefs.save(context, page)
        kindMenu = null; zoomed = false
        // buttons and jumps move the pager: a neighbour animates (the book direction), a far jump swaps at once
        if (pagerState.settledPage != page - 1) {
            if (!reducedMotion && abs(pagerState.settledPage - (page - 1)) == 1) pagerState.animateScrollToPage(page - 1) else pagerState.scrollToPage(page - 1)
        }
    }
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.settledPage }.collect { settled ->
            if (settled + 1 != page) {
                page = settled + 1
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    fun report(applied: MushafEngine.Applied, what: String) {
        if (applied.changed > 0) onMark(applied.delta.mist, applied.delta.prompt)
        if (applied.changed > 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        tick++
        if (applied.changed > 0) {
            val c = counters()
            announce = "$what. أخطاء ${c.first}، تلقين ${c.second}"
        }
    }
    fun allowed(id: String, pg: Int) = wordAllowed?.invoke(id, pg) ?: true
    fun outside() {
        if (!outsideDebouncer.shouldEmit(android.os.SystemClock.uptimeMillis())) return
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = "الموضع خارج المقرر",
                duration = SnackbarDuration.Short,
            )
        }
    }
    LaunchedEffect(tool, type, androidx.compose.ui.platform.LocalConfiguration.current.orientation) { kindMenu = null; preview = emptySet() }
    fun actOnWord(id: String, pg: Int) {
        if (readOnly) { inspectWord(id); return }
        if (tilawah) {
            if (tool == Tool.Tap && tilawahMarks.orEmpty().any { it.wordId == id }) {
                tilawahEditWord = id to pg
                return
            }
            applyTilawah(listOf(id), pg)
            return
        }
        if (!allowed(id, pg) && !(tool == Tool.Erase || (tool == Tool.Tap && session.getMark(id)?.type == type))) {
            outside(); return
        }
        val name = if (type == MarkType.Mistake) "خطأ" else "تلقين"
        when (tool) {
            Tool.Erase -> report(session.eraseWords(listOf(id)), "مُسحت العلامة")
            Tool.Highlight -> report(session.markSpan(listOf(id), type, pageNo = pg), "تم وضع علامة $name")
            Tool.Tap -> report(session.markWord(id, type, pageNo = pg), "تم تبديل علامة $name")
        }
    }
    fun undoRedo(undo: Boolean) {
        if (readOnly) return
        val r = (if (undo) session.undo() else session.redo()) ?: return
        report(r, if (undo) "تراجع" else "إعادة")
        r.page?.takeIf { it != page }?.let { page = it }
    }

    val gestures = remember(session, type, tool, page, androidx.compose.ui.platform.LocalConfiguration.current.orientation) { GestureStateMachine() }
    Box(Modifier.fillMaxSize().pointerInput(gestures) {
        awaitEachGesture {
            awaitFirstDown(false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            gestures.begin()
            do {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (event.changes.size > 1) {
                    gestures.pinch()
                    kindMenu = null
                    preview = emptySet()
                }
                if (gestures.blocked) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
            gestures.state = GesturePhase.IDLE
        }
    }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalMushafGestures provides gestures) {
            Surface(Modifier.fillMaxSize(), color = pal.chromeBg, contentColor = pal.chromeInk) {
                Box(Modifier.systemBarsPadding().fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        // ---- one slim emerald patterned bar: close, bookmark, previous / page / next, jump to the assigned range
                        val chromeEnter = if (reducedMotion) EnterTransition.None else fadeIn(tween(150)) + expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f))
                        val chromeExit = if (reducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 460f))
                        AnimatedVisibility(
                            visible = !canToggleChrome || chromeVisible,
                            enter = chromeEnter,
                            exit = chromeExit,
                            label = "mushaf-top-chrome",
                        ) {
                        Column(Modifier.fillMaxWidth().nourHeroFill(MaterialTheme.colorScheme.primary)) {
                            Row(
                                Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = onDismiss, enabled = !tilawahBusy, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "إغلاق المصحف", tint = Color.White)
                                }
                                val marked = page in bookmarks
                                if (!demoMode && followupHeader == null) IconButton(
                                    onClick = { bookmarks = MushafBookmarks.toggle(context, page) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        if (marked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        contentDescription = if (marked) "إزالة العلامة المرجعية" else "إضافة علامة مرجعية",
                                        tint = if (marked) HalaqatiDesignColors.AntiqueGold else Color.White,
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = { page = MushafEngine.clampPage(page - 1) },
                                    enabled = page > 1,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "الصفحة السابقة",
                                        tint = if (page > 1) HalaqatiDesignColors.AntiqueGold else Color.White.copy(alpha = 0.35f),
                                    )
                                }
                                Surface(
                                    onClick = { jumpDialog = true },
                                    shape = RoundedCornerShape(50),
                                    color = HalaqatiDesignColors.GoldSoft,
                                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                ) {
                                    Text(
                                        "${digits(page)} / ٦٠٤",
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = HalaqatiDesignColors.GoldCtaInk,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { page = MushafEngine.clampPage(page + 1) },
                                    enabled = page < MushafEngine.TOTAL_PAGES,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "الصفحة التالية",
                                        tint = if (page < MushafEngine.TOTAL_PAGES) HalaqatiDesignColors.AntiqueGold else Color.White.copy(alpha = 0.35f),
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                if (rangeStartPage != null && rangeStartPage != page && followupHeader == null) {
                                    TextButton(onClick = { page = rangeStartPage }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text(
                                            "إلى المقرر",
                                            color = HalaqatiDesignColors.AntiqueGold,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                } else if (followupHeader != null && rangeStartPage != null) {
                                    IconButton(onClick = { if (!gestures.blocked) page = rangeStartPage }) {
                                        Icon(Icons.Default.BookmarkBorder, "بداية التسميع", tint = HalaqatiDesignColors.AntiqueGold)
                                    }
                                } else Spacer(Modifier.width(48.dp))
                            }
                            Box(Modifier.fillMaxWidth().height(1.5.dp).background(HalaqatiDesignColors.AntiqueGold))
                        }
                        }
                        if (demoMode) Text("تدريب محلي • الصفحة ١ فقط للعلامات، لا تُحفظ في حسابك", modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
                        followupHeader?.invoke()
                        if (followupHeader != null && followupMarks.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    if (gestures.blocked) return@TextButton
                                    followupIndex = if (followupIndex > 0) followupIndex - 1 else followupMarks.indexOfLast { it.page < page }
                                        .takeIf { it >= 0 } ?: followupMarks.lastIndex
                                    page = followupMarks[followupIndex].page
                                }) { Text("السابق", Modifier.semantics { contentDescription = "الموضع السابق" }) }
                                TextButton(onClick = { showFollowupIndex = true }) {
                                    Icon(Icons.Filled.List, null, Modifier.size(20.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (followupIndex < 0) "فهرس المواضع" else "الفهرس ${digits(followupIndex + 1)} / ${digits(followupMarks.size)}")
                                }
                                TextButton(onClick = {
                                    if (gestures.blocked) return@TextButton
                                    followupIndex = if (followupIndex >= 0) (followupIndex + 1) % followupMarks.size
                                        else followupMarks.indexOfFirst { it.page > page }.coerceAtLeast(0)
                                    page = followupMarks[followupIndex].page
                                }) { Text("التالي", Modifier.semantics { contentDescription = "الموضع التالي" }) }
                            }
                        }
                        // ---- live Tilawah score strip or official Hifz/Sard V7 estimate
                        if (tilawah) {
                            TilawahScoreStrip(
                                marks = tilawahMarks.orEmpty(),
                                pages = score()?.pages ?: 1.0,
                                pal = pal,
                                errorText = tilawahError,
                            )
                        } else if (!readOnly) ScoreStrip(session, tick, counters(), score(), pal)

                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().mushafBookEntranceLayer(entranceProgress)) {
                            val landscape = maxWidth > maxHeight
                            val dockInsetPx = if (!readOnly && !landscape) with(density) { (if (dockOpen) 12.dp else 6.dp).roundToPx() } else 0
                            val toggleImmersiveChrome: () -> Unit = {
                                if (canToggleChrome && !zoomed) {
                                    chromeVisible = !chromeVisible
                                    announce = if (chromeVisible) "تم إظهار الشريط العلوي" else "تم إخفاء الشريط العلوي"
                                }
                            }
                            val pageArea: @Composable (Modifier) -> Unit = { m ->
                                // standalone tall-phone reader expands frame height gently; marking & landscape keep 14:20
                                val expandTallReader = readOnly && followupHeader == null && !landscape
                                BoxWithConstraints(m, contentAlignment = Alignment.Center) {
                                    val pageW = min(maxWidth.value, maxHeight.value * MUSHAF_ASPECT_W / MUSHAF_ASPECT_H).dp
                                    val pageH = if (expandTallReader) {
                                        min(maxHeight.value, pageW.value * 1.72f).dp
                                    } else {
                                        (pageW.value * MUSHAF_ASPECT_H / MUSHAF_ASPECT_W).dp
                                    }
                                    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                                    val pagerFling = PagerDefaults.flingBehavior(
                                        state = pagerState,
                                        snapPositionalThreshold = 0.28f,
                                        snapAnimationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.88f, stiffness = 360f),
                                    )
                                    // GPU-only RTL 3D book-fold (or classic fade) with reduced-motion and zoom/lens guards.
                                    HorizontalPager(
                                        state = pagerState,
                                        modifier = Modifier.fillMaxSize(),
                                        key = { it },
                                        // the neighbours are prepared ahead: the pages come from the pack inside the app, so this costs no network
                                        beyondViewportPageCount = 2,
                                        flingBehavior = pagerFling,
                                        userScrollEnabled = (readOnly || tool == Tool.Tap) && !zoomed && kindMenu == null,
                                    ) { idx ->
                                        Box(
                                            Modifier.fillMaxSize().mushafPageTurn(
                                                pagerState = pagerState,
                                                pageIndex = idx,
                                                rtl = rtl,
                                                reducedMotion = reducedMotion,
                                                interactionLocked = zoomed || kindMenu != null,
                                                style = turnStyle,
                                            ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            MushafPageSlot(
                                                p = idx + 1, current = idx + 1 == page, pageW = pageW, pageH = pageH, pal = pal, tick = tick, tool = if (readOnly) Tool.Tap else tool,
                                                marksById = marksById, preview = focusedMark?.let { setOf(it.id) } ?: preview, inRange = inRange,
                                                onTapWord = { id, pg -> actOnWord(id, pg) },
                                                onLongWord = if (readOnly) null else { id, at ->
                                                    if (tilawah && !tilawahBusy) {
                                                        val allowed = selectTilawah(listOf(id), idx + 1)
                                                        if (allowed.isNotEmpty()) {
                                                            tilawahError = null
                                                            kindMenu = id to at
                                                        }
                                                    } else if (!tilawah && !readOnly) { if (allowed(id, idx+1)) kindMenu = id to at else outside() }
                                                },
                                                onPreview = { preview = if (tool == Tool.Erase) it else it.takeWhile { id -> allowed(id, idx+1) }.toSet() },
                                                onSpan = { ids, pg ->
                                                    preview = emptySet()
                                                    if (!readOnly && tilawah) {
                                                        applyTilawah(ids, pg)
                                                    } else if (!readOnly && ids.isNotEmpty()) {
                                                        if (tool == Tool.Erase) {
                                                            val erase = if (ids.size == 1) ids else MushafEngine.clipped(ids) { allowed(it, pg) }
                                                            if (erase.isEmpty()) outside() else report(session.eraseWords(erase), "مُسحت العلامات")
                                                        }
                                                        else {
                                                            val valid = MushafEngine.clipped(ids) { allowed(it, pg) }
                                                            if (valid.isEmpty()) outside()
                                                            else report(session.markSpan(valid, type, pageNo = pg), "تم تظليل ${valid.size} كلمة")
                                                        }
                                                    }
                                                },
                                                kindMenuFor = kindMenu, lensType = type,
                                                onKind = { id, kind, pg, focus -> kindMenu = null; if (!allowed(id, pg)) outside() else if (!readOnly) report(session.markWord(id, type, kind, pg, focus), "تم وضع علامة ${if (type == MarkType.Mistake) "خطأ" else "تلقين"}") },
                                                onDismissKind = { kindMenu = null },
                                                onZoomChanged = { z -> if (idx + 1 == page) zoomed = z },
                                                tilawahById = tilawahById,
                                                dockBottomInsetPx = dockInsetPx,
                                                onEmptyTap = if (canToggleChrome) toggleImmersiveChrome else null,
                                                expandLinePitch = expandTallReader,
                                                tilawahMode = tilawah && !readOnly,
                                                tilawahGroup = tilawahGroup,
                                                tilawahBusy = tilawahBusy,
                                                tilawahError = tilawahError,
                                                onTilawahApply = if (!tilawah || readOnly) null else { target, kind, focus, group, note ->
                                                    val pg = idx + 1
                                                    val allowedIds = selectTilawah(listOf(target), pg)
                                                    if (allowedIds.isNotEmpty()) {
                                                        val category = when (group) {
                                                            TilawahMarkGroup.LAHN_JALI -> when {
                                                                kind == MarkKind.Harakah -> TilawahCategory.HARAKAH
                                                                kind == MarkKind.Word && focus != null -> TilawahCategory.LETTER
                                                                else -> TilawahCategory.WORD
                                                            }
                                                            TilawahMarkGroup.LAHN_KHAFI -> TilawahMarkGroup.LAHN_KHAFI.primaryCategory
                                                            TilawahMarkGroup.GHUNNAH_MADD -> TilawahMarkGroup.GHUNNAH_MADD.primaryCategory
                                                        }
                                                        val subtype = when {
                                                            kind == MarkKind.AyahStart -> "رأس آية"
                                                            kind == MarkKind.Harakah -> "حركة"
                                                            focus != null -> "حرف"
                                                            else -> ""
                                                        }
                                                        try {
                                                            val current = tilawahMarks.orEmpty()
                                                            val existing = current.filter { it.wordId == target }
                                                            val trimmedNote = note.trim().take(500)
                                                            val trimmedSubtype = subtype.trim().take(80)
                                                            val targetMarkId = if (focus != null) "$target:${category.key}:${focus.index}" else "$target:${category.key}"
                                                            val next = when {
                                                                existing.isEmpty() -> TilawahMarks.add(
                                                                    current = current,
                                                                    ids = listOf(target),
                                                                    page = pg,
                                                                    category = category,
                                                                    note = trimmedNote,
                                                                    subtype = trimmedSubtype,
                                                                    previousRefs = previousTilawahRefs,
                                                                    focus = focus,
                                                                )
                                                                existing.any { it.markId == targetMarkId } -> current.map { m ->
                                                                    if (m.markId == targetMarkId) {
                                                                        m.copy(
                                                                            note = trimmedNote,
                                                                            subtype = trimmedSubtype.ifBlank { m.subtype },
                                                                            focus = focus,
                                                                        )
                                                                    } else m
                                                                }
                                                                focus == null && existing.size == 1 && existing.single().focus == null -> {
                                                                    val base = existing.single()
                                                                    val replacement = base.copy(
                                                                        page = pg,
                                                                        category = category,
                                                                        note = trimmedNote,
                                                                        subtype = trimmedSubtype.ifBlank { base.subtype },
                                                                        focus = null,
                                                                    )
                                                                    current.map { if (it.markId == base.markId) replacement else it }
                                                                }
                                                                else -> TilawahMarks.add(
                                                                    current = current,
                                                                    ids = listOf(target),
                                                                    page = pg,
                                                                    category = category,
                                                                    note = trimmedNote,
                                                                    subtype = trimmedSubtype,
                                                                    previousRefs = previousTilawahRefs,
                                                                    focus = focus,
                                                                )
                                                            }
                                                            tilawahGroup = group
                                                            changeTilawah(next)
                                                            kindMenu = null
                                                        } catch (e: IllegalArgumentException) {
                                                            tilawahError = e.message ?: "تعذر حفظ علامة التلاوة"
                                                        }
                                                    }
                                                },
                                                onTilawahCorrect = if (!tilawah || readOnly) null else { markId ->
                                                    changeTilawah(TilawahMarks.correct(tilawahMarks.orEmpty(), markId))
                                                },
                                                onTilawahRemove = if (!tilawah || readOnly) null else { markId ->
                                                    changeTilawah(TilawahMarks.remove(tilawahMarks.orEmpty(), markId))
                                                },
                                            )
                                        }
                                    }
                                    if (canToggleChrome && !chromeVisible && !zoomed) {
                                        Surface(
                                            onClick = toggleImmersiveChrome,
                                            shape = RoundedCornerShape(50),
                                            color = pal.dockBg,
                                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 8.dp)
                                                .heightIn(min = 48.dp)
                                                .semantics { contentDescription = "إظهار الشريط العلوي، صفحة ${digits(page)} من ٦٠٤" },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = "${digits(page)} / ٦٠٤",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Bold,
                                                    color = pal.chromeInk,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                                Text(
                                                    text = "إظهار الأدوات",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = pal.chromeAccent,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                    if (!readOnly && !zoomed && kindMenu == null && (tool == Tool.Highlight || tool == Tool.Erase)) {
                                        if (page > 1) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = pal.dockBg.copy(alpha = 0.86f),
                                                border = BorderStroke(1.dp, pal.chromeLine),
                                                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp),
                                            ) {
                                                IconButton(
                                                    onClick = { page = MushafEngine.clampPage(page - 1) },
                                                    modifier = Modifier.size(44.dp),
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                        contentDescription = "انتقال سريع للصفحة السابقة",
                                                        tint = pal.chromeAccent,
                                                    )
                                                }
                                            }
                                        }
                                        if (page < MushafEngine.TOTAL_PAGES) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = pal.dockBg.copy(alpha = 0.86f),
                                                border = BorderStroke(1.dp, pal.chromeLine),
                                                modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 8.dp, vertical = 6.dp),
                                            ) {
                                                IconButton(
                                                    onClick = { page = MushafEngine.clampPage(page + 1) },
                                                    modifier = Modifier.size(44.dp),
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = "انتقال سريع للصفحة التالية",
                                                        tint = pal.chromeAccent,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            val dock: @Composable (Boolean, Modifier) -> Unit = { side, m ->
                                if (tilawah) MushafDock(
                                    side = side,
                                    expanded = dockOpen,
                                    onExpanded = { dockOpen = it },
                                    counts = counters(),
                                    type = type,
                                    tool = tool,
                                    canUndo = tilawahPast.isNotEmpty(),
                                    canRedo = tilawahFuture.isNotEmpty(),
                                    pal = pal,
                                    onType = { type = it },
                                    onTool = { tool = it },
                                    onUndo = { tilawahPast.lastOrNull()?.let { changeTilawah(it, undo = true) } },
                                    onRedo = { tilawahFuture.lastOrNull()?.let { changeTilawah(it, redo = true) } },
                                    modifier = m,
                                    tilawah = TilawahDockState(
                                        group = tilawahGroup,
                                        marks = tilawahMarks.orEmpty(),
                                        busy = tilawahBusy,
                                        onGroup = { tilawahGroup = it; if (tool == Tool.Erase) tool = Tool.Tap },
                                    ),
                                ) else MushafDock(
                                    side = side, expanded = dockOpen, onExpanded = { dockOpen = it }, counts = counters(), type = type, tool = tool,
                                    canUndo = remember(tick) { session.canUndo }, canRedo = remember(tick) { session.canRedo }, pal = pal,
                                    onType = { type = it }, onTool = { tool = it }, onUndo = { undoRedo(true) }, onRedo = { undoRedo(false) }, modifier = m,
                                )
                            }
                            if (landscape) {
                                // landscape: a vertical rail on the start edge, the page takes the rest of the width
                                Row(Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (!readOnly) dock(true, Modifier)
                                    pageArea(Modifier.weight(1f).fillMaxHeight())
                                }
                            } else {
                                Column(Modifier.fillMaxSize().padding(horizontal = 1.dp).padding(bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    pageArea(Modifier.weight(1f).fillMaxWidth())
                                    if (!readOnly) dock(false, Modifier)
                                }
                            }
                        }
                        Text(announce, modifier = Modifier.size(0.dp).semantics { contentDescription = announce })
                    }
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }

    if (showFollowupIndex) {
        val listState = androidx.compose.foundation.lazy.rememberLazyListState(
            initialFirstVisibleItemIndex = followupIndex.coerceAtLeast(0)
        )
        AlertDialog(
            onDismissRequest = { showFollowupIndex = false },
            title = { Text("فهرس المواضع") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    state = listState
                ) {
                    items(followupMarks.size, key = { followupMarks[it].id }) { index ->
                        val mark = followupMarks[index]
                        val location = MushafEngine.parseWordId(mark.id)
                        val colors = MaterialTheme.colorScheme
                        val isCurrentMark = index == followupIndex
                        val count = followupCounts[mark.id] ?: 1
                        val mistake = mark.type == MarkType.Mistake
                        if (followupMarks.getOrNull(index - 1)?.page != mark.page) {
                            Text("صفحة ${digits(mark.page)}", color = colors.primary,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(vertical = 8.dp))
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isCurrentMark) colors.secondaryContainer else colors.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.fillMaxWidth().semantics { selected = isCurrentMark }.clickable {
                                    page = mark.page
                                    followupIndex = index
                                    showFollowupIndex = false
                                }.heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(location?.let {
                                        com.mohammedsamir.halaqati.quran.QuranMetadata.surahName(it.first) + " · آية " + digits(it.second)
                                    } ?: mark.ayahKey, style = MaterialTheme.typography.titleSmall)
                                    Text("${mark.labelAr()} · الكلمة ${digits(mark.word)}" + if (count > 1) " · ×${digits(count)}" else "",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                Text(if (mistake) "خطأ" else "تلقين",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (mistake) colors.error else colors.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFollowupIndex = false }) { Text("إغلاق") } }
        )
    }
    followupDetail?.let { detail ->
        AlertDialog(onDismissRequest = { followupDetail = null }, title = { Text("تفاصيل العلامة") },
            text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { Text(detail) } }, confirmButton = { TextButton(onClick = { followupDetail = null }) { Text("إغلاق") } })
    }
    tilawahEditWord?.takeUnless { readOnly }?.let { (wordId, pg) ->
        TilawahQuickMarkDialog(
            wordId = wordId,
            existingMarks = tilawahMarks.orEmpty().filter { it.wordId == wordId },
            pal = pal,
            busy = tilawahBusy,
            errorText = tilawahError,
            onSelectGroup = { grp ->
                try {
                    changeTilawah(
                        TilawahMarks.setWordGroup(
                            current = tilawahMarks.orEmpty(),
                            wordId = wordId,
                            page = pg,
                            group = grp,
                            previousRefs = previousTilawahRefs,
                        ),
                    )
                    tilawahEditWord = null
                } catch (e: IllegalArgumentException) {
                    tilawahError = e.message ?: "تعذر تغيير نوع العلامة"
                }
            },
            onOpenLens = {
                tilawahEditWord = null
                tilawahError = null
                kindMenu = wordId to Offset.Zero
            },
            onRemoveAll = {
                changeTilawah(TilawahMarks.eraseWords(tilawahMarks.orEmpty(), listOf(wordId)))
                tilawahEditWord = null
            },
            onDismiss = { if (!tilawahBusy) tilawahEditWord = null },
        )
    }
    if (jumpDialog) MushafJumpDialog(
        bookmarks = bookmarks, page = page, rangeStart = rangeStartPage, rangeEnd = rangeEndPage,
        onGo = { page = MushafEngine.clampPage(it); jumpDialog = false }, onDismiss = { jumpDialog = false },
    )
}

@Composable
private fun TilawahScoreStrip(
    marks: List<TilawahMark>,
    pages: Double,
    pal: MushafPalette,
    errorText: String?,
) {
    val cs = MaterialTheme.colorScheme
    val live = remember(marks, pages) { TilawahMarks.computeScore(current = marks, pages = pages) }
    val (pillBg, pillFg) = when (live.gradeKey) {
        "repeat" -> cs.error to cs.onError
        "excellent" -> cs.primary to cs.onPrimary
        "very_good", "good" -> HalaqatiDesignColors.GoldSoft to HalaqatiDesignColors.GoldCtaInk
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    val percentText = if (live.percent % 1.0 == 0.0) {
        digits(live.percent.toInt())
    } else {
        digits(live.percent)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = cs.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (live.gradeKey == "repeat") cs.error else HalaqatiDesignColors.AntiqueGold,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HalaqatiGradientIconMedallion(
                        gradientColors = listOf(HalaqatiDesignColors.Hero, cs.primary),
                        ringColor = HalaqatiDesignColors.AntiqueGold,
                        iconTint = Color.White,
                        iconVector = Icons.Default.AutoStories,
                        sizeDp = 28.dp,
                        iconSizeDp = 15.dp,
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = pillBg,
                    ) {
                        Text(
                            text = live.gradeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = pillFg,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = "$percentText٪",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "الخصم: ${digits(live.totalDeduction)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TilawahCountPill(
                        label = "جلي",
                        count = live.counts.jali,
                        accent = tilawahGroupColor(group = TilawahMarkGroup.LAHN_JALI, dark = pal.dark),
                        modifier = Modifier.weight(1f),
                    )
                    TilawahCountPill(
                        label = "خفي",
                        count = live.counts.khafi,
                        accent = tilawahGroupColor(group = TilawahMarkGroup.LAHN_KHAFI, dark = pal.dark),
                        modifier = Modifier.weight(1f),
                    )
                    TilawahCountPill(
                        label = "غُنّة/مد",
                        count = live.counts.ghunnahMadd,
                        accent = tilawahGroupColor(group = TilawahMarkGroup.GHUNNAH_MADD, dark = pal.dark),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (!errorText.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = cs.errorContainer,
                border = BorderStroke(1.dp, cs.error),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = cs.onErrorContainer,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun TilawahCountPill(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(width = 1.dp, color = cs.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color = accent, shape = CircleShape),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = digits(count),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = cs.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** Compact dialog opened when tapping an already-marked Tilawah word to change its category or remove it. */
@Composable
private fun TilawahQuickMarkDialog(
    wordId: String,
    existingMarks: List<TilawahMark>,
    pal: MushafPalette,
    busy: Boolean,
    errorText: String?,
    onSelectGroup: (TilawahMarkGroup) -> Unit,
    onOpenLens: () -> Unit,
    onRemoveAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val loc = remember(wordId) { MushafEngine.parseWordId(wordId) }
    val subtitle = remember(loc) {
        loc?.let { "سورة ${QuranMetadata.surahName(it.first)} · آية ${digits(it.second)}" } ?: wordId
    }
    val dominant = remember(existingMarks) { TilawahMarks.dominantGroup(existingMarks) }
    val hasLegacyDetails = remember(existingMarks) {
        existingMarks.any { it.note.isNotBlank() || it.subtype.isNotBlank() || it.corrected || it.occurrences > 1 }
    }
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(22.dp),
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
                    title = "تعديل علامة الكلمة",
                    subtitle = subtitle,
                    iconVector = Icons.Default.AutoStories,
                    badgeText = dominant?.label,
                    onClose = { if (!busy) onDismiss() },
                )
                if (!errorText.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = cs.errorContainer,
                        border = BorderStroke(width = 1.dp, color = cs.error),
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TilawahMarkGroup.entries.forEach { group ->
                        val accent = tilawahGroupColor(group = group, dark = pal.dark)
                        val isCurrent = dominant == group
                        val rowShape = RoundedCornerShape(14.dp)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "تغيير إلى ${group.label} بخصم ${digits(group.weight)}"
                                    role = Role.RadioButton
                                    selected = isCurrent
                                },
                            shape = rowShape,
                            color = if (isCurrent) cs.surfaceContainerHighest else cs.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = if (isCurrent) accent else cs.outlineVariant,
                            ),
                            onClick = { if (!busy) onSelectGroup(group) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TilawahGroupBadge(
                                    group = group,
                                    color = accent,
                                    dark = pal.dark,
                                    size = 28.dp,
                                )
                                Text(
                                    text = group.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = cs.surfaceContainer,
                                ) {
                                    Text(
                                        text = "خصم ${digits(group.weight)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (hasLegacyDetails) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(width = 1.dp, color = cs.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "تفاصيل محفوظة مسبقًا",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurfaceVariant,
                            )
                            existingMarks.forEach { m ->
                                val status = if (m.corrected) " (مصححة)" else ""
                                val countPart = if (m.occurrences > 1) " ×${digits(m.occurrences)}" else ""
                                val extra = listOfNotNull(
                                    m.subtype.takeIf { it.isNotBlank() },
                                    m.note.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                Text(
                                    text = "${m.category.label}$countPart$status" + if (extra.isNotBlank()) " — $extra" else "",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurface,
                                )
                            }
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "تكبير الكلمة وتعديل التفاصيل"
                            role = Role.Button
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = if (pal.dark) Color(0xFF1A2A24) else HalaqatiDesignColors.Soft,
                    border = BorderStroke(width = 1.dp, color = HalaqatiDesignColors.AntiqueGold),
                    onClick = { if (!busy) onOpenLens() },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomIn,
                            contentDescription = null,
                            tint = if (pal.dark) HalaqatiDesignColors.AntiqueGold else HalaqatiDesignColors.Ink,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "تكبير الكلمة / تعديل التفاصيل",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (pal.dark) Color(0xFFF5F1E6) else HalaqatiDesignColors.Ink,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "إزالة العلامة عن هذه الكلمة"
                            role = Role.Button
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = cs.errorContainer,
                    border = BorderStroke(width = 1.dp, color = cs.error),
                    onClick = { if (!busy) onRemoveAll() },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = cs.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "إزالة العلامة",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreStrip(session: MushafEngine.Session, tick: Int, c: Pair<Int, Int>, s: MushafScore?, pal: MushafPalette) {
    val over = remember(tick) { session.overLimitPages() }
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        shape = RoundedCornerShape(10.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (over.isNotEmpty()) cs.error else cs.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 3.dp)) {
            if (s == null) {
                Text("اختر المقرر أولاً ليظهر التقدير.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            } else {
                val (pillBg, pillFg) = when {
                    over.isNotEmpty() || s.label.contains("إعادة") -> cs.error to cs.onError
                    s.label.contains("ممتاز") -> cs.primary to cs.onPrimary
                    s.label.contains("جيد") -> cs.tertiary to cs.onTertiary
                    else -> cs.secondary to cs.onSecondary
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(shape = RoundedCornerShape(50), color = pillBg) {
                        Text(
                            s.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = pillFg,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        "${digits(s.safety)}٪",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        maxLines = 1,
                    )
                    Spacer(Modifier.weight(1f))
                    // the full rule is one tap away in the accessibility text; on screen only what changes the score
                    Text(
                        "${digits(c.first)} أخطاء · ${digits(c.second)} تلقين · ${digits((s.pages * 100).roundToInt() / 100.0)} ص",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (over.isNotEmpty()) {
                    Text(
                        "صفحة " + over.joinToString("، ") { "${digits(it.page)} (${digits(it.mistakes)} أخطاء، ${digits(it.prompts)} تلقين)" } + " فوق الحد: النتيجة إعادة",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = pal.chromeMistake,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/**
 * The mark identity, drawn (not an icon font): a mistake is a SOLID red badge with a cross, a prompt is a DASHED blue ring with the letter ت.
 * They repeat the underline each mark leaves on the page (solid ×, dashed ت), so colour is never the only cue.
 */
@Composable
internal fun MarkBadge(mistake: Boolean, color: Color, size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier.size(size).drawBehind {
            val w = this.size.minDimension
            if (mistake) {
                drawCircle(color)
            } else {
                drawCircle(color.copy(alpha = 0.14f))
                drawCircle(color, style = Stroke(width = w * 0.09f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 0.17f, w * 0.12f))))
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (mistake) {
            Box(Modifier.size(size * 0.46f).drawBehind {
                val t = this.size.minDimension * 0.2f
                drawLine(Color.White, Offset(0f, 0f), Offset(this.size.width, this.size.height), strokeWidth = t, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                drawLine(Color.White, Offset(this.size.width, 0f), Offset(0f, this.size.height), strokeWidth = t, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            })
        } else Text("ت", color = color, fontWeight = FontWeight.ExtraBold, fontSize = with(LocalDensity.current) { (size * 0.52f).toSp() })
    }
}

/** One page of the pager: loads its own data from the pack inside the app and draws it in the page frame. */
@Composable
private fun MushafPageSlot(
    p: Int, current: Boolean, pageW: androidx.compose.ui.unit.Dp, pageH: androidx.compose.ui.unit.Dp, pal: MushafPalette, tick: Int, tool: Tool,
    marksById: Map<String, MushafEngine.Mark>, preview: Set<String>, inRange: (Int, Int, Int) -> Boolean,
    onTapWord: (String, Int) -> Unit, onLongWord: ((String, Offset) -> Unit)?, onPreview: (Set<String>) -> Unit, onSpan: (List<String>, Int) -> Unit,
    kindMenuFor: Pair<String, Offset>?, onKind: (String, MarkKind, Int, MushafEngine.InkFocus?) -> Unit, onDismissKind: () -> Unit, onZoomChanged: (Boolean) -> Unit,
    tilawahById: Map<String, List<TilawahMark>> = emptyMap(),
    lensType: MarkType,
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
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(p) { mutableStateOf<PageState>(PageState.Loading) }
    LaunchedEffect(p, attempt) {
        state = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val data = com.mohammedsamir.halaqati.quran.dk.DkPack.data(context)
                PageState.Dk(DkPrepared(p, data, data.loadPage(p), com.mohammedsamir.halaqati.quran.dk.DkPack.idsOf(context, p))) as PageState
            }
        }.getOrElse { PageState.Error(it.message ?: "تعذر تحميل الصفحة") }
    }
    MushafPage(
        state, p, pageW, pageH, pal, tick, tool, marksById, preview, inRange,
        onTapWord = { onTapWord(it, p) }, onLongWord = onLongWord, onPreview = onPreview, onSpan = { onSpan(it, p) },
        kindMenuFor = if (current) kindMenuFor else null, onKind = { id, k, focus -> onKind(id, k, p, focus) }, onDismissKind = onDismissKind,
        onRetry = { attempt++ }, lensType = lensType, isCurrent = current, onZoomChanged = onZoomChanged, tilawahById = tilawahById,
        dockBottomInsetPx = dockBottomInsetPx,
        onEmptyTap = onEmptyTap,
        expandLinePitch = expandLinePitch,
        tilawahMode = tilawahMode,
        tilawahGroup = tilawahGroup,
        tilawahBusy = tilawahBusy,
        tilawahError = tilawahError,
        onTilawahApply = onTilawahApply,
        onTilawahCorrect = onTilawahCorrect,
        onTilawahRemove = onTilawahRemove,
    )
}

@Composable
private fun MushafPage(
    state: PageState, page: Int, pageW: androidx.compose.ui.unit.Dp, pageH: androidx.compose.ui.unit.Dp, pal: MushafPalette, tick: Int, tool: Tool,
    marksById: Map<String, MushafEngine.Mark>, preview: Set<String>, inRange: (Int, Int, Int) -> Boolean,
    onTapWord: (String) -> Unit, onLongWord: ((String, Offset) -> Unit)?, onPreview: (Set<String>) -> Unit, onSpan: (List<String>) -> Unit,
    kindMenuFor: Pair<String, Offset>?, onKind: (String, MarkKind, MushafEngine.InkFocus?) -> Unit, onDismissKind: () -> Unit, onRetry: () -> Unit,
    isCurrent: Boolean = true, onZoomChanged: (Boolean) -> Unit = {},
    tilawahById: Map<String, List<TilawahMark>> = emptyMap(),
    lensType: MarkType,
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
    Box(
        Modifier.width(pageW).height(pageH).background(pal.pageBg, RoundedCornerShape(6.dp))
            .border(1.dp, pal.frame, RoundedCornerShape(6.dp)).padding(1.dp)
            .border(1.dp, HalaqatiDesignColors.AntiqueGold, RoundedCornerShape(5.dp)).padding(1.dp),
    ) {
        when (state) {
            is PageState.Loading -> Text("جارٍ تحميل صفحة ${digits(page)}…", color = pal.pageInk, modifier = Modifier.align(Alignment.Center).semantics { role = Role.Image })
            is PageState.Error -> Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تعذّر عرض صفحة ${digits(page)}.", color = pal.pageInk, fontWeight = FontWeight.Bold)
                Text(state.message + " يمكنك متابعة التسميع بالعدّادات اليدوية دون المصحف.", color = pal.pageInk, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
            }
            is PageState.Dk -> DkReadyPage(
                state.page, page, pal, tick, tool, marksById, preview, inRange,
                onTapWord, onLongWord, onPreview, onSpan, kindMenuFor, onKind, onDismissKind,
                isCurrent, onZoomChanged, tilawahById, lensType, dockBottomInsetPx,
                onEmptyTap = onEmptyTap,
                expandLinePitch = expandLinePitch,
                tilawahMode = tilawahMode,
                tilawahGroup = tilawahGroup,
                tilawahBusy = tilawahBusy,
                tilawahError = tilawahError,
                onTilawahApply = onTilawahApply,
                onTilawahCorrect = onTilawahCorrect,
                onTilawahRemove = onTilawahRemove,
            )
        }
    }
}
