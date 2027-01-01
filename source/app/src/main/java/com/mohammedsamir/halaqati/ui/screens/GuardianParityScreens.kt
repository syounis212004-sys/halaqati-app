@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mohammedsamir.halaqati.ui.components.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.ui.components.*
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun GuardianCompetitionNativeScreen(profile: Profile, pending: Int, onRefresh: () -> Unit, initialStudentId: String? = null) {
    GuardianCompetitionContent(
        pending = pending,
        onRefresh = onRefresh,
        fetchChildren = { force ->
            val online = AppGraph.repo.online()
            AppGraph.repo.guardianChildren(forceRefresh = online || force, requireFresh = online).filter { it.status == "active" }
        },
        loadBoard = { id, track, boardScope, from, to -> AppGraph.repo.guardianCompetition(id, track, boardScope, from, to) },
        initialStudentId = initialStudentId,
        isStudent = profile.role == com.mohammedsamir.halaqati.model.UserRole.STUDENT,
    )
}

@Composable
internal fun GuardianCompetitionContent(
    pending: Int = 0,
    onRefresh: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    fetchChildren: suspend (Boolean) -> List<Student>,
    loadBoard: suspend (String, String, String, String, String) -> JSONArray,
    initialStudentId: String? = null,
    isStudent: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var students by remember { mutableStateOf<List<Student>>(emptyList()) }
    var selectedId by remember(initialStudentId) { mutableStateOf("") }
    var track by remember { mutableStateOf("hifz") }
    var boardScope by remember { mutableStateOf("halaqa") }
    var period by remember { mutableStateOf("month") }
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var board by remember { mutableStateOf(JSONArray()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var filtersExpanded by remember { mutableStateOf(false) }
    val reducedMotion = LocalReducedMotion.current
    val currentMonth = YearMonth.now()
    val canAdvanceMonth = selectedMonth.isBefore(currentMonth)

    fun range(): Pair<String,String> {
        val now = LocalDate.now()
        return when (period) {
            "week" -> now.minusDays(6).toString() to now.toString()
            "year" -> now.withDayOfYear(1).toString() to now.toString()
            else -> {
                val start = selectedMonth.atDay(1)
                val end = minOf(selectedMonth.atEndOfMonth(), now)
                start.toString() to end.toString()
            }
        }
    }

    // RC17: children load once; filters only reload the board. Tathbit students compete in tathbit only.
    val selectedStudent = students.firstOrNull { it.id == selectedId }
    val tathbitChild = selectedStudent?.track == "tathbit"
    val effectiveTrack = if (tathbitChild) "tathbit" else track
    val scopeLabel = when (boardScope) {
        "category" -> "الفئة"
        "center" -> "المركز"
        else -> "الحلقة"
    }
    val periodLabel = when (period) {
        "week" -> "7 أيام"
        "year" -> "السنة"
        else -> "${guardianMonthName(selectedMonth.monthValue)} ${selectedMonth.year}"
    }
    val trackLabel = when (effectiveTrack) {
        "review" -> "المراجعة"
        "sard" -> "السرد"
        "tathbit" -> "التثبيت"
        else -> "الحفظ"
    }

    val boardRows = remember(board) { (0 until board.length()).mapNotNull { board.optJSONObject(it) } }
    val myRow = remember(boardRows, selectedId) {
        boardRows.firstOrNull { row ->
            row.optBoolean("is_my_child", row.optBoolean("is_current", false)) || row.optString("student_id") == selectedId
        }
    }
    val myRank = myRow?.let { row -> row.optInt("rank_no", row.optInt("rank", 0)).takeIf { it > 0 } }
    val myTotal = myRow?.optInt("total_students", 0) ?: 0
    val myPages = myRow?.let { row -> row.optDouble("pages", row.optDouble("total_pages", 0.0)).takeIf { !it.isNaN() } ?: 0.0 } ?: 0.0
    val myPoints = myRow?.let { row -> row.optDouble("points", 0.0).takeIf { !it.isNaN() } ?: 0.0 } ?: 0.0
    val boardHasActivity = remember(boardRows) {
        boardRows.any { row ->
            val p = row.optDouble("pages", row.optDouble("total_pages", 0.0)).takeIf { !it.isNaN() } ?: 0.0
            val pts = row.optDouble("points", 0.0).takeIf { !it.isNaN() } ?: 0.0
            p > 0.0 || pts > 0.0
        }
    }
    val myNoActivity = myPages <= 0.0 && myPoints <= 0.0
    val showEmptyTrackHint = !loading && !tathbitChild && myRow != null && myNoActivity

    suspend fun loadChildren(force: Boolean = false) {
        val loaded = withContext(Dispatchers.IO) { fetchChildren(force) }
        students = loaded
        if (selectedId.isBlank() || loaded.none { it.id == selectedId }) selectedId = loaded.firstOrNull { it.id == initialStudentId }?.id ?: loaded.firstOrNull()?.id.orEmpty()
        if (loaded.isEmpty()) { board = JSONArray(); loading = false }
    }

    suspend fun reload(force: Boolean = false) {
        if (force) {
            try { loadChildren(true) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                board = JSONArray(); students = emptyList(); selectedId = ""; loading = false; message = e.message
                return
            }
        }
        val id = selectedId
        if (id.isBlank()) { board = JSONArray(); loading = false; return }
        loading = board.length() == 0
        try {
            val (start,end) = range()
            val result = withContext(Dispatchers.IO) { loadBoard(id, effectiveTrack, boardScope, start, end) }
            if (id == selectedId) board = result
            message = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { board = JSONArray(); message = e.message ?: "تعذر تحميل المنافسة" }
        finally { loading = false }
    }

    LaunchedEffect(initialStudentId) { try { loadChildren() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { board = JSONArray(); students = emptyList(); selectedId = ""; message = e.message; loading = false } }
    LaunchedEffect(selectedId, effectiveTrack, boardScope, period, selectedMonth) { if (selectedId.isNotBlank()) reload() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("إحصائيات ومنافسة", onBack = onBack, onRefresh = { scope.launch { reload(true) }; onRefresh() }, pending = pending)
        LazyColumn(
            state = androidx.compose.foundation.lazy.rememberLazyListState(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                val filterContainerModifier = Modifier.fillMaxWidth().let { base ->
                    if (reducedMotion) base
                    else base.animateContentSize(animationSpec = spring<IntSize>(dampingRatio = 0.78f, stiffness = 420f))
                }
                Column(filterContainerModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Transparent,
                        shadowElevation = 2.dp,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.55f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .nourHeroFill(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HalaqatiGradientIconMedallion(
                                gradientColors = listOf(HalaqatiGradients.Gold.a, HalaqatiGradients.Gold.b),
                                iconVector = Icons.Default.EmojiEvents,
                                sizeDp = 40.dp,
                                iconSizeDp = 22.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val rankHeadline = when {
                                    loading -> "جارٍ تحميل الترتيب…"
                                    !boardHasActivity || myNoActivity -> "لا يوجد نشاط مسجّل في هذه الفترة"
                                    myRank != null && myTotal > 0 -> "الترتيب $myRank من $myTotal"
                                    myRank != null -> "الترتيب #$myRank"
                                    else -> if (isStudent) "ترتيبي ومنافستي" else "منافسة أبنائي"
                                }
                                Text(
                                    text = rankHeadline,
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val filterSummary = buildString {
                                    selectedStudent?.fullName?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }?.let {
                                        append(it)
                                        append(" · ")
                                    }
                                    append("$scopeLabel · $periodLabel · $trackLabel")
                                }
                                Text(
                                    text = filterSummary,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HalaqatiDesignColors.GoldSoft,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                onClick = { filtersExpanded = !filtersExpanded },
                                shape = RoundedCornerShape(999.dp),
                                color = if (filtersExpanded) HalaqatiDesignColors.GoldCtaBg else Color.White.copy(alpha = 0.18f),
                                contentColor = if (filtersExpanded) HalaqatiDesignColors.GoldCtaInk else Color.White,
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.65f)),
                                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (filtersExpanded) Icons.Default.ExpandLess else Icons.Default.Tune,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "تصفية",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    if (tathbitChild) {
                        StatusPill("مسار التثبيت", "success")
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("hifz" to "الحفظ", "review" to "المراجعة", "sard" to "السرد").forEach { (v, l) ->
                                ProFilterChip(
                                    selected = track == v,
                                    onClick = { track = v },
                                    label = l,
                                    modifier = Modifier.weight(1f),
                                    showCheckIcon = false,
                                )
                            }
                        }
                    }

                    if (period == "month") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { selectedMonth = selectedMonth.minusMonths(1) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = "الشهر السابق",
                                        tint = HalaqatiDesignColors.Hero,
                                    )
                                }
                                Text(
                                    text = "${guardianMonthName(selectedMonth.monthValue)} ${selectedMonth.year}",
                                    modifier = Modifier.weight(1f),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = { if (canAdvanceMonth) selectedMonth = selectedMonth.plusMonths(1) },
                                    enabled = canAdvanceMonth,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ChevronLeft,
                                        contentDescription = "الشهر التالي",
                                        tint = if (canAdvanceMonth) HalaqatiDesignColors.Hero else MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (filtersExpanded) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (students.size > 1) {
                                    Text("الطالب", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    SingleChoiceDropdown(
                                        value = selectedId,
                                        options = students.map { it.id to it.fullName },
                                        onValueChange = { if (selectedId != it) { board = JSONArray(); selectedId = it } },
                                        label = "الطالب",
                                        emptyLabel = "لا يوجد طالب مرتبط",
                                    )
                                }
                                Text("نطاق المنافسة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("halaqa" to "الحلقة", "category" to "الفئة", "center" to "المركز").forEach { (v, l) ->
                                        ProFilterChip(boardScope == v, { boardScope = v }, l, Modifier.weight(1f), showCheckIcon = false)
                                    }
                                }
                                Text("الفترة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("week" to "7 أيام", "month" to "الشهر", "year" to "السنة").forEach { (v, l) ->
                                        ProFilterChip(period == v, { period = v }, l, Modifier.weight(1f), showCheckIcon = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (showEmptyTrackHint) {
                item {
                    val alternateTracks = listOf("sard" to "السرد", "review" to "المراجعة", "hifz" to "الحفظ").filter { it.first != track }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.45f)),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "لا يوجد نشاط مسجّل في $trackLabel خلال هذه الفترة — جرّب مسارًا آخر:",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                alternateTracks.forEach { (altKey, altLabel) ->
                                    OutlinedButton(
                                        onClick = { track = altKey },
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        shape = RoundedCornerShape(999.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = altLabel,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            message?.let { item { StateNotice(it, "error") } }
            if (loading) item { LoadingSkeleton(rows = 4) }
            if (!loading && boardRows.isEmpty()) item { EmptyState("لا توجد نتائج منافسة لهذه الفترة") }
            itemsIndexed(boardRows) { index, row ->
                val rank = row.optInt("rank_no", row.optInt("rank", index + 1)).takeIf { it > 0 } ?: (index + 1)
                val totalStudents = row.optInt("total_students", 0)
                val name = row.optString("full_name").ifBlank { row.optString("student_name") }.ifBlank { "طالب" }
                val pages = row.optDouble("pages", row.optDouble("total_pages", 0.0)).takeIf { !it.isNaN() } ?: 0.0
                val points = row.optDouble("points", -1.0).takeIf { !it.isNaN() } ?: -1.0
                val safety = row.optDouble("safety", row.optDouble("avg_safety", -1.0)).takeIf { !it.isNaN() } ?: -1.0
                val mine = row.optBoolean("is_my_child", row.optBoolean("is_current", false)) || row.optString("student_id") == selectedId
                val metricsLine = buildString {
                    append("${plainGuardianNumber(pages)} صفحة")
                    if (points >= 0.0) append(" · ${plainGuardianNumber(points)} نقطة")
                    if (safety >= 0.0) append(" · جودة ${plainGuardianNumber(safety)}%")
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = if (mine) {
                        BorderStroke(1.5.dp, HalaqatiDesignColors.AntiqueGold)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    tonalElevation = if (mine) 2.dp else 0.dp,
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = MaterialTheme.shapes.extraLarge,
                            color = when {
                                mine -> HalaqatiDesignColors.Hero
                                rank in 1..3 -> HalaqatiDesignColors.GoldCtaBg
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = if (mine || rank in 1..3) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
                        ) {
                            Text(
                                text = rank.toString(),
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                color = when {
                                    mine -> Color.White
                                    rank in 1..3 -> HalaqatiDesignColors.GoldCtaInk
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = name,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (totalStudents > 0 && (pages > 0.0 || points > 0.0)) {
                                Text(
                                    text = "الترتيب $rank من $totalStudents",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = metricsLine,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (mine) StatusPill(if (isStudent) "أنا" else "ابني", "success")
                    }
                }
            }
        }
    }
}

@Composable
fun GuardianAchievementsNativeScreen(profile: Profile, pending: Int, onRefresh: () -> Unit, initialStudentId: String? = null) {
    GuardianAchievementsContent(
        pending = pending,
        onRefresh = onRefresh,
        loadChildren = { force ->
            val online = AppGraph.repo.online()
            AppGraph.repo.guardianChildren(forceRefresh = online || force, requireFresh = online).filter { it.status == "active" }
        },
        loadAchievements = { id, from, to ->
            AppGraph.repo.guardianDashboard(id, from, to) to AppGraph.repo.studentAchievementBadges(id)
        },
        initialStudentId = initialStudentId,
    )
}

/** Shared production screen, with data acquisition supplied by the authenticated or local caller. */
@Composable
internal fun GuardianAchievementsContent(
    pending: Int = 0,
    onRefresh: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    loadChildren: suspend (Boolean) -> List<Student>,
    loadAchievements: suspend (String, String, String) -> Pair<JSONObject, JSONArray>,
    initialStudentId: String? = null,
) {
    val scope = rememberCoroutineScope()
    var students by remember { mutableStateOf<List<Student>>(emptyList()) }
    var selectedId by remember(initialStudentId) { mutableStateOf("") }
    var dashboard by remember { mutableStateOf(JSONObject()) }
    var badges by remember { mutableStateOf(JSONArray()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    // RC52: explicit period — by month (‹ ›) or by last N days — so the numbers always say what they cover.
    var periodMode by remember { mutableIntStateOf(0) }
    var monthOffset by remember { mutableIntStateOf(0) }
    var daysIdx by remember { mutableIntStateOf(1) }
    val dayOptions = listOf(7, 30, 90)
    val periodMonth = YearMonth.now().minusMonths(monthOffset.toLong())
    val periodFrom: LocalDate = if (periodMode == 0) periodMonth.atDay(1) else LocalDate.now().minusDays(dayOptions[daysIdx] - 1L)
    val periodTo: LocalDate = if (periodMode == 0) minOf(periodMonth.atEndOfMonth(), LocalDate.now()) else LocalDate.now()
    val periodTitle = if (periodMode == 0) "إنجاز شهر ${guardianMonthName(periodMonth.monthValue)} ${periodMonth.year}" else "إنجاز آخر ${dayOptions[daysIdx]} ${if (dayOptions[daysIdx] == 7) "أيام" else "يومًا"}"

    suspend fun reload(force: Boolean = false) {
        loading = true
        try {
            val list = withContext(Dispatchers.IO) { loadChildren(force) }
            students = list
            if (selectedId.isBlank() || list.none { it.id == selectedId }) selectedId = list.firstOrNull { it.id == initialStudentId }?.id ?: list.firstOrNull()?.id.orEmpty()
            val id = selectedId.ifBlank { list.firstOrNull()?.id.orEmpty() }
            if (id.isNotBlank()) {
                val loaded = withContext(Dispatchers.IO) {
                    loadAchievements(id, periodFrom.toString(), periodTo.toString())
                }
                if (id == selectedId) { dashboard = loaded.first; badges = loaded.second }
            } else {
                dashboard = JSONObject()
                badges = JSONArray()
            }
            message = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { dashboard = JSONObject(); badges = JSONArray(); message = e.message ?: "تعذر تحميل الإنجازات" }
        finally { loading = false }
    }
    LaunchedEffect(initialStudentId, selectedId, periodMode, monthOffset, daysIdx) { reload() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("الإنجازات", onBack = onBack, onRefresh = { scope.launch { reload(true) }; onRefresh() }, pending = pending)
        LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GoldenFeatureHero(
                    title = "إنجازات الطالب",
                    subtitle = "إنجاز الابن في مساره، مع الحضور والجودة.",
                    badge = "الإنجازات",
                    art = com.mohammedsamir.halaqati.ui.components.HalaqatiAnimation.Trophy,
                )
            }
            item {
                SingleChoiceDropdown(selectedId, students.map { it.id to it.fullName }, { if (selectedId != it) { dashboard = JSONObject(); badges = JSONArray(); selectedId = it } }, "الطالب", "لا يوجد طالب مرتبط")
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.mohammedsamir.halaqati.ui.components.SegmentedTabs(listOf("حسب الشهر", "حسب الأيام"), periodMode, { periodMode = it })
                    if (periodMode == 0) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { if (monthOffset < 11) monthOffset++ }, modifier = Modifier.size(48.dp), enabled = monthOffset < 11) { Icon(Icons.Default.ChevronRight, "الشهر السابق") }
                            Text("${guardianMonthName(periodMonth.monthValue)} ${periodMonth.year}", Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            IconButton(onClick = { if (monthOffset > 0) monthOffset-- }, modifier = Modifier.size(48.dp), enabled = monthOffset > 0) { Icon(Icons.Default.ChevronLeft, "الشهر التالي") }
                        }
                    } else {
                        com.mohammedsamir.halaqati.ui.components.SegmentedTabs(listOf("7 أيام", "30 يومًا", "90 يومًا"), daysIdx, { daysIdx = it })
                    }
                    Text(periodTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
            message?.let { item { StateNotice(it, "error") } }
            if (loading) item { LoadingSkeleton(rows = 4) }
            if (!loading && selectedId.isNotBlank()) {
                val ranks = dashboard.optJSONObject("ranks") ?: JSONObject()
                val attendance = dashboard.optJSONObject("attendance") ?: JSONObject()
                val hifz = ranks.optJSONObject("hifz") ?: JSONObject()
                val review = ranks.optJSONObject("review") ?: JSONObject()
                val sard = ranks.optJSONObject("sard") ?: JSONObject()
                val present = attendance.optInt("present", 0)
                val absent = attendance.optInt("absent", 0)
                val excused = attendance.optInt("excused", 0)
                val late = attendance.optInt("late", 0)
                // RC17: a tathbit child sees tathbit only — never hifz/review/sard as separate tracks.
                val tathbitChild = students.firstOrNull { it.id == selectedId }?.track == "tathbit"
                val tathbitPages = (ranks.optJSONObject("tathbit")?.optDouble("pages", -1.0)?.takeIf { it >= 0 })
                    ?: (hifz.optDouble("pages",0.0) + review.optDouble("pages",0.0) + sard.optDouble("pages",0.0))
                if (tathbitChild) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GuardianAchievementMetric("التثبيت", "${plainGuardianNumber(tathbitPages)} ص", Icons.Default.MenuBook, Modifier.weight(1f))
                    }
                } else item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GuardianAchievementMetric("الحفظ", "${plainGuardianNumber(hifz.optDouble("pages",0.0))} ص", Icons.Default.MenuBook, Modifier.weight(1f))
                        GuardianAchievementMetric("المراجعة", "${plainGuardianNumber(review.optDouble("pages",0.0))} ص", Icons.Default.Replay, Modifier.weight(1f))
                        GuardianAchievementMetric("السرد", "${plainGuardianNumber(sard.optDouble("pages",0.0))} ص", Icons.Default.AutoStories, Modifier.weight(1f))
                    }
                }
                item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("الحضور", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GuardianSmallMetric("حاضر", present, Modifier.weight(1f))
                                GuardianSmallMetric("غياب", absent, Modifier.weight(1f))
                                GuardianSmallMetric("بعذر", excused, Modifier.weight(1f))
                                GuardianSmallMetric("تأخر", late, Modifier.weight(1f))
                            }
                        }
                    }
                }
                item {
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("شارات الإنجاز الموثقة", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text("تُمنح تلقائيًا من بيانات التسميع والحضور والخطة، مع حفظ سبب وتاريخ كل شارة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val badgeRows = (0 until badges.length()).mapNotNull { badges.optJSONObject(it) }.take(12)
                            if (badgeRows.isEmpty()) {
                                Text("لا توجد شارة مستحقة بعد. ستظهر تلقائيًا عند تحقق شروطها.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                badgeRows.forEach { badge ->
                                    Surface(
                                        Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f),
                                    ) {
                                        Row(Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Spacer(Modifier.width(9.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(badge.optString("title", "إنجاز"), fontWeight = FontWeight.Bold)
                                                Text(badge.optString("description"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text(badge.optString("period_month").take(7).replace('-', '/'), style = MaterialTheme.typography.labelSmall)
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

@Composable
private fun GuardianAchievementMetric(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    ElevatedCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp)) }
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun GuardianSmallMetric(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value.toString(), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
internal fun SingleChoiceDropdown(value: String, options: List<Pair<String,String>>, onValueChange: (String)->Unit, label: String, emptyLabel: String = label) {
    HalaqatiLazySelectField(
        label = label,
        selectedKey = value,
        options = options,
        onSelected = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        searchable = options.size > 12,
        emptyLabel = emptyLabel,
    )
}

private fun plainGuardianNumber(value: Double): String {
    val rounded = kotlin.math.round(value * 100.0) / 100.0
    return if (kotlin.math.abs(rounded - rounded.toInt()) < 0.000001) rounded.toInt().toString() else rounded.toString().trimEnd('0').trimEnd('.')
}

private fun guardianMonthName(m: Int): String = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر").getOrElse(m - 1) { "" }
