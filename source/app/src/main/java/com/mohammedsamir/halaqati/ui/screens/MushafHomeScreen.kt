package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.MushafMarkJson
import com.mohammedsamir.halaqati.quran.MushafOfflinePlan
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarkJson
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID

private data class StudentErrorPageGroup(
    val page: Int,
    val surahName: String,
    val mistakes: Int,
    val prompts: Int,
    val tilawahCount: Int,
    val marks: List<MushafEngine.Mark>,
    val tilawahMarks: List<TilawahMark>,
    val details: Map<String, String>,
    val counts: Map<String, Int>,
)

private data class StudentErrorIndexState(
    val loading: Boolean = false,
    val error: String? = null,
    val totalMistakes: Int = 0,
    val totalPrompts: Int = 0,
    val totalTilawah: Int = 0,
    val allMarks: List<MushafEngine.Mark> = emptyList(),
    val allTilawahMarks: List<TilawahMark> = emptyList(),
    val details: Map<String, String> = emptyMap(),
    val counts: Map<String, Int> = emptyMap(),
    val pages: List<StudentErrorPageGroup> = emptyList(),
)

private fun parseStudentErrorIndex(rows: JSONArray): StudentErrorIndexState {
    val allMarks = mutableListOf<MushafEngine.Mark>()
    val allTilawah = mutableListOf<TilawahMark>()
    val detailLines = mutableMapOf<String, MutableList<String>>()
    val markCounts = mutableMapOf<String, Int>()
    var totalMistakes = 0
    var totalPrompts = 0
    var totalTilawah = 0

    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val date = row.optJSONObject("sessions")?.optString("session_date").orEmpty()
        val activity = when (row.optString("activity_type")) {
            "new_hifz" -> "حفظ"
            "sard" -> "سرد"
            "tathbit", "review_far" -> "تثبيت"
            "review_near" -> "مراجعة"
            "tilawah" -> "تلاوة"
            "test" -> "اختبار"
            else -> "تسميع"
        }
        val selection = row.optJSONObject("selection_data")
        val decodedMarks = MushafMarkJson.decode(selection?.optJSONObject("mushaf_marks_v1")).orEmpty()
        decodedMarks.forEach { mark ->
            allMarks.add(mark)
            markCounts[mark.id] = (markCounts[mark.id] ?: 0) + 1
            if (mark.type == MushafEngine.MarkType.Mistake) totalMistakes++ else totalPrompts++
            val kindLabel = if (mark.type == MushafEngine.MarkType.Mistake) "خطأ" else "تلقين"
            val prefix = if (date.isNotBlank()) "$date · " else ""
            detailLines.getOrPut(mark.id) { mutableListOf() }.add("$prefix$activity · $kindLabel · ${mark.labelAr()}")
        }
        val decodedTilawah = TilawahMarkJson.decode(selection?.optJSONObject("tilawah_assessment")?.optJSONArray("marks"))
        decodedTilawah.forEach { tm ->
            allTilawah.add(tm)
            totalTilawah += tm.occurrences
            val prefix = if (date.isNotBlank()) "$date · " else ""
            val state = if (tm.corrected) "تم التصحيح" else tm.category.label
            detailLines.getOrPut(tm.wordId) { mutableListOf() }.add("$prefix$activity · تلاوة · $state")
        }
    }

    val uniqueMarks = allMarks.distinctBy { it.id }
    val uniqueTilawah = allTilawah.distinctBy { it.markId }
    val pageNumbers = (uniqueMarks.map { it.page } + uniqueTilawah.map { it.page }).distinct().sorted()
    val pages = pageNumbers.map { pg ->
        val pMarks = uniqueMarks.filter { it.page == pg }
        val pTilawah = uniqueTilawah.filter { it.page == pg }
        val firstWord = (pMarks.firstOrNull()?.id ?: pTilawah.firstOrNull()?.wordId)
            ?.let { MushafEngine.parseWordId(it) }
        val surahName = firstWord?.let { QuranMetadata.surahName(it.first) }
            ?: "صفحة ${digits(pg)}"
        val pMistakes = allMarks.count { it.page == pg && it.type == MushafEngine.MarkType.Mistake }
        val pPrompts = allMarks.count { it.page == pg && it.type == MushafEngine.MarkType.Prompt }
        val pTilawahCount = allTilawah.filter { it.page == pg }.sumOf { it.occurrences }
        val pDetails = (pMarks.map { it.id } + pTilawah.map { it.wordId })
            .distinct()
            .associateWith { id ->
                val lines = detailLines[id].orEmpty()
                if (lines.isEmpty()) "" else "عدد مرات التسجيل: ${digits(lines.size)}\n" + lines.joinToString("\n")
            }
        val pCounts = (pMarks.map { it.id } + pTilawah.map { it.wordId })
            .distinct()
            .associateWith { id -> markCounts[id] ?: 1 }
        StudentErrorPageGroup(
            page = pg,
            surahName = surahName,
            mistakes = pMistakes,
            prompts = pPrompts,
            tilawahCount = pTilawahCount,
            marks = pMarks,
            tilawahMarks = pTilawah,
            details = pDetails,
            counts = pCounts,
        )
    }

    return StudentErrorIndexState(
        loading = false,
        error = null,
        totalMistakes = totalMistakes,
        totalPrompts = totalPrompts,
        totalTilawah = totalTilawah,
        allMarks = uniqueMarks,
        allTilawahMarks = uniqueTilawah,
        details = detailLines.mapValues { (_, lines) ->
            "عدد مرات التسجيل: ${digits(lines.size)}\n" + lines.joinToString("\n")
        },
        counts = markCounts,
        pages = pages,
    )
}

/** Reusable full-screen read-only dialog presenting the exact separated student ErrorIndex | Mushaf UI. */
@Composable
fun StudentMushafErrorsDialog(
    studentId: String,
    halaqaId: String,
    studentName: String? = null,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            MushafHomeScreen(
                initialTab = 0,
                studentMode = true,
                studentId = studentId,
                halaqaId = halaqaId,
                headerSubtitle = studentName?.trim()?.takeIf { it.isNotBlank() },
                onClose = onDismiss,
            )
        }
    }
}

/** The unified mushaf + Quran calculator screen (and student error index when [studentMode] is true). */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MushafHomeScreen(
    initialTab: Int = 0,
    studentMode: Boolean = false,
    studentId: String? = null,
    halaqaId: String? = null,
    headerSubtitle: String? = null,
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var last by remember { mutableIntStateOf(MushafReaderPrefs.lastPage(context)) }
    var openAt by remember { mutableStateOf<Int?>(null) }
    var openOverlayPage by remember { mutableStateOf<StudentErrorPageGroup?>(null) }
    var surahMenu by remember { mutableStateOf(false) }
    var surahQuery by remember { mutableStateOf("") }
    var activeTab by rememberSaveable(initialTab, studentMode) {
        mutableIntStateOf(if (studentMode) 0 else initialTab.coerceIn(0, 1))
    }
    var errorIndex by remember(studentMode, studentId, halaqaId) {
        mutableStateOf(StudentErrorIndexState(loading = studentMode))
    }

    LaunchedEffect(studentMode, studentId, halaqaId) {
        if (!studentMode) return@LaunchedEffect
        errorIndex = StudentErrorIndexState(loading = true)
        try {
            val loaded = withContext(Dispatchers.IO) {
                val repo = AppGraph.repo
                val owner = repo.currentUserId()
                val online = repo.online()
                val validHalaqaUuid = halaqaId?.takeIf { it.isNotBlank() }
                    ?.let { raw -> runCatching { UUID.fromString(raw).toString() }.getOrNull() }
                val resolvedId = if (validHalaqaUuid != null && !studentId.isNullOrBlank()) {
                    studentId
                } else {
                    val children = runCatching {
                        repo.guardianChildren(forceRefresh = online, requireFresh = false)
                    }.getOrDefault(emptyList())
                    studentId?.takeIf { it.isNotBlank() }
                        ?.takeIf { id -> children.any { it.id == id } }
                        ?: children.firstOrNull()?.id
                }
                if (resolvedId.isNullOrBlank()) {
                    return@withContext StudentErrorIndexState(loading = false)
                }
                val validUuid = runCatching { UUID.fromString(resolvedId).toString() }.getOrNull()
                    ?: return@withContext StudentErrorIndexState(loading = false)
                val cacheKey = if (validHalaqaUuid != null) {
                    "mushaf:student_errors:$validUuid:$validHalaqaUuid"
                } else {
                    "mushaf:student_errors:$validUuid"
                }
                val rows = if (online) {
                    val halaqaFilter = if (validHalaqaUuid != null) "&sessions.halaqa_id=eq.$validHalaqaUuid" else ""
                    val query = "select=id,student_id,activity_type,start_page,end_page,mistakes,prompts,created_at,selection_data,sessions!inner(session_date,halaqa_id,status)" +
                        "&student_id=eq.$validUuid$halaqaFilter&sessions.status=in.(open,closed)&pages_count=gt.0" +
                        "&order=sessions(session_date).desc,created_at.desc,id.desc&limit=100"
                    runCatching {
                        repo.api.select("recitation_entries", query).also { fetched ->
                            if (owner != null) repo.cache.put(owner, cacheKey, fetched.toString())
                        }
                    }.getOrElse {
                        owner?.let { o -> repo.cache.get(o, cacheKey, null) }
                            ?.let { cached -> runCatching { JSONArray(cached) }.getOrNull() }
                            ?: throw it
                    }
                } else {
                    owner?.let { o -> repo.cache.get(o, cacheKey, null) }
                        ?.let { cached -> runCatching { JSONArray(cached) }.getOrNull() }
                        ?: JSONArray()
                }
                parseStudentErrorIndex(rows)
            }
            errorIndex = loaded
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            errorIndex = StudentErrorIndexState(
                loading = false,
                error = "تعذّر تحميل فهرس الأخطاء حاليًا",
            )
        }
    }

    val allSurahs = remember {
        (1..114).map { s -> Triple(s, QuranMetadata.surahName(s), QuranMetadata.pageFor(s, 1)) }
    }
    val filteredSurahs = remember(surahQuery, allSurahs) {
        val q = surahQuery.trim()
        if (q.isEmpty()) allSurahs
        else allSurahs.filter { (num, name, _) ->
            name.contains(q) || num.toString().contains(q) || digits(num).contains(q)
        }
    }

    val headerTitle = when {
        studentMode && activeTab == 0 -> "فهرس أخطائي"
        studentMode -> "المصحف الشريف"
        activeTab == 1 -> "حاسبة القرآن"
        else -> "المصحف الشريف"
    }
    val tabs = if (studentMode) {
        listOf(
            Triple(0, "فهرس أخطائي", Icons.Default.ErrorOutline),
            Triple(1, "المصحف", Icons.Default.MenuBook),
        )
    } else {
        listOf(
            Triple(0, "المصحف الشريف", Icons.Default.MenuBook),
            Triple(1, "حاسبة القرآن", Icons.Default.Calculate),
        )
    }

    Column(Modifier.fillMaxSize()) {
        HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Session) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (studentMode) 56.dp else 64.dp)
                    .padding(horizontal = 16.dp, vertical = if (studentMode) 6.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = HalaqatiDesignColors.Hero,
                    border = BorderStroke(1.5.dp, HalaqatiDesignColors.AntiqueGold),
                    modifier = Modifier.size(if (studentMode) 38.dp else 44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.hq_quran_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(if (studentMode) 22.dp else 28.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (studentMode) 2.dp else 4.dp),
                ) {
                    Text(
                        text = headerTitle,
                        style = if (studentMode) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!headerSubtitle.isNullOrBlank()) {
                        Text(
                            text = headerSubtitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = HalaqatiDesignColors.GoldSoft,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = cs.tertiaryContainer,
                        contentColor = cs.onTertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = 8.dp,
                                vertical = if (studentMode) 2.dp else 4.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.OfflinePin,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "متاح بدون إنترنت",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "إغلاق",
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        Surface(
            color = cs.surfaceContainerLow,
            border = cardHairline(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tabs.forEach { (idx, label, icon) ->
                    val isSelected = activeTab == idx
                    Surface(
                        onClick = { activeTab = idx },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) cs.primary else Color.Transparent,
                        contentColor = if (isSelected) Color.White else cs.onSurfaceVariant,
                        border = if (isSelected) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        val scrollBottomPadding = if (onClose != null) 24.dp else 104.dp
        if (!studentMode && activeTab == 1) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(bottom = scrollBottomPadding),
            ) {
                QuranCalculatorScreen(showTopBar = false)
            }
        } else if (studentMode && activeTab == 0) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = scrollBottomPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StudentErrorIndexCard(
                    state = errorIndex,
                    onOpenPage = { group -> openOverlayPage = group },
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = scrollBottomPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
            // Emerald-crowned Hero card matching the approved "جلسة الطالب" identity.
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surface,
                border = cardHairline(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .nourHeroFill(cs.primary)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.hq_quran_gold),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(24.dp),
                            )
                            Text(
                                text = "تابع القراءة",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                            )
                        }
                        Image(
                            painter = painterResource(id = R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(10.dp),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "آخر موضع توقفت عنده",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = cs.tertiaryContainer,
                                    contentColor = cs.onTertiaryContainer,
                                ) {
                                    Text(
                                        text = "صفحة ${digits(last)}",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = { openAt = last },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.MenuBook,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "متابعة القراءة",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedButton(
                            onClick = { openAt = 1 },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = "من أول المصحف",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // Juz 1..30 grid card.
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surface,
                border = cardHairline(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.hq_tile_book),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "الانتقال إلى جزء",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.tertiaryContainer,
                            contentColor = cs.onTertiaryContainer,
                        ) {
                            Text(
                                text = "${digits(30)} جزءًا",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (j in 1..30) {
                            Surface(
                                onClick = { openAt = MushafOfflinePlan.juzPages(j).first },
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainerLow,
                                contentColor = cs.onSurface,
                                modifier = Modifier
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = "الجزء $j" },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = digits(j),
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Surah searchable picker card.
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surface,
                border = cardHairline(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.hq_tile_check),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "الانتقال إلى سورة",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.tertiaryContainer,
                            contentColor = cs.onTertiaryContainer,
                        ) {
                            Text(
                                text = "${digits(114)} سورة",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            surahQuery = ""
                            surahMenu = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "اختر السورة أو ابحث عنها",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
    }

    if (surahMenu) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { surahMenu = false },
            sheetState = sheetState,
            containerColor = cs.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.hq_quran_gold),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = "اختر السورة",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${digits(filteredSurahs.size)} سورة",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = cs.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = surahQuery,
                    onValueChange = { surahQuery = it },
                    placeholder = { Text("ابحث باسم السورة أو رقمها") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (surahQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { surahQuery = "" },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "مسح البحث")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filteredSurahs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "لا توجد سورة مطابقة للبحث",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filteredSurahs, key = { it.first }) { (number, name, page) ->
                            Surface(
                                onClick = {
                                    surahMenu = false
                                    surahQuery = ""
                                    openAt = page
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = cs.tertiaryContainer,
                                        contentColor = cs.onTertiaryContainer,
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = digits(number),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "ص ${digits(page)}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    openAt?.let { page ->
        MushafReaderDialog(
            startPage = page,
            onDismiss = {
                openAt = null
                last = MushafReaderPrefs.lastPage(context)
            },
        )
    }

    openOverlayPage?.let { group ->
        MushafReaderDialog(
            startPage = group.page,
            onDismiss = { openOverlayPage = null },
            overlayMarks = errorIndex.allMarks,
            overlayTilawahMarks = errorIndex.allTilawahMarks.takeIf { it.isNotEmpty() },
            overlayDetails = errorIndex.details,
            overlayCounts = errorIndex.counts,
            overlayHeader = {
                Surface(
                    color = cs.surfaceContainerLow,
                    border = cardHairline(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "سورة ${group.surahName} · ص ${digits(group.page)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "عرض للقراءة فقط",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun StudentErrorIndexCard(
    state: StudentErrorIndexState,
    onOpenPage: (StudentErrorPageGroup) -> Unit,
) {
    val cs = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surface,
        border = cardHairline(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = HalaqatiDesignColors.Hero,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                    modifier = Modifier.size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.hq_quran_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = "فهرس أخطائي",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ErrorSummaryPill(
                    label = "أخطاء",
                    count = state.totalMistakes,
                    fg = cs.onErrorContainer,
                    bg = cs.errorContainer,
                    modifier = Modifier.weight(1f),
                )
                ErrorSummaryPill(
                    label = "تلقين",
                    count = state.totalPrompts,
                    fg = cs.onSecondaryContainer,
                    bg = cs.secondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                ErrorSummaryPill(
                    label = "تلاوة",
                    count = state.totalTilawah,
                    fg = cs.onTertiaryContainer,
                    bg = cs.tertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }

            when {
                state.loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    }
                }
                state.error != null -> {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                state.pages.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "لا توجد أخطاء مسجّلة حتى الآن",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.pages.forEach { group ->
                            Surface(
                                onClick = { onOpenPage(group) },
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = cs.tertiaryContainer,
                                        contentColor = cs.onTertiaryContainer,
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = digits(group.page),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "سورة ${group.surahName}",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = buildString {
                                                val parts = mutableListOf<String>()
                                                if (group.mistakes > 0) parts.add("أخطاء ${digits(group.mistakes)}")
                                                if (group.prompts > 0) parts.add("تلقين ${digits(group.prompts)}")
                                                if (group.tilawahCount > 0) parts.add("تلاوة ${digits(group.tilawahCount)}")
                                                append(parts.joinToString(" · "))
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "عرض الصفحة",
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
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
private fun ErrorSummaryPill(
    label: String,
    count: Int,
    fg: Color,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        contentColor = fg,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = digits(count),
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
