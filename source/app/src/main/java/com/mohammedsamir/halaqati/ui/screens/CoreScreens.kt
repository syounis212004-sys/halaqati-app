@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import com.mohammedsamir.halaqati.ui.theme.motionEnter
import com.mohammedsamir.halaqati.ui.theme.motionExit
import com.mohammedsamir.halaqati.ui.scope.*
import com.mohammedsamir.halaqati.ui.components.HalaqaScopeBar
import com.mohammedsamir.halaqati.ui.components.WorkKindToggle
import com.mohammedsamir.halaqati.ui.components.rememberWorkKind
import com.mohammedsamir.halaqati.ui.components.MonthSectionHeader
import com.mohammedsamir.halaqati.ui.components.HalaqaOverviewCard
import com.mohammedsamir.halaqati.ui.components.PlanHistoryLine
import com.mohammedsamir.halaqati.plans.PlanHistoryRules
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import com.mohammedsamir.halaqati.ui.components.items
import com.mohammedsamir.halaqati.ui.components.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mohammedsamir.halaqati.ui.components.CollapsingFab
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.PlanSnapshot
import com.mohammedsamir.halaqati.data.PlanMonthlyLastKnown
import com.mohammedsamir.halaqati.data.SafetyScoring
import com.mohammedsamir.halaqati.data.StudentGuardianRules
import com.mohammedsamir.halaqati.data.StudentEnrollmentRules
import com.mohammedsamir.halaqati.data.OfflineQueue
import com.mohammedsamir.halaqati.model.*
import com.mohammedsamir.halaqati.quran.QuranCore
import com.mohammedsamir.halaqati.quran.QuranLocation
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.quran.TilawahCategory
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.quran.TilawahMarks
import com.mohammedsamir.halaqati.quran.TilawahMarkJson
import com.mohammedsamir.halaqati.quran.TilawahDraftJson
import kotlinx.coroutines.sync.withLock
import com.mohammedsamir.halaqati.quran.QuranRangeRequest
import com.mohammedsamir.halaqati.quran.QuranRangeResult
import com.mohammedsamir.halaqati.quran.QuranSelection
import com.mohammedsamir.halaqati.quran.QuranTraversalDirection
import com.mohammedsamir.halaqati.quran.RecitationParityRules
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.plans.SmartPlanUiRules
import com.mohammedsamir.halaqati.plans.SmartPlanHealthRules
import com.mohammedsamir.halaqati.plans.SmartPlanActivityRules
import com.mohammedsamir.halaqati.ui.components.*
import com.mohammedsamir.halaqati.ui.sessions.SessionWorkflowRules
import com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules
import com.mohammedsamir.halaqati.ui.sessions.SessionScheduleRules
import com.mohammedsamir.halaqati.ui.sessions.SessionDisplayRules
import com.mohammedsamir.halaqati.ui.sessions.SessionStudentPremiumHeader
import com.mohammedsamir.halaqati.ui.sessions.SmartPlanPremiumBanner
import com.mohammedsamir.halaqati.ui.sessions.StructuredQuranRangeBlock
import com.mohammedsamir.halaqati.ui.sessions.LastRecitationSummaryStrip
import com.mohammedsamir.halaqati.ui.sessions.SessionReciteActionButton
import com.mohammedsamir.halaqati.ui.sessions.StudentSessionQuickActionBar
import com.mohammedsamir.halaqati.exams.ExamRules
import com.mohammedsamir.halaqati.ui.components.GazaTime
import com.mohammedsamir.halaqati.ui.components.HalaqatiDecoratedActionRow
import com.mohammedsamir.halaqati.ui.components.HalaqatiDecoratedSheetHeader
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.statusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import com.mohammedsamir.halaqati.data.hifzSpanEntryOf

@Composable
private fun CompactFilterSelect(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    HalaqatiLazySelectField(
        label = label,
        selectedKey = value,
        options = options,
        onSelected = onSelected,
        modifier = modifier.fillMaxWidth(),
        searchable = options.size > 12,
    )
}

@Composable
fun StudentsScreen(
    pending: Int,
    onRefresh: () -> Unit,
    initialStudentId: String? = null,
    onInitialStudentConsumed: () -> Unit = {},
    openStudentProfile: (String) -> Unit = {},
    role: String = "",
    openScopedStudentProfile: ((String, String?) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<Student>>(emptyList()) }
    var halaqas by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var categories by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var snapshotsByStudent by remember { mutableStateOf<Map<String, PlanSnapshot>>(emptyMap()) }
    var monthStatsByStudent by remember { mutableStateOf<Map<String, JSONObject>>(emptyMap()) }
    var monthStatsScope by remember { mutableStateOf<String?>(null) }
    var secondaryHalaqasByStudent by remember { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var studentFiltersOpen by rememberSaveable { mutableStateOf(false) }
    var expandedStudentId by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var trackFilter by rememberSaveable { mutableStateOf("all") }
    var statusFilter by rememberSaveable { mutableStateOf("active") }
    var halaqaFilter by rememberSaveable { mutableStateOf("all") }
    var categoryFilter by rememberSaveable { mutableStateOf("all") }
    var incompleteOnly by rememberSaveable { mutableStateOf(false) }
    var quickCompletionQueue by remember { mutableStateOf<List<Student>?>(null) }
    var sortMode by rememberSaveable { mutableStateOf("alpha") }
    var add by remember { mutableStateOf(false) }
    val studentAddRequested by com.mohammedsamir.halaqati.ui.navigation.AddActionBus.requested.collectAsState()
    LaunchedEffect(studentAddRequested) {
        if (studentAddRequested == "student") {
            com.mohammedsamir.halaqati.ui.navigation.AddActionBus.consume()
            add = true
        }
    }
    var selectedStudent by remember { mutableStateOf<Student?>(null) }
    var directRecitation by remember { mutableStateOf<Triple<Student, SessionRow, PlanSnapshot?>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val studentsListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val workKind = rememberWorkKind()

    suspend fun reloadStudents(force: Boolean = false) {
        loading = rows.isEmpty()
        try {
            val loaded = withContext(Dispatchers.IO) {
                val studentRows = AppGraph.repo.students(forceRefresh = force)
                val h = AppGraph.repo.table("halaqas", "select=id,name,active,halaqa_type,program_specialization,affects_primary_plan,starts_on,ends_on&order=name.asc&limit=200", forceRefresh = force)
                val c = AppGraph.repo.table("student_categories", "select=id,halaqa_id,name,active&order=name.asc&limit=500", forceRefresh = force)
                val m = AppGraph.repo.studentHalaqaMemberships(forceRefresh = force)
                val membershipMap = (0 until m.length()).mapNotNull { m.optJSONObject(it) }
                    .filter { it.optString("status", "active") == "active" }
                    .groupBy { it.optString("student_id") }
                    .mapValues { (_, list) -> list.mapNotNull { it.optString("halaqa_id").takeIf(String::isNotBlank) }.toSet() }
                (Triple(
                    studentRows,
                    (0 until h.length()).mapNotNull { h.optJSONObject(it) },
                    (0 until c.length()).mapNotNull { c.optJSONObject(it) },
                )) to membershipMap
            }
            rows = loaded.first.first
            halaqas = loaded.first.second
            categories = loaded.first.third
            secondaryHalaqasByStudent = loaded.second
            message = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message ?: "تعذر تحميل الطلاب"
        } finally {
            loading = false
        }
    }

    suspend fun reload(force: Boolean = false) {
        val startedAt = System.nanoTime()
        reloadStudents(force)
        com.mohammedsamir.halaqati.data.PerfLog.record("students.reload", (System.nanoTime() - startedAt) / 1_000_000L)
    }

    var recitationChoices by remember { mutableStateOf<Pair<Student, List<SessionRow>>?>(null) }

    fun openStudentRecitation(student: Student, session: SessionRow) {
        val snapshot = snapshotsByStudent[student.id]?.takeIf {
            it.plan.halaqaId == session.halaqaId &&
                it.progress.assignment?.kind?.let(SessionWorkflowRules::sessionTypeForAssignment) == session.type
        }
        directRecitation = Triple(student, session, snapshot)
    }

    fun startTodayRecitation(student: Student) {
        if (student.status != "active") {
            message = "الطالب غير نشط"
            return
        }
        scope.launch {
            try {
                val accessibleMemberships = secondaryHalaqasByStudent[student.id].orEmpty() + listOfNotNull(student.halaqaId)
                val requestedScope = halaqaFilter.takeUnless { it == "all" }
                val candidates = halaqas.filter { halaqa ->
                    val program = com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(halaqa.optString("halaqa_type"))
                    halaqa.optString("id") in accessibleMemberships &&
                        halaqa.optBoolean("active", true) &&
                        (requestedScope != null || program == (workKind == com.mohammedsamir.halaqati.plans.WorkMode.PROGRAM))
                }.map { it.optString("id") }
                val halaqaId = (requestedScope ?: candidates.singleOrNull())
                    ?.takeIf { it in candidates }
                    ?: error("اختر حلقة أو برنامجًا يشارك فيه الطالب أولًا")
                val today = LocalDate.now().toString()
                val sessions = withContext(Dispatchers.IO) { AppGraph.repo.sessions() }.filter {
                    it.halaqaId == halaqaId && it.date == today && it.status == "open" &&
                        it.type in setOf("tasmee", "sard", "review", "test", "tilawah", "tajweed")
                }
                check(sessions.isNotEmpty()) { "لا توجد جلسة تسميع أو تلاوة مفتوحة اليوم في هذا النشاط" }
                selectedStudent = null
                message = null
                if (sessions.size == 1) {
                    openStudentRecitation(student, sessions.single())
                } else {
                    recitationChoices = student to sessions
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                selectedStudent = null
                message = e.message ?: "تعذر فتح جلسة اليوم"
            }
        }
    }

    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    val remoteCoreEpoch by AppGraph.repo.remoteCoreEpoch.collectAsState()
    LaunchedEffect(syncEpoch, remoteCoreEpoch) { reload() }

    LaunchedEffect(initialStudentId, rows) {
        val id = initialStudentId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        rows.firstOrNull { it.id == id }?.let { student ->
            selectedStudent = student
            onInitialStudentConsumed()
        }
    }

    val studentMutationEpoch by AppGraph.repo.localMutationEpoch.collectAsState()
    LaunchedEffect(rows.map { it.id }, halaqaFilter, syncEpoch, studentMutationEpoch) {
        val requestedScope = halaqaFilter
        if (rows.isEmpty()) {
            snapshotsByStudent = emptyMap()
            monthStatsByStudent = emptyMap()
        } else {
            com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    val snapshots = AppGraph.repo.planSnapshots(LocalDate.now()).associateBy { it.student.id }
                    val ym = YearMonth.now()
                    val summary = AppGraph.repo.reportSummary(ym.atDay(1).toString(), LocalDate.now().toString(), "all", requestedScope, "all")
                    val stats = buildMap<String, JSONObject> {
                        for (i in 0 until summary.length()) summary.optJSONObject(i)?.let { row ->
                            row.optString("student_id").takeIf { it.isNotBlank() }?.let { put(it, row) }
                        }
                    }
                    snapshots to stats
                }
            }.onSuccess { (snapshots, stats) ->
                snapshotsByStudent = snapshots
                monthStatsByStudent = stats
                monthStatsScope = requestedScope
            }
        }
    }

    // RC25: students are shown by halaqa. The scope (chosen halaqa) drives the filter.
    val studentsUserId = remember { AppGraph.store.load()?.userId }
    val studentScopes by AppGraph.halaqaScope.selected.collectAsState()
    val studentHalaqaChoices = halaqas.filter { it.optBoolean("active", true) }.map { it.optString("id") to it.optString("name", "حلقة") }
    val studentScope = HalaqaScopeRules.resolve(role, studentHalaqaChoices.map { it.first }, studentScopes[studentsUserId])
    LaunchedEffect(studentScope.selectedId, halaqas) { halaqaFilter = studentScope.selectedId ?: "all" }

    Column {
        AppTopBar(
            title = "الطلاب",
            onRefresh = {
                scope.launch { reload(force = true) }
                onRefresh()
            },
            pending = pending,
        )

        val activeFilterCount = listOf(
            statusFilter != "active", trackFilter != "all", categoryFilter != "all", sortMode != "alpha", incompleteOnly
        ).count { it }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "بحث بالاسم أو الهوية",
                modifier = Modifier.weight(1f),
                trailing = {
                    IconButton(onClick = { studentFiltersOpen = true }, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                        BadgedBox(badge = { if (activeFilterCount > 0) Badge { Text(activeFilterCount.toString()) } }) {
                            Icon(Icons.Default.Tune, contentDescription = "الفلاتر")
                        }
                    }
                },
            )
            FilledIconButton(
                onClick = { add = true },
                modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
            ) {
                Icon(Icons.Default.Add, contentDescription = "إضافة")
            }
        }

        if (studentScope.showSwitcher) {
            HalaqaScopeBar(
                halaqas = studentHalaqaChoices,
                selectedId = studentScope.selectedId,
                onSelect = { AppGraph.halaqaScope.select(studentsUserId, it); categoryFilter = "all" },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                allLabel = "كل الحلقات (مجمّعة)",
            )
        }

        WorkKindToggle()
        val workTypes by com.mohammedsamir.halaqati.data.WorkModeHolder.state.collectAsState()
        val visibleCategories = categories.filter {
            it.optBoolean("active", true) && (halaqaFilter == "all" || it.optString("halaqa_id") == halaqaFilter)
        }
        val statusOptions = listOf(
            "active" to "الطلاب الحاليون", "all" to "كل الحالات", "inactive" to "غير نشط",
            "suspended" to "موقوف", "withdrawn" to "المنسحبون / الأرشيف",
        )
        val trackOptions = listOf("all" to "كل المسارات", "general_hifz" to "الحفظ العام", "tathbit" to "التثبيت")
        val halaqaOptions = listOf("all" to "كل الحلقات") + halaqas
            .filter { it.optBoolean("active", true) }
            .map { it.optString("id") to it.optString("name", "حلقة") }
        val categoryOptions = listOf("all" to "كل الفئات", "none" to "بدون فئة") + visibleCategories
            .map { it.optString("id") to it.optString("name", "فئة") }
        val sortOptions = listOf("alpha" to "ترتيب أبجدي", "recent" to "الأحدث", "progress" to "حسب المسار")

        message?.let { StateNotice(it, kind = "error", modifier = Modifier.padding(horizontal = HalaqatiUiTokens.ScreenHorizontal, vertical = 6.dp)) }

        val scopeEligibleStudents = rows.filter { student ->
            val needle = query.trim()
            val searchOk = needle.isBlank() || listOfNotNull(
                student.fullName, student.nationalId, student.phone, student.guardianPhone, student.guardianName,
            ).any { SessionWorkflowRules.matchesSearch(it, needle) }
            // Direct search reveals non-active records with their status, not an apparent deletion.
            val statusOk = com.mohammedsamir.halaqati.data.StudentLifecycleRules.matchesStatus(student.status, statusFilter, needle.isNotBlank())
            val trackOk = trackFilter == "all" || student.track == trackFilter
            val halaqaOk = halaqaFilter == "all" || student.halaqaId == halaqaFilter || halaqaFilter in secondaryHalaqasByStudent[student.id].orEmpty()
            val categoryOk = when (categoryFilter) {
                "all" -> true
                "none" -> student.categoryId.isNullOrBlank()
                else -> student.categoryId == categoryFilter
            }
            // RC27.10: work mode - program teachers see program students only (members + primary); halaqa mode hides program-only students.
            val kindOk = com.mohammedsamir.halaqati.plans.WorkModeRules.studentBelongs(
                workKind,
                student.halaqaId?.let { workTypes.typeById[it] },
                secondaryHalaqasByStudent[student.id].orEmpty().map { workTypes.typeById[it] },
            )
            searchOk && statusOk && trackOk && halaqaOk && categoryOk && kindOk
        }
        val incompleteStudents = scopeEligibleStudents.filter { missingStudentFields(it).isNotEmpty() }
        val filteredBase = if (incompleteOnly) incompleteStudents else scopeEligibleStudents
        if (rows.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = incompleteOnly,
                    onClick = { incompleteOnly = !incompleteOnly },
                    label = {
                        Text(
                            text = "بيانات ناقصة (${incompleteStudents.size})",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = if (incompleteOnly) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                )
                if (incompleteStudents.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = { quickCompletionQueue = incompleteStudents.sortedBy { it.fullName } },
                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = "إكمال البيانات الناقصة",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        val filtered = when (sortMode) {
            "progress" -> filteredBase.sortedWith(compareBy<Student> { it.track }.thenBy { it.fullName })
            "recent" -> filteredBase.reversed()
            else -> filteredBase.sortedBy { it.fullName }
        }
        val groupStudentsByHalaqa = halaqaFilter == "all" && studentHalaqaChoices.size > 1
        val groupedStudents: List<Pair<String?, List<Student>>> = if (!groupStudentsByHalaqa) {
            listOf(null to filtered)
        } else {
            val halaqaNames = studentHalaqaChoices.toMap()
            filtered.groupBy { it.halaqaId.orEmpty() }.entries
                .sortedWith(compareBy({ if (it.key.isBlank()) 1 else 0 }, { halaqaNames[it.key].orEmpty() }))
                .map { entry -> ((halaqaNames[entry.key] ?: "بدون حلقة") + " · " + entry.value.size + " طالب") to entry.value }
        }
        if (loading && rows.isEmpty()) {
            LoadingSkeleton(rows = 4, modifier = Modifier.padding(12.dp))
        }
        if (!loading && filtered.isEmpty()) {
            EmptyState(
                text = if (incompleteOnly) "جميع الطلاب لديهم البيانات الأساسية مكتملة"
                    else if (query.isBlank()) "لا يوجد طلاب حتى الآن"
                    else "لا توجد نتائج مطابقة للبحث",
                actionLabel = "إعادة تعيين الفلاتر",
                onAction = {
                    query = ""
                    trackFilter = "all"
                    statusFilter = "active"
                    halaqaFilter = "all"
                    categoryFilter = "all"
                    incompleteOnly = false
                },
            )
        }

        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = { scope.launch { reload(force = true) }; onRefresh() },
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                state = studentsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              // RC98: the numbers scroll away with the list instead of taking ~110dp of a small screen for good.
              if (rows.isNotEmpty()) item(key = "students-strip", contentType = "strip") {
                  com.mohammedsamir.halaqati.ui.components.NourStatStrip(listOf(
                Triple(rows.count { it.status == "active" }.toString(), "طالب نشط", false),
                Triple(rows.count { it.status == "active" && it.track == "tathbit" }.toString(), "في التثبيت", false),
                Triple(rows.count { it.status == "active" && (it.nationalId.isNullOrBlank() || it.dateOfBirth.isNullOrBlank()) }.toString(), "ناقص الهوية أو الميلاد", rows.any { it.status == "active" && (it.nationalId.isNullOrBlank() || it.dateOfBirth.isNullOrBlank()) }),
            ))
              }
              groupedStudents.forEach { (groupTitle, groupRows) ->
                if (groupTitle != null) {
                    item(key = "halaqa-header-" + groupTitle, contentType = "halaqa-header") {
                        com.mohammedsamir.halaqati.ui.components.NourSectionTitle(groupTitle, entity = com.mohammedsamir.halaqati.ui.theme.Entity.HALAQA)
                    }
                }
                items(groupRows, key = { it.id }, contentType = { "student" }) { student ->
                    val scopeId = halaqaFilter.takeUnless { it == "all" } ?: student.halaqaId
                    val scopedHalaqa = halaqas.firstOrNull { it.optString("id") == scopeId }
                    val programContext = if (halaqaFilter == "all" && workKind == com.mohammedsamir.halaqati.plans.WorkMode.PROGRAM) true
                        else com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(scopedHalaqa?.optString("halaqa_type"))
                    val halaqaName = scopedHalaqa?.optString("name")?.takeUnless {
                        programContext && !com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(scopedHalaqa?.optString("halaqa_type"))
                    }
                    val categoryName = categories.firstOrNull { it.optString("id") == student.categoryId && it.optString("halaqa_id") == scopeId }?.optString("name")
                    val secondaryNames = secondaryHalaqasByStudent[student.id].orEmpty()
                        .filter { it != student.halaqaId }
                        .mapNotNull { id -> halaqas.firstOrNull { it.optString("id") == id }?.optString("name") }
                    androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
GoldenStudentCard(
                        student = student,
                        halaqaName = halaqaName,
                        categoryName = categoryName,
                        secondaryHalaqaNames = secondaryNames,
                        snapshot = snapshotsByStudent[student.id]?.takeIf { !programContext && it.plan.halaqaId == scopeId },
                        monthStats = monthStatsByStudent[student.id]?.takeIf { monthStatsScope == halaqaFilter && (halaqaFilter != "all" || (!programContext && secondaryNames.isEmpty())) },
                        programContext = programContext,
                        expanded = expandedStudentId == student.id,
                        onToggle = { expandedStudentId = if (expandedStudentId == student.id) null else student.id },
                        onOpenProfile = {
                            if (openScopedStudentProfile != null) openScopedStudentProfile(student.id, halaqaFilter.takeUnless { it == "all" })
                            else openStudentProfile(student.id)
                        },
                        onRecitation = { startTodayRecitation(student) },
                        onPlan = { selectedStudent = student },
                        onEdit = { selectedStudent = student },
                        readOnly = role.equals("supervisor", true),
                    )
}
                }
              }
            }
        }
    }

    if (studentFiltersOpen) {
        val modalVisibleCategories = categories.filter {
            it.optBoolean("active", true) && (halaqaFilter == "all" || it.optString("halaqa_id") == halaqaFilter)
        }
        val modalStatusOptions = listOf("active" to "الطلاب الحاليون", "all" to "كل الحالات", "inactive" to "غير نشط", "suspended" to "موقوف", "withdrawn" to "المنسحبون / الأرشيف")
        val modalTrackOptions = listOf("all" to "كل المسارات", "general_hifz" to "الحفظ العام", "tathbit" to "التثبيت")
        val modalHalaqaOptions = listOf("all" to "كل الحلقات") + halaqas.filter { it.optBoolean("active", true) }.map { it.optString("id") to it.optString("name", "حلقة") }
        val modalCategoryOptions = listOf("all" to "كل الفئات", "none" to "بدون فئة") + modalVisibleCategories.map { it.optString("id") to it.optString("name", "فئة") }
        val modalSortOptions = listOf("alpha" to "ترتيب أبجدي", "recent" to "الأحدث", "progress" to "حسب المسار")
        ModalBottomSheet(onDismissRequest = { studentFiltersOpen = false }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("فلاتر الطلاب", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactFilterSelect("الحالة", statusFilter, modalStatusOptions, { statusFilter = it }, Modifier.weight(1f))
                    if (workKind != com.mohammedsamir.halaqati.plans.WorkMode.PROGRAM) CompactFilterSelect("المسار", trackFilter, modalTrackOptions, { trackFilter = it }, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactFilterSelect("الحلقة", halaqaFilter, modalHalaqaOptions, { halaqaFilter = it; categoryFilter = "all"; AppGraph.halaqaScope.select(studentsUserId, it.takeIf { id -> id != "all" }) }, Modifier.weight(1f))
                    CompactFilterSelect("الفئة", categoryFilter, modalCategoryOptions, { categoryFilter = it }, Modifier.weight(1f))
                }
                CompactFilterSelect("الترتيب", sortMode, modalSortOptions, { sortMode = it }, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            trackFilter = "all"; statusFilter = "active"; halaqaFilter = "all"; categoryFilter = "all"; sortMode = "alpha"
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("إعادة تعيين") }
                    Button(onClick = { studentFiltersOpen = false }, modifier = Modifier.weight(1f)) { Text("عرض الطلاب") }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (add) {
        StudentDialog(
            initialHalaqaId = halaqaFilter.takeUnless { it == "all" },
            accessibleStudents = rows,
            scopeNames = halaqas.associate { it.optString("id") to it.optString("name") },
            close = { add = false },
            onSaved = {
                add = false
                scope.launch { reload() }
                onRefresh()
            },
        )
    }

    quickCompletionQueue?.let { queue ->
        val categoriesByHalaqa = remember(categories) {
            categories.filter { it.optBoolean("active", true) }
                .groupBy { it.optString("halaqa_id") }
                .mapValues { (_, list) -> list.map { it.optString("id") to it.optString("name", "فئة") } }
        }
        StudentQuickCompletionSheet(
            students = queue,
            categoriesByHalaqa = categoriesByHalaqa,
            onSaveStudent = { student, updatedFields ->
                com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    withContext(Dispatchers.IO) {
                        val payload = JSONObject().put("updated_at", java.time.Instant.now().toString())
                        updatedFields.forEach { (k, v) -> payload.put(k, v) }
                        AppGraph.repo.patch("students", "id=eq.${student.id}", payload, dedupe = "student-quick-complete:${student.id}")
                    }
                    onRefresh()
                }
            },
            onDismiss = {
                quickCompletionQueue = null
                scope.launch { reload() }
            },
        )
    }


    selectedStudent?.let { student ->
        val visibleScopes = halaqas.map(::enrollmentScopeOf)
        val detailScopeId = StudentEnrollmentRules.detailScope(
            student.halaqaId, halaqaFilter.takeUnless { it == "all" }, secondaryHalaqasByStudent[student.id].orEmpty(),
            visibleScopes, workKind == com.mohammedsamir.halaqati.plans.WorkMode.PROGRAM,
        )
        if (detailScopeId == null) {
            HalaqatiAlertDialog(
                onDismissRequest = { selectedStudent = null },
                title = { Text("حدد الحلقة أو البرنامج") },
                text = { Text("اختر نشاطًا محددًا من شريط النطاق قبل عرض تفاصيل الطالب؛ لن تُجمع إحصاءات عضويات مختلفة.") },
                confirmButton = { TextButton(onClick = { selectedStudent = null }) { Text("حسنًا") } },
            )
        } else {
        val detailProgram = visibleScopes.firstOrNull { it.id == detailScopeId }?.program == true
        key(student.id, detailScopeId) {
        StudentDetailSheet(
            student = student,
            detailScopeId = detailScopeId,
            programScope = detailProgram,
            canEditPrimary = role in setOf("admin", "teacher", "supervisor") &&
                StudentEnrollmentRules.canEditPrimary(student.halaqaId, detailScopeId, visibleScopes.map { it.id }.toSet()),
            onDismiss = { selectedStudent = null },
            onChanged = {
                scope.launch { reload(force = true) }
                onRefresh()
            },
            onStartRecitation = { startTodayRecitation(student) },
        )
        }
        }
    }

    recitationChoices?.let { (student, sessions) ->
        HalaqatiAlertDialog(
            onDismissRequest = { recitationChoices = null },
            title = { Text("اختر جلسة اليوم") },
            text = {
                Column {
                    sessions.forEach { session ->
                        TextButton(onClick = {
                            recitationChoices = null
                            openStudentRecitation(student, session)
                        }) { Text(session.title.ifBlank { sessionTypeAr(session.type) }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { recitationChoices = null }) { Text("إلغاء") } },
        )
    }

    directRecitation?.let { (student, session, snapshot) ->
        val assignment = snapshot?.progress?.assignment
        RecitationDialog(
            student = student,
            session = session,
            close = { directRecitation = null },
            onSaved = { _ ->
                directRecitation = null
                scope.launch { reload(force = true) }
                onRefresh()
            },
            prefillStartPage = assignment?.startPage,
            prefillEndPage = assignment?.endPage,
            prefillPages = assignment?.pages?.takeIf { it > 0.0 },
            smartPlanId = snapshot?.plan?.id,
            smartPlanPhaseId = snapshot?.phase?.id,
            smartPlanType = snapshot?.plan?.type,
            smartPlanDate = snapshot?.let { LocalDate.now().toString() },
            qcfLineKeys = assignment?.lineKeys.orEmpty(),
            prefillExactRange = assignment?.exactRange,
            activityTypeOverride = assignment?.kind?.let { kind ->
                when (kind) {
                    "sard" -> "sard"
                    "review" -> "review_near"
                    "tathbit" -> "tathbit"
                    "test" -> "test"
                    else -> "new_hifz"
                }
            },
        )
    }
}

@Composable
private fun StudentDetailSheet(
    student: Student,
    detailScopeId: String,
    programScope: Boolean,
    canEditPrimary: Boolean,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onStartRecitation: (PlanSnapshot?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember(student.id) { mutableStateOf(true) }
    var online by remember(student.id) { mutableStateOf(true) }
    var saving by remember(student.id) { mutableStateOf(false) }
    var error by remember(student.id) { mutableStateOf<String?>(null) }
    var raw by remember(student.id) { mutableStateOf<JSONObject?>(null) }
    var recitations by remember(student.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var attendance by remember(student.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var snapshot by remember(student.id) { mutableStateOf<PlanSnapshot?>(null) }
    var exams by remember(student.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var examsLoading by remember(student.id) { mutableStateOf(true) }
    var examsError by remember(student.id) { mutableStateOf(false) }
    var examSettings by remember(student.id) { mutableStateOf(ExamRules.Settings()) }
    var examinerNames by remember(student.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    // RC27.8: current-month numbers come from the same summary used by ranking/statistics (works offline from cache).
    var monthRow by remember(student.id) { mutableStateOf<JSONObject?>(null) }
    var track by remember(student.id) { mutableStateOf(student.track) }
    var status by remember(student.id) { mutableStateOf(student.status) }
    var showFullEdit by remember(student.id) { mutableStateOf(false) }
    var showGuardianLink by remember(student.id) { mutableStateOf(false) }
    var showArchiveConfirm by remember(student.id) { mutableStateOf(false) }
    var statusNotice by remember(student.id) { mutableStateOf<String?>(null) }
    var showKhatmApproval by remember(student.id) { mutableStateOf(false) }
    var khatmAvailable by remember(student.id, AppGraph.repo.currentUserId()) { mutableStateOf(false) }
    LaunchedEffect(student.id, canEditPrimary, programScope) {
        khatmAvailable = canEditPrimary && !programScope && withContext(Dispatchers.IO) { AppGraph.repo.khatmApprovalAvailable() }
    }
    var khatmNotice by remember(student.id) { mutableStateOf<String?>(null) }

    suspend fun reloadDetail() {
        val owner = AppGraph.repo.currentUserId()
        loading = raw == null && monthRow == null && recitations.isEmpty() && attendance.isEmpty()
        try {
            val today = LocalDate.now()
            val from = today.withDayOfMonth(1).toString()
            val to = today.toString()
            val recitationQuery = "select=id,activity_type,start_page,end_page,pages_count,evaluation,points,mistakes,prompts,created_at," +
                "sessions!inner(session_date,session_type,title,halaqa_id)" +
                "&student_id=eq.${student.id}&sessions.halaqa_id=eq.$detailScopeId&sessions.session_date=gte.$from&sessions.session_date=lte.$to" +
                "&order=created_at.desc&limit=1000"
            val attendanceQuery = "select=status,arrival_minutes_late,excuse_reason,recorded_at,sessions!inner(session_date,halaqa_id)" +
                "&student_id=eq.${student.id}&sessions.halaqa_id=eq.$detailScopeId&sessions.session_date=gte.$from&sessions.session_date=lte.$to" +
                "&order=recorded_at.desc&limit=1000"
            coroutineScope {
                val onlineDeferred = async(Dispatchers.IO) { AppGraph.repo.online() }
                val monthDeferred = async(Dispatchers.IO) {
                    com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                        val summary = AppGraph.repo.reportSummary(from, to, "all", detailScopeId, "all")
                        (0 until summary.length()).mapNotNull { summary.optJSONObject(it) }
                            .firstOrNull { it.optString("student_id") == student.id }
                    }.getOrNull()
                }
                val snapshotDeferred = async(Dispatchers.IO) {
                    if (programScope) null else com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                        AppGraph.repo.planSnapshots(today)
                    }.getOrNull()?.firstOrNull { it.student.id == student.id && it.plan.halaqaId == detailScopeId }
                }
                val localRawDeferred = async(Dispatchers.IO) { AppGraph.repo.studentRaw(student.id) }
                val cachedRecDeferred = async(Dispatchers.IO) {
                    AppGraph.repo.table("recitation_entries", recitationQuery, forceRefresh = false, preferCache = true)
                }
                val cachedAttDeferred = async(Dispatchers.IO) {
                    AppGraph.repo.table("attendance_records", attendanceQuery, forceRefresh = false, preferCache = true)
                }

                // Paint cached student and records immediately before slower summary/plan/network calls settle.
                val localRaw = localRawDeferred.await()
                val cachedRecList = cachedRecDeferred.await().let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                }
                val cachedAttList = cachedAttDeferred.await().let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                }
                if (AppGraph.repo.currentUserId() == owner) {
                    if (localRaw != null) {
                        raw = localRaw
                        track = localRaw.optString("track_code").orEmpty().ifBlank { student.track }
                        status = localRaw.optString("status").orEmpty().ifBlank { student.status }
                    }
                    if (cachedRecList.isNotEmpty() || recitations.isEmpty()) recitations = cachedRecList
                    if (cachedAttList.isNotEmpty() || attendance.isEmpty()) attendance = cachedAttList
                    if (localRaw != null || cachedRecList.isNotEmpty() || cachedAttList.isNotEmpty()) {
                        loading = false
                    }
                }

                val isOnline = onlineDeferred.await()
                online = isOnline
                val gateKey = "student:${student.id}:$detailScopeId"
                val netDue = isOnline && com.mohammedsamir.halaqati.data.RefreshGate.due(gateKey)

                val freshRawDeferred = if (localRaw == null && isOnline) {
                    async(Dispatchers.IO) {
                        AppGraph.repo.table("students", "select=*&id=eq.${student.id}&limit=1").optJSONObject(0)
                    }
                } else null
                val freshRecDeferred = if (netDue) {
                    async(Dispatchers.IO) {
                        AppGraph.repo.table("recitation_entries", recitationQuery, forceRefresh = true, preferCache = false)
                    }
                } else null
                val freshAttDeferred = if (netDue) {
                    async(Dispatchers.IO) {
                        AppGraph.repo.table("attendance_records", attendanceQuery, forceRefresh = true, preferCache = false)
                    }
                } else null

                val freshMonth = monthDeferred.await()
                if (AppGraph.repo.currentUserId() == owner && freshMonth != null) {
                    monthRow = freshMonth
                    loading = false
                }
                val planSnapshot = snapshotDeferred.await()
                val finalRaw = freshRawDeferred?.await() ?: localRaw
                val finalRecList = freshRecDeferred?.await()?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                } ?: cachedRecList
                val finalAttList = freshAttDeferred?.await()?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                } ?: cachedAttList
                if (AppGraph.repo.currentUserId() != owner) return@coroutineScope
                if (netDue) com.mohammedsamir.halaqati.data.RefreshGate.mark(gateKey)

                raw = finalRaw
                recitations = finalRecList
                attendance = finalAttList
                snapshot = planSnapshot
                track = finalRaw?.optString("track_code").orEmpty().ifBlank { student.track }
                status = finalRaw?.optString("status").orEmpty().ifBlank { student.status }
                error = null
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل تفاصيل الطالب"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(student.id, detailScopeId) { reloadDetail() }

    LaunchedEffect(student.id) {
        val owner = AppGraph.repo.currentUserId()
        examsLoading = exams.isEmpty()
        examsError = false
        val safeIdRegex = Regex("^[A-Za-z0-9-]+$")
        val examQuery = "select=*&student_id=eq.${student.id}&order=exam_date.desc,created_at.desc&limit=20"
        suspend fun resolveExaminers(rows: List<JSONObject>, allowNetwork: Boolean): Map<String, String> {
            val ids = rows.mapNotNull { row ->
                row.supStr("examiner_id").ifBlank { row.supStr("created_by") }.takeIf { it.isNotBlank() && safeIdRegex.matches(it) }
            }.distinct()
            if (ids.isEmpty()) return emptyMap()
            return withContext(Dispatchers.IO) {
                com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    val cached = AppGraph.repo.table(
                        "profiles",
                        "select=id,full_name&id=in.(${ids.joinToString(",")})&limit=${ids.size}",
                        forceRefresh = false,
                        preferCache = true,
                    ).sRows()
                        .associate { it.optString("id") to it.supStr("full_name") }
                        .filterValues { it.isNotBlank() }
                    val missing = ids.filter { it !in cached }
                    if (missing.isNotEmpty() && allowNetwork) {
                        val fetched = AppGraph.repo.table(
                            "profiles",
                            "select=id,full_name&id=in.(${missing.joinToString(",")})&limit=${missing.size}",
                            forceRefresh = true,
                            preferCache = false,
                        ).sRows()
                            .associate { it.optString("id") to it.supStr("full_name") }
                            .filterValues { it.isNotBlank() }
                        cached + fetched
                    } else cached
                }.getOrDefault(emptyMap())
            }
        }
        try {
            val cachedPair = withContext(Dispatchers.IO) {
                val settingsRow = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    AppGraph.repo.table("exam_settings", "select=*&limit=1", forceRefresh = false, preferCache = true)
                        .sRows().firstOrNull()
                }.getOrNull()
                val examResult = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    AppGraph.repo.table("student_exams", examQuery, forceRefresh = false, preferCache = true).sRows()
                }
                settingsRow to examResult
            }
            if (AppGraph.repo.currentUserId() != owner) return@LaunchedEffect
            cachedPair.first?.let { examSettings = ExamRules.settingsFrom(it) }
            val cachedList = cachedPair.second.getOrNull().orEmpty()
            var loadFailed = cachedPair.second.isFailure
            if (cachedList.isNotEmpty()) {
                exams = cachedList
                examsLoading = false
                examsError = false
                val cachedNames = resolveExaminers(cachedList, allowNetwork = false)
                if (AppGraph.repo.currentUserId() == owner && cachedNames.isNotEmpty()) {
                    examinerNames = cachedNames
                }
            }
            val isOnline = withContext(Dispatchers.IO) { AppGraph.repo.online() }
            val gateKey = "student-exams:${student.id}"
            val finalList = if (isOnline && com.mohammedsamir.halaqati.data.RefreshGate.due(gateKey)) {
                val freshResult = withContext(Dispatchers.IO) {
                    com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                        val fresh = AppGraph.repo.table("student_exams", examQuery, forceRefresh = true, preferCache = false)
                        com.mohammedsamir.halaqati.data.RefreshGate.mark(gateKey)
                        fresh.sRows()
                    }
                }
                if (freshResult.isSuccess) {
                    loadFailed = false
                    freshResult.getOrDefault(cachedList)
                } else {
                    if (cachedList.isEmpty()) loadFailed = true
                    cachedList
                }
            } else {
                cachedList
            }
            if (AppGraph.repo.currentUserId() != owner) return@LaunchedEffect
            exams = finalList
            examsError = loadFailed && finalList.isEmpty()
            val resolvedNames = resolveExaminers(finalList, allowNetwork = isOnline)
            if (AppGraph.repo.currentUserId() == owner && resolvedNames.isNotEmpty()) {
                examinerNames = resolvedNames
            }
        } finally {
            if (AppGraph.repo.currentUserId() == owner) {
                examsLoading = false
            }
        }
    }

    val monthLabel = remember { YearMonth.now().let { ym -> "${listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")[ym.monthValue - 1]} ${ym.year}" } }
    val hasMonthData = monthRow != null || recitations.isNotEmpty() || attendance.isNotEmpty()
    val hifz = monthRow?.optDouble("hifz_pages", 0.0)
        ?: com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(
            recitations.filter { it.optString("activity_type") == "new_hifz" }.map(::hifzSpanEntryOf),
        )
    val review = monthRow?.optDouble("review_pages", 0.0)
        ?: recitations.filter { it.optString("activity_type") in setOf("review_near", "review_far") }.sumOf { it.optDouble("pages_count", 0.0) }
    val sard = monthRow?.optDouble("sard_pages", 0.0)
        ?: com.mohammedsamir.halaqati.plans.HifzSpanRules.pages(
            recitations.filter { it.optString("activity_type") == "sard" }.map(::hifzSpanEntryOf),
        )
    val present = monthRow?.let { it.optInt("present", 0) + it.optInt("late", 0) }
        ?: attendance.count { it.optString("status") in setOf("present", "late") }
    val absent = monthRow?.optInt("absent", 0) ?: attendance.count { it.optString("status") == "absent" }
    val late = monthRow?.optInt("late", 0) ?: attendance.count { it.optString("status") == "late" }
    fun metric(value: String) = if (hasMonthData) value else "—"

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                com.mohammedsamir.halaqati.ui.components.StudentAvatar(raw?.optString("photo_path")?.takeIf { it.isNotBlank() && it != "null" } ?: student.photoPath, student.fullName, 64.dp)
                Column(Modifier.weight(1f)) {
                    OneLineName(student.fullName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (programScope) "مشارك في برنامج" else if (track == "tathbit") "مسار التثبيت" else "مسار الحفظ العام",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    color = when (status) {
                        "active" -> MaterialTheme.colorScheme.primaryContainer
                        "suspended" -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        studentStatusAr(status),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }

            error?.let { StateNotice(it, kind = "error", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            if (!online) {
                StateNotice(
                    "وضع الأوفلاين: بيانات الطالب محفوظة محليًا، وأي تعديل أو تسميع سيُضاف إلى صندوق المزامنة تلقائيًا.",
                    kind = "warning",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            val showLoading = loading && raw == null && !hasMonthData
            if (showLoading) LoadingSkeleton(rows = 3, modifier = Modifier.padding(16.dp))

            if (!showLoading) {
                LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 620.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        if (programScope) {
                            val tilawah = monthRow?.optDouble("tilawah_pages", 0.0)
                                ?: recitations.filter { it.optString("activity_type") == "tilawah" }.sumOf { it.optDouble("pages_count", 0.0) }
                            Row(Modifier.fillMaxWidth()) {
                                StudentMiniMetric("تلاوة الشهر", metric("${plainNumber(tilawah)} ص"), Modifier.weight(1f))
                            }
                        } else if (com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(track)) {
                            val tathbit = monthRow?.optDouble("tathbit_pages", Double.NaN)?.takeIf { it.isFinite() }
                                ?: recitations.filter { it.optString("activity_type") in com.mohammedsamir.halaqati.data.TrackActivityPolicy.LEGACY_TATHBIT_READ }
                                    .sumOf { it.optDouble("pages_count", 0.0).coerceAtLeast(0.0) }
                            Row(Modifier.fillMaxWidth()) {
                                StudentMiniMetric("تثبيت الشهر", metric("${plainNumber(tathbit)} ص"), Modifier.weight(1f))
                            }
                        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudentMiniMetric("حفظ الشهر", metric("${plainNumber(hifz)} ص"), Modifier.weight(1f))
                            StudentMiniMetric("مراجعة", metric("${plainNumber(review)} ص"), Modifier.weight(1f))
                            StudentMiniMetric("سرد", metric("${plainNumber(sard)} ص"), Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudentMiniMetric("الحضور", metric(present.toString()), Modifier.weight(1f))
                            StudentMiniMetric("الغياب", metric(absent.toString()), Modifier.weight(1f))
                            StudentMiniMetric("التأخر", metric(late.toString()), Modifier.weight(1f))
                        }
                        Text(
                            if (hasMonthData) "أرقام $monthLabel فقط" + if (!online) " — من آخر مزامنة" else ""
                            else "لا توجد بيانات محفوظة لهذا الشهر على الجهاز بعد، تظهر بعد أول مزامنة.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }

                    snapshot?.let { plan ->
                        item {
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("الخطة الذكية", style = MaterialTheme.typography.titleMedium)
                                            Text(plan.plan.title.ifBlank { planTypeAr(plan.plan.type) }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        PlanHealthBadge(plan.progress.health, plan.progress.healthLabel)
                                    }
                                    LinearProgressIndicator(
                                        drawStopIndicator = {}, progress = { (plan.progress.percentage / 100.0).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(8.dp).graphicsLayer(scaleX = -1f),
                                    )
                                    Text(
                                        "الإنجاز ${plainNumber(plan.progress.percentage)}% · المتبقي ${plainNumber(plan.progress.remaining)} صفحة · اليوم ${plainNumber(plan.progress.assignment.pages)} صفحة",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("البيانات الأساسية", style = MaterialTheme.typography.titleMedium)
                                StudentDetailLine("المرحلة", jsonText(raw, "school_grade"))
                                StudentDetailLine("جوال ولي الأمر", jsonText(raw, "guardian_phone"))
                                StudentDetailLine("بريد ولي الأمر", jsonText(raw, "guardian_email"))
                                StudentDetailLine("تاريخ الميلاد", jsonText(raw, "date_of_birth"))
                            }
                        }
                    }

                    item {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("إدارة الطالب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { showFullEdit = true },
                                        enabled = canEditPrimary,
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) { Text("تعديل البيانات") }
                                    OutlinedButton(
                                        onClick = { showGuardianLink = true },
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) { Text("أولياء الأمور") }
                                }
                                if (canEditPrimary && !programScope) Button(
                                    onClick = { showArchiveConfirm = true },
                                    enabled = !saving,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) { Text("إدارة الحالة / استعادة الطالب") }
                                statusNotice?.let { StateNotice(it, "info") }
                                Text(
                                    if (!canEditPrimary) "إدارة الملف الأساسي متاحة من الحلقة أو البرنامج الأساسي فقط." else if (programScope) "إنهاء عضوية برنامج لا يعني أرشفة الطالب من جميع أنشطته." else "الأرشفة لا تحذف الجلسات أو التسميعات أو التقارير؛ ويمكن استعادة الطالب لاحقًا.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    item {
                        Text(if (programScope) "آخر أنشطة البرنامج" else "آخر التسميعات", style = MaterialTheme.typography.titleMedium)
                        if (recitations.isEmpty()) {
                            EmptyState(if (programScope) "لا توجد أنشطة مسجلة هذا الشهر" else "لا توجد تسميعات مسجلة هذا الشهر")
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                recitations.take(6).forEach { row ->
                                    val session = row.optJSONObject("sessions")
                                    ElevatedCard(Modifier.fillMaxWidth()) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(12.dp).heightIn(min = 48.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(Icons.Default.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Column(Modifier.weight(1f)) {
                                                Text(activityTypeAr(row.optString("activity_type")), style = MaterialTheme.typography.labelLarge)
                                                Text(
                                                    "${session?.optString("session_date").orEmpty()} · ${RecitationParityRules.quranRangeLabel(nullableInt(row, "start_surah"), nullableInt(row, "start_ayah"), nullableInt(row, "end_surah"), nullableInt(row, "end_ayah"), nullableInt(row, "start_page"), nullableInt(row, "end_page"))}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text("${plainNumber(row.optDouble("pages_count", 0.0))} ص", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        StudentExamsSectionCard(
                            exams = exams,
                            loading = examsLoading,
                            loadFailed = examsError,
                            settings = examSettings,
                            examinerNames = examinerNames,
                        )
                    }

                    if (canEditPrimary && !programScope) item {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("تعديل سريع", style = MaterialTheme.typography.titleMedium)
                                khatmNotice?.let { StateNotice(it, "info") }
                                if (khatmAvailable && status == "active" && (raw?.optString("track_code").orEmpty().ifBlank { student.track }) == "general_hifz") {
                                    OutlinedButton(onClick = { showKhatmApproval = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("اعتماد ختم القرآن وبدء التثبيت") }
                                }
                                val confirmedTrack = raw?.optString("track_code").orEmpty().ifBlank { student.track }
                                ResponsiveChipGrid(items = listOf("general_hifz" to "الحفظ العام", "tathbit" to "التثبيت"), minItemWidth = 130.dp, maxColumns = 2) { pair, itemModifier ->
                                    ProFilterChip(track == pair.first, {
                                        if (confirmedTrack == "general_hifz" && pair.first == "tathbit") {
                                            if (khatmAvailable && status == "active") showKhatmApproval = true
                                            else khatmNotice = "اعتماد الختم غير متاح حاليًا؛ لا يُغيّر المسار قبل الاعتماد."
                                        } else track = pair.first
                                    }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                                }
                                OutlinedButton(onClick = { showArchiveConfirm = true }, enabled = !saving,
                                    modifier = Modifier.fillMaxWidth()) { Text("إدارة حالة الطالب · ${studentStatusAr(status)}") }
                                Button(
                                    onClick = {
                                        saving = true
                                        scope.launch {
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    AppGraph.repo.patch(
                                                        "students",
                                                        "id=eq.${student.id}",
                                                        JSONObject().put("track_code", track),
                                                        dedupe = "student-quick-edit:${student.id}",
                                                    )
                                                }
                                                onChanged()
                                                reloadDetail()
                                            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                                                error = e.message ?: "تعذر تحديث الطالب"
                                            } finally {
                                                saving = false
                                            }
                                        }
                                    },
                                    enabled = !saving && track != confirmedTrack && !(confirmedTrack == "general_hifz" && track == "tathbit"),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) { Text(if (saving) "جاري الحفظ…" else if (online) "حفظ التعديل" else "حفظ محليًا") }
                            }
                        }
                    }
                }

                Surface(shadowElevation = 8.dp, tonalElevation = 2.dp) {
                    Button(
                        onClick = { onStartRecitation(snapshot) },
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (programScope) "فتح جلسة البرنامج" else if (online) "بدء تسميع ${student.fullName}" else "بدء تسميع أوفلاين · ${student.fullName}")
                    }
                }
            }
        }
    }

    if (showKhatmApproval && khatmAvailable && canEditPrimary && !programScope) {
        KhatmApprovalDialog(student, onDismiss = { showKhatmApproval = false }, onQueued = {
            showKhatmApproval = false
            khatmNotice = "حُفظ طلب اعتماد الختم في المزامنة. يبقى المسار الحالي حتى يؤكد الخادم الاعتماد."
        })
    }
    if (showFullEdit && canEditPrimary) {
        StudentFullEditDialog(
            student = student,
            raw = raw,
            close = { showFullEdit = false },
            onSaved = { showFullEdit = false; onChanged(); scope.launch { reloadDetail() } },
        )
    }
    if (showGuardianLink) {
        GuardianLinkDialog(
            close = { showGuardianLink = false },
            onSaved = { onChanged(); scope.launch { reloadDetail() } },
            initialStudentId = student.id,
        )
    }
    if (showArchiveConfirm && canEditPrimary && !programScope) {
        StudentLifecycleDialog(raw?.let(Student::from) ?: student.copy(status = status),
            onDismiss = { showArchiveConfirm = false },
            onQueued = {
                showArchiveConfirm = false
                statusNotice = "حُفظ طلب الحالة في مركز المزامنة؛ الاستعادة والاستئناف بعد تأكيد الخادم."
                onChanged()
                scope.launch { reloadDetail() }
            })
    }
}

@Composable
private fun StudentExamsSectionCard(
    exams: List<JSONObject>,
    loading: Boolean,
    loadFailed: Boolean,
    settings: ExamRules.Settings,
    examinerNames: Map<String, String>,
) {
    var showAll by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(18.dp)
    val visibleExams = if (showAll) exams else exams.take(5)
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .nourHeroFill(primary = MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = HalaqatiDesignColors.AntiqueGold,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "الاختبارات",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!loading && exams.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = HalaqatiDesignColors.GoldCtaBg,
                    ) {
                        Text(
                            text = exams.size.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = HalaqatiDesignColors.GoldCtaInk,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                            maxLines = 1,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .background(HalaqatiDesignColors.AntiqueGold),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    loading && exams.isEmpty() -> Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "جاري تحميل الاختبارات…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    loadFailed && exams.isEmpty() -> Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "تعذر تحميل الاختبارات حاليًا",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    exams.isEmpty() -> Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "لا توجد اختبارات مسجلة لهذا الطالب بعد",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        visibleExams.forEach { exam ->
                            val label = exam.supStr("label").ifBlank { "اختبار" }
                            val modeLabel = exam.supStr("mode").takeIf { it.isNotBlank() }?.let(ExamRules::modeAr).orEmpty()
                            val titleText = if (modeLabel.isNotBlank()) "$label · $modeLabel" else label
                            val hasScore = exam.has("score") && !exam.isNull("score")
                            val score = if (hasScore) exam.optDouble("score", 0.0) else 0.0
                            val passed = if (exam.has("passed") && !exam.isNull("passed")) {
                                exam.optBoolean("passed")
                            } else {
                                ExamRules.passed(score, settings)
                            }
                            val (badgeBg, badgeFg) = statusColors(if (passed) "success" else "danger")
                            val rawDate = exam.supStr("exam_date").ifBlank { exam.supStr("created_at") }
                            val examDate = if (rawDate.isNotBlank()) GazaTime.dayOnly(rawDate) else "—"
                            val attempt = exam.optInt("attempt", 1)
                            val dateLine = if (attempt > 1) "$examDate · المحاولة $attempt" else examDate
                            val examinerId = exam.supStr("examiner_id").ifBlank { exam.supStr("created_by") }
                            val examinerName = examinerNames[examinerId]?.takeIf { it.isNotBlank() } ?: "المختبِر غير محدد"

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = titleText,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = dateLine,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = examinerName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = badgeBg,
                                        contentColor = badgeFg,
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                text = if (hasScore) plainNumber(score) else "—",
                                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.ExtraBold,
                                                color = badgeFg,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = if (hasScore) ExamRules.gradeAr(score, settings) else if (passed) "ناجح" else "لم يجتز",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = badgeFg,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (exams.size > 5) {
                            TextButton(
                                onClick = { showAll = !showAll },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Text(
                                    text = if (showAll) "عرض أحدث 5 اختبارات" else "عرض جميع الاختبارات (${exams.size})",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentFullEditDialog(student: Student, raw: JSONObject?, close: () -> Unit, onSaved: () -> Unit) {
    StudentEditorDialog(student = student, raw = raw, close = close, onSaved = onSaved)
}

@Composable
private fun StudentDialog(
    initialHalaqaId: String?,
    accessibleStudents: List<Student>,
    scopeNames: Map<String, String>,
    close: () -> Unit,
    onSaved: () -> Unit,
) {
    var enrollmentScope by remember { mutableStateOf<String?>(null) }
    val halaqaId = enrollmentScope
    if (halaqaId == null) {
        StudentEditorDialog(
            student = null,
            raw = null,
            close = close,
            onSaved = onSaved,
            initialHalaqaId = initialHalaqaId,
            openExistingEnrollment = { enrollmentScope = it },
        )
    } else {
        val scope = rememberCoroutineScope()
        var selected by remember(halaqaId) { mutableStateOf<String?>(null) }
        var saving by remember(halaqaId) { mutableStateOf(false) }
        var error by remember(halaqaId) { mutableStateOf<String?>(null) }
        val options = accessibleStudents.asSequence().filter { it.status == "active" && it.halaqaId != halaqaId }
            .map { student ->
                val maskedId = student.nationalId?.takeIf { it.length >= 5 }?.takeLast(3)?.let { "•••$it" }
                student.id to listOfNotNull(student.fullName, scopeNames[student.halaqaId], maskedId).joinToString(" · ")
            }.toList()
        HalaqatiAlertDialog(
            onDismissRequest = { if (!saving) enrollmentScope = null },
            title = { Text("تسجيل طالب موجود في ${scopeNames[halaqaId].orEmpty()}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اختر سجل الطالب المسموح لك بعرضه. سيظل ملفه ونشاطه الأساسي كما هما.")
                    if (!AppGraph.repo.online()) StateNotice("سيُحفظ طلب التسجيل في صندوق المزامنة، ولن يصبح معتمدًا قبل تأكيد الخادم.", "warning")
                    HalaqatiLazySelectField("الطالب", selected, options, { selected = it }, Modifier.fillMaxWidth(), searchable = true)
                    error?.let { StateNotice(it, "error") }
                }
            },
            confirmButton = {
                Button(enabled = !saving && selected != null, onClick = {
                    val studentId = selected ?: return@Button
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                AppGraph.repo.enrollExistingStudent(studentId, halaqaId)
                            }
                            onSaved()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: "تعذر تسجيل الطالب في البرنامج"
                        } finally {
                            saving = false
                        }
                    }
                }) { Text(if (saving) "جاري التسجيل…" else "تسجيل في البرنامج") }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { enrollmentScope = null }) { Text("رجوع") } },
        )
    }
}

private fun enrollmentScopeOf(row: JSONObject) = StudentEnrollmentRules.Scope(
    id = row.optString("id"),
    program = com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(row.optString("halaqa_type")),
    active = row.optBoolean("active", true),
    allowSecondary = row.optBoolean("allow_secondary_members", true),
)

private data class StudentEditorMasterData(
    val halaqas: List<JSONObject>,
    val categories: List<JSONObject>,
    val currentSecondaryHalaqaIds: Set<String>,
)

@Composable
private fun StudentEditorDialog(
    student: Student?,
    raw: JSONObject?,
    close: () -> Unit,
    onSaved: () -> Unit,
    initialHalaqaId: String? = null,
    openExistingEnrollment: ((String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val draftStudentId = remember(student?.id) { student?.id ?: java.util.UUID.randomUUID().toString() }
    var masterLoading by remember { mutableStateOf(true) }
    var masterReady by remember { mutableStateOf(false) }
    var fullName by remember(student?.id) { mutableStateOf(raw?.optString("full_name").orEmpty().ifBlank { student?.fullName.orEmpty() }) }
    var nationalId by remember(student?.id) { mutableStateOf(raw?.optString("national_id").orEmpty().ifBlank { student?.nationalId.orEmpty() }) }
    var phone by remember(student?.id) { mutableStateOf(raw?.optString("phone").orEmpty().ifBlank { student?.phone.orEmpty() }) }
    var schoolGrade by remember(student?.id) { mutableStateOf(raw?.optString("school_grade").orEmpty().ifBlank { student?.schoolGrade.orEmpty() }) }
    var dateOfBirth by remember(student?.id) { mutableStateOf(raw?.optString("date_of_birth").orEmpty().ifBlank { student?.dateOfBirth.orEmpty() }) }
    var gender by remember(student?.id) { mutableStateOf(raw?.optString("gender").orEmpty().ifBlank { student?.gender.orEmpty() }) }
    var guardianPhone by remember(student?.id) { mutableStateOf(raw?.optString("guardian_phone").orEmpty().ifBlank { student?.guardianPhone.orEmpty() }) }
    var guardianEmail by remember(student?.id) { mutableStateOf(raw?.optString("guardian_email").orEmpty().ifBlank { student?.guardianEmail.orEmpty() }) }
    var track by remember(student?.id) { mutableStateOf(raw?.optString("track_code").orEmpty().ifBlank { student?.track ?: "general_hifz" }) }
    var halaqaId by remember(student?.id) { mutableStateOf(raw?.optString("halaqa_id").orEmpty().ifBlank { student?.halaqaId.orEmpty() }) }
    var categoryId by remember(student?.id) { mutableStateOf(raw?.optString("category_id").orEmpty().ifBlank { student?.categoryId.orEmpty() }) }
    var status by remember(student?.id) { mutableStateOf(raw?.optString("status").orEmpty().ifBlank { student?.status ?: "active" }) }
    var enrollmentDate by remember(student?.id) { mutableStateOf(raw?.optString("enrollment_date").orEmpty().ifBlank { student?.enrollmentDate ?: LocalDate.now().toString() }) }
    var programName by remember(student?.id) { mutableStateOf(raw?.optString("program_name").orEmpty().ifBlank { student?.programName.orEmpty() }) }
    var address by remember(student?.id) { mutableStateOf(raw?.optString("address").orEmpty().ifBlank { student?.address.orEmpty() }) }
    var notes by remember(student?.id) { mutableStateOf(raw?.optString("notes").orEmpty().ifBlank { student?.notes.orEmpty() }) }
    var photoPath by remember(student?.id) { mutableStateOf(raw?.optString("photo_path").orEmpty().ifBlank { student?.photoPath.orEmpty() }) }
    var halaqas by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var categories by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var initialSecondaryHalaqaIds by remember(student?.id) { mutableStateOf(emptySet<String>()) }
    var secondaryHalaqaIds by remember(student?.id) { mutableStateOf(emptySet<String>()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(student?.id) {
        try {
        val master = withContext(Dispatchers.IO) {
            val h = AppGraph.repo.halaqasCached(query = "select=id,name,active,halaqa_type,starts_on,ends_on,allow_secondary_members&order=name.asc&limit=200")
            val c = AppGraph.repo.table("student_categories", "select=id,halaqa_id,name,active&order=name.asc&limit=500")
            val currentSecondary = student?.id?.let { AppGraph.repo.activeSecondaryHalaqaIds(it) }.orEmpty()
            StudentEditorMasterData(
                halaqas = (0 until h.length()).mapNotNull { h.optJSONObject(it) },
                categories = (0 until c.length()).mapNotNull { c.optJSONObject(it) },
                currentSecondaryHalaqaIds = currentSecondary,
            )
        }
        halaqas = master.halaqas
        categories = master.categories
        initialSecondaryHalaqaIds = master.currentSecondaryHalaqaIds - halaqaId
        secondaryHalaqaIds = initialSecondaryHalaqaIds
        if (halaqaId.isBlank() && student == null) {
            halaqaId = StudentEnrollmentRules.initialScope(initialHalaqaId, halaqas.map(::enrollmentScopeOf)).orEmpty()
        }
        masterReady = true
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "تعذر تحميل الحلقات والبرامج" }
        finally { masterLoading = false }
    }

    val currentScope = halaqas.firstOrNull { it.optString("id") == halaqaId }
    val programScope = com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(currentScope?.optString("halaqa_type"))
    val visibleCategories = categories.filter { it.optBoolean("active", true) && (halaqaId.isBlank() || it.optString("halaqa_id") == halaqaId) }
    LaunchedEffect(halaqaId, categories.size, masterReady) {
        if (masterReady && categoryId.isNotBlank() && visibleCategories.none { it.optString("id") == categoryId }) categoryId = ""
    }

    HalaqatiAlertDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Text(if (student == null) "إضافة طالب" else "تعديل بيانات الطالب") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                error?.let { StateNotice(it, "error") }
                if (masterLoading) LoadingSkeleton(rows = 2)
                if (!AppGraph.repo.online()) StateNotice("سيُحفظ التعديل على هذا الجهاز ويُرفع تلقائيًا عند عودة الإنترنت.", "warning")
                OutlinedTextField(fullName, { fullName = it }, label = { Text("الاسم الكامل") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(nationalId, { nationalId = it }, label = { Text("رقم الهوية") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(phone, { phone = it }, label = { Text("هاتف الطالب") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProFilterChip(gender == "male", { gender = "male" }, "ذكر")
                    ProFilterChip(gender == "female", { gender = "female" }, "أنثى")
                }
                StudentDateField("تاريخ الميلاد", dateOfBirth, onDate = { dateOfBirth = it })
                OutlinedTextField(schoolGrade, { schoolGrade = it }, label = { Text("المرحلة / الصف") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (student == null) {
                    val activeHalaqas = halaqas.filter { it.optBoolean("active", true) }
                    if (masterReady && activeHalaqas.isEmpty()) {
                        StateNotice("لم تُحمَّل الحلقات بعد؛ افتح التطبيق مرة بالإنترنت ثم أعد المحاولة.", "warning")
                    } else {
                        StudentNamedDropdown(
                            label = "الحلقة / البرنامج",
                            selectedId = halaqaId,
                            items = activeHalaqas,
                            onSelected = { halaqaId = it; categoryId = ""; secondaryHalaqaIds = secondaryHalaqaIds - it },
                        )
                    }
                } else Text("النشاط الأساسي: " + (currentScope?.optString("name") ?: "غير متاح"), style = MaterialTheme.typography.bodyMedium)
                if (programScope && currentScope?.optBoolean("allow_secondary_members", true) == true && openExistingEnrollment != null) {
                    OutlinedButton(enabled = !saving, onClick = { openExistingEnrollment(halaqaId) }) { Text("تسجيل طالب موجود") }
                }
                Text("الحلقات والبرامج الإضافية", style = MaterialTheme.typography.labelLarge)
                Text(
                    "يمكن للطالب البقاء في حلقته الأساسية والمشاركة في التجويد أو التلاوة أو الدورات الأخرى دون تكرار سجله.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val secondaryIds = StudentEnrollmentRules.additionalScopes(halaqaId, halaqas.map(::enrollmentScopeOf)).map { it.id }.toSet()
                val secondaryOptions = halaqas.filter { it.optString("id") in secondaryIds }
                if (secondaryOptions.isEmpty()) {
                    Text("لا توجد برامج إضافية متاحة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ResponsiveChipGrid(items = secondaryOptions, minItemWidth = 145.dp, maxColumns = 2) { row, itemModifier ->
                        val id = row.optString("id")
                        val type = when (row.optString("halaqa_type", "regular")) {
                            "tajweed", "tilawah" -> com.mohammedsamir.halaqati.plans.ProgramKindRules.TILAWAH_TAJWEED_LABEL
                            "training" -> "تأهيل محفظين"
                            "course" -> "دورة"
                            else -> "حلقة"
                        }
                        ProFilterChip(
                            selected = id in secondaryHalaqaIds,
                            onClick = { secondaryHalaqaIds = if (id in secondaryHalaqaIds) secondaryHalaqaIds - id else secondaryHalaqaIds + id },
                            label = "$type · ${row.optString("name", "برنامج")}",
                            modifier = itemModifier.fillMaxWidth(),
                            showCheckIcon = true,
                        )
                    }
                }
                StudentNamedDropdown(
                    label = "الفئة", selectedId = categoryId, items = visibleCategories, allowEmpty = true,
                    onSelected = { categoryId = it },
                )
                if (!programScope) {
                    Text("المسار", style = MaterialTheme.typography.labelLarge)
                    if (student == null) {
                        ResponsiveChipGrid(items = listOf("general_hifz" to "الحفظ العام", "tathbit" to "التثبيت"), minItemWidth = 130.dp, maxColumns = 2) { pair, itemModifier ->
                            ProFilterChip(track == pair.first, { track = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                    } else Text("${if (track == "tathbit") "التثبيت" else "الحفظ العام"} · غيّر المسار من ملف الطالب واعتماد الختم")
                }
                if (!programScope) {
                    Text("الحالة", style = MaterialTheme.typography.labelLarge)
                    if (student == null) {
                        ResponsiveChipGrid(items = listOf("active" to "نشط", "inactive" to "غير نشط", "suspended" to "موقوف", "withdrawn" to "منسحب"), minItemWidth = 105.dp, maxColumns = 2) { pair, itemModifier ->
                            ProFilterChip(status == pair.first, { status = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                    } else Text("${studentStatusAr(status)} · غيّر الحالة من إدارة حالة الطالب")
                }
                StudentDateField("تاريخ الالتحاق", enrollmentDate, onDate = { enrollmentDate = it })
                OutlinedTextField(programName, { programName = it }, label = { Text("البرنامج") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                StateNotice("ارتباطات أولياء الأمور تُعتمد من طلبات الاعتماد. بيانات التواصل أدناه لا تُنشئ ارتباطًا.", "info")
                OutlinedTextField(guardianPhone, { guardianPhone = it }, label = { Text("جوال ولي الأمر") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(guardianEmail, { guardianEmail = it }, label = { Text("بريد ولي الأمر") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(address, { address = it }, label = { Text("العنوان") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("ملاحظات") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                val photoContext = androidx.compose.ui.platform.LocalContext.current
                val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
                    if (uri != null) com.mohammedsamir.halaqati.documents.DocumentImageEncoder.uriJpeg(photoContext, uri, squareCrop = true)?.let { photoPath = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    com.mohammedsamir.halaqati.ui.components.StudentAvatar(photoPath, fullName.ifBlank { "طالب" }, 56.dp)
                    OutlinedButton(onClick = { photoPicker.launch("image/*") }) { Text(if (photoPath.isBlank()) "إضافة صورة" else "تغيير الصورة") }
                    if (photoPath.isNotBlank()) TextButton(onClick = { photoPath = "" }) { Text("إزالة") }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && masterReady && currentScope != null && fullName.trim().length >= 2 && halaqaId.isNotBlank(),
                onClick = {
                    saving = true
                    scope.launch {
                        try {
                            val payload = JSONObject()
                                .put("full_name", fullName.trim())
                                .putNullableUi("national_id", nationalId)
                                .putNullableUi("phone", phone)
                                .putNullableUi("school_grade", schoolGrade)
                                .putNullableUi("date_of_birth", dateOfBirth)
                                .putNullableUi("gender", gender)
                                .putNullableUi("guardian_phone", guardianPhone)
                                .putNullableUi("guardian_email", guardianEmail)
                                .put("halaqa_id", halaqaId)
                                .put("category_id", categoryId.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                                .putNullableUi("enrollment_date", enrollmentDate)
                                .putNullableUi("program_name", programName)
                                .putNullableUi("address", address)
                                .putNullableUi("notes", notes)
                            if (student == null) payload.put("status", status)
                            if (!programScope && student == null) payload.put("track_code", track)
                            else if (student == null) payload.put("track_code", JSONObject.NULL)
                                .put("target_pages_weekly", 0).put("target_review_pages_weekly", 0)
                            payload.put("photo_path", if (photoPath.isNotBlank()) photoPath else JSONObject.NULL)
                            withContext(Dispatchers.IO) {
                                val studentId = draftStudentId
                                val added = secondaryHalaqaIds - initialSecondaryHalaqaIds - halaqaId
                                if (student == null && AppGraph.repo.online()) {
                                    AppGraph.repo.registerStudentConfirmed(payload.put("id", studentId), added)
                                } else {
                                    if (student == null) {
                                        AppGraph.repo.write("students", payload.put("id", studentId), onConflict = "id", dedupe = "student-create:$studentId")
                                    } else {
                                        AppGraph.repo.patch("students", "id=eq.${student.id}", payload, dedupe = "student-full-edit:${student.id}")
                                    }
                                    AppGraph.repo.saveStudentSecondaryMemberships(
                                        studentId, addedHalaqaIds = added,
                                        removedHalaqaIds = initialSecondaryHalaqaIds - secondaryHalaqaIds - halaqaId,
                                        confirmed = student != null,
                                    )
                                }
                            }
                            onSaved()
                        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { error = e.message ?: "تعذر حفظ بيانات الطالب" }
                        finally { saving = false }
                    }
                },
            ) { Text(if (saving) "جاري الحفظ…" else if (AppGraph.repo.online()) "حفظ" else "حفظ محليًا") }
        },
        dismissButton = { TextButton(onClick = close, enabled = !saving) { Text("إلغاء") } },
    )
}

@Composable
private fun StudentNamedDropdown(
    label: String,
    selectedId: String,
    items: List<JSONObject>,
    allowEmpty: Boolean = false,
    onSelected: (String) -> Unit,
) {
    HalaqatiLazySelectField(
        label = label,
        selectedKey = selectedId,
        options = items.map { it.optString("id") to it.optString("name", label) },
        onSelected = onSelected,
        modifier = Modifier.fillMaxWidth(),
        allowEmpty = allowEmpty,
        emptyOptionLabel = "بدون $label",
        searchable = items.size > 12,
    )
}

@Composable
private fun StudentDateField(label: String, value: String, onDate: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = {}, readOnly = true, label = { Text(label) },
        placeholder = { Text("اختر التاريخ") },
        trailingIcon = {
            IconButton(onClick = { open = true }, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                Icon(Icons.Default.CalendarMonth, contentDescription = label)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    if (open) {
        val initialMillis = remember(value) {
            runCatching { LocalDate.parse(value).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        onDate(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString())
                    }
                    open = false
                }) { Text("اختيار") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("إلغاء") } },
        ) { DatePicker(state = picker) }
    }
}

private fun JSONObject.putNullableUi(key: String, value: String): JSONObject = apply {
    put(key, value.trim().takeIf { it.isNotBlank() } ?: JSONObject.NULL)
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun StudentMiniMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StudentDetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}

private fun jsonText(row: JSONObject?, key: String): String {
    if (row == null || !row.has(key) || row.isNull(key)) return "—"
    return row.optString(key).takeUnless { it.isBlank() || it == "null" } ?: "—"
}

private fun activityTypeAr(value: String): String = when (value) {
    "tathbit" -> "تثبيت"
    "new_hifz" -> "حفظ جديد"
    "review_near" -> "مراجعة قريبة"
    "review_far" -> "مراجعة بعيدة"
    "sard" -> "سرد"
    "tilawah" -> "تلاوة"
    "test" -> "اختبار"
    else -> value
}

private fun nullableInt(row: JSONObject, key: String): Int? =
    if (!row.has(key) || row.isNull(key)) null else row.optInt(key).takeIf { it > 0 }

private fun studentStatusAr(status: String): String = when (status) {
    "active" -> "نشط"
    "inactive" -> "غير نشط"
    "suspended" -> "موقوف"
    "withdrawn" -> "منسحب"
    else -> status
}

@Composable
fun SessionsScreen(
    pending: Int,
    onRefresh: () -> Unit,
    openTodayOnLaunch: Boolean = false,
    role: String = "",
    onOpenSyncCenter: (() -> Unit)? = null,
    openStudentProfile: ((String) -> Unit)? = null,
    vm: com.mohammedsamir.halaqati.ui.sessions.SessionsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val vmState by vm.state.collectAsState()
    val rows = vmState.rows
    val students = vmState.students
    val halaqas = vmState.halaqas
    val sessionMembershipsByHalaqa = vmState.membershipsByHalaqa
    val loading = vmState.loading
    var add by remember { mutableStateOf(false) }
    // RC32: the open session, the list position and the expanded months survive leaving the screen (student profile,
    // another tab and back) so closing a session returns to the same place instead of the top of the list.
    val currentUserId = remember { AppGraph.store.load()?.userId }
    var activeId by rememberSaveable(currentUserId) { mutableStateOf<String?>(null) }
    var lastOpenedHalaqaId by rememberSaveable(currentUserId) { mutableStateOf<String?>(null) }
    val addRequested by com.mohammedsamir.halaqati.ui.navigation.AddActionBus.requested.collectAsState()
    LaunchedEffect(addRequested) {
        if (addRequested == "session") {
            com.mohammedsamir.halaqati.ui.navigation.AddActionBus.consume()
            add = true
        }
    }
    val active: SessionRow? = activeId?.let { id -> rows.firstOrNull { it.id == id } }
    val sessionsListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var editingSession by remember { mutableStateOf<SessionRow?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vmState.message, vmState.lastUpdatedAt) {
        message = vmState.message
    }
    var deleteCandidate by remember { mutableStateOf<SessionRow?>(null) }
    var todayHalaqaPicker by remember { mutableStateOf(false) }
    var showDeletedSessions by remember { mutableStateOf(false) }
    var showSessionsMenu by remember { mutableStateOf(false) }

    fun reload(force: Boolean = false) {
        vm.reload(showArchived = showArchived, force = force)
    }

    var todaySessionChoices by remember { mutableStateOf<List<SessionRow>>(emptyList()) }
    var openingToday by remember { mutableStateOf(false) }

    suspend fun openTodayFor(halaqaId: String) {
        if (openingToday) return
        openingToday = true
        try {
            val today = LocalDate.now(java.time.ZoneId.of("Asia/Gaza")).toString()
            val owner = AppGraph.repo.currentUserId() ?: error("لا توجد جلسة مستخدم صالحة")
            val group = halaqas.firstOrNull { it.optString("id") == halaqaId && it.optBoolean("active", true) }
                ?: error("النشاط غير متاح")
            // Local-first: open an existing today session from Room immediately; confirm remotely only before creating a new one.
            val localExisting = withContext(Dispatchers.IO) {
                AppGraph.repo.sessions(forceRefresh = false)
                    .filter { it.halaqaId == halaqaId && it.date == today && it.status != "cancelled" && !it.archived }
            }
            val existing = if (localExisting.isNotEmpty() || !AppGraph.repo.online()) {
                localExisting
            } else {
                withContext(Dispatchers.IO) {
                    AppGraph.repo.sessions(forceRefresh = true)
                        .filter { it.halaqaId == halaqaId && it.date == today && it.status != "cancelled" && !it.archived }
                }
            }
            check(AppGraph.repo.currentUserId() == owner) { "تغير الحساب أثناء فتح الجلسة" }
            when (existing.size) {
                0 -> {
                    // An explicit start is a manual action, not an automatic schedule job.
                    // Reuse the same duplicate-safe local-first creation as the custom dialog.
                    val allowedTypes = SessionWorkflowRules.manualTypesForScope(group.optString("halaqa_type"))
                    val type = withContext(Dispatchers.IO) {
                        val fallback = allowedTypes.first()
                        if ("sard" !in allowedTypes && "review" !in allowedTypes) return@withContext fallback
                        val batch = runCatching { AppGraph.repo.planSnapshotsForDisplay(LocalDate.parse(today), forceRefresh = false) }.getOrNull()
                        val halaqaPlans = batch?.snapshots.orEmpty().filter { it.plan.halaqaId == halaqaId }
                        if (halaqaPlans.isEmpty()) return@withContext fallback
                        val scheduledKeys = halaqaPlans.flatMap { snap ->
                            snap.activities.filter { it.scheduledToday }.map { it.key }
                        }
                        val sardCount = scheduledKeys.count { it == "sard" }
                        val hifzCount = scheduledKeys.count { it == "hifz" || it == "tathbit" }
                        val reviewCount = scheduledKeys.count { it == "review" }
                        when {
                            sardCount > 0 && hifzCount == 0 && "sard" in allowedTypes -> "sard"
                            reviewCount > 0 && hifzCount == 0 && sardCount == 0 && "review" in allowedTypes -> "review"
                            else -> fallback
                        }
                    }
                    val opened = withContext(Dispatchers.IO) {
                        val id = AppGraph.repo.createSession(halaqaId, today, type, "جلسة اليوم")
                        AppGraph.repo.sessions().firstOrNull { it.id == id && !it.archived && it.status != "cancelled" }
                            ?: error("تعذر فتح الجلسة المحفوظة")
                    }
                    check(AppGraph.repo.currentUserId() == owner) { "تغير الحساب أثناء فتح الجلسة" }
                    showArchived = false
                    vm.upsertSessionRows(listOf(opened))
                    lastOpenedHalaqaId = opened.halaqaId
                    activeId = opened.id
                    message = null
                }
                1 -> {
                    val session = existing.single()
                    showArchived = false
                    vm.upsertSessionRows(listOf(session))
                    lastOpenedHalaqaId = session.halaqaId
                    activeId = session.id
                    message = null
                }
                else -> {
                    showArchived = false
                    vm.upsertSessionRows(existing)
                    todaySessionChoices = existing
                    message = null
                }
            }
        } finally { openingToday = false }
    }

    // RC25: work inside one halaqa, month by month.
    val savedScopes by AppGraph.halaqaScope.selected.collectAsState()
    // Admin session filtering is screen-local; never change the application's work mode.
    val adminScope = role == "admin"
    var adminSessionScope by rememberSaveable(currentUserId) { mutableStateOf<String?>(null) }
    fun selectSessionScope(id: String?) {
        if (adminScope) adminSessionScope = id else AppGraph.halaqaScope.select(currentUserId, id)
    }
    val activeHalaqaChoices = halaqas.filter { it.optBoolean("active", true) }.map { it.optString("id") to it.optString("name", "حلقة") }
    val halaqaScope = HalaqaScopeRules.resolve(role, activeHalaqaChoices.map { it.first }, if (adminScope) adminSessionScope else savedScopes[currentUserId])
    fun currentScopeId(): String? = HalaqaScopeRules.resolve(
        role,
        halaqas.filter { it.optBoolean("active", true) }.map { it.optString("id") },
        if (adminScope) adminSessionScope else AppGraph.halaqaScope.savedFor(currentUserId),
    ).selectedId
    var monthOverrides by rememberSaveable(
        halaqaScope.selectedId,
        stateSaver = androidx.compose.runtime.saveable.Saver<Map<MonthKey, Boolean>, List<String>>(
            save = { value -> value.map { (k, v) -> "${k.year}-${k.month}-$v" } },
            restore = { list ->
                list.mapNotNull { t ->
                    val p = t.split("-")
                    val y = p.getOrNull(0)?.toIntOrNull()
                    val m = p.getOrNull(1)?.toIntOrNull()
                    if (p.size == 3 && y != null && m != null) MonthKey(y, m) to (p[2] == "true") else null
                }.toMap()
            },
        ),
    ) { mutableStateOf<Map<MonthKey, Boolean>>(emptyMap()) }
    val sessionKind = rememberWorkKind()
    val sessionTypes by com.mohammedsamir.halaqati.data.WorkModeHolder.state.collectAsState()
    val scopedRows = if (halaqaScope.selectedId != null) rows.filter { it.halaqaId == halaqaScope.selectedId } else if (adminScope) rows else rows.filter {
        // RC27.10: halaqat and programs are listed apart; a program teacher only has program sessions.
        com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(sessionTypes.typeById[it.halaqaId]) ==
            (sessionKind == com.mohammedsamir.halaqati.plans.WorkMode.PROGRAM)
    }
    val monthGroups = remember(scopedRows) { MonthGrouping.group(scopedRows) { it.date } }
    val todayMonth = remember { MonthKey.parse(LocalDate.now().toString()) ?: MonthKey(2026, 1) }
    val defaultOpenMonths = remember(monthGroups, todayMonth) { MonthGrouping.defaultExpanded(monthGroups.map { it.key }, todayMonth) }

    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    var openedTodayOnLaunch by rememberSaveable(openTodayOnLaunch) { mutableStateOf(false) }
    LaunchedEffect(syncEpoch, showArchived, openTodayOnLaunch) {
        reload()
        if (openTodayOnLaunch && !showArchived && !openedTodayOnLaunch) {
            openedTodayOnLaunch = true
            val activeHalaqas = halaqas.filter { it.optBoolean("active", true) }
            val scopedId = currentScopeId()
            when (if (scopedId != null) -1 else activeHalaqas.size) {
                -1 -> runCatching { openTodayFor(scopedId.orEmpty()) }
                    .onFailure { message = it.message ?: "تعذر فتح جلسة اليوم" }
                0 -> message = "لا توجد حلقة مفعلة لفتح جلسة اليوم"
                1 -> runCatching { openTodayFor(activeHalaqas.first().optString("id")) }
                    .onFailure { message = it.message ?: "تعذر فتح جلسة اليوم" }
                else -> todayHalaqaPicker = true
            }
        }
    }

    fun openToday() {
        val activeHalaqas = halaqas.filter { it.optBoolean("active", true) }
        val scopedId = currentScopeId()
        when (if (scopedId != null) -1 else activeHalaqas.size) {
            -1 -> scope.launch {
                try { openTodayFor(scopedId.orEmpty()) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "تعذر فتح جلسة اليوم" }
            }
            0 -> message = "لا توجد حلقة مفعلة لفتح جلسة اليوم"
            1 -> scope.launch {
                try { openTodayFor(activeHalaqas.first().optString("id")) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "تعذر فتح جلسة اليوم" }
            }
            else -> todayHalaqaPicker = true
        }
    }

    active?.let { session ->
        SessionRosterScreen(
            session = session,
            scopedStudents = students.filter { it.halaqaId == session.halaqaId || it.id in sessionMembershipsByHalaqa[session.halaqaId].orEmpty() },
            programSession = halaqas.firstOrNull { it.optString("id") == session.halaqaId }
                ?.optString("halaqa_type").let { t -> !com.mohammedsamir.halaqati.plans.SmartPlanEligibility.isHalaqaType(t?.takeIf { it != "null" }) },
            pending = pending,
            close = {
                val returnHalaqaId = session.halaqaId.ifBlank { lastOpenedHalaqaId.orEmpty() }
                if (returnHalaqaId.isNotBlank()) {
                    lastOpenedHalaqaId = returnHalaqaId
                    selectSessionScope(returnHalaqaId)
                }
                activeId = null
            },
            onEditSession = { editingSession = it; activeId = null },
            onChanged = { scope.launch { reload() } },
            onSync = onRefresh,
            onOpenSyncCenter = onOpenSyncCenter,
            openStudentProfile = openStudentProfile,
        )
        return
    }

    if (showDeletedSessions) {
        DeletedSessionsDialog(
            halaqaNames = halaqas.associate { it.optString("id") to it.optString("name") },
            onDismiss = { showDeletedSessions = false },
            onRestored = { scope.launch { reload(force = true) } },
        )
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AppTopBar(
                title = "الجلسات",
                kicker = "الجلسات اليومية · سجل اللقاءات اليومية",
                onRefresh = {
                    scope.launch { reload(force = true) }
                    onRefresh()
                },
                pending = pending,
                headerStyle = HalaqatiHeaderStyle.Session,
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = HalaqatiUiTokens.ScreenHorizontal, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val unassignedCount = students.count { it.status == "active" && it.halaqaId.isNullOrBlank() }
                val scopeName = activeHalaqaChoices.firstOrNull { it.first == halaqaScope.selectedId }?.second ?: "كل الحلقات"
                // RC27.9: one compact row; every secondary tool lives in a popup menu instead of taking half the page.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = ::openToday,
                        enabled = !openingToday && !loading,
                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.ActionHeight),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(7.dp))
                        Text(if (openingToday) "جارٍ فتح الجلسة…" else "ابدأ جلسة اليوم", fontWeight = FontWeight.Bold)
                    }
                    BadgedBox(badge = { if (unassignedCount > 0) Badge { Text(unassignedCount.toString()) } }) {
                        FilledTonalIconButton(
                            onClick = { showSessionsMenu = true },
                            modifier = Modifier.size(HalaqatiUiTokens.ActionHeight),
                            shape = RoundedCornerShape(16.dp),
                        ) { Icon(Icons.Default.Tune, contentDescription = "أدوات الجلسات") }
                    }
                }
                AssistChip(
                    onClick = { showSessionsMenu = true },
                    label = { Text("$scopeName · " + if (showArchived) "الأرشيف" else "الجلسات الحالية", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
                )
                if (showSessionsMenu) {
                    ModalBottomSheet(onDismissRequest = { showSessionsMenu = false }) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).navigationBarsPadding(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("أدوات الجلسات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (halaqaScope.showSwitcher) {
                                HalaqaScopeBar(
                                    halaqas = activeHalaqaChoices,
                                    selectedId = halaqaScope.selectedId,
                                    onSelect = ::selectSessionScope,
                                )
                            }
                            if (!adminScope && halaqaScope.selectedId == null) WorkKindToggle()
                            ResponsiveChipGrid(
                                items = listOf(false to "الجلسات الحالية", true to "الأرشيف"),
                                minItemWidth = 130.dp,
                                maxColumns = 2,
                            ) { pair, itemModifier ->
                                ProFilterChip(showArchived == pair.first, { showArchived = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                            }
                            FilledTonalButton(
                                onClick = { showSessionsMenu = false; add = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.ActionHeight),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(7.dp))
                                Text("جلسة مخصصة")
                            }
                            if (role == "admin") {
                                OutlinedButton(
                                    onClick = { showSessionsMenu = false; showDeletedSessions = true },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.ActionHeight),
                                ) {
                                    Icon(Icons.Default.RestoreFromTrash, contentDescription = null)
                                    Spacer(Modifier.width(7.dp))
                                    Text("الجلسات المحذوفة (استعادة)")
                                }
                            }
                            if (showArchived) {
                                Text(
                                    "الجلسات المؤرشفة محفوظة ويمكن تعديل بياناتها أو استعادتها دون فقد سجلها.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (unassignedCount > 0) {
                                StateNotice("يوجد $unassignedCount طالب نشط غير مربوط بحلقة. لن يظهروا في أي جلسة حتى يتم ربطهم من بيانات الطالب.", "warning")
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
            message?.let {
                StateNotice(
                    it,
                    kind = if (it.startsWith("تم")) "success" else "error",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (loading && rows.isEmpty()) LoadingSkeleton(rows = 3, modifier = Modifier.padding(HalaqatiUiTokens.ScreenHorizontal))
            if (!loading && scopedRows.isEmpty() && !(halaqaScope.showOverview && !showArchived)) EmptyState(if (showArchived) "لا توجد جلسات مؤرشفة" else "لا توجد جلسات في هذه الحلقة حتى الآن")

            LazyColumn(
                state = sessionsListState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = HalaqatiUiTokens.ScreenHorizontal,
                    end = HalaqatiUiTokens.ScreenHorizontal,
                    top = 10.dp,
                    bottom = FabClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              if (halaqaScope.showOverview && !showArchived) {
                val overviewRows = HalaqaOverview.build(
                    activeHalaqaChoices.map { it.first },
                    rows.filterNot { it.archived }.map { OverviewSession(it.halaqaId, it.date) },
                    students.map { OverviewStudent(it.halaqaId, it.status == "active") },
                    LocalDate.now().toString(),
                ).map { row ->
                    // RC27.19: participants from other halaqat count toward a program's student number.
                    val own = students.filter { it.status == "active" && it.halaqaId == row.halaqaId }.map { it.id }
                    row.copy(studentCount = (own + sessionMembershipsByHalaqa[row.halaqaId].orEmpty()).toSet().size)
                }
                items(overviewRows, key = { "overview-" + it.halaqaId }, contentType = { "overview" }) { row ->
                    val halaqaJson = halaqas.firstOrNull { it.optString("id") == row.halaqaId }
                    HalaqaOverviewCard(
                        name = halaqaJson?.optString("name", "حلقة") ?: "حلقة",
                        row = row,
                        onOpen = { selectSessionScope(row.halaqaId) },
                    )
                }
              } else monthGroups.forEach { group ->
                val isOpen = monthOverrides[group.key] ?: (group.key in defaultOpenMonths)
                item(key = "month-" + group.key.year + "-" + group.key.month, contentType = "month") {
                    MonthSectionHeader(
                        label = group.key.label(),
                        summary = "${group.items.size} جلسة",
                        expanded = isOpen,
                        onToggle = { monthOverrides = monthOverrides + (group.key to !isOpen) },
                    )
                }
                if (isOpen) items(group.items, key = { it.id }, contentType = { "session" }) { session ->
                    androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
GoldenSessionCard(
                        session = session,
                        onClick = {
                            if (!session.archived) {
                                lastOpenedHalaqaId = session.halaqaId
                                activeId = session.id
                            } else {
                                editingSession = session
                            }
                        },
                        onEdit = { editingSession = session },
                        onArchive = {
                            scope.launch {
                                com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.setSessionArchived(session, true) } }
                                    .onSuccess { message = "تمت أرشفة الجلسة"; reload(); onRefresh() }
                                    .onFailure { message = it.message ?: "تعذر أرشفة الجلسة" }
                            }
                        },
                        onRestore = {
                            scope.launch {
                                com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.restoreSession(session) } }
                                    .onSuccess { message = "تمت استعادة الجلسة"; reload(); onRefresh() }
                                    .onFailure { message = it.message ?: "تعذر استعادة الجلسة" }
                            }
                        },
                        onDelete = { deleteCandidate = session },
                    )
}
                }
              }
            }
        }
        val sessionsFabExpanded by remember(sessionsListState) {
            derivedStateOf { !sessionsListState.canScrollBackward }
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
            border = BorderStroke(1.2.dp, HalaqatiDesignColors.AntiqueGold),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = FabMargin, bottom = FabMargin),
        ) {
            ExtendedFloatingActionButton(
                onClick = { add = true },
                expanded = sessionsFabExpanded,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "جلسة جديدة",
                        tint = HalaqatiDesignColors.AntiqueGold,
                    )
                },
                text = {
                    Text(
                        text = "جلسة جديدة",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                },
                containerColor = HalaqatiDesignColors.Hero,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = FabClearance),
        )
    }

    if (todayHalaqaPicker) {
        HalaqatiLazySelectSheet(
            title = "اختر الحلقة لجلسة اليوم",
            selectedKey = null,
            options = halaqas.filter { it.optBoolean("active", true) }.map { it.optString("id") to it.optString("name", "حلقة") },
            searchable = halaqas.size > 10,
            onDismiss = { todayHalaqaPicker = false },
            onSelected = { id ->
                todayHalaqaPicker = false
                scope.launch {
                    try { openTodayFor(id) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { message = e.message ?: "تعذر فتح جلسة اليوم" }
                }
            },
        )
    }

    if (todaySessionChoices.isNotEmpty()) {
        HalaqatiAlertDialog(
            onDismissRequest = { todaySessionChoices = emptyList() },
            title = { Text("اختر جلسة اليوم") },
            text = {
                Column {
                    todaySessionChoices.forEach { session ->
                        TextButton(onClick = {
                            lastOpenedHalaqaId = session.halaqaId
                            activeId = session.id
                            todaySessionChoices = emptyList()
                        }) { Text(session.title.ifBlank { sessionTypeAr(session.type) }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { todaySessionChoices = emptyList() }) { Text("إلغاء") } },
        )
    }

    if (add) {
        NewSessionDialog(
            halaqas = halaqas,
            initialHalaqaId = currentScopeId(),
            close = { add = false },
            save = { halaqaId, date, type, title ->
                scope.launch {
                    try {
                        val sessionId = withContext(Dispatchers.IO) {
                            AppGraph.repo.createSession(halaqaId, date, type, title)
                        }
                        add = false
                        showArchived = false
                        reload()
                        lastOpenedHalaqaId = halaqaId
                        activeId = sessionId
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = e.message ?: "تعذر إنشاء الجلسة"
                    }
                }
            },
        )
    }

    editingSession?.let { session ->
        EditSessionDialog(
            session = session,
            halaqas = halaqas,
            close = { editingSession = null },
            save = { halaqaId, date, type, title, notes ->
                scope.launch {
                    try {
                        val updated = withContext(Dispatchers.IO) {
                            AppGraph.repo.updateSessionDetails(session, halaqaId, date, type, title, notes)
                        }
                        vm.replaceSessionRow(updated, showArchived)
                        editingSession = null
                        message = "تم تعديل بيانات الجلسة وتحديث ارتباطها بالخطط الشهرية"
                        onRefresh()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = e.message ?: "تعذر تعديل بيانات الجلسة"
                    }
                }
            },
        )
    }

    deleteCandidate?.let { session ->
        HalaqatiAlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("حذف الجلسة") },
            text = { Text("تبقى الجلسة في القائمة حتى يؤكد الخادم حذفها. إذا كان فيها حضور أو تسميع أو ملاحظات محفوظة، استخدم الأرشفة.") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteCandidate = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { AppGraph.repo.deleteSession(session.id) }
                                message = "أُضيف طلب الحذف إلى المزامنة"
                                onRefresh()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = e.message ?: "تعذر إرسال طلب الحذف"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
internal fun GoldenStudentCard(
    student: Student,
    halaqaName: String?,
    categoryName: String?,
    secondaryHalaqaNames: List<String>,
    snapshot: PlanSnapshot?,
    monthStats: JSONObject?,
    programContext: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenProfile: () -> Unit,
    onRecitation: () -> Unit,
    onPlan: () -> Unit,
    onEdit: () -> Unit,
    readOnly: Boolean = false,
    localPreview: Boolean = false,
) {
    // RC27.47: guardians are linked by national id + birth date, so an active student without them is flagged.
    val missingGuardianData = student.status == "active" && (student.nationalId.isNullOrBlank() || student.dateOfBirth.isNullOrBlank())
    val isTathbit = com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track)
    Card(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth().calmContentSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        border = com.mohammedsamir.halaqati.ui.theme.cardHairline()
            ?: androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 80.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                com.mohammedsamir.halaqati.ui.components.StudentAvatar(student.photoPath, student.fullName, 48.dp, localPreferences = if (localPreview) com.mohammedsamir.halaqati.data.UiPreferences.defaults() else null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.mohammedsamir.halaqati.ui.components.OneLineName(
                            student.fullName,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (missingGuardianData) {
                            Icon(Icons.Default.Info, contentDescription = "الهوية أو تاريخ الميلاد غير مكتمل", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                        }
                    }
                    // Same three facts as before (track · halaqa · extra programs), now split into a chip row and a quiet line.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val chipBg = if (isTathbit) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
                        val chipFg = if (isTathbit) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                        Surface(color = chipBg, contentColor = chipFg, shape = RoundedCornerShape(11.dp)) {
                            Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(if (isTathbit) Icons.Default.PushPin else Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(if (programContext) "مشارك في برنامج" else if (isTathbit) "التثبيت" else "الحفظ العام", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        if (secondaryHalaqaNames.isNotEmpty()) {
                            Text(
                                "+${secondaryHalaqaNames.size} برنامج",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val quietLine = buildList {
                        halaqaName?.takeIf(String::isNotBlank)?.let(::add)
                    }.joinToString(" · ")
                    if (quietLine.isNotBlank()) {
                        Text(quietLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (student.status != "active") StatusPill(studentStatusAr(student.status), kind = "info")
                }
                snapshot?.progress?.let { progress -> StudentPlanRing(progress.percentage) }
                IconButton(onClick = onToggle, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (expanded) "طي تفاصيل الطالب" else "فتح تفاصيل الطالب")
                }
            }

            AnimatedVisibility(visible = expanded, enter = motionEnter(fadeIn() + expandVertically()), exit = motionExit(fadeOut() + shrinkVertically())) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (missingGuardianData) {
                        StatusPill(
                            listOfNotNull("الهوية".takeIf { student.nationalId.isNullOrBlank() }, "تاريخ الميلاد".takeIf { student.dateOfBirth.isNullOrBlank() })
                                .joinToString(" و", prefix = "ناقص: "),
                            kind = "warning",
                        )
                    }

                    snapshot?.progress?.let { progress ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("المنجز ${plainNumber(progress.completed)} ص", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
                                Text("المطلوب حتى اليوم ${plainNumber(progress.plannedByToday)} ص", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            com.mohammedsamir.halaqati.ui.components.NourProgress((progress.percentage / 100.0).coerceIn(0.0, 1.0).toFloat())
                        }
                    }

                    Text(
                        buildList {
                            categoryName?.takeIf(String::isNotBlank)?.let { add("الفئة: $it") }
                            studentAge(student.dateOfBirth)?.let { add("العمر: $it سنة") }
                            if (secondaryHalaqaNames.isNotEmpty()) add("البرامج: ${secondaryHalaqaNames.joinToString("، ")}")
                        }.joinToString(" · ").ifBlank { "لا توجد تفاصيل إضافية" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    monthStats?.let { stats ->
                        val hifz = stats.optDouble("hifz_pages", 0.0)
                        val tathbit = stats.optDouble("tathbit_pages", 0.0)
                        val review = stats.optDouble("review_pages", 0.0)
                        val absence = stats.optInt("absent", 0)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!programContext) {
                                StudentStatTile(if (isTathbit) "تثبيت" else "حفظ", "${plainNumber(if (isTathbit) tathbit else hifz)} ص", Modifier.weight(1f))
                                if (!isTathbit) StudentStatTile("مراجعة", "${plainNumber(review)} ص", Modifier.weight(1f))
                            } else {
                                val pages = stats.optDouble("tilawah_pages", 0.0)
                                StudentStatTile("التلاوة", if (pages > 0) "${plainNumber(pages)} ص" else "—", Modifier.weight(1f))
                            }
                            StudentStatTile("غياب", if (programContext && stats.optInt("sessions", 0) == 0) "—" else "$absence", Modifier.weight(1f))
                        }
                    }
                    // RC53: the supervisor only follows students; recitation and editing belong to the teacher.
                    if (!readOnly) Button(onClick = onRecitation, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (programContext) "جلسة التلاوة أو الاختبار" else "تسميع اليوم") }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        TextButton(onClick = onOpenProfile, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("الملف الشخصي", maxLines = 1)
                        }
                        if (!readOnly && !programContext) TextButton(onClick = onPlan, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Assignment, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("الخطة", maxLines = 1)
                        }
                    }
                    if (!readOnly) TextButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تعديل بيانات الطالب والانتساب")
                    }
                }
            }
        }
    }
}

/** Purely visual: the plan completion percentage (progress.percentage) drawn as a ring, with the "الخطة" caption. */
@Composable
private fun StudentPlanRing(percentage: Double) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val color = MaterialTheme.colorScheme.primary
    val fraction = (percentage / 100.0).coerceIn(0.0, 1.0).toFloat()
    // The ring grows with the system font scale (capped) so the percentage never overflows it.
    val ringSize = 44.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    val label = "الخطة ${plainNumber(percentage)}%"
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = 52.dp).studentCardSemantics(label),
    ) {
        Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 5.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val topLeft = androidx.compose.ui.geometry.Offset(stroke.width / 2, stroke.width / 2)
                val area = androidx.compose.ui.geometry.Size(size.width - stroke.width, size.height - stroke.width)
                drawArc(track, 0f, 360f, false, topLeft, area, style = stroke)
                if (fraction > 0f) drawArc(color, -90f, 360f * fraction, false, topLeft, area, style = stroke)
            }
            Text("${plainNumber(percentage)}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Text("الخطة", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

private fun Modifier.studentCardSemantics(description: String): Modifier =
    this.then(Modifier.semantics(mergeDescendants = true) { contentDescription = description })

@Composable
private fun StudentStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

private fun studentAge(dateOfBirth: String?): Int? {
    val dob = dateOfBirth?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() } ?: return null
    return Period.between(dob, LocalDate.now()).years.takeIf { it in 3..100 }
}

@Composable
internal fun GoldenSessionCard(
    session: SessionRow,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember(session.id) { mutableStateOf(false) }
    val displayStatus = SessionWorkflowRules.displayStatus(session.status, session.date, session.archived, LocalDate.now(GazaTime.zone))
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            com.mohammedsamir.halaqati.ui.components.GoldenNavIcon(
                key = "sessions",
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(session.title.ifBlank { "جلسة اليوم — ${sessionTypeAr(session.type)}" }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    buildList {
                        add(session.date)
                        add(sessionTypeAr(session.type))
                        add(displayStatus)
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (session.notes.isNotBlank()) {
                    Text(session.notes, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "خيارات الجلسة")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("تعديل بيانات الجلسة") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuExpanded = false; onEdit() },
                    )
                    if (session.archived) {
                        DropdownMenuItem(
                            text = { Text("استعادة الجلسة") },
                            leadingIcon = { Icon(Icons.Default.Restore, null) },
                            onClick = { menuExpanded = false; onRestore() },
                        )
                    } else {
                        DropdownMenuItem(text = { Text("أرشفة الجلسة") }, leadingIcon = { Icon(Icons.Default.Archive, null) }, onClick = { menuExpanded = false; onArchive() })
                    }
                    DropdownMenuItem(text = { Text("حذف الجلسة") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menuExpanded = false; onDelete() })
                }
            }
        }
    }
}

fun sessionTypeAr(type: String) = when (type) {
    "tasmee" -> "تسميع"
    "sard" -> "سرد"
    "review" -> "مراجعة"
    "test" -> "اختبار"
    "tajweed", "tilawah" -> com.mohammedsamir.halaqati.plans.ProgramKindRules.TILAWAH_TAJWEED_LABEL
    "lesson" -> "نشاط تربوي"
    "other" -> "أخرى"
    else -> type
}

@Composable
private fun NewSessionDialog(
    halaqas: List<JSONObject>,
    initialHalaqaId: String?,
    close: () -> Unit,
    save: (String, String, String, String) -> Unit,
) {
    val halaqaOptions = halaqas.filter { it.optBoolean("active", true) }
        .map { it.optString("id") to it.optString("name").ifBlank { "حلقة" } }
    var halaqaId by remember(halaqas, initialHalaqaId) {
        mutableStateOf(if (initialHalaqaId != null) initialHalaqaId.takeIf { id -> halaqaOptions.any { it.first == id } }.orEmpty() else halaqaOptions.singleOrNull()?.first.orEmpty())
    }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var preferredType by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    val selectedHalaqaType = halaqas.firstOrNull { it.optString("id") == halaqaId }?.optString("halaqa_type")
    val types = SessionWorkflowRules.manualTypesForScope(selectedHalaqaType)
    val type = preferredType?.takeIf { it in types } ?: types.first()

    androidx.compose.ui.window.Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .heightIn(max = 720.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Session) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconTint = Color.White,
                            iconVector = Icons.Default.EventAvailable,
                            sizeDp = 40.dp,
                            iconSizeDp = 21.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "جلسة جديدة",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "اختر الحلقة والتاريخ ونوع النشاط",
                                style = MaterialTheme.typography.bodySmall,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = close,
                            modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق",
                                tint = Color.White,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(id = com.mohammedsamir.halaqati.R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(8.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HalaqatiLazySelectField(
                        label = "الحلقة / البرنامج",
                        selectedKey = halaqaId,
                        options = halaqaOptions,
                        onSelected = { halaqaId = it; preferredType = null },
                        modifier = Modifier.fillMaxWidth(),
                        searchable = halaqaOptions.size > 8,
                    )
                    HalaqatiDateField("تاريخ الجلسة", date, { showDatePicker = true }, Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("العنوان (اختياري)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("نوع الجلسة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            if (com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(selectedHalaqaType))
                                "أنشطة البرنامج مستقلة عن خطة التحفيظ."
                            else "اختر نشاطًا من أنشطة الحلقة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ResponsiveChipGrid(items = types, minItemWidth = 125.dp, maxColumns = 2) { value, itemModifier ->
                        ProFilterChip(
                            selected = type == value,
                            onClick = { preferredType = value },
                            label = sessionTypeAr(value),
                            modifier = itemModifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                            showCheckIcon = false,
                        )
                    }
                    if (date != LocalDate.now()) {
                        StateNotice(
                            if (date.isAfter(LocalDate.now())) "تاريخ مستقبلي؛ تُحفظ الجلسة في السجل وفق حالة الخادم."
                            else "جلسة بتاريخ سابق؛ راجع التاريخ قبل الحفظ.",
                            kind = "info",
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { save(halaqaId, date.toString(), type, title.trim()) },
                        enabled = halaqaId.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HalaqatiDesignColors.Hero,
                            contentColor = Color.White,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        border = if (halaqaId.isNotBlank()) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("حفظ وفتح", fontWeight = FontWeight.Bold)
                    }
                    TextButton(
                        onClick = close,
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    ) {
                        Text("إلغاء", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    if (showDatePicker) {
        HalaqatiDatePickerDialog(date, "اختر تاريخ الجلسة", { showDatePicker = false }) { date = it; showDatePicker = false }
    }
}

@Composable
private fun EditSessionDialog(
    session: SessionRow,
    halaqas: List<JSONObject>,
    close: () -> Unit,
    save: (String, String, String, String, String) -> Unit,
) {
    var halaqaId by remember(session.id) { mutableStateOf(session.halaqaId) }
    var date by remember(session.id) { mutableStateOf(runCatching { LocalDate.parse(session.date) }.getOrDefault(LocalDate.now())) }
    var type by remember(session.id) { mutableStateOf(session.type) }
    var title by remember(session.id) { mutableStateOf(session.title) }
    var notes by remember(session.id) { mutableStateOf(session.notes) }
    var showDatePicker by remember(session.id) { mutableStateOf(false) }
    val selectedType = halaqas.firstOrNull { it.optString("id") == halaqaId }?.optString("halaqa_type")
    val baseTypes = SessionWorkflowRules.manualTypesForScope(selectedType)
    val types = if (halaqaId == session.halaqaId) (baseTypes + session.type).distinct() else baseTypes
    val selectedTypeValue = type.takeIf { it in types } ?: types.first()
    val halaqaOptions = halaqas.filter { it.optBoolean("active", true) || it.optString("id") == session.halaqaId }
        .map { it.optString("id") to it.optString("name").ifBlank { "حلقة" } }

    HalaqatiAlertDialog(
        onDismissRequest = close,
        title = { Text(if (session.archived) "تعديل جلسة مؤرشفة" else "تعديل بيانات الجلسة") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiLazySelectField("الحلقة / البرنامج", halaqaId, halaqaOptions, { halaqaId = it }, Modifier.fillMaxWidth(), searchable = halaqaOptions.size > 8)
                HalaqatiDateField("تاريخ الجلسة", date, { showDatePicker = true }, Modifier.fillMaxWidth())
                Text("نوع الجلسة", style = MaterialTheme.typography.labelLarge)
                ResponsiveChipGrid(items = types, minItemWidth = 125.dp, maxColumns = 2) { value, itemModifier ->
                    ProFilterChip(selectedTypeValue == value, { type = value }, sessionTypeAr(value), itemModifier.fillMaxWidth(), showCheckIcon = false)
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("عنوان الجلسة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("ملاحظات الجلسة") }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 180.dp), minLines = 3, maxLines = 6)
                StateNotice("تغيير نوع الجلسة أو نشاطها بعد تسجيل بيانات يحتاج مراجعة الخادم. لا تُنقل بيانات الطلاب تلقائيًا إلى نشاط آخر.", kind = "info")
            }
        },
        confirmButton = { Button(onClick = { save(halaqaId, date.toString(), selectedTypeValue, title.trim(), notes.trim()) }, enabled = halaqaId.isNotBlank()) { Text("حفظ التعديلات") } },
        dismissButton = { TextButton(onClick = close) { Text("إلغاء") } },
    )
    if (showDatePicker) {
        HalaqatiDatePickerDialog(date, "اختر تاريخ الجلسة", { showDatePicker = false }) { date = it; showDatePicker = false }
    }
}

private data class SessionRecitationTarget(
    val student: Student,
    val activityType: String? = null,
    val snapshot: PlanSnapshot? = null,
    val existing: RecitationRow? = null,
    val prefillPageRange: IntRange? = null,
    val prefillExactRange: Pair<QuranLocation, QuranLocation>? = null,
    val openMushafDirectly: Boolean = false,
)

private data class SessionRosterLoad(
    val attendance: Map<String, AttendanceRow>,
    val notes: Map<String, DailyNoteRow>,
    val recitations: Map<String, List<RecitationRow>>,
    val queue: List<OfflineQueue.SnapshotItem>,
    val plans: Map<String, List<PlanSnapshot>>,
    val incompletePlanStudents: Set<String> = emptySet(),
    val plansUnavailable: Boolean = false,
)

@Composable
internal fun SessionRosterScreen(
    session: SessionRow,
    scopedStudents: List<Student>,
    programSession: Boolean = false,
    pending: Int,
    close: () -> Unit,
    onEditSession: (SessionRow) -> Unit,
    onChanged: () -> Unit,
    onSync: () -> Unit,
    onOpenSyncCenter: (() -> Unit)?,
    openStudentProfile: ((String) -> Unit)? = null,
) {
    // RC27.9: the halaqa decides the kind of session; programs never offer hifz/sard/review or smart plans.
    val educational = session.type == "lesson"
    val usesRecitation = SessionWorkflowRules.usesRecitationTools(session.type)
    val isProgramSession = programSession || session.type in setOf("tajweed", "tilawah") || !usesRecitation
    val today = LocalDate.now(GazaTime.zone)
    val displayStatus = SessionWorkflowRules.displayStatus(session.status, session.date, session.archived, today)
    val editable = SessionWorkflowRules.canRecord(session.status, session.archived, session.date, today)
    val activityDoneLabel = if (educational) "تم تقييمه" else if (isProgramSession) "نشاط مسجل" else "سُمّع"
    val activityMissingLabel = if (educational) "بانتظار التقييم" else if (isProgramSession) "لم يسجل نشاطًا" else "لم يُسمّع"
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selected by remember { mutableStateOf<SessionRecitationTarget?>(null) }
    var noteStudent by remember { mutableStateOf<Student?>(null) }
    var attendanceDetails by remember { mutableStateOf<Pair<Student, String>?>(null) }
    var attendance by remember { mutableStateOf<Map<String, AttendanceRow>>(emptyMap()) }
    var educationScores by remember(session.id) { mutableStateOf<Map<String, Map<String, Int>>>(emptyMap()) }
    var educationReady by remember(session.id) { mutableStateOf(false) }
    var educationError by remember(session.id) { mutableStateOf<String?>(null) }
    var savingEducation by remember(session.id) { mutableStateOf<Set<String>>(emptySet()) }
    var savingAttendance by remember(session.id) { mutableStateOf<Set<String>>(emptySet()) }
    var bulkEducationIds by remember(session.id) { mutableStateOf<Set<String>?>(null) }
    var bulkEducationScore by remember(session.id) { mutableStateOf<Int?>(null) }
    var notes by remember { mutableStateOf<Map<String, DailyNoteRow>>(emptyMap()) }
    var recitations by remember { mutableStateOf<Map<String, List<RecitationRow>>>(emptyMap()) }
    // Historical evidence remains visible for a subsequently deactivated student.
    val students = scopedStudents.filter { student ->
        com.mohammedsamir.halaqati.data.StudentLifecycleRules.rosterVisible(student.status, !editable,
            student.id in attendance || student.id in recitations || student.id in notes || student.id in educationScores)
    }
    var planSnapshotsByStudent by remember(session.id, session.date, session.halaqaId, session.status, AppGraph.repo.currentUserId()) { mutableStateOf<Map<String, List<PlanSnapshot>>>(emptyMap()) }
    var planEvidenceUnavailable by remember(session.id) { mutableStateOf(false) }
    var incompletePlanStudents by remember(session.id) { mutableStateOf<Set<String>>(emptySet()) }
    var queuedStudents by remember { mutableStateOf<Set<String>>(emptySet()) }
    var blockedStudents by remember { mutableStateOf<Set<String>>(emptySet()) }
    var track by rememberSaveable(AppGraph.repo.currentUserId(), session.id) { mutableStateOf("all") }
    var statusFilter by rememberSaveable(AppGraph.repo.currentUserId(), session.id) { mutableStateOf("all") }
    var sortMode by rememberSaveable(AppGraph.repo.currentUserId(), session.id) { mutableStateOf("priority") }
    var query by rememberSaveable(AppGraph.repo.currentUserId(), session.id) { mutableStateOf("") }
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var closeConfirm by remember { mutableStateOf(false) }
    var transitionTarget by remember(session.id) { mutableStateOf<String?>(null) }
    var transitioning by remember(session.id) { mutableStateOf(false) }
    var expandedStudentId by rememberSaveable(AppGraph.repo.currentUserId(), session.id) { mutableStateOf<String?>(null) }
    val rosterListState = key(AppGraph.repo.currentUserId(), session.id) { androidx.compose.foundation.lazy.rememberLazyListState() }
    val studentListState = key(AppGraph.repo.currentUserId(), session.id) { androidx.compose.foundation.lazy.rememberLazyListState() }
    val studentPage = students.firstOrNull { it.id == expandedStudentId }
    LaunchedEffect(expandedStudentId) { if (expandedStudentId != null) studentListState.scrollToItem(0) }
    var searchFocusRequested by remember(session.id) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { if (!transitioning) {
        if (studentPage != null) expandedStudentId = null else close()
    } }

    var sessionFiltersOpen by rememberSaveable(AppGraph.repo.currentUserId(), session.id) { mutableStateOf(false) }
    var deleteRecitationTarget by remember { mutableStateOf<Pair<Student, RecitationRow>?>(null) }
    var hiddenRecitationIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var rosterReady by remember(session.id) { mutableStateOf(false) }
    val rosterHistoryIds = remember(students) { students.map { it.id }.distinct().sorted() }
    var recentRecsByStudent by remember(session.id) { mutableStateOf<Map<String, List<RecitationRow>>>(emptyMap()) }
    LaunchedEffect(session.id, rosterHistoryIds, session.type, editable, isProgramSession) {
        if (!isProgramSession && editable && session.type != "test" && rosterHistoryIds.isNotEmpty()) {
            val loaded = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    val out = mutableListOf<RecitationRow>()
                    rosterHistoryIds.chunked(60).forEach { chunk ->
                        val rows = AppGraph.repo.table(
                            "recitation_entries",
                            "select=id,session_id,student_id,activity_type,start_page,end_page,start_surah,start_ayah,end_surah,end_ayah,pages_count,evaluation,safety_percentage,smart_plan_date,created_at&student_id=in.(${chunk.joinToString(",")})&order=created_at.desc&limit=500",
                            forceRefresh = false,
                            preferCache = true,
                        )
                        for (i in 0 until rows.length()) {
                            val obj = rows.optJSONObject(i) ?: continue
                            runCatching { RecitationRow.from(obj) }.getOrNull()?.let(out::add)
                        }
                    }
                    out.groupBy { it.studentId }
                }
            }.getOrDefault(emptyMap())
            recentRecsByStudent = loaded
        }
    }
    LaunchedEffect(session.id, rosterHistoryIds) {
        if (session.type in setOf("tilawah","tajweed") && editable && rosterHistoryIds.isNotEmpty()) {
            try { withContext(Dispatchers.IO) { AppGraph.repo.previousTilawahBatch(session.id, rosterHistoryIds) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Form exposes unavailable status and retry. */ }
        }
    }
    fun loadSessionPlans(forceRefresh: Boolean = false): com.mohammedsamir.halaqati.data.PlanDisplayBatch =
        AppGraph.repo.planSnapshotsForDisplay(LocalDate.parse(session.date), forceRefresh = forceRefresh)

    suspend fun loadRosterLocal(includePlans: Boolean = false) {
        val startedNs = System.nanoTime()
        try {
            val result = withContext(Dispatchers.IO) {
                val q = AppGraph.repo.sessionQueueSnapshot(session.id)
                val a = com.mohammedsamir.halaqati.ui.runCatchingCancellable { AppGraph.repo.attendanceForSession(session.id, allowNetwork = false, prefetchedQueue = q) }.getOrDefault(emptyMap())
                val n = com.mohammedsamir.halaqati.ui.runCatchingCancellable { AppGraph.repo.notesForSession(session.id, allowNetwork = false, prefetchedQueue = q) }.getOrDefault(emptyMap())
                val r = com.mohammedsamir.halaqati.ui.runCatchingCancellable { AppGraph.repo.recitationsForSession(session.id, allowNetwork = false, prefetchedQueue = q) }.getOrDefault(emptyMap())
                val batch = if (includePlans && !isProgramSession && editable) {
                    com.mohammedsamir.halaqati.ui.runCatchingCancellable { loadSessionPlans() }.getOrNull()
                } else null
                val plans = batch?.snapshots.orEmpty().filter { it.plan.halaqaId == session.halaqaId }.groupBy { it.student.id }
                SessionRosterLoad(a, n, r, q, plans, batch?.unavailableStudentIds.orEmpty(), includePlans && !isProgramSession && editable && batch == null)
            }
            if (!rosterReady) {
                com.mohammedsamir.halaqati.data.PerfLog.record("session: detail-ttfd", (System.nanoTime() - startedNs) / 1_000_000L)
            }
            val attendanceOverlay = result.attendance.toMutableMap()
            val notesOverlay = result.notes.toMutableMap()
            val queued = mutableSetOf<String>()
            val blocked = mutableSetOf<String>()
            result.queue.forEach { item ->
                val d = item.dedupe.orEmpty()
                val studentId = when {
                    d.startsWith("attendance:${session.id}:") -> d.substringAfter("attendance:${session.id}:").substringBefore(':')
                    d.startsWith("note:${session.id}:") -> d.substringAfter("note:${session.id}:").substringBefore(':')
                    d.startsWith("recitation:${session.id}:") -> d.substringAfter("recitation:${session.id}:").substringBefore(':')
                    d.startsWith("education:${session.id}:") -> d.substringAfter("education:${session.id}:").substringBefore(':')
                    else -> ""
                }
                if (studentId.isNotBlank()) {
                    if (item.blocked) blocked += studentId else queued += studentId
                    val body = item.body?.let { runCatching { JSONObject(it) }.getOrNull() }
                    when {
                        d.startsWith("attendance:${session.id}:") && body != null -> attendanceOverlay[studentId] = AttendanceRow.from(body)
                        d.startsWith("note:${session.id}:") && body != null -> notesOverlay[studentId] = DailyNoteRow.from(body)
                    }
                }
            }
            attendance = attendanceOverlay
            notes = notesOverlay
            recitations = result.recitations
            if (includePlans) {
                planSnapshotsByStudent = result.plans
                incompletePlanStudents = result.incompletePlanStudents
                planEvidenceUnavailable = result.plansUnavailable
            }
            queuedStudents = queued
            blockedStudents = blocked
            message = null
            rosterReady = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "تعذر تحديث بعض تفاصيل الجلسة الآن؛ البيانات المحلية ما زالت متاحة"
        }
    }

    suspend fun refreshRosterInBackground() {
        if (!AppGraph.repo.online()) return
        refreshing = true
        try {
            withContext(Dispatchers.IO) { AppGraph.repo.refreshSessionDetails(session.id) }
            loadRosterLocal(includePlans = false)
        } finally {
            refreshing = false
        }
    }

    fun saveStatus(student: Student, status: String, reason: String = "", lateMinutes: Int = 0) {
        if (!editable || transitioning || student.id in savingAttendance) return
        savingAttendance = savingAttendance + student.id
        scope.launch {
            try {
                withContext(Dispatchers.IO) { AppGraph.repo.saveAttendance(session.id, student.id, status, reason, lateMinutes) }
                attendance = attendance + (student.id to AttendanceRow(
                    id = "local:${session.id}:${student.id}", sessionId = session.id, studentId = student.id,
                    status = status, excuseReason = reason, arrivalMinutesLate = lateMinutes,
                ))
                if (!AppGraph.repo.online()) queuedStudents = queuedStudents + student.id
                message = null
                onChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { message = e.message ?: "تعذر حفظ الحضور" }
            finally { savingAttendance = savingAttendance - student.id }
        }
    }

    fun saveBehavior(student: Student, behavior: String) {
        val current = notes[student.id]
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    AppGraph.repo.saveDailyNote(
                        sessionId = session.id,
                        studentId = student.id,
                        behavior = behavior,
                        behaviorScore = current?.behaviorScore,
                        teacherComment = sanitizeNoteText(current?.teacherComment),
                        homework = sanitizeNoteText(current?.homework),
                        parentVisible = current?.parentVisible ?: true,
                        participation = sanitizeNoteText(current?.participation),
                    )
                }
                notes = notes + (student.id to DailyNoteRow(
                    id = current?.id ?: "local-note:${session.id}:${student.id}",
                    sessionId = session.id,
                    studentId = student.id,
                    behavior = behavior,
                    behaviorScore = current?.behaviorScore,
                    teacherComment = sanitizeNoteText(current?.teacherComment),
                    homework = sanitizeNoteText(current?.homework),
                    parentVisible = current?.parentVisible ?: true,
                    participation = sanitizeNoteText(current?.participation),
                ))
                if (!AppGraph.repo.online()) queuedStudents = queuedStudents + student.id
                onChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { message = e.message ?: "تعذر حفظ السلوك" }
        }
    }

    fun markNotRecited(student: Student) {
        val currentNote = notes[student.id]
        val currentAttendance = attendance[student.id]
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (currentAttendance == null) {
                        AppGraph.repo.saveAttendance(session.id, student.id, "present")
                    }
                    AppGraph.repo.saveDailyNote(
                        sessionId = session.id,
                        studentId = student.id,
                        behavior = currentNote?.behavior ?: "normal",
                        behaviorScore = currentNote?.behaviorScore,
                        teacherComment = sanitizeNoteText(currentNote?.teacherComment),
                        homework = sanitizeNoteText(currentNote?.homework),
                        parentVisible = currentNote?.parentVisible ?: true,
                        participation = SessionWorkflowRules.NOT_RECITED_MARKER,
                    )
                }
                if (currentAttendance == null) {
                    attendance = attendance + (student.id to AttendanceRow(
                        id = "local:${session.id}:${student.id}", sessionId = session.id,
                        studentId = student.id, status = "present",
                    ))
                }
                notes = notes + (student.id to DailyNoteRow(
                    id = currentNote?.id ?: "local-note:${session.id}:${student.id}",
                    sessionId = session.id,
                    studentId = student.id,
                    behavior = currentNote?.behavior ?: "normal",
                    behaviorScore = currentNote?.behaviorScore,
                    teacherComment = sanitizeNoteText(currentNote?.teacherComment),
                    homework = sanitizeNoteText(currentNote?.homework),
                    parentVisible = currentNote?.parentVisible ?: true,
                    participation = SessionWorkflowRules.NOT_RECITED_MARKER,
                ))
                if (!AppGraph.repo.online()) queuedStudents = queuedStudents + student.id
                message = "تم تسجيل ${student.fullName}: لم يُسمّع"
                onChanged()
            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { message = e.message ?: "تعذر تسجيل حالة لم يُسمّع" }
        }
    }

    val rosterSyncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    var rosterLastEpoch by remember(session.id) { mutableStateOf(rosterSyncEpoch) }
    LaunchedEffect(session.id, session.status, session.date, session.halaqaId) {
        loadRosterLocal(includePlans = false)
        launch {
            if (!isProgramSession) {
                if (editable) {
                    com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                        withContext(Dispatchers.IO) { loadSessionPlans(forceRefresh = false) }
                    }.onSuccess {
                        planSnapshotsByStudent = it.snapshots.filter { snap -> snap.plan.halaqaId == session.halaqaId }.groupBy { snap -> snap.student.id }
                        incompletePlanStudents = it.unavailableStudentIds
                        planEvidenceUnavailable = false
                    }.onFailure { planSnapshotsByStudent = emptyMap(); incompletePlanStudents = emptySet(); planEvidenceUnavailable = true }
                } else {
                    planSnapshotsByStudent = emptyMap()
                    incompletePlanStudents = emptySet()
                    planEvidenceUnavailable = false
                }
            }
        }
        launch { refreshRosterInBackground() }
    }
    LaunchedEffect(session.id, rosterSyncEpoch) {
        if (rosterLastEpoch != rosterSyncEpoch) {
            rosterLastEpoch = rosterSyncEpoch
            com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                withContext(Dispatchers.IO) { AppGraph.repo.refreshMushafSession(session.id) }
            }.onFailure { message = "تعذر تحديث التسميع؛ تحقق من الاتصال والصلاحية" }
            loadRosterLocal(includePlans = !isProgramSession && editable)
        }
    }
    val markChanges by AppGraph.repo.mushafSessionChanges.collectAsState()
    LaunchedEffect(session.id, markChanges.first) {
        if (session.id in markChanges.second || "*" in markChanges.second) {
            com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                withContext(Dispatchers.IO) { AppGraph.repo.refreshMushafSession(session.id) }
            }.onFailure { message = "تعذر تحديث التسميع؛ تحقق من الاتصال والصلاحية" }
            loadRosterLocal(includePlans = false)
        }
    }

    suspend fun refreshEducation() {
        if (!educational) return
        try {
            educationScores = withContext(Dispatchers.IO) { AppGraph.repo.educationScores(session.id, refresh = AppGraph.repo.online()) }
            educationReady = true
            educationError = null
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            educationReady = false
            educationError = "تعذر تحميل التقييمات التربوية. حدّث الجلسة بعد التحقق من اتصال الخادم."
        }
    }

    LaunchedEffect(session.id, rosterSyncEpoch) { refreshEducation() }

    fun saveEducation(ids: Set<String>, metric: String, score: Int, onlyUnrated: Boolean = false) {
        if (!educational || !editable || !educationReady || transitioning) return
        val eligible = ids.filter { EducationScoreRules.eligible(attendance[it]?.status) &&
            "$it:$metric" !in savingEducation &&
            (!onlyUnrated || educationScores[it]?.containsKey(metric) != true) }.toSet()
        if (eligible.isEmpty()) return
        val keys = eligible.map { "$it:$metric" }.toSet()
        savingEducation = savingEducation + keys
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    eligible.forEach { AppGraph.repo.saveEducationScore(session.id, it, metric, score, onlyUnrated) }
                }
                val updated = educationScores.toMutableMap()
                eligible.forEach { id -> updated[id] = updated[id].orEmpty() + (metric to score) }
                educationScores = updated
                queuedStudents = queuedStudents + eligible
                onChanged()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                educationError = e.message ?: "تعذر حفظ التقييم"
                refreshEducation()
            } finally { savingEducation = savingEducation - keys }
        }
    }

    fun stateFor(student: Student): SessionWorkflowRules.StudentState = SessionWorkflowRules.studentState(
        attendanceStatus = attendance[student.id]?.status,
        participation = if (educational && EducationScoreRules.eligible(attendance[student.id]?.status) &&
            educationScores[student.id]?.containsKey(EducationScoreRules.GENERAL) != true) SessionWorkflowRules.NOT_RECITED_MARKER
            else notes[student.id]?.participation.takeIf { usesRecitation },
        hasRecitations = if (educational) educationScores[student.id]?.containsKey(EducationScoreRules.GENERAL) == true
            else usesRecitation && recitations[student.id].orEmpty().any { it.id !in hiddenRecitationIds },
    )

    // The session editor exits without assigning a status to students who have not been observed.
    fun snapshotForActivity(studentId: String, activityType: String): PlanSnapshot? {
        // Tilawah is an independent quality assessment. It must never inherit a Hifz/Tathbit
        // assignment merely because the student also has an active smart plan.
        val tathbitStudent = students.firstOrNull { it.id == studentId }?.let { com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(it.track) } == true
        if (isProgramSession || activityType == "tilawah" || !SessionWorkflowRules.matchesStudentRecitation(session.type, activityType, tathbitStudent, isProgramSession)) return null
        val key = when (activityType) {
            "sard" -> "sard"
            "review_near", "review_far", "review" -> "review"
            "tathbit" -> "tathbit"
            // A generic milestone/test does not advance the independent Sard anchor.
            "test" -> "hifz"
            else -> "hifz"
        }
        val snapshots = planSnapshotsByStudent[studentId].orEmpty()
            .filter { it.evidenceState != com.mohammedsamir.halaqati.data.PlanEvidenceState.Incomplete }
        return snapshots.firstOrNull { snapshot -> snapshot.activities.any { it.key == key && it.scheduledToday } }
            ?: snapshots.firstOrNull { snapshot -> snapshot.activities.any { it.key == key } }
    }

    val queryNormalized = query.trim()
    val trackAndQuery = students.filter { student ->
        (isProgramSession || track == "all" || student.track == track) &&
            (queryNormalized.isBlank() || SessionWorkflowRules.matchesSearch(student.fullName, queryNormalized) || student.id.contains(queryNormalized, ignoreCase = true))
    }
    // RC27.24: the priority order (not yet marked first...) is frozen when the roster loads or the sort changes. Before, marking
    // attendance re-sorted the list live, so the card you were working on jumped to the bottom and you had to scroll back to it.
    val frozenRank = remember(rosterReady, sortMode, session.id, students.size) {
        students.associate { it.id to SessionWorkflowRules.priority(stateFor(it)) }
    }
    val filtered = trackAndQuery
        .filter { SessionWorkflowRules.matchesFilter(stateFor(it), statusFilter) }
        .let { list ->
            when (sortMode) {
                "alpha" -> list.sortedBy { it.fullName }
                else -> list.sortedWith(compareBy<Student> { frozenRank[it.id] ?: SessionWorkflowRules.priority(stateFor(it)) }.thenBy { it.fullName })
            }
        }
    val sessionSummary = SessionWorkflowRules.summary(students.map(::stateFor))
    val present = sessionSummary.present
    val absent = sessionSummary.absent
    val recited = sessionSummary.recited
    val notRecited = sessionSummary.notRecited
    val unmarked = sessionSummary.unmarked

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            if (studentPage != null) {
                val (statusText, statusKind) = SessionDisplayRules.sessionStatusBadge(displayStatus, session.archived)
                SessionStudentPremiumHeader(
                    sessionDate = session.date,
                    sessionTypeLabel = sessionTypeAr(session.type),
                    statusLabel = statusText,
                    statusKind = statusKind,
                    enabled = !transitioning,
                    onBack = { expandedStudentId = null },
                )
            } else {
                HalaqatiEmeraldHeaderSurface(
                    style = HalaqatiHeaderStyle.Session,
                    modifier = Modifier.testTag("session-roster-toolbar"),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = close, enabled = !transitioning, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                session.title.ifBlank { sessionTypeAr(session.type) },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${SessionDisplayRules.formatArabicSessionDate(session.date, includeWeekday = true)} · ${sessionTypeAr(session.type)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { scope.launch {
                            // List motion owns the expansion; request focus only once the field is laid out.
                            rosterListState.animateScrollToItem(0)
                            searchFocusRequested = true
                        } }, enabled = !transitioning, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                            Icon(Icons.Default.Search, contentDescription = "إظهار البحث", tint = Color.White)
                        }
                        IconButton(onClick = { sessionFiltersOpen = true }, enabled = !transitioning, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                            Icon(Icons.Default.Tune, contentDescription = "تصفية وترتيب", tint = Color.White)
                        }
                        IconButton(onClick = { onEditSession(session) }, enabled = !transitioning, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                            Icon(Icons.Default.Edit, contentDescription = "تعديل بيانات الجلسة", tint = Color.White)
                        }
                    }
                }
            }

            if (refreshing || transitioning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            if (!editable) StateNotice("هذه الجلسة للعرض فقط حاليًا.", "info", modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))

            if (sessionFiltersOpen) {
                ModalBottomSheet(onDismissRequest = { sessionFiltersOpen = false }) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("حالة الجلسة والفلترة · ${sessionSummary.total} طالب", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        SessionSummaryStrip(summary = sessionSummary, programSession = isProgramSession, educational = educational)
                        Text("حالة الطالب", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(
                            items = listOf("all" to "الكل", "unmarked" to "لم يُرصد", "absent" to "غائب", "excused" to "معذور") +
                                (if (educational) listOf("not_recited" to activityMissingLabel, "recited" to activityDoneLabel)
                                    else if (usesRecitation) listOf("not_recited" to activityMissingLabel, "present_pending" to (if (isProgramSession) "حاضر بلا نشاط" else "حاضر بلا تسميع"), "recited" to activityDoneLabel) else emptyList()),
                            minItemWidth = 112.dp, maxColumns = 2,
                        ) { pair, itemModifier ->
                            ProFilterChip(statusFilter == pair.first, { statusFilter = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                        Text(if (isProgramSession) "الترتيب" else "المسار والترتيب", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(
                            items = (if (isProgramSession) emptyList() else listOf("track_all" to "كل المسارات", "track_hifz" to "الحفظ العام", "track_tathbit" to "التثبيت")) + listOf("sort_priority" to "الأولوية", "sort_alpha" to "أبجدي"),
                            minItemWidth = 112.dp, maxColumns = 2,
                        ) { pair, itemModifier ->
                            ProFilterChip(
                                selected = when (pair.first) { "track_all" -> track == "all"; "track_hifz" -> track == "general_hifz"; "track_tathbit" -> track == "tathbit"; "sort_priority" -> sortMode == "priority"; else -> sortMode == "alpha" },
                                onClick = { when (pair.first) { "track_all" -> track = "all"; "track_hifz" -> track = "general_hifz"; "track_tathbit" -> track = "tathbit"; "sort_priority" -> sortMode = "priority"; else -> sortMode = "alpha" } },
                                label = pair.second, modifier = itemModifier.fillMaxWidth(), showCheckIcon = false,
                            )
                        }
                        if (educational && editable && educationReady) {
                            val candidates = EducationScoreRules.bulkCandidates(attendance.mapValues { it.value.status }, educationScores)
                                .intersect(filtered.map { it.id }.toSet())
                            OutlinedButton(onClick = {
                                bulkEducationIds = candidates; bulkEducationScore = null; sessionFiltersOpen = false
                            }, enabled = candidates.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                Text("تقييم الحاضرين غير المقيّمين (${candidates.size})")
                            }
                        }
                        Button(onClick = { sessionFiltersOpen = false }, modifier = Modifier.fillMaxWidth()) { Text("تطبيق وعرض الطلاب") }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            if (studentPage == null && educational && editable && educationReady && !transitioning) {
                val candidates = EducationScoreRules.bulkCandidates(attendance.mapValues { it.value.status }, educationScores)
                    .intersect(filtered.map { it.id }.toSet())
                if (candidates.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { bulkEducationIds = candidates; bulkEducationScore = null },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(min = 48.dp),
                    ) { Text("تقييم الحاضرين غير المقيّمين (${candidates.size})") }
                }
            }

            // RC40: the global sync banner already reports waiting operations; only blocked ones need a notice here.
            if (blockedStudents.isNotEmpty()) {
                StateNotice(
                    text = "${blockedStudents.size} طالب لديهم عملية مزامنة تحتاج مراجعة",
                    kind = "error",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            message?.let { StateNotice(it, kind = if (it.startsWith("تم")) "success" else "warning", modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }
            educationError?.let { StateNotice(it, "warning", modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }

            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshRosterInBackground()
                        loadRosterLocal(includePlans = true)
                        refreshEducation()
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
            val visibleStudents = studentPage?.let { listOf(it) } ?: filtered
            LazyColumn(
                state = if (studentPage == null) rosterListState else studentListState,
                modifier = Modifier.fillMaxSize().clipToBounds().testTag("session-roster-scroll"),
                contentPadding = if (studentPage != null) {
                    PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 24.dp)
                } else {
                    PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp)
                },
                verticalArrangement = Arrangement.spacedBy(if (studentPage != null) 7.dp else 9.dp),
            ) {
                if (studentPage == null) {
                    // A real first item moves, clips and fades with the same pixel offset as
                    // the student cards. No external header resize or index-triggered animation.
                    item(key = "session-roster-expanded-header", contentType = "session-roster-header") {
                        val focusRequester = remember { FocusRequester() }
                        LaunchedEffect(searchFocusRequested) {
                            if (searchFocusRequested) {
                                focusRequester.requestFocus()
                                searchFocusRequested = false
                            }
                        }
                        Column(
                            Modifier.fillMaxWidth().graphicsLayer {
                                val layout = rosterListState.layoutInfo
                                val header = layout.visibleItemsInfo.firstOrNull { it.key == "session-roster-expanded-header" }
                                val visibleFraction = if (header == null || header.size <= 0) 0f else
                                    ((header.offset + header.size - layout.viewportStartOffset).toFloat() / header.size).coerceIn(0f, 1f)
                                // Preserve contrast for partially visible interactive controls.
                                alpha = 0.65f + 0.35f * visibleFraction
                            },
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "${session.date} · ${sessionTypeAr(session.type)} · $displayStatus",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("ابحث عن طالب", style = MaterialTheme.typography.bodyMedium) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = if (query.isNotBlank()) { { IconButton(onClick = { query = "" }, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) { Icon(Icons.Default.Clear, contentDescription = "مسح البحث") } } } else null,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f).compositeOver(MaterialTheme.colorScheme.background),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SessionMiniTile(present, "حاضر", "success", Modifier.weight(1f))
                                    SessionMiniTile(absent, "غائب", "danger", Modifier.weight(1f))
                                    SessionMiniTile(sessionSummary.excused, "معذور", "warning", Modifier.weight(1f))
                                    SessionMiniTile(if (educational || usesRecitation) recited else unmarked, if (educational) "مقيّم" else if (usesRecitation) "نشاط" else "غير مرصود", "neutral", Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                if (visibleStudents.isEmpty()) {
                    item(key = "session-roster-empty") { EmptyState("لا يوجد طلاب يطابقون البحث أو الفلتر") }
                }
                items(visibleStudents, key = { it.id }, contentType = { "session_student_rc92" }) { student ->
                        var quickActionsOpen by remember(student.id) { mutableStateOf(false) }
                        val status = attendance[student.id]?.status
                        val behavior = notes[student.id]?.behavior ?: "normal"
                        val state = stateFor(student)
                        val syncLabel = when {
                            student.id in blockedStudents -> "خطأ مزامنة"
                            student.id in queuedStudents -> "بانتظار المزامنة"
                            else -> null
                        }
                        // RC53: every student card has a clear outline whose colour tells the state, on a surface that differs
                        // from the page background, so neighbouring cards no longer melt into each other.
                        val cardAccent = when (state) {
                            SessionWorkflowRules.StudentState.ABSENT -> MaterialTheme.colorScheme.error
                            SessionWorkflowRules.StudentState.EXCUSED -> MaterialTheme.colorScheme.tertiary
                            SessionWorkflowRules.StudentState.NOT_RECITED -> MaterialTheme.colorScheme.outline
                            SessionWorkflowRules.StudentState.RECITED -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }
                        val cardColor = if (studentPage != null) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            cardAccent.copy(alpha = .08f).compositeOver(MaterialTheme.colorScheme.surface)
                        }
                        val cardBorderColor = if (studentPage != null) {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = .45f)
                        } else {
                            cardAccent.copy(alpha = .35f)
                        }
                        Card(
                            onClick = { if (studentPage == null) expandedStudentId = student.id },
                            modifier = Modifier.fillMaxWidth().calmContentSize(),
                            colors = CardDefaults.cardColors(containerColor = cardColor, contentColor = MaterialTheme.colorScheme.onSurface),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, cardBorderColor),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(
                                    horizontal = if (studentPage != null) 12.dp else 10.dp,
                                    vertical = if (studentPage != null) 8.dp else 4.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(if (studentPage != null) 7.dp else 4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (studentPage != null) 8.dp else 6.dp)) {
                                    com.mohammedsamir.halaqati.ui.components.StudentAvatar(student.photoPath, student.fullName, if (studentPage != null) 40.dp else 38.dp)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        OneLineName(student.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOfNotNull(
                                                if (studentPage != null && !isProgramSession) SessionDisplayRules.studentTrackLabel(student.track) else null,
                                                when (state) {
                                                    SessionWorkflowRules.StudentState.UNMARKED -> {
                                                        val visibleRecCount = recitations[student.id].orEmpty().count { it.id !in hiddenRecitationIds }
                                                        if (visibleRecCount > 0 && !educational) "$activityDoneLabel $visibleRecCount" else "لم يُرصد بعد"
                                                    }
                                                    SessionWorkflowRules.StudentState.NOT_RECITED -> activityMissingLabel
                                                    SessionWorkflowRules.StudentState.RECITED -> if (educational) "$activityDoneLabel · ${educationScores[student.id]?.get(EducationScoreRules.GENERAL) ?: "—"}/5" else "$activityDoneLabel ${recitations[student.id].orEmpty().size}"
                                                    SessionWorkflowRules.StudentState.ABSENT -> "غائب"
                                                    SessionWorkflowRules.StudentState.EXCUSED -> "غائب بعذر"
                                                    SessionWorkflowRules.StudentState.LATE -> "متأخر"
                                                    SessionWorkflowRules.StudentState.PRESENT -> "حاضر"
                                                },
                                                behaviorLabel(behavior).takeUnless { educational }, syncLabel,
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (student.id in blockedStudents) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (syncLabel != null) Icon(
                                        if (student.id in blockedStudents) Icons.Default.ErrorOutline else Icons.Default.CloudUpload,
                                        contentDescription = syncLabel,
                                        tint = if (student.id in blockedStudents) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    )
                                    if (studentPage == null) {
                                        val canMark = editable && rosterReady && !transitioning && student.id !in savingAttendance
                                        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                                        FilledTonalIconButton(onClick = {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                                            saveStatus(student, "present")
                                        }, enabled = canMark && status != "present",
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = if (status == "present") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.primary,
                                                disabledContainerColor = if (status == "present") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                disabledContentColor = if (status == "present") MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)),
                                            modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = "تسجيل حاضر")
                                        }
                                        FilledTonalIconButton(onClick = {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                                            saveStatus(student, "absent")
                                        }, enabled = canMark && status != "absent",
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = if (status == "absent") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.error,
                                                disabledContainerColor = if (status == "absent") MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                disabledContentColor = if (status == "absent") MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)),
                                            modifier = Modifier.size(48.dp)) {
                                            Icon(Icons.Default.Cancel, contentDescription = "تسجيل غائب")
                                        }
                                    }
                                }

                                if (educational && EducationScoreRules.eligible(status)) {
                                    EducationRatingSlider(
                                        label = "التقييم العام",
                                        score = educationScores[student.id]?.get(EducationScoreRules.GENERAL),
                                        enabled = editable && educationReady && !transitioning && "${student.id}:general" !in savingEducation,
                                        onCommit = { saveEducation(setOf(student.id), EducationScoreRules.GENERAL, it) },
                                    )
                                }

                                // RC58: an open card already shows the last recitation inside the smart-plan block, so it is not repeated here.
                                (if (usesRecitation) recitations[student.id].orEmpty() else emptyList()).filterNot { it.id in hiddenRecitationIds }.lastOrNull()
                                    ?.takeUnless { expandedStudentId == student.id && !isProgramSession && planSnapshotsByStudent[student.id]?.isNotEmpty() == true }
                                    ?.let { latest ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.AutoStories, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                            Text(recitationActivityAr(latest.activityType), Modifier.padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1)
                                        }
                                        Text(
                                            recitationRangeText(latest),
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text("${plainNumber(latest.pages)} ص", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }

                                AnimatedVisibility(
                                    visible = expandedStudentId == student.id,
                                    enter = motionEnter(fadeIn() + expandVertically()),
                                    exit = motionExit(fadeOut() + shrinkVertically()),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (editable && !transitioning) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SessionChoiceMenu(
                                        label = "الحضور",
                                        selected = status ?: "unmarked",
                                        options = listOf("present" to "حاضر", "absent" to "غائب", "excused" to "غائب بعذر", "late" to "متأخر"),
                                        leadingIcon = when (status) {
                                            "absent" -> Icons.Default.Cancel
                                            "late" -> Icons.Default.Schedule
                                            "excused" -> Icons.Default.Info
                                            else -> Icons.Default.CheckCircle
                                        },
                                        onSelected = { value ->
                                            when (value) {
                                                "late", "excused" -> attendanceDetails = student to value
                                                else -> saveStatus(student, value)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!educational) SessionChoiceMenu(
                                        label = "السلوك",
                                        selected = behavior,
                                        options = listOf("excellent" to "ممتاز", "good" to "جيد", "normal" to "طبيعي", "needs_attention" to "يحتاج انتباه", "warning" to "تنبيه"),
                                        leadingIcon = Icons.Default.EmojiEmotions,
                                        onSelected = { saveBehavior(student, it) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                if (educational && EducationScoreRules.eligible(status)) {
                                    EducationScoreRules.detailed.forEach { (metric, label) ->
                                        EducationRatingSlider(label, educationScores[student.id]?.get(metric),
                                            editable && educationReady && !transitioning && "${student.id}:$metric" !in savingEducation,
                                            onCommit = { saveEducation(setOf(student.id), metric, it) })
                                    }
                                }

                                if (!isProgramSession && session.status == "open" && (planEvidenceUnavailable || student.id in incompletePlanStudents)) StateNotice("تعذر حساب المقرر من البيانات المحلية؛ يمكنك تسجيل التسميع يدويًا.", "info")
                                val studentSnapshots = planSnapshotsByStudent[student.id].orEmpty()
                                val tathbitStudent = com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track)
                                val hasActiveTodayPlan = if (!isProgramSession) {
                                    val expectedKeys = SessionWorkflowRules.planKeysForStudent(session.type, tathbitStudent, isProgramSession).toSet()
                                    studentSnapshots.any { snap ->
                                        snap.evidenceState != com.mohammedsamir.halaqati.data.PlanEvidenceState.Incomplete &&
                                            snap.activities.any { act ->
                                                act.key in expectedKeys &&
                                                    act.scheduledToday &&
                                                    act.assignment != null
                                            }
                                    }
                                } else {
                                    false
                                }
                                if (studentSnapshots.isNotEmpty()) {
                                    if (!isProgramSession && editable && !transitioning && SessionWorkflowRules.planKeysForStudent(session.type, tathbitStudent, isProgramSession).isNotEmpty()) {
                                        // Ordinary plan engine result: a local continuation is actionable in an open session.
                                        SessionSmartPlanCard(studentSnapshots, session.date, session.type, tathbitStudent) { activity, snapshot, prefillRange, prefillExact ->
                                            selected = SessionRecitationTarget(
                                                student = student,
                                                activityType = activity,
                                                snapshot = snapshot,
                                                prefillPageRange = prefillRange,
                                                prefillExactRange = prefillExact,
                                            )
                                        }
                                    } else if (isProgramSession) {
                                        StateNotice("جلسة ${sessionTypeAr(session.type)} مستقلة عن تقدم خطة الحفظ الأساسية.", "info")
                                    }
                                }
                                if (isProgramSession && usesRecitation && editable && !transitioning) {
                                    val primaryActivity = when (session.type) {
                                        "test" -> "test"
                                        "tajweed", "tilawah" -> "tilawah"
                                        else -> SessionWorkflowRules.quickActivities(
                                            sessionType = session.type,
                                            program = true,
                                            tathbitStudent = false,
                                        ).firstOrNull()?.first ?: "tilawah"
                                    }
                                    val programActionLabel = when (session.type) {
                                        "test" -> "تسجيل اختبار"
                                        "tajweed" -> "تسجيل تجويد"
                                        "tilawah" -> "تسجيل تلاوة"
                                        else -> "تسجيل ${sessionTypeAr(session.type)}"
                                    }
                                    Button(
                                        onClick = { selected = SessionRecitationTarget(student, primaryActivity, null) },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = HalaqatiDesignColors.Hero,
                                            contentColor = Color.White,
                                        ),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MenuBook,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = programActionLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!isProgramSession && usesRecitation && editable && !transitioning && !hasActiveTodayPlan) {
                                    val suggestionActivity = when (session.type) {
                                        "sard" -> if (tathbitStudent) "tathbit" else "sard"
                                        "review" -> "review_near"
                                        "test" -> "test"
                                        else -> if (tathbitStudent) "tathbit" else "new_hifz"
                                    }
                                    if (suggestionActivity != "test") {
                                        val combinedRecs = remember(recentRecsByStudent[student.id], recitations[student.id], hiddenRecitationIds) {
                                            val merged = LinkedHashMap<String, RecitationRow>()
                                            recentRecsByStudent[student.id].orEmpty()
                                                .filterNot { it.id in hiddenRecitationIds }
                                                .forEach { merged[it.id] = it }
                                            recitations[student.id].orEmpty()
                                                .filterNot { it.id in hiddenRecitationIds }
                                                .forEach { merged[it.id] = it }
                                            merged.values.toList()
                                        }
                                        val suggestionKey = when (suggestionActivity) {
                                            "new_hifz", "hifz" -> "hifz"
                                            "review_near", "review_far", "review" -> "review"
                                            else -> suggestionActivity
                                        }
                                        val suggestionRouteDirection = studentSnapshots
                                            .flatMap { it.activities }
                                            .firstOrNull { it.key == suggestionKey }
                                            ?.routeDirection
                                            ?: studentSnapshots.firstOrNull()?.plan?.settings?.routeDirection
                                            ?: SmartPlanActivityRules.routeFor(
                                                activity = suggestionKey,
                                                primaryPlanType = studentSnapshots.firstOrNull()?.plan?.type
                                                    ?: if (suggestionActivity == "tathbit") "tathbit" else "hifz",
                                                hifzRoute = null,
                                                sardRoute = null,
                                            )
                                        PostPlanSuggestionCard(
                                            activityType = suggestionActivity,
                                            latestRecsForStudent = combinedRecs,
                                            routeDirection = suggestionRouteDirection,
                                            onStart = { pageRange, exactRange ->
                                                selected = SessionRecitationTarget(
                                                    student = student,
                                                    activityType = suggestionActivity,
                                                    snapshot = null,
                                                    prefillPageRange = pageRange,
                                                    prefillExactRange = exactRange,
                                                )
                                            },
                                        )
                                    }
                                }

                                val isSardSessionCard = studentPage != null && session.type == "sard"
                                var sardApprovals by remember(student.id) { mutableStateOf<List<com.mohammedsamir.halaqati.data.SardJuzApproval>>(emptyList()) }
                                var sardApprovalsRefreshTick by remember(student.id) { mutableIntStateOf(0) }
                                val sardApprovalScope = rememberCoroutineScope()
                                if (isSardSessionCard) {
                                    LaunchedEffect(student.id, session.id, sardApprovalsRefreshTick) {
                                        sardApprovals = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                                            withContext(Dispatchers.IO) {
                                                AppGraph.repo.sardJuzApprovals(studentId = student.id, allowNetwork = false)
                                            }
                                        }.getOrDefault(emptyList())
                                        val remoteApprovals = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                                            withContext(Dispatchers.IO) {
                                                AppGraph.repo.sardJuzApprovals(studentId = student.id, allowNetwork = true)
                                            }
                                        }.getOrNull()
                                        if (remoteApprovals != null) sardApprovals = remoteApprovals
                                    }
                                }
                                val approvedSardJuzSet = remember(sardApprovals) { sardApprovals.map { it.juz }.toSet() }

                                (if (usesRecitation) recitations[student.id].orEmpty() else emptyList()).filterNot { it.id in hiddenRecitationIds }.forEach { rec ->
                                    val recFullJuz = remember(rec, isSardSessionCard) {
                                        if (!isSardSessionCard || rec.activityType != "sard") null
                                        else com.mohammedsamir.halaqati.data.SardJuzRules.readyForApproval(
                                            recitations = listOf(rec),
                                            approvedJuzs = emptySet(),
                                        ).firstOrNull()
                                    }
                                    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = .88f), shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            Icon(Icons.Default.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("${recitationActivityAr(rec.activityType)} · ${recitationRangeText(rec)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                                val tilawahMeta = rec.tilawahAssessment
                                                Text(
                                                    if (rec.activityType == "tilawah" && tilawahMeta != null) {
                                                        "${plainNumber(rec.pages)} ص · ${recitationEvaluationAr(rec.evaluation)} · لحن جلي ${tilawahMeta.optInt("lahn_jali", 0)} · لحن خفي ${tilawahMeta.optInt("lahn_khafi", 0)} · نتيجة ${plainNumber(tilawahMeta.optDouble("overall_score", rec.safetyPercentage ?: 0.0))}%"
                                                    } else {
                                                        "${plainNumber(rec.pages)} ص · ${recitationEvaluationAr(rec.evaluation)} · ${rec.mistakes} خطأ · ${rec.prompts} تلقين · سلامة ${plainNumber(rec.safetyPercentage ?: 0.0)}%"
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (recFullJuz != null) {
                                                    val isApproved = recFullJuz in approvedSardJuzSet
                                                    if (isApproved) {
                                                        Surface(
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = MaterialTheme.colorScheme.primaryContainer,
                                                            border = BorderStroke(1.dp, HalaqatiDesignColors.Hero),
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Verified,
                                                                    contentDescription = null,
                                                                    tint = HalaqatiDesignColors.Hero,
                                                                    modifier = Modifier.size(14.dp),
                                                                )
                                                                Text(
                                                                    text = "جزء $recFullJuz معتمد",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                    maxLines = 1,
                                                                    softWrap = false,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            }
                                                        }
                                                    } else if (editable && !transitioning) {
                                                        Surface(
                                                            onClick = {
                                                                sardApprovalScope.launch {
                                                                    com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                                                                        withContext(Dispatchers.IO) {
                                                                            AppGraph.repo.approveSardJuz(
                                                                                studentId = student.id,
                                                                                halaqaId = session.halaqaId,
                                                                                juz = recFullJuz,
                                                                                approvedOn = session.date,
                                                                                note = null,
                                                                            )
                                                                        }
                                                                    }.onSuccess {
                                                                        sardApprovalsRefreshTick++
                                                                    }
                                                                }
                                                            },
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = HalaqatiDesignColors.GoldSoft,
                                                            border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Verified,
                                                                    contentDescription = null,
                                                                    tint = HalaqatiDesignColors.Ink,
                                                                    modifier = Modifier.size(14.dp),
                                                                )
                                                                Text(
                                                                    text = "اعتماد جزء $recFullJuz",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = HalaqatiDesignColors.Ink,
                                                                    maxLines = 1,
                                                                    softWrap = false,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (editable && !transitioning) IconButton(
                                                onClick = {
                                                    val snapshot = rec.smartPlanId?.let { recordedPlan ->
                                                        planSnapshotsByStudent[student.id]?.firstOrNull {
                                                            it.plan.id == recordedPlan && it.evidenceState != com.mohammedsamir.halaqati.data.PlanEvidenceState.Incomplete
                                                        }
                                                    }
                                                    selected = SessionRecitationTarget(student, rec.activityType, snapshot, rec)
                                                },
                                                modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                                            ) { Icon(Icons.Default.Edit, contentDescription = "تعديل التسميع") }
                                            val deleteHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                                            if (editable && !transitioning) FilledTonalIconButton(
                                                onClick = {
                                                    deleteHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.ContextClick)
                                                    deleteRecitationTarget = student to rec
                                                },
                                                modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                                    contentColor = MaterialTheme.colorScheme.onErrorContainer),
                                            ) { Icon(Icons.Default.DeleteOutline, contentDescription = "حذف التسميع") }
                                        }
                                    }
                                }

                                if (isSardSessionCard) {
                                    var historicalSardRecs by remember(student.id) { mutableStateOf<List<RecitationRow>>(emptyList()) }
                                    LaunchedEffect(student.id, session.id) {
                                        historicalSardRecs = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                                            withContext(Dispatchers.IO) {
                                                val rows = AppGraph.repo.table(
                                                    "recitation_entries",
                                                    "select=id,session_id,student_id,activity_type,start_page,end_page,pages_count,created_at&student_id=eq.${student.id}&activity_type=eq.sard&order=created_at.desc&limit=500",
                                                    forceRefresh = false,
                                                    preferCache = true,
                                                )
                                                buildList {
                                                    for (i in 0 until rows.length()) {
                                                        val obj = rows.optJSONObject(i) ?: continue
                                                        runCatching { RecitationRow.from(obj) }
                                                            .getOrNull()
                                                            ?.takeIf { it.activityType == "sard" }
                                                            ?.let(::add)
                                                    }
                                                }
                                            }
                                        }.getOrDefault(emptyList())
                                    }
                                    val todaySardRecs = recitations[student.id].orEmpty()
                                        .filter { it.id !in hiddenRecitationIds && it.activityType == "sard" }
                                    val sardRecsForJuz = remember(historicalSardRecs, todaySardRecs, hiddenRecitationIds) {
                                        val merged = LinkedHashMap<String, RecitationRow>()
                                        historicalSardRecs.filterNot { it.id in hiddenRecitationIds }.forEach { merged[it.id] = it }
                                        todaySardRecs.forEach { merged[it.id] = it }
                                        merged.values.toList()
                                    }
                                    SardJuzApprovalsCard(
                                        studentId = student.id,
                                        halaqaId = session.halaqaId,
                                        sardRecitations = sardRecsForJuz,
                                        canApprove = editable && !transitioning,
                                        todayIso = session.date,
                                        refreshKey = sardRecsForJuz.size to sardApprovalsRefreshTick,
                                        onChanged = { sardApprovalsRefreshTick++ },
                                        compactStrip = true,
                                        onStartFullJuzSard = { _, pageRange ->
                                            selected = SessionRecitationTarget(
                                                student = student,
                                                activityType = "sard",
                                                snapshot = null,
                                                prefillPageRange = pageRange,
                                                openMushafDirectly = true,
                                            )
                                        },
                                    )
                                }

                                if (editable && !transitioning) {
                                    StudentSessionQuickActionBar(
                                        usesRecitation = usesRecitation,
                                        canMarkNotRecited = status !in setOf("absent", "excused") && state != SessionWorkflowRules.StudentState.RECITED,
                                        notRecitedLabel = activityMissingLabel,
                                        hasProfileAction = openStudentProfile != null,
                                        onNote = { noteStudent = student },
                                        onNotRecited = { markNotRecited(student) },
                                        onOpenProfile = { openStudentProfile?.invoke(student.id) },
                                        onMore = { quickActionsOpen = true },
                                    )
                                }
                                if (quickActionsOpen && editable && !transitioning) {
                                    QuickActionSheet(onDismissRequest = { quickActionsOpen = false }) {
                                        val primaryColor = MaterialTheme.colorScheme.primary
                                        val goldAccent = HalaqatiDesignColors.AntiqueGold
                                        val emeraldHero = HalaqatiDesignColors.Hero
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .verticalScroll(rememberScrollState())
                                                .padding(horizontal = 16.dp)
                                                .padding(bottom = 12.dp)
                                                .navigationBarsPadding(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            HalaqatiDecoratedSheetHeader(
                                                title = "إجراءات الطالب السريعة",
                                                subtitle = student.fullName,
                                                avatarPath = student.photoPath,
                                                avatarName = student.fullName,
                                                onClose = { quickActionsOpen = false },
                                            )
                                            val quickActivities = SessionWorkflowRules.quickActivities(
                                                sessionType = session.type,
                                                program = isProgramSession,
                                                tathbitStudent = com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(student.track),
                                            )
                                            quickActivities.forEach { pair ->
                                                val (actIcon, actSubtitle, actGradient) = when (pair.first) {
                                                    "new_hifz" -> Triple(Icons.Default.MenuBook, "تسجيل مقدار حفظ جديد", listOf(emeraldHero, primaryColor))
                                                    "review_near", "review_far" -> Triple(Icons.Default.Replay, "تسجيل مراجعة ضمن الجلسة", listOf(primaryColor, MaterialTheme.colorScheme.tertiary))
                                                    "sard" -> Triple(Icons.Default.RecordVoiceOver, "تسجيل جلسة سرد للطالب", listOf(emeraldHero, HalaqatiDesignColors.Gold))
                                                    "tathbit" -> Triple(Icons.Default.MenuBook, "تسجيل ورد التثبيت", listOf(emeraldHero, primaryColor))
                                                    "tilawah" -> Triple(Icons.Default.AutoStories, "تسجيل تلاوة وتصحيح أحكام", listOf(primaryColor, emeraldHero))
                                                    "test" -> Triple(Icons.Default.CheckCircle, "رصد اختبار الطالب", listOf(HalaqatiDesignColors.Gold, goldAccent))
                                                    else -> Triple(Icons.Default.MenuBook, "بدء التسجيل", listOf(emeraldHero, primaryColor))
                                                }
                                                HalaqatiDecoratedActionRow(
                                                    title = pair.second,
                                                    subtitle = actSubtitle,
                                                    iconVector = actIcon,
                                                    gradientColors = actGradient,
                                                    onClick = {
                                                        quickActionsOpen = false
                                                        selected = SessionRecitationTarget(student, pair.first, snapshotForActivity(student.id, pair.first))
                                                    },
                                                )
                                            }
                                            if (usesRecitation) {
                                                val canMarkMissing = status !in setOf("absent", "excused") && state != SessionWorkflowRules.StudentState.RECITED
                                                HalaqatiDecoratedActionRow(
                                                    title = activityMissingLabel,
                                                    subtitle = if (canMarkMissing) "توثيق عدم التسميع لهذه الجلسة" else "غير متاح لحالة الطالب الحالية",
                                                    iconVector = Icons.Default.VoiceOverOff,
                                                    gradientColors = listOf(HalaqatiDesignColors.Gold, MaterialTheme.colorScheme.error),
                                                    enabled = canMarkMissing,
                                                    onClick = {
                                                        quickActionsOpen = false
                                                        markNotRecited(student)
                                                    },
                                                )
                                            }
                                            HalaqatiDecoratedActionRow(
                                                title = "ملاحظة وسلوك الطالب",
                                                subtitle = "تقييم السلوك والملاحظات والواجب",
                                                iconVector = Icons.Default.EditNote,
                                                gradientColors = listOf(primaryColor, goldAccent),
                                                onClick = {
                                                    quickActionsOpen = false
                                                    noteStudent = student
                                                },
                                            )
                                            TextButton(
                                                onClick = { quickActionsOpen = false },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                                            ) {
                                                Text("إغلاق")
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

            if (studentPage == null) Surface(shadowElevation = 2.dp, tonalElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if ((session.status == "open" && editable) || (session.status == "planned" && session.date == today.toString() && !session.archived)) {
                        Button(onClick = { transitionTarget = if (session.status == "open") "closed" else "open" },
                            enabled = rosterReady && !transitioning && savingEducation.isEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                            if (transitioning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.DoneAll, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (session.status == "open") "إنهاء الجلسة" else "بدء الجلسة")
                        }
                    }
                    TextButton(onClick = { closeConfirm = true }, enabled = !transitioning, modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text(if (displayStatus == "جارية") "خروج مؤقت" else "رجوع") }
                }
            }
        }

        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
    }

    bulkEducationIds?.let { ids ->
        HalaqatiAlertDialog(
            onDismissRequest = { bulkEducationIds = null },
            title = { Text("تقييم جماعي · ${ids.size} طالب") },
            text = {
                Column {
                    Text("يشمل الحاضرين والمتأخرين غير المقيّمين ضمن القائمة المعروضة. لن يستبدل درجة موجودة على الخادم.")
                    EducationRatingSlider("الدرجة العامة", bulkEducationScore, true, onCommit = { bulkEducationScore = it })
                }
            },
            confirmButton = {
                Button(enabled = bulkEducationScore != null, onClick = {
                    bulkEducationScore?.let { saveEducation(ids, EducationScoreRules.GENERAL, it, onlyUnrated = true) }
                    bulkEducationIds = null
                }) { Text("تأكيد التقييم") }
            },
            dismissButton = { TextButton(onClick = { bulkEducationIds = null }) { Text("إلغاء") } },
        )
    }

    deleteRecitationTarget?.let { (student, recitation) ->
        HalaqatiAlertDialog(
            onDismissRequest = { deleteRecitationTarget = null },
            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("حذف التسميع") },
            text = {
                Text("سيُحذف تسميع ${student.fullName} فورًا وتُعاد حسبة الخطة.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteRecitationTarget = null
                        hiddenRecitationIds = hiddenRecitationIds + recitation.id
                        // RC27.5: delete immediately; nothing waits on a snackbar, so leaving the screen cannot skip it.
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    AppGraph.repo.deleteRecitation(session.id, student.id, recitation.id)
                                }
                                recitations = recitations + (student.id to recitations[student.id].orEmpty().filterNot { it.id == recitation.id })
                                hiddenRecitationIds = hiddenRecitationIds - recitation.id
                                loadRosterLocal(includePlans = true)
                                message = "تم حذف التسميع وإعادة حساب الخطة"
                                onChanged()
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                hiddenRecitationIds = hiddenRecitationIds - recitation.id
                                message = e.message ?: "تعذر حذف التسميع؛ تمت استعادته"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deleteRecitationTarget = null }) { Text("إلغاء") } },
        )
    }

    transitionTarget?.let { target ->
        HalaqatiAlertDialog(
            onDismissRequest = { if (!transitioning) transitionTarget = null },
            title = { Text(if (target == "closed") "إنهاء الجلسة" else "بدء الجلسة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (target == "closed") "سيُرصد غير المسجلين بلا تسميع غيابًا، ويُسجل الحاضرون بلا تسميع «لم يُسمّع» في جلسات التسميع فقط. تحفظ الحالات الحالية، ويمكن تعديل الجلسة لاحقًا." else "ستصبح الجلسة قابلة لتسجيل الحضور والأنشطة مجددًا.")
                    if (target == "closed") {
                        val absent = students.count { stateFor(it) == SessionWorkflowRules.StudentState.UNMARKED && recitations[it.id].orEmpty().none { row -> row.id !in hiddenRecitationIds } }
                        val missing = if (usesRecitation) students.count { attendance[it.id]?.status in setOf("present", "late") && recitations[it.id].orEmpty().none { row -> row.id !in hiddenRecitationIds } } else 0
                        Text("المتوقع حسب القائمة الحالية: $absent غائب · $missing بلا تسميع. يعتمد الخادم أحدث السجلات.")
                        SessionSummaryStrip(summary = sessionSummary, programSession = isProgramSession, educational = educational)
                    }
                    Text("تحتاج هذه العملية اتصالًا بالإنترنت وإتمام مزامنة عمليات هذه الجلسة.", style = MaterialTheme.typography.bodySmall)
                    if (!AppGraph.repo.online()) StateNotice("أنت غير متصل. لا تُغلق الجلسة محليًا حتى لا تختلف حالتها بين الأجهزة.", "warning")
                    if (blockedStudents.isNotEmpty()) {
                        StateNotice("توجد عمليات محجوبة لهذه الجلسة. راجع مركز المزامنة ثم أعد المحاولة.", "warning")
                        if (onOpenSyncCenter != null) OutlinedButton(onClick = { transitionTarget = null; onOpenSyncCenter() }, enabled = !transitioning, modifier = Modifier.fillMaxWidth()) { Text("فتح مركز المزامنة") }
                    } else if (queuedStudents.isNotEmpty() && AppGraph.repo.online()) {
                        OutlinedButton(onClick = onSync, enabled = !transitioning, modifier = Modifier.fillMaxWidth()) { Text("مزامنة الآن") }
                    }
                    message?.let { StateNotice(it, "warning") }
                }
            },
            confirmButton = {
                Button(enabled = !transitioning && AppGraph.repo.online(), onClick = {
                    transitioning = true
                    message = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                AppGraph.repo.transitionSession(session, target)
                            }
                            transitionTarget = null
                            if (target == "closed") HalaqatiMotionEvents.celebrate()
                            onChanged()
                            close()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { message = e.message ?: "تعذر تغيير حالة الجلسة" }
                        finally { transitioning = false }
                    }
                }) { Text(if (transitioning) "جارٍ التأكيد…" else "تأكيد") }
            },
            dismissButton = { TextButton(onClick = { transitionTarget = null }, enabled = !transitioning) { Text("إلغاء") } },
        )
    }

    if (closeConfirm) {
        val unmarkedCount = students.count { stateFor(it) == SessionWorkflowRules.StudentState.UNMARKED }
        HalaqatiAlertDialog(
            onDismissRequest = { closeConfirm = false },
            title = { Text("خروج دون تغيير الحالة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (unmarkedCount > 0) Text("عدد الطلاب الذين لم يُرصد حضورهم: $unmarkedCount. ستبقى حالتهم غير مرصودة.")
                    SessionSummaryStrip(summary = sessionSummary, programSession = isProgramSession, educational = educational)
                }
            },
            confirmButton = {
                Button(onClick = {
                    closeConfirm = false
                    close()
                }) { Text("خروج") }
            },
            dismissButton = { TextButton(onClick = { closeConfirm = false }) { Text("متابعة الرصد") } },
        )
    }

    attendanceDetails?.let { (student, status) ->
        AttendanceDetailsDialog(
            student = student,
            status = status,
            close = { attendanceDetails = null },
            save = { reason, minutes -> saveStatus(student, status, reason, minutes); attendanceDetails = null },
        )
    }

    noteStudent?.let { student ->
        val existing = notes[student.id]
        StudentNoteDialog(
            student = student,
            existing = existing,
            close = { noteStudent = null },
            save = { behavior, score, comment, homework, visible ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            AppGraph.repo.saveDailyNote(
                                sessionId = session.id,
                                studentId = student.id,
                                behavior = behavior,
                                behaviorScore = score,
                                teacherComment = comment,
                                homework = homework,
                                parentVisible = visible,
                                participation = existing?.participation.orEmpty(),
                            )
                        }
                        notes = notes + (student.id to DailyNoteRow(
                            id = existing?.id ?: "local-note:${session.id}:${student.id}",
                            sessionId = session.id,
                            studentId = student.id,
                            behavior = behavior,
                            behaviorScore = score,
                            teacherComment = comment,
                            homework = homework,
                            parentVisible = visible,
                            participation = existing?.participation.orEmpty(),
                        ))
                        if (!AppGraph.repo.online()) queuedStudents = queuedStudents + student.id
                        noteStudent = null
                        onChanged()
                    } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) { message = e.message ?: "تعذر حفظ الملاحظة" }
                }
            },
        )
    }

    selected?.let { target ->
        val existing = target.existing
        val snapshot = target.snapshot
        val activityKey = when (target.activityType) {
            "tilawah" -> null
            "sard" -> "sard"
            "review_near", "review_far" -> "review"
            "tathbit" -> "tathbit"
            else -> "hifz"
        }
        val assignment = activityKey?.let { key ->
            snapshot?.activities?.firstOrNull { it.key == key && it.scheduledToday }?.assignment
                ?: snapshot?.activities?.firstOrNull { it.key == key }?.let { it.assignment ?: it.extraAssignment }
        }
        RecitationDialog(
            student = target.student,
            session = session,
            close = { selected = null },
            onSaved = { savedId ->
                val wasEdit = existing != null
                selected = null
                scope.launch {
                    val currentNote = notes[target.student.id]
                    if (currentNote?.participation == SessionWorkflowRules.NOT_RECITED_MARKER) {
                        com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                            withContext(Dispatchers.IO) {
                                AppGraph.repo.saveDailyNote(
                                    sessionId = session.id,
                                    studentId = target.student.id,
                                    behavior = currentNote.behavior,
                                    behaviorScore = currentNote.behaviorScore,
                                    teacherComment = sanitizeNoteText(currentNote.teacherComment),
                                    homework = sanitizeNoteText(currentNote.homework),
                                    parentVisible = currentNote.parentVisible,
                                    participation = "",
                                )
                            }
                        }
                        notes = notes + (target.student.id to currentNote.copy(participation = ""))
                    }
                    loadRosterLocal(includePlans = true)
                    if (!wasEdit && attendance[target.student.id]?.status in setOf("absent", "excused")) {
                        message = "حُفظ التسميع مع حالة الغياب المسجلة؛ راجع الحضور عند الحاجة."
                    }
                    // RC27.5: tell the teacher when a new hifz jumps over whole surahs (lost session / typo).
                    if (!wasEdit && target.activityType == "new_hifz") {
                        val saved = recitations[target.student.id].orEmpty().firstOrNull { it.id == savedId }
                        val prev = snapshot?.activities?.firstOrNull { it.key == "hifz" }?.lastRecitation
                        val gap = com.mohammedsamir.halaqati.plans.RecitationGapRules.gap(
                            previousEnd = if (prev?.endSurah != null && prev.endAyah != null) com.mohammedsamir.halaqati.quran.QuranLocation(prev.endSurah, prev.endAyah) else null,
                            newStart = if (saved?.startSurah != null && saved.startAyah != null) com.mohammedsamir.halaqati.quran.QuranLocation(saved.startSurah, saved.startAyah) else null,
                            route = snapshot?.activities?.firstOrNull { it.key == "hifz" }?.routeDirection ?: "reverse_surahs_forward_ayahs",
                        )
                        if (gap != null) message = com.mohammedsamir.halaqati.plans.RecitationGapRules.message(gap)
                    }
                    if (wasEdit) {
                        snackbarHostState.showSnackbar("تم تعديل التسميع وإعادة حساب الخطة")
                    } else {
                        val action = snackbarHostState.showSnackbar(
                            message = "تم حفظ التسميع",
                            actionLabel = "تراجع",
                            duration = SnackbarDuration.Long,
                        )
                        if (action == SnackbarResult.ActionPerformed) {
                            val undone = withContext(Dispatchers.IO) {
                                AppGraph.repo.undoPendingRecitation(session.id, target.student.id, savedId)
                            }
                            if (undone) {
                                loadRosterLocal(includePlans = true)
                                snackbarHostState.showSnackbar("تم التراجع عن التسميع")
                            } else {
                                snackbarHostState.showSnackbar("بدأت المزامنة؛ استخدم زر التعديل لتصحيح التسميع")
                            }
                        }
                    }
                }
                onChanged()
            },
            existing = existing,
            prefillStartPage = existing?.startPage ?: target.prefillPageRange?.first ?: assignment?.startPage,
            prefillEndPage = existing?.endPage ?: target.prefillPageRange?.last ?: assignment?.endPage,
            prefillPages = existing?.pages
                ?: target.prefillPageRange?.let { (it.last - it.first + 1).toDouble() }
                ?: assignment?.pages,
            smartPlanId = if (existing != null) existing.smartPlanId else if (target.activityType == "tilawah") null else snapshot?.plan?.id,
            smartPlanPhaseId = if (existing != null) existing.smartPlanPhaseId else if (target.activityType == "tilawah") null else snapshot?.phase?.id,
            smartPlanType = if (existing != null) existing.smartPlanType else if (target.activityType == "tilawah") null else snapshot?.plan?.type,
            smartPlanDate = if (existing != null) existing.smartPlanDate else session.date,
            qcfLineKeys = existing?.qcfLineKeys ?: assignment?.lineKeys.orEmpty(),
            prefillExactRange = if (existing != null) null else (target.prefillExactRange ?: assignment?.exactRange),
            activityTypeOverride = existing?.activityType ?: target.activityType,
            openMushafImmediately = target.openMushafDirectly,
        )
    }
}

@Composable
private fun AttendanceDetailsDialog(
    student: Student,
    status: String,
    close: () -> Unit,
    save: (String, Int) -> Unit,
) {
    var reason by remember(student.id, status) { mutableStateOf("") }
    var minutes by remember(student.id, status) { mutableStateOf("5") }
    QuickActionSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (status == "late") "تسجيل التأخر" else "تسجيل غياب بعذر", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                com.mohammedsamir.halaqati.ui.components.StudentAvatar(student.photoPath, student.fullName, 48.dp)
                Text(student.fullName, style = MaterialTheme.typography.titleMedium)
            }
            if (status == "late") {
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { minutes = it.filter(Char::isDigit) },
                    label = { Text("دقائق التأخر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("سبب العذر") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(onClick = { save(reason.trim(), minutes.toIntOrNull() ?: 0) }, modifier = Modifier.fillMaxWidth()) { Text("حفظ الحضور") }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("إلغاء") }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun sanitizeNoteText(value: String?): String =
    value?.trim()?.takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }.orEmpty()

private fun parseRecitationInstant(raw: String): java.time.Instant =
    runCatching { java.time.Instant.parse(raw) }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }.getOrNull()
        ?: java.time.Instant.EPOCH

@Composable
private fun StudentNoteDialog(
    student: Student,
    existing: DailyNoteRow?,
    close: () -> Unit,
    save: (String, Int?, String, String, Boolean) -> Unit,
) {
    var behavior by remember(existing?.id, student.id) { mutableStateOf(existing?.behavior?.takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) } ?: "normal") }
    var score by remember(existing?.id, student.id) { mutableStateOf(existing?.behaviorScore?.toString().orEmpty()) }
    var comment by remember(existing?.id, student.id) { mutableStateOf(sanitizeNoteText(existing?.teacherComment)) }
    var homework by remember(existing?.id, student.id) { mutableStateOf(sanitizeNoteText(existing?.homework)) }
    var visible by remember(existing?.id, student.id) { mutableStateOf(existing?.parentVisible ?: true) }
    val behaviorRowTop = listOf(
        "excellent" to "ممتاز",
        "good" to "جيد",
        "normal" to "طبيعي",
    )
    val behaviorRowBottom = listOf(
        "needs_attention" to "يحتاج متابعة",
        "warning" to "تنبيه",
    )
    QuickActionSheet(onDismissRequest = close) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HalaqatiDecoratedSheetHeader(
                title = student.fullName,
                subtitle = "تقييم السلوك والملاحظات",
                avatarPath = student.photoPath,
                avatarName = student.fullName,
                badgeText = score.toIntOrNull()?.takeIf { it in 1..5 }?.let { "$it/5" },
                onClose = close,
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    behaviorRowTop.forEach { (key, label) ->
                        ProFilterChip(
                            selected = behavior == key,
                            onClick = { behavior = key },
                            label = label,
                            modifier = Modifier.weight(1f),
                            showCheckIcon = false,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    behaviorRowBottom.forEach { (key, label) ->
                        ProFilterChip(
                            selected = behavior == key,
                            onClick = { behavior = key },
                            label = label,
                            modifier = Modifier.weight(1f),
                            showCheckIcon = false,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = score,
                onValueChange = { score = it.filter(Char::isDigit).take(1) },
                label = { Text("درجة السلوك 1–5 (اختياري)") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                label = { Text("ملاحظة المحفظ") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = homework,
                onValueChange = { homework = it },
                label = { Text("الواجب") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Switch(checked = visible, onCheckedChange = { visible = it })
                Spacer(Modifier.width(8.dp))
                Text("تظهر الملاحظة لولي الأمر", style = MaterialTheme.typography.bodyMedium)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = close,
                    modifier = Modifier.weight(0.75f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) { Text("إلغاء") }
                Button(
                    onClick = {
                        save(
                            behavior,
                            score.toIntOrNull()?.takeIf { it in 1..5 },
                            sanitizeNoteText(comment),
                            sanitizeNoteText(homework),
                            visible,
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1.25f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) { Text("حفظ الملاحظة", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

private fun recitationActivityAr(type: String): String = when (type) {
    "tathbit" -> "تثبيت"
    "new_hifz" -> "حفظ"
    "review_near" -> "مراجعة قريبة"
    "review_far" -> "تثبيت"
    "sard" -> "سرد"
    "tilawah" -> "تلاوة"
    "test" -> "اختبار"
    else -> type
}

internal fun recitationEvaluationAr(value: String): String = when (value) {
    "excellent" -> "ممتاز"
    "very_good" -> "جيد جدًا"
    "good" -> "جيد"
    "repeat" -> "يحتاج إعادة"
    else -> "غير مقيّم"
}

private fun recitationRangeText(row: RecitationRow): String = RecitationParityRules.quranRangeLabel(
    row.startSurah, row.startAyah, row.endSurah, row.endAyah, row.startPage, row.endPage,
)

private fun planAssignmentText(assignment: SmartPlanEngine.Assignment): String {
    val kind = when (assignment.kind) {
        "hifz" -> "حفظ"
        "review" -> "مراجعة"
        "sard" -> "سرد"
        "tathbit" -> "إعادة / تثبيت"
        else -> "مقرر"
    }
    val exact = assignment.exactRange ?: assignment.lineKeys.takeIf { it.isNotEmpty() }?.let { keys ->
        runCatching { QuranCore.engine().endpointsForLineKeys(keys) }.getOrNull()
    }
    val range = exact?.let { (a, b) ->
        RecitationParityRules.quranRangeLabel(a.surah, a.ayah, b.surah, b.ayah, assignment.startPage, assignment.endPage)
    } ?: when {
        assignment.startPage != null || assignment.endPage != null -> pageRangeLabel(assignment.startPage, assignment.endPage)
        else -> "لا يوجد مقدار اليوم"
    }
    return "$kind: $range"
}

private fun smartRecitationRangeText(rec: SmartPlanEngine.Recitation): String = RecitationParityRules.quranRangeLabel(
    rec.startSurah, rec.startAyah, rec.endSurah, rec.endAyah, rec.startPage, rec.endPage,
)

private fun smartWeekRangeText(snapshot: PlanSnapshot): String {
    val week = snapshot.weekRequirement ?: return "لا يوجد مقرر أسبوعي"
    val planKeys = snapshot.plan.settings.memorizationLineKeys
    if (planKeys.isNotEmpty() && week.amount > 0.0) {
        val consumed = kotlin.math.round(snapshot.progress.completed * 15.0).toInt().coerceIn(0, planKeys.size)
        val needed = kotlin.math.ceil(week.amount * 15.0).toInt().coerceAtLeast(1)
        val keys = planKeys.drop(consumed).take(needed)
        val endpoints = keys.takeIf { it.isNotEmpty() }?.let { runCatching { QuranCore.engine().endpointsForLineKeys(it) }.getOrNull() }
        if (endpoints != null) {
            return RecitationParityRules.quranRangeLabel(
                endpoints.first.surah, endpoints.first.ayah, endpoints.second.surah, endpoints.second.ayah,
                week.startPage, week.endPage,
            )
        }
    }
    return pageRangeLabel(week.startPage, week.endPage)
}

internal data class ProposedContinuation(
    val startLoc: QuranLocation,
    val endLoc: QuranLocation,
    val startPage: Int,
    val endPage: Int,
    val pageCount: Int,
)

/**
 * Computes a direction-aware continuation range starting at [startLoc] for up to [spanPages] Mushaf pages.
 *
 * When [routeDirection] is `"reverse_surahs_forward_ayahs"` (descending surahs, forward ayahs within each surah),
 * walks forward through ayahs inside each surah and steps downward across surahs (`surah - 1`, ayah `1`),
 * never stepping onto an already-recited higher surah (`surah > startLoc.surah`).
 *
 * For ascending directions, walks forward up to page 604.
 */
internal fun proposedContinuationRange(
    startLoc: QuranLocation,
    spanPages: Int,
    routeDirection: String,
): ProposedContinuation {
    val safeSpan = spanPages.coerceAtLeast(1)
    val startSurah = startLoc.surah.coerceIn(1, QuranMetadata.SURAH_COUNT)
    val startAyah = startLoc.ayah.coerceIn(1, QuranMetadata.maxAyah(startSurah))
    val normalizedStart = QuranLocation(surah = startSurah, ayah = startAyah)
    val startPage = QuranMetadata.pageFor(startSurah, startAyah).coerceIn(1, QuranMetadata.PAGE_COUNT)
    if (routeDirection == "reverse_surahs_forward_ayahs") {
        val visitedPages = linkedSetOf(startPage)
        var current = normalizedStart
        var endLoc = normalizedStart
        while (true) {
            val next = SmartPlanActivityRules.nextLocation(current, routeDirection) ?: break
            val nextPage = QuranMetadata.pageFor(next.surah, next.ayah).coerceIn(1, QuranMetadata.PAGE_COUNT)
            if (nextPage !in visitedPages && visitedPages.size >= safeSpan) break
            visitedPages.add(nextPage)
            current = next
            endLoc = next
        }
        val endPage = QuranMetadata.pageFor(endLoc.surah, endLoc.ayah).coerceIn(1, QuranMetadata.PAGE_COUNT)
        return ProposedContinuation(
            startLoc = normalizedStart,
            endLoc = endLoc,
            startPage = startPage,
            endPage = endPage,
            pageCount = visitedPages.size.coerceAtLeast(1),
        )
    }
    val endPage = (startPage + safeSpan - 1).coerceIn(startPage, QuranMetadata.PAGE_COUNT)
    val endLoc = QuranMetadata.pageEnd(endPage)
    val pageCount = (endPage - startPage + 1).coerceAtLeast(1)
    return ProposedContinuation(
        startLoc = normalizedStart,
        endLoc = endLoc,
        startPage = startPage,
        endPage = endPage,
        pageCount = pageCount,
    )
}

private data class PostPlanSuggestion(
    val startPage: Int,
    val startLoc: QuranLocation,
    val basePages: Double,
    val lastDate: String,
    val lastRangeText: String,
    val reachedMushafEnd: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostPlanSuggestionCard(
    activityType: String,
    latestRecsForStudent: List<RecitationRow>,
    routeDirection: String = "forward_surahs_forward_ayahs",
    onStart: (IntRange?, Pair<QuranLocation, QuranLocation>?) -> Unit,
) {
    val suggestion = remember(latestRecsForStudent, activityType, routeDirection) {
        val excludedEvaluations = setOf("repeat", "needs_repeat", "weak", "cancelled", "retest")
        val eligible = latestRecsForStudent
            .filter { row ->
                row.activityType == activityType &&
                    row.endPage != null && row.endPage in 1..604 &&
                    !com.mohammedsamir.halaqati.plans.RecitationQualityRules.isPlaceholder(
                        evaluation = row.evaluation,
                        safety = row.safetyPercentage,
                        pages = row.pages,
                    ) &&
                    row.evaluation.trim().lowercase() !in excludedEvaluations
            }
            .sortedWith(
                compareByDescending<RecitationRow> { row ->
                    row.smartPlanDate?.takeIf { it.isNotBlank() } ?: row.createdAt.take(10)
                }.thenByDescending { row ->
                    parseRecitationInstant(row.createdAt)
                }
            )
        val latest = eligible.firstOrNull() ?: return@remember null
        val lastEnd = latest.endPage ?: return@remember null
        val recentCounts = eligible.take(5).map { it.pages }.filter { it.isFinite() && it > 0.0 }
        val avgPages = if (recentCounts.isNotEmpty()) recentCounts.average() else latest.pages
        val roundedBase = kotlin.math.ceil(avgPages.coerceAtLeast(1.0)).coerceAtLeast(1.0)
        val dateText = latest.smartPlanDate?.takeIf { it.isNotBlank() } ?: latest.createdAt.take(10)
        val anchorEndLoc = if (latest.endSurah != null && latest.endAyah != null && latest.endSurah in 1..QuranMetadata.SURAH_COUNT) {
            QuranLocation(latest.endSurah, latest.endAyah.coerceIn(1, QuranMetadata.maxAyah(latest.endSurah)))
        } else {
            QuranMetadata.pageEnd(lastEnd)
        }
        val nextLoc = SmartPlanActivityRules.nextLocation(anchorEndLoc, routeDirection)
        val reachedEnd = if (routeDirection == "reverse_surahs_forward_ayahs") {
            nextLoc == null
        } else {
            nextLoc == null || lastEnd >= 604
        }
        if (reachedEnd || nextLoc == null) {
            PostPlanSuggestion(
                startPage = lastEnd.coerceIn(1, 604),
                startLoc = anchorEndLoc,
                basePages = roundedBase,
                lastDate = dateText,
                lastRangeText = recitationRangeText(latest),
                reachedMushafEnd = true,
            )
        } else {
            val nextStartPage = QuranMetadata.pageFor(nextLoc.surah, nextLoc.ayah).coerceIn(1, 604)
            PostPlanSuggestion(
                startPage = nextStartPage,
                startLoc = nextLoc,
                basePages = roundedBase,
                lastDate = dateText,
                lastRangeText = recitationRangeText(latest),
                reachedMushafEnd = false,
            )
        }
    }
    var extraPages by remember(activityType, suggestion?.startPage, suggestion?.startLoc, suggestion?.reachedMushafEnd) { mutableStateOf(0) }

    val current = suggestion ?: return
    val requestedSpan = (kotlin.math.ceil(current.basePages).toInt() + extraPages).coerceAtLeast(1)
    val proposed = proposedContinuationRange(
        startLoc = current.startLoc,
        spanPages = requestedSpan,
        routeDirection = routeDirection,
    )
    val actualPageCount = proposed.pageCount
    val proposedPageRange = minOf(proposed.startPage, proposed.endPage)..maxOf(proposed.startPage, proposed.endPage)
    val proposedExactRange = proposed.startLoc to proposed.endLoc

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiDesignColors.Hero, MaterialTheme.colorScheme.primary),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconVector = Icons.Default.AutoStories,
                    sizeDp = 32.dp,
                    iconSizeDp = 18.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "اقتراح ورد إضافي",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "خارج المقرر الرسمي · بناءً على آخر ${recitationActivityAr(activityType)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!current.reachedMushafEnd) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = HalaqatiDesignColors.GoldSoft,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                    ) {
                        Text(
                            text = "$actualPageCount ص",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = HalaqatiDesignColors.Ink,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (current.reachedMushafEnd) {
                Text(
                    text = "أتمّ المصحف حتى صفحة 604 — اختر بداية الورد الجديد",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Button(
                    onClick = { onStart(null, null) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "اختيار بداية الورد الجديد",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = if (routeDirection == "reverse_surahs_forward_ayahs") {
                        "من سورة ${QuranMetadata.surahName(proposed.startLoc.surah)} آية ${proposed.startLoc.ayah} إلى سورة ${QuranMetadata.surahName(proposed.endLoc.surah)} آية ${proposed.endLoc.ayah}"
                    } else {
                        "النطاق المقترح: صفحة ${proposed.startPage} إلى ${proposed.endPage} (السابق: ${current.lastRangeText})"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(0 to "نفس المعدل", 1 to "+1 ص", 2 to "+2 ص").forEach { (delta, label) ->
                        val selectedChip = extraPages == delta
                        FilterChip(
                            selected = selectedChip,
                            onClick = { extraPages = delta },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = if (selectedChip) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.heightIn(min = 36.dp),
                        )
                    }
                }

                Button(
                    onClick = { onStart(proposedPageRange, proposedExactRange) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "بدء التسميع بالاقتراح",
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
}

@Composable
private fun SessionSmartPlanCard(
    snapshots: List<PlanSnapshot>,
    sessionDate: String,
    sessionType: String,
    tathbitStudent: Boolean,
    onRecite: (String, PlanSnapshot?, IntRange?, Pair<QuranLocation, QuranLocation>?) -> Unit,
) {
    val allowedKeys = SessionWorkflowRules.planKeysForStudent(sessionType, tathbitStudent, false)
    val sessionDay = remember(sessionDate) { runCatching { LocalDate.parse(sessionDate) }.getOrNull() }
    val activities = snapshots.flatMap { snapshot ->
        snapshot.activities.filter { it.key in allowedKeys }.map { activity -> snapshot to activity }
    }
    val hifz = activities.firstOrNull { (_, a) -> a.key == "hifz" && a.scheduledToday }
    val sard = activities.firstOrNull { (_, a) -> a.key == "sard" && a.scheduledToday }
    val review = activities.firstOrNull { (_, a) -> a.key == "review" && a.scheduledToday }
    // RC27.8: tathbit students' duty has the activity key "tathbit" (not "hifz").
    val tathbit = activities.firstOrNull { (_, a) -> a.key == "tathbit" && a.scheduledToday }
    val hasTathbitPlan = activities.any { (_, a) -> a.key == "tathbit" }
    val anyScheduled = listOfNotNull(hifz, tathbit, sard, review)
    val primaryKey = when {
        tathbit != null -> "tathbit"
        hifz != null -> "hifz"
        sard != null -> "sard"
        review != null -> "review"
        else -> listOf("hifz", "tathbit", "sard", "review").firstOrNull { key ->
            activities.any { (_, state) -> state.key == key && !state.scheduledToday && state.extraAssignment != null }
        }
    }

    val bannerTitle = when {
        anyScheduled.size == 1 && sard != null -> "مقرر السرد اليوم"
        anyScheduled.size == 1 && tathbit != null -> "مقرر التثبيت اليوم"
        anyScheduled.size == 1 && hifz != null -> "مقرر الحفظ اليوم"
        anyScheduled.size == 1 && review != null -> "مقرر المراجعة اليوم"
        else -> "المقرر الذكي اليوم"
    }
    val lastRecitation = (snapshots.mapNotNull { it.lastRecitation } + activities.mapNotNull { (_, activity) -> activity.lastRecitation })
        .distinctBy { it.id }
        .filter { SessionWorkflowRules.eligibleStudentLatest(sessionType, it.activityType, it.date, sessionDay, tathbitStudent) }
        .maxWithOrNull(compareBy<SmartPlanEngine.Recitation> { it.date }.thenBy { parseRecitationInstant(it.createdAt) })

    val scheduledSardOutsideSession = if (anyScheduled.isEmpty() && sessionType != "sard") {
        snapshots.firstNotNullOfOrNull { snapshot ->
            snapshot.activities.firstOrNull { it.key == "sard" && it.scheduledToday }?.let { snapshot to it }
        }
    } else null

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                SmartPlanPremiumBanner(title = bannerTitle)
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (tathbit != null) {
                        val (tSnapshot, tState) = tathbit
                        val effectiveAssignment = tState.assignment ?: tState.extraAssignment ?: tState.nextDuty?.assignment
                        SmartActivityDutyRow(
                            title = "مقرر التثبيت اليوم",
                            text = effectiveAssignment?.let(::planAssignmentText)
                                ?: if (tState.needsStart) "التثبيت مقرر اليوم ويحتاج تحديد نقطة البداية أول مرة."
                                else "التثبيت مقرر اليوم؛ اختر النطاق المطلوب.",
                            structuredRange = effectiveAssignment?.let(::assignmentStructuredRange),
                            icon = Icons.Default.MenuBook,
                            actionLabel = if (tState.needsStart) "تحديد بداية التثبيت" else "تسميع التثبيت",
                            primary = primaryKey == "tathbit",
                            showTitle = anyScheduled.size > 1,
                            onClick = { onRecite("tathbit", tSnapshot, null, null) },
                        )
                    }
                    if ("hifz" in allowedKeys && hifz == null && tathbit == null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.EventBusy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f)) {
                                    Text(if (hasTathbitPlan) "لا يوجد تثبيت مقرر اليوم" else "لا يوجد حفظ مقرر اليوم", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    val nextHifz = activities.firstOrNull { it.second.key == (if (hasTathbitPlan) "tathbit" else "hifz") }?.second?.nextDuty
                                    Text(
                                        nextHifz?.let { "غدًا/القادم ${SessionDisplayRules.formatArabicSessionDate(it.date.toString())}: ${planAssignmentText(it.assignment)}" }
                                            ?: "سيظهر الحفظ في يومه المعتمد ضمن الخطة الذكية.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                            }
                        }
                    } else if (hifz != null) {
                        val (snapshot, state) = hifz
                        state.assignment?.let { assignment ->
                            SmartActivityDutyRow(
                                title = "مقرر الحفظ اليوم",
                                text = planAssignmentText(assignment),
                                structuredRange = assignmentStructuredRange(assignment),
                                icon = Icons.Default.MenuBook,
                                actionLabel = "تسميع الحفظ",
                                primary = primaryKey == "hifz",
                                showTitle = anyScheduled.size > 1,
                                onClick = { onRecite("new_hifz", snapshot, null, null) },
                            )
                        } ?: SmartActivityDutyRow(
                            title = "الحفظ اليوم",
                            text = com.mohammedsamir.halaqati.plans.PlanRangeRebaseRules.emptyHifzDutyMessage(
                                latestEnd = state.lastRecitation?.let { r ->
                                    if (r.endSurah != null && r.endAyah != null) com.mohammedsamir.halaqati.quran.QuranLocation(r.endSurah, r.endAyah) else null
                                },
                                rangeEnd = snapshot.plan.let { pl ->
                                    if (pl.rangeEndSurah != null && pl.rangeEndAyah != null) com.mohammedsamir.halaqati.quran.QuranLocation(pl.rangeEndSurah, pl.rangeEndAyah) else null
                                },
                                route = state.routeDirection,
                                terminal = com.mohammedsamir.halaqati.plans.SmartPlanActivityRules.terminalSurah("hifz", state.routeDirection).let { ts ->
                                    com.mohammedsamir.halaqati.quran.QuranLocation(ts, com.mohammedsamir.halaqati.quran.QuranMetadata.maxAyah(ts))
                                },
                            ),
                            icon = Icons.Default.MenuBook,
                            actionLabel = "تسميع حفظ",
                            primary = primaryKey == "hifz",
                            showTitle = anyScheduled.size > 1,
                            onClick = { onRecite("new_hifz", snapshot, null, null) },
                        )
                    }

                    sard?.let { (snapshot, state) ->
                        // Read-only continuation hint when monthly target is met; never mutates the saved plan assignment.
                        val suggestedContinuation = if (state.assignment == null && !state.needsStart) {
                            val candidate = (
                                listOfNotNull(state.lastRecitation) +
                                    activities.filter { (_, a) -> a.key == "sard" }.mapNotNull { (_, a) -> a.lastRecitation } +
                                    snapshots.mapNotNull { it.lastRecitation }.filter {
                                        SmartPlanActivityRules.activityMatches("sard", it.activityType)
                                    }
                                )
                                .distinctBy { it.id }
                                .filter { sessionDay == null || !it.date.isAfter(sessionDay) }
                                .filter { rec ->
                                    val s = rec.endSurah
                                    val a = rec.endAyah
                                    s != null && a != null && s in 1..QuranMetadata.SURAH_COUNT && a in 1..QuranMetadata.maxAyah(s)
                                }
                                .maxWithOrNull(compareBy<SmartPlanEngine.Recitation> { it.date }.thenBy { parseRecitationInstant(it.createdAt) })
                            candidate?.let { rec ->
                                val nextLoc = SmartPlanActivityRules.nextLocation(
                                    anchorEnd = QuranLocation(surah = rec.endSurah!!, ayah = rec.endAyah!!),
                                    routeDirection = state.routeDirection,
                                )
                                nextLoc?.let { rec to it }
                            }
                        } else null

                        if (suggestedContinuation != null) {
                            val (lastSard, nextLoc) = suggestedContinuation
                            val reachedMushafEnd = if (state.routeDirection == "reverse_surahs_forward_ayahs") {
                                lastSard.endSurah == 1 && lastSard.endAyah == QuranMetadata.maxAyah(1)
                            } else {
                                lastSard.endPage != null && lastSard.endPage >= 604
                            }
                            val pacePages = when {
                                lastSard.pagesCount.isFinite() && lastSard.pagesCount > 0.0 -> lastSard.pagesCount
                                state.targetPages.isFinite() && state.targetPages > 0.0 -> state.targetPages
                                else -> 1.0
                            }.coerceAtLeast(1.0)
                            val proposedSpan = kotlin.math.ceil(pacePages).toInt().coerceAtLeast(1)
                            val proposed = proposedContinuationRange(
                                startLoc = nextLoc,
                                spanPages = proposedSpan,
                                routeDirection = state.routeDirection,
                            )
                            val proposedPageRange = minOf(proposed.startPage, proposed.endPage)..maxOf(proposed.startPage, proposed.endPage)
                            val proposedExactRange = proposed.startLoc to proposed.endLoc
                            val proposedStructuredRange = if (!reachedMushafEnd) {
                                SessionDisplayRules.structuredQuranRange(
                                    startSurah = proposed.startLoc.surah,
                                    startAyah = proposed.startLoc.ayah,
                                    endSurah = proposed.endLoc.surah,
                                    endAyah = proposed.endLoc.ayah,
                                    surahName = QuranMetadata::surahName,
                                )
                            } else {
                                null
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        color = HalaqatiDesignColors.GoldSoft,
                                        shape = RoundedCornerShape(999.dp),
                                        border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                                    ) {
                                        Text(
                                            text = "ورد إضافي",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = HalaqatiDesignColors.Ink,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (!reachedMushafEnd) {
                                        Surface(
                                            color = HalaqatiDesignColors.GoldSoft,
                                            shape = RoundedCornerShape(999.dp),
                                            border = BorderStroke(1.dp, HalaqatiDesignColors.Gold),
                                        ) {
                                            Text(
                                                text = "${proposed.pageCount} ص",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                color = HalaqatiDesignColors.Ink,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                SmartActivityDutyRow(
                                    title = "مقترح استكمال السرد",
                                    text = if (reachedMushafEnd) {
                                        "أتمّ المصحف حتى صفحة 604 — اختر بداية الورد الجديد"
                                    } else {
                                        "من سورة ${QuranMetadata.surahName(proposed.startLoc.surah)} آية ${proposed.startLoc.ayah} إلى سورة ${QuranMetadata.surahName(proposed.endLoc.surah)} آية ${proposed.endLoc.ayah}"
                                    },
                                    structuredRange = proposedStructuredRange,
                                    icon = Icons.Default.RecordVoiceOver,
                                    actionLabel = if (reachedMushafEnd) "اختيار بداية الورد الجديد" else "تسميع السرد",
                                    primary = primaryKey == "sard",
                                    showTitle = anyScheduled.size > 1,
                                    onClick = {
                                        if (reachedMushafEnd) {
                                            onRecite("sard", snapshot, null, null)
                                        } else {
                                            onRecite("sard", snapshot, proposedPageRange, proposedExactRange)
                                        }
                                    },
                                )
                            }
                        } else {
                            val text = state.assignment?.let(::planAssignmentText)
                                ?: if (state.needsStart) "السرد مقرر اليوم ويحتاج تحديد نقطة البداية أول مرة."
                                else "السرد مقرر اليوم؛ اختر النطاق المطلوب."
                            SmartActivityDutyRow(
                                title = "مقرر السرد اليوم",
                                text = text,
                                structuredRange = state.assignment?.let(::assignmentStructuredRange),
                                icon = Icons.Default.RecordVoiceOver,
                                actionLabel = if (state.needsStart) "تحديد بداية ${state.label}" else "تسميع السرد",
                                primary = primaryKey == "sard",
                                showTitle = anyScheduled.size > 1,
                                onClick = { onRecite("sard", snapshot, null, null) },
                            )
                        }
                    }

                    review?.let { (snapshot, state) ->
                        SmartActivityDutyRow(
                            title = "مقرر المراجعة اليوم",
                            text = state.assignment?.let(::planAssignmentText) ?: "المراجعة مقررة اليوم؛ اختر النطاق.",
                            structuredRange = state.assignment?.let(::assignmentStructuredRange),
                            icon = Icons.Default.Replay,
                            actionLabel = "تسجيل المراجعة",
                            primary = primaryKey == "review",
                            showTitle = anyScheduled.size > 1,
                            onClick = { onRecite("review_near", snapshot, null, null) },
                        )
                    }

                    // RC27.9: reciting on an unscheduled day: show what the student would recite and let him start at once.
                    listOf("hifz", "tathbit", "sard", "review").forEach { key ->
                        val extra = activities.firstOrNull { (_, a) -> a.key == key && !a.scheduledToday && a.extraAssignment != null }
                        extra?.let { (xSnapshot, xState) ->
                            val extraA = xState.extraAssignment
                            SmartActivityDutyRow(
                                title = "ورد إضافي اليوم — ${xState.label}",
                                text = extraA?.let(::planAssignmentText).orEmpty(),
                                structuredRange = extraA?.let(::assignmentStructuredRange),
                                icon = Icons.Default.Add,
                                actionLabel = "سمّع الآن",
                                primary = anyScheduled.isEmpty() && primaryKey == key,
                                onClick = {
                                    val recActivity = when (key) {
                                        "hifz" -> "new_hifz"
                                        "review" -> "review_near"
                                        else -> key
                                    }
                                    onRecite(
                                        recActivity,
                                        xSnapshot,
                                        extraA?.let { a ->
                                            val sp = a.startPage
                                            val ep = a.endPage
                                            if (sp != null && ep != null && ep >= sp) sp..ep else null
                                        },
                                        extraA?.exactRange,
                                    )
                                },
                            )
                        }
                    }

                    if (anyScheduled.isEmpty()) {
                        if (scheduledSardOutsideSession != null) {
                            val (sardSnapshot, sardState) = scheduledSardOutsideSession
                            val canStartSardHere = SessionWorkflowRules.matchesStudentRecitation(sessionType, "sard", tathbitStudent)
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.RecordVoiceOver,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "مقرر اليوم لهذا الطالب هو السرد، افتح جلسة سرد لعرضه أو تسجيله.",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                            sardState.assignment?.let { assignment ->
                                                Text(
                                                    text = planAssignmentText(assignment),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    if (canStartSardHere) {
                                        SessionReciteActionButton(
                                            label = "بدء السرد",
                                            primary = false,
                                            onClick = { onRecite("sard", sardSnapshot, null, null) },
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                if (sessionType == "sard") { if (tathbitStudent) "لا يوجد تثبيت مقرر اليوم." else "لا يوجد سرد مقرر اليوم." } else "لا توجد أنشطة مجدولة من نوع الجلسة لهذا اليوم.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        lastRecitation?.let { last ->
            LastRecitationSummaryStrip(
                title = if (sessionType == "sard") { if (tathbitStudent) "آخر تثبيت" else "آخر سرد" } else "آخر تسميع",
                rawDate = last.date.toString(),
                summaryText = "${assignmentKindAr(last.activityType)} · ${smartRecitationRangeText(last)}",
            )
        }
        if (sessionType == "sard" && lastRecitation == null) {
            Text(
                if (tathbitStudent) "لا يوجد تثبيت سابق ضمن البيانات المتاحة" else "لا يوجد سرد سابق ضمن البيانات المتاحة",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun assignmentStructuredRange(assignment: SmartPlanEngine.Assignment): SessionDisplayRules.StructuredRange? {
    val exact = assignment.exactRange ?: assignment.lineKeys.takeIf { it.isNotEmpty() }?.let { keys ->
        runCatching { QuranCore.engine().endpointsForLineKeys(keys) }.getOrNull()
    } ?: return null
    return SessionDisplayRules.structuredQuranRange(
        startSurah = exact.first.surah,
        startAyah = exact.first.ayah,
        endSurah = exact.second.surah,
        endAyah = exact.second.ayah,
        surahName = QuranMetadata::surahName,
    )
}

@Composable
private fun SmartActivityDutyRow(
    title: String,
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    actionLabel: String,
    primary: Boolean = false,
    structuredRange: SessionDisplayRules.StructuredRange? = null,
    showTitle: Boolean = true,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (structuredRange != null) {
            if (showTitle) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            StructuredQuranRangeBlock(range = structuredRange)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                Column(Modifier.weight(1f)) {
                    if (showTitle) Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 3)
                }
            }
        }
        SessionReciteActionButton(
            label = actionLabel,
            primary = primary,
            onClick = onClick,
        )
    }
}

@Composable
internal fun RecitationCounter(
    label: String,
    value: Int,
    decrement: () -> Unit,
    increment: () -> Unit,
    canDecrease: Boolean = value > 0,
) {
    com.mohammedsamir.halaqati.ui.components.SpatialCounter(label, value, canDecrease, decrement, increment)
}

@Composable
internal fun TilawahRatingRow(label: String, value: Int, minValue: Int = 1, onValue: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            com.mohammedsamir.halaqati.ui.components.SpatialScoreText("$value/5", com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValue(kotlin.math.round(it).toInt().coerceIn(minValue, 5)) },
            valueRange = minValue.toFloat()..5f,
            steps = 4 - minValue,
        )
    }
}

@Composable
private fun SessionSummaryStrip(
    summary: SessionWorkflowRules.Summary,
    modifier: Modifier = Modifier,
    programSession: Boolean = false,
    educational: Boolean = false,
) {
    ResponsiveChipGrid(
        items = listOf(
            Triple("غير مرصود", summary.unmarked.toString(), Icons.Default.PendingActions),
            Triple(if (educational) "بانتظار" else if (programSession) "بلا نشاط" else "لم يُسمّع", summary.notRecited.toString(), Icons.Default.PendingActions),
            Triple(if (educational) "تم التقييم" else if (programSession) "مسجل" else "سمّع", summary.recited.toString(), Icons.Default.CheckCircle),
            Triple("حاضر", summary.present.toString(), Icons.Default.CheckCircle),
            Triple("غائب", summary.absent.toString(), Icons.Default.Cancel),
            Triple("معذور", summary.excused.toString(), Icons.Default.Info),
        ),
        minItemWidth = 98.dp,
        maxColumns = 3,
        modifier = modifier,
    ) { item, itemModifier ->
        SessionMetricChip(item.first, item.second, item.third, itemModifier.fillMaxWidth())
    }
}

@Composable
private fun SessionMetricChip(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(value, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SessionChoiceMenu(
    label: String,
    selected: String,
    options: List<Pair<String, String>>,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = options.firstOrNull { it.first == selected }?.second
        ?: if (selected == "unmarked") "لم يُرصد" else selected
    val iconBadgeBg = when (selected) {
        "absent", "warning" -> MaterialTheme.colorScheme.errorContainer
        "excused", "late", "needs_attention" -> MaterialTheme.colorScheme.tertiaryContainer
        "present", "excellent", "good" -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val iconBadgeFg = when (selected) {
        "absent", "warning" -> MaterialTheme.colorScheme.onErrorContainer
        "excused", "late", "needs_attention" -> MaterialTheme.colorScheme.onTertiaryContainer
        "present", "excellent", "good" -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    color = iconBadgeBg,
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(leadingIcon, contentDescription = null, tint = iconBadgeFg, modifier = Modifier.size(16.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(currentLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        if (expanded) {
            QuickActionSheet(onDismissRequest = { expanded = false }) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp).navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    options.forEach { (key, text) ->
                        TextButton(
                            onClick = { expanded = false; onSelected(key) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(if (key == selected) Icons.Default.CheckCircle else leadingIcon, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(text, modifier = Modifier.weight(1f), fontWeight = if (key == selected) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

private fun behaviorLabel(value: String): String = when (value) {
    "excellent" -> "ممتاز"
    "good" -> "جيد"
    "needs_attention" -> "يحتاج انتباه"
    "warning" -> "تنبيه"
    else -> "طبيعي"
}

private fun attendanceStatusAr(status: String?): String = when (status) {
    "present" -> "حاضر"
    "absent" -> "غائب"
    "late" -> "متأخر"
    "excused" -> "بعذر"
    else -> "لم يُرصد بعد"
}

private data class QuickMemorizationEntry(val student: Student, val snapshot: PlanSnapshot?, val ambiguous: Boolean = false)
private fun quickEntryKey(entry: QuickMemorizationEntry, date: String): String {
    val a = entry.snapshot?.progress?.assignment
    return listOf(entry.student.id, entry.snapshot?.plan?.id, entry.snapshot?.phase?.id, date, a?.kind, a?.startPage, a?.endPage, a?.pages, a?.lineKeys, a?.exactRange).joinToString("|")
}

private fun resolvePlanSession(student: Student, snapshot: PlanSnapshot?, date: String): SessionRow {
    val repo = AppGraph.repo
    val h = snapshot?.plan?.halaqaId?.takeIf { it.isNotBlank() } ?: student.halaqaId ?: error("الطالب غير مرتبط بحلقة")
    require(h == student.halaqaId || h in repo.activeSecondaryHalaqaIds(student.id)) { "الخطة لا تتبع عضوية الطالب" }
    repo.smartPlanIneligibleHalaqaIds()
    require(repo.isSmartPlanEligible(h)) { "هذا النشاط ليس حلقة حفظ" }
    val session = repo.ensureTodaySession(h, date, snapshot?.progress?.assignment?.kind ?: "hifz")
    require(session.halaqaId == h && session.date == date && session.type == SessionWorkflowRules.sessionTypeForAssignment(snapshot?.progress?.assignment?.kind ?: "hifz")) { "الجلسة لا تطابق الخطة" }
    return session
}
private data class QuickUndoToken(
    val receipt: com.mohammedsamir.halaqati.data.HalaqatiRepository.QuickSaveReceipt,
    val track: String,
    val entryKey: String,
    val studentName: String,
)

@Composable
fun QuickMemorizationScreen(pending: Int, onRefresh: () -> Unit) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<QuickMemorizationEntry>>(emptyList()) }
    val owner = AppGraph.repo.currentUserId()
    var selectedStudentId by rememberSaveable(owner) { mutableStateOf<String?>(null) }
    var track by rememberSaveable(owner) { mutableStateOf("general_hifz") }
    var completed by remember(owner) { mutableStateOf<Set<String>>(emptySet()) }
    var attendance by remember { mutableStateOf("present") }
    var mistakes by remember { mutableIntStateOf(0) }
    var prompts by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var undoToken by remember { mutableStateOf<QuickUndoToken?>(null) }
    var undoing by remember { mutableStateOf(false) }
    var fullRecitation by remember { mutableStateOf<Pair<QuickMemorizationEntry, SessionRow>?>(null) }

    suspend fun reload(force: Boolean = false) {
        if (saving || undoing || fullRecitation != null) return
        loading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                val students = AppGraph.repo.students(forceRefresh = force).filter { it.status == "active" }
                val snapshots = AppGraph.repo.planSnapshots(LocalDate.now(), forceRefresh = force).groupBy { it.student.id }
                val memberships = AppGraph.repo.studentHalaqaMemberships()
                val secondary = (0 until memberships.length()).mapNotNull { memberships.optJSONObject(it) }
                    .filter { it.optString("status", "active") == "active" }
                    .groupBy { it.optString("student_id") }
                AppGraph.repo.smartPlanIneligibleHalaqaIds()
                students.map { student ->
                    val allowed = secondary[student.id].orEmpty().map { it.optString("halaqa_id") }.toSet() + listOfNotNull(student.halaqaId)
                    val candidates = snapshots[student.id].orEmpty().filter { it.plan.halaqaId in allowed && AppGraph.repo.isSmartPlanEligible(it.plan.halaqaId) }
                    QuickMemorizationEntry(student, candidates.singleOrNull(), candidates.size > 1)
                }
            }
            entries = loaded
            val inTrack = loaded.filter { it.student.track == track }
            if (inTrack.none { it.student.id == selectedStudentId }) {
                selectedStudentId = inTrack.firstOrNull()?.student?.id
                mistakes = 0; prompts = 0; attendance = "present"
            }
            message = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message ?: "تعذر تجهيز التحفيظ السريع"
        } finally { loading = false }
    }

    LaunchedEffect(Unit) { reload() }
    val visible = entries.filter { it.student.track == track }
    val index = visible.indexOfFirst { it.student.id == selectedStudentId }.coerceAtLeast(0)
    val current = visible.getOrNull(index)
    val date = LocalDate.now(GazaTime.zone).toString()
    val entryKey = current?.let { quickEntryKey(it, date) }
    val busy = saving || undoing || loading || fullRecitation != null
    com.mohammedsamir.halaqati.ui.navigation.RegisterDraftExit(
        dirty = mistakes != 0 || prompts != 0 || attendance != "present",
        saving = saving || undoing,
    )
    val snapshot = current?.snapshot
    val assignment = snapshot?.progress?.assignment
    val duty = when {
        assignment != null && (assignment.pages > .001 || assignment.lineKeys.isNotEmpty()) -> "${planAssignmentText(assignment)} · ${plainNumber(assignment.pages)} ص"
        snapshot?.nextDuty != null -> "المقرر القادم ${snapshot.nextDuty.date} · ${planAssignmentText(snapshot.nextDuty.assignment)}"
        else -> "لا يوجد مقرر ذكي قابل للتسجيل الآن"
    }

    fun resetAndMove(delta: Int) {
        mistakes = 0; prompts = 0; attendance = "present"
        selectedStudentId = visible.getOrNull((index + delta).coerceIn(0, (visible.size - 1).coerceAtLeast(0)))?.student?.id
    }

    fun changeTrack(next: String) {
        if (busy || next == track) return
        track = next
        selectedStudentId = entries.firstOrNull { it.student.track == next }?.student?.id
        mistakes = 0; prompts = 0; attendance = "present"
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("التحفيظ السريع", onRefresh = { if (!busy) { scope.launch { reload(true) }; onRefresh() } }, pending = pending)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProFilterChip(track == "general_hifz", { changeTrack("general_hifz") }, "الحفظ العام", Modifier.weight(1f))
            ProFilterChip(track == "tathbit", { changeTrack("tathbit") }, "التثبيت", Modifier.weight(1f))
        }
        if (loading) {
            LoadingSkeleton(rows = 3, modifier = Modifier.padding(16.dp))
        } else if (current == null) {
            EmptyState("لا يوجد طلاب نشطون في هذا المسار")
        } else {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("الطالب ${index + 1} من ${visible.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlanHealthBadge(snapshot?.progress?.health ?: "green", snapshot?.progress?.healthLabel ?: "بدون خطة")
                        OneLineName(current.student.fullName, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(if ((assignment?.pages ?: 0.0) > .001) "مقرر اليوم" else "الخطة الذكية", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(duty, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { attendance = "present" }, enabled = !busy, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (attendance == "present") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)) { Text("✓ حاضر") }
                    Button(onClick = { attendance = "absent" }, enabled = !busy, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (attendance == "absent") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceVariant)) { Text("غائب") }
                    OutlinedButton(onClick = { attendance = "excused" }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("بعذر") }
                }
                if (attendance == "present") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickCounter("الأخطاء", mistakes, { mistakes = (mistakes - 1).coerceAtLeast(0) }, { mistakes += 1 }, Modifier.weight(1f), enabled = !busy)
                        QuickCounter("التلقين", prompts, { prompts = (prompts - 1).coerceAtLeast(0) }, { prompts += 1 }, Modifier.weight(1f), enabled = !busy)
                    }
                } else {
                    StateNotice(if (attendance == "excused") "سيُسجل غياب بعذر وتعيد الخطة توزيع الورد." else "سيُسجل غياب بدون عذر وتعيد الخطة توزيع الورد.", "warning")
                }
                if (current.ambiguous) StateNotice("توجد أكثر من خطة مناسبة؛ اختر الخطة من شاشة الخطط الذكية.", "warning")
                if (entryKey != null && entryKey in completed) StateNotice("تم رصد هذا الورد. للتسميع الإضافي استخدم النموذج الكامل.", "success")
                message?.let { StateNotice(it, if (it.startsWith("تم")) "success" else "error") }
                undoToken?.let { token ->
                    OutlinedButton(
                        onClick = {
                            if (!busy) scope.launch {
                                undoing = true
                                try {
                                    val undone = withContext(Dispatchers.IO) {
                                        AppGraph.repo.undoPendingQuickSave(token.receipt)
                                    }
                                    if (undone) {
                                        track = token.track
                                        selectedStudentId = token.receipt.studentId
                                        completed = completed - token.entryKey
                                        mistakes = 0; prompts = 0; attendance = "present"
                                        message = "تم التراجع عن آخر حفظ للطالب ${token.studentName}"
                                        onRefresh()
                                    } else {
                                        message = "تعذر التراجع الفوري لأن المزامنة بدأت؛ استخدم نموذج الجلسة الكامل للتعديل"
                                    }
                                    undoToken = null
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { message = e.message ?: "تعذر التراجع" }
                                finally { undoing = false }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(if (undoing) "جارٍ التراجع…" else "↶ تراجع عن آخر حفظ") }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { resetAndMove(-1) }, enabled = index > 0 && !busy, modifier = Modifier.weight(.8f).heightIn(min = 52.dp)) { Text("السابق") }
                    Button(
                        onClick = {
                            if (busy || current.ambiguous || entryKey == null || entryKey in completed) return@Button
                            val entry = current
                            val savedKey = entryKey
                            val savedTrack = track
                            val savedAttendance = attendance
                            val savedMistakes = mistakes
                            val savedPrompts = prompts
                            val clientId = java.util.UUID.randomUUID().toString()
                            saving = true
                            scope.launch {
                                try {
                                    val receipt = withContext(Dispatchers.IO) {
                                        check(AppGraph.repo.currentUserId() == owner) { "تغير الحساب" }
                                        val snap = entry.snapshot
                                        val a = snap?.progress?.assignment
                                        if (savedAttendance == "present") {
                                            require(snap != null && a != null && a.pages > .001) { "لا يوجد مقرر ذكي قابل للتسجيل الآن" }
                                        }
                                        val session = resolvePlanSession(entry.student, snap, date)
                                        val draft = if (savedAttendance == "present" && snap != null && a != null) {
                                            val safety = SafetyScoring.calculate(a.pages, savedMistakes, savedPrompts)
                                            RecitationDraft(
                                                clientId = clientId,
                                                studentId = entry.student.id,
                                                sessionId = session.id,
                                                activityType = com.mohammedsamir.halaqati.data.TrackActivityPolicy.quickSaveActivity(entry.student.track, a.kind, session.type),
                                                startPage = a.startPage, endPage = a.endPage, pages = a.pages,
                                                mistakes = savedMistakes, prompts = savedPrompts,
                                                evaluation = SafetyScoring.inferredEvaluation(safety, true),
                                                smartPlanId = snap.plan.id, smartPlanPhaseId = snap.phase?.id,
                                                smartPlanType = snap.plan.type, smartPlanDate = date,
                                                qcfLineKeys = a.lineKeys,
                                                startSurah = a.exactRange?.first?.surah, startAyah = a.exactRange?.first?.ayah,
                                                endSurah = a.exactRange?.second?.surah, endAyah = a.exactRange?.second?.ayah,
                                            )
                                        } else null
                                        AppGraph.repo.saveQuickMemorization(session.id, entry.student.id, savedAttendance, draft)
                                    }
                                    undoToken = QuickUndoToken(receipt, savedTrack, savedKey, entry.student.fullName)
                                    completed = completed + savedKey
                                    message = if (savedAttendance == "present") "تم حفظ التسميع محليًا" else "تم حفظ الغياب محليًا"
                                    com.mohammedsamir.halaqati.ui.components.HalaqatiMotionEvents.saved()
                                    resetAndMove(1)
                                    onRefresh()
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { message = e.message ?: "تعذر الحفظ" }
                                finally { saving = false }
                            }
                        },
                        enabled = !busy && !current.ambiguous && entryKey != null && entryKey !in completed && (attendance != "present" || (assignment?.pages ?: 0.0) > .001),
                        modifier = Modifier.weight(1.5f).heightIn(min = 52.dp),
                    ) { Text(if (saving) "جارٍ الحفظ…" else if (attendance == "present") "✓ تمّ التسميع وحفظ" else "حفظ الغياب والتالي") }
                    OutlinedButton(onClick = { resetAndMove(1) }, enabled = index < visible.lastIndex && !busy, modifier = Modifier.weight(.8f).heightIn(min = 52.dp)) { Text("التالي") }
                }
                OutlinedButton(
                    onClick = {
                        if (!busy && !current.ambiguous) {
                            saving = true
                            scope.launch {
                                try {
                                    val session = withContext(Dispatchers.IO) { resolvePlanSession(current.student, current.snapshot, date) }
                                    fullRecitation = current to session
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { message = e.message ?: "تعذر فتح جلسة اليوم" }
                                finally { saving = false }
                            }
                        }
                    },
                    enabled = !busy && !current.ambiguous,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("نموذج التسميع الكامل") }
            }
        }
    }

    fullRecitation?.let { (entry, session) ->
        val a = entry.snapshot?.progress?.assignment
        RecitationDialog(
            student = entry.student,
            session = session,
            close = { fullRecitation = null },
            onSaved = { _ -> completed = completed + quickEntryKey(entry, session.date); fullRecitation = null; scope.launch { reload(false) }; onRefresh() },
            prefillStartPage = a?.startPage,
            prefillEndPage = a?.endPage,
            prefillPages = a?.pages?.takeIf { it > 0.0 },
            smartPlanId = entry.snapshot?.plan?.id,
            smartPlanPhaseId = entry.snapshot?.phase?.id,
            smartPlanType = entry.snapshot?.plan?.type,
            smartPlanDate = LocalDate.now().toString(),
            qcfLineKeys = a?.lineKeys.orEmpty(),
            prefillExactRange = a?.exactRange,
        )
    }
}

@Composable
private fun QuickCounter(label: String, value: Int, minus: () -> Unit, plus: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = minus, enabled = enabled, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) { Icon(Icons.Default.Remove, contentDescription = "إنقاص $label") }
                Text(value.toString(), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily), fontWeight = FontWeight.Bold)
                IconButton(onClick = plus, enabled = enabled, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) { Icon(Icons.Default.Add, contentDescription = "زيادة $label") }
            }
        }
    }
}

@Composable
fun PlansScreen(
    profile: Profile,
    pending: Int,
    onRefresh: () -> Unit,
    vm: com.mohammedsamir.halaqati.ui.plans.PlansViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val scope = rememberCoroutineScope()
    val canManage = profile.role !in setOf(UserRole.GUARDIAN, UserRole.STUDENT)
    val vmState by vm.state.collectAsState()
    val rows = vmState.rows
    val lastGood = vmState.lastGood
    val allPlans = vmState.allPlans
    val students = vmState.students
    val halaqas = vmState.halaqas
    val categories = vmState.categories
    val monthArchives = vmState.monthArchives
    val loading = vmState.loading
    val refreshingPlans = vmState.refreshing
    val online = vmState.online
    var message by remember(profile.id) { mutableStateOf<String?>(null) }
    var messageKind by remember(profile.id) { mutableStateOf("info") }
    LaunchedEffect(vmState.message, vmState.messageKind, vmState.lastUpdatedAt) {
        message = vmState.message
        messageKind = vmState.messageKind
    }
    var query by androidx.compose.runtime.saveable.rememberSaveable(profile.id, profile.role) { mutableStateOf("") }
    var track by androidx.compose.runtime.saveable.rememberSaveable(profile.id, profile.role) { mutableStateOf("all") }
    var performanceFilter by androidx.compose.runtime.saveable.rememberSaveable(profile.id, profile.role) { mutableStateOf("all") }
    var showFilters by remember { mutableStateOf(false) }
    var guardianStudentId by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<PlanSnapshot?>(null) }
    var planRecitation by remember { mutableStateOf<Pair<PlanSnapshot, SessionRow>?>(null) }
    var preparing by remember { mutableStateOf<String?>(null) }
    var showManager by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var editPlan by remember { mutableStateOf<PlanRow?>(null) }
    var overrideParent by remember { mutableStateOf<PlanRow?>(null) }
    var phasePlan by remember { mutableStateOf<PlanRow?>(null) }
    var phaseDirect by remember { mutableStateOf(false) }
    var showBulkCycleManager by remember { mutableStateOf(false) }
    var historyStudent by remember { mutableStateOf<Student?>(null) }
    var rollingMonth by remember { mutableStateOf(false) }
    var confirmRollMonth by remember { mutableStateOf(false) }
    var rollNext by remember { mutableStateOf(false) }
    var rollError by remember { mutableStateOf<String?>(null) }
    var autoRebaseAfterRoll by remember { mutableStateOf(true) }
    var showPlanActions by remember { mutableStateOf(false) }
    var expandedPlanKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val plansListState = androidx.compose.foundation.lazy.rememberLazyListState()

    fun reload(force: Boolean = false) {
        vm.reload(profile = profile, force = force)
    }

    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    val remoteCoreEpoch by AppGraph.repo.remoteCoreEpoch.collectAsState()
    LaunchedEffect(profile.id, syncEpoch, remoteCoreEpoch) {
        vm.bind(profile = profile, syncEpoch = syncEpoch, remoteCoreEpoch = remoteCoreEpoch)
    }

    val guardianChildren = rows.map { it.student }.distinctBy { it.id }
    LaunchedEffect(profile.role, guardianChildren.map { it.id }) {
        if (profile.role == UserRole.GUARDIAN && guardianStudentId !in guardianChildren.map { it.id }) {
            guardianStudentId = guardianChildren.firstOrNull()?.id
        }
    }
    // RC25: plans follow the chosen halaqa; earlier months are listed below the current month.
    val plansUserId = remember { AppGraph.store.load()?.userId }
    val plansScopes by AppGraph.halaqaScope.selected.collectAsState()
    val planHalaqaChoices = halaqas.filter { it.optBoolean("active", true) }.map { it.optString("id") to it.optString("name", "حلقة") }
    val planScope = if (canManage) {
        HalaqaScopeRules.resolve(profile.role.name.lowercase(), planHalaqaChoices.map { it.first }, plansScopes[plansUserId])
    } else HalaqaScope(null, false, false)
    var planMonthOverrides by remember(planScope.selectedId) { mutableStateOf<Map<MonthKey, Boolean>>(emptyMap()) }
    val todayPlanMonth = remember { MonthKey.parse(LocalDate.now().toString()) ?: MonthKey(2026, 1) }
    val previousMonthGroups = remember(allPlans, monthArchives, planScope.selectedId, todayPlanMonth) {
        val currentKey = "%04d-%02d".format(java.util.Locale.US, todayPlanMonth.year, todayPlanMonth.month)
        MonthGrouping.group(
            PlanHistoryRules.merge(
                plans = allPlans.map { PlanHistoryRules.PlanInput(it.id, it.studentId.orEmpty(), it.halaqaId, it.startDate, it.title, it.status) },
                archives = monthArchives,
                currentMonth = currentKey,
                halaqaId = planScope.selectedId,
            ),
        ) { it.month }
    }
    val filtered = rows.filter { snapshot ->
        val performance = snapshot.progress.healthLabel
        (planScope.selectedId == null || (snapshot.student.halaqaId ?: snapshot.plan.halaqaId) == planScope.selectedId) &&
        (profile.role != UserRole.GUARDIAN || guardianStudentId == null || snapshot.student.id == guardianStudentId) &&
            (track == "all" || snapshot.student.track == track) &&
            (performanceFilter == "all" || performanceFilter == performance) &&
            (query.isBlank() || SessionWorkflowRules.matchesSearch(snapshot.student.fullName, query) ||
                SessionWorkflowRules.matchesSearch(snapshot.plan.title, query))
    }
    val healthCounts = rows.groupingBy { it.progress.health }.eachCount()
    val currentMonthKey = "%04d-%02d".format(java.util.Locale.US, todayPlanMonth.year, todayPlanMonth.month)
    val scopedActivePlans = rows.filter { planScope.selectedId == null || (it.student.halaqaId ?: it.plan.halaqaId) == planScope.selectedId }
    val hasStalePlans = scopedActivePlans.any { snap ->
        val startKey = snap.plan.startDate.take(7)
        startKey.length == 7 && startKey < currentMonthKey
    }
    val showRolloverBanner = canManage && (
        LocalDate.now().dayOfMonth <= 10 ||
            (!loading && (scopedActivePlans.isEmpty() || hasStalePlans))
    )

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = if (profile.role == UserRole.GUARDIAN) "خطط الأبناء" else "الخطط الذكية",
            onRefresh = {
                vm.refresh(profile = profile, force = true, triggerGlobalSync = onRefresh)
            },
            pending = pending,
            kicker = if (canManage) "${todayPlanMonth.label()} · ${filtered.size} خطة" else null,
        )

        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (profile.role == UserRole.GUARDIAN) {
                if (guardianChildren.isNotEmpty()) {
                    ResponsiveChipGrid(items = guardianChildren, minItemWidth = 145.dp, maxColumns = 2) { child, itemModifier ->
                        ProFilterChip(
                            selected = guardianStudentId == child.id,
                            onClick = { guardianStudentId = child.id },
                            label = child.fullName,
                            modifier = itemModifier.fillMaxWidth(),
                            showCheckIcon = false,
                        )
                    }
                }
                filtered.firstOrNull()?.let { snap ->
                    val a = snap.progress.assignment
                    val required = snap.progress.dailyTarget
                    val completed = snap.progress.completedToday
                    val remaining = (required - completed).coerceAtLeast(0.0)
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("مقرر اليوم", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
                                Spacer(Modifier.weight(1f))
                                Text("${plainNumber(completed)}/${plainNumber(required)} ص", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                when {
                                    a.startPage != null || a.endPage != null || a.lineKeys.isNotEmpty() -> "${planAssignmentText(a)} · ${plainNumber(a.pages)} ص"
                                    a.pages > 0 -> "${assignmentKindAr(a.kind)} · ${plainNumber(a.pages)} ص"
                                    snap.progress.remaining <= 0.0 -> "اكتملت خطة هذا الشهر"
                                    else -> "لا يوجد مقرر اليوم"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (remaining > 0.001) {
                                LinearProgressIndicator(
                                    drawStopIndicator = {}, progress = { if (required > .001) (completed / required).toFloat().coerceIn(0f,1f) else 0f },
                                    modifier = Modifier.fillMaxWidth().height(5.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (canManage) {
                CompactSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "بحث باسم الطالب أو الخطة",
                    modifier = Modifier.fillMaxWidth(),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BadgedBox(badge = { if (track != "all" || performanceFilter != "all" || planScope.selectedId != null) Badge() }) {
                                IconButton(onClick = { showFilters = true }, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                                    Icon(Icons.Default.FilterAlt, contentDescription = "تصفية الخطط")
                                }
                            }
                            IconButton(onClick = { showPlanActions = true }, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                                Icon(Icons.Default.Tune, contentDescription = "إدارة الخطط والإعدادات المتقدمة")
                            }
                        }
                    },
                )
            }
            if (track != "all" || performanceFilter != "all") {
                val activeFilters = buildList {
                    if (track != "all") add("track" to if (track == "general_hifz") "الحفظ العام ×" else "التثبيت ×")
                    if (performanceFilter != "all") add("performance" to "$performanceFilter ×")
                    add("clear" to "مسح الفلاتر")
                }
                ResponsiveChipGrid(items = activeFilters, minItemWidth = 118.dp, maxColumns = 3) { pair, itemModifier ->
                    AssistChip(
                        onClick = { when (pair.first) { "track" -> track = "all"; "performance" -> performanceFilter = "all"; else -> { track = "all"; performanceFilter = "all" } } },
                        label = { Text(pair.second, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = itemModifier.fillMaxWidth(),
                    )
                }
            }
        }

        message?.let { StateNotice(it, kind = messageKind, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
        if (loading && rows.isEmpty()) LoadingSkeleton(rows = 3, modifier = Modifier.padding(12.dp))
        if (!loading && filtered.isEmpty() && lastGood.isEmpty() && messageKind != "error") EmptyState("لا توجد خطط فعالة مطابقة")

        PullToRefreshBox(
            isRefreshing = refreshingPlans,
            onRefresh = { vm.refresh(profile = profile, force = true, triggerGlobalSync = onRefresh) },
            modifier = Modifier.weight(1f),
        ) {
        LazyColumn(
            state = plansListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showRolloverBanner) {
                item(key = "rollover-banner", contentType = "rollover-banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .nourHeroFill(primary = MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Autorenew,
                                contentDescription = null,
                                tint = HalaqatiDesignColors.AntiqueGold,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "تجديد خطط ${todayPlanMonth.label()}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "اعتماد الشهر الجديد بنفس أهداف الطلاب ومواصلة من آخر نقطة.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = {
                                    rollNext = false
                                    rollError = null
                                    confirmRollMonth = true
                                },
                                enabled = !rollingMonth,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HalaqatiDesignColors.GoldCtaBg,
                                    contentColor = HalaqatiDesignColors.GoldCtaInk,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("تجديد الشهر", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
            items(lastGood.filter { p -> (planScope.selectedId == null || p.halaqaId == planScope.selectedId) &&
                (query.isBlank() || SessionWorkflowRules.matchesSearch(p.studentName, query) || SessionWorkflowRules.matchesSearch(p.planTitle, query)) },
                key = { "last-good:${it.studentId}:${it.planId}" }) { p ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(p.studentName, fontWeight = FontWeight.Bold)
                        Text(p.planTitle, style = MaterialTheme.typography.bodyMedium)
                        Text("آخر إنجاز شهري محفوظ: ${plainNumber(p.completed)} / ${plainNumber(p.target)} ص")
                        Text("بتاريخ ${p.observedOn} · المقرر الحالي غير متاح", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            val planGroupsByHalaqa: List<Pair<String?, List<PlanSnapshot>>> = if (canManage && planScope.selectedId == null && planHalaqaChoices.size > 1) {
                val halaqaNames = planHalaqaChoices.toMap()
                filtered.groupBy { it.student.halaqaId ?: it.plan.halaqaId }.entries
                    .sortedBy { halaqaNames[it.key].orEmpty() }
                    .map { entry -> ((halaqaNames[entry.key] ?: "بدون حلقة") + " · " + entry.value.size + " خطة") to entry.value }
            } else listOf(null to filtered)
            planGroupsByHalaqa.forEach { (groupTitle, groupRows) ->
              if (groupTitle != null) {
                item(key = "plan-halaqa-header-" + groupTitle, contentType = "halaqa-header") {
                    com.mohammedsamir.halaqati.ui.components.NourSectionTitle(groupTitle, entity = com.mohammedsamir.halaqati.ui.theme.Entity.HALAQA)
                }
              }
              items(groupRows, key = { "${it.student.id}:${it.plan.id}" }, contentType = { "smart_plan" }) { snapshot ->
                val key = "${snapshot.student.id}:${snapshot.plan.id}"
                val expanded = key in expandedPlanKeys
                SmartPlanAccordionCard(
                    snapshot = snapshot,
                    expanded = expanded,
                    canManage = canManage,
                    busy = preparing == snapshot.plan.id,
                    onToggle = { expandedPlanKeys = if (expanded) expandedPlanKeys - key else expandedPlanKeys + key },
                    onDetails = { details = snapshot },
                    onHistory = { historyStudent = snapshot.student },
                    onEdit = { overrideParent = null; editPlan = snapshot.plan; showEditor = true },
                    onPhases = { phaseDirect = false; phasePlan = snapshot.plan },
                    onEditPhase = { phaseDirect = true; phasePlan = snapshot.plan },
                    onRecite = {
                        val assignment = snapshot.progress.assignment
                        preparing = snapshot.plan.id
                        scope.launch {
                            try {
                                val session = withContext(Dispatchers.IO) {
                                    resolvePlanSession(snapshot.student, snapshot, LocalDate.now(GazaTime.zone).toString())
                                }
                                planRecitation = snapshot to session
                                message = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = e.message ?: "تعذر تجهيز جلسة التسميع"
                                messageKind = "error"
                            } finally { preparing = null }
                        }
                    },
                )
              }
            }
            if (canManage && previousMonthGroups.isNotEmpty()) {
                item(key = "plan-previous-title", contentType = "section-title") {
                    Text(
                        "الأشهر السابقة",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
                previousMonthGroups.forEach { group ->
                    val isOpen = planMonthOverrides[group.key] ?: (group.key == todayPlanMonth.previous())
                    item(key = "plan-month-" + group.key.year + "-" + group.key.month, contentType = "month") {
                        MonthSectionHeader(
                            label = group.key.label(),
                            summary = "${group.items.size} خطة",
                            expanded = isOpen,
                            onToggle = { planMonthOverrides = planMonthOverrides + (group.key to !isOpen) },
                        )
                    }
                    if (isOpen) items(group.items, key = { "plan-history-" + it.key }, contentType = { "plan-history" }) { entry ->
                        val studentName = students.firstOrNull { it.id == entry.studentId }?.fullName.orEmpty()
                        PlanHistoryLine(
                            title = entry.title,
                            subtitle = studentName,
                            status = entry.status,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(120.dp)) }
        }
        }
    }
    if (canManage) {
        CollapsingFab(
            listState = plansListState,
            label = "خطة ذكية",
            icon = Icons.Default.Add,
        ) {
            overrideParent = null
            editPlan = null
            showEditor = true
        }
    }
    }

    historyStudent?.let { student ->
        PlanMonthHistorySheet(student = student, close = { historyStudent = null })
    }

    details?.let { snapshot ->
        PlanDetailDialog(snapshot = snapshot, close = { details = null })
    }

    planRecitation?.let { (snapshot, session) ->
        val assignment = snapshot.progress.assignment
        RecitationDialog(
            student = snapshot.student,
            session = session,
            close = { planRecitation = null },
            onSaved = { _ ->
                planRecitation = null
                // The local Outbox/cache is already authoritative; recompute immediately from it.
                // Network reconciliation continues in the background and must not block closing the editor.
                scope.launch { reload(force = false) }
                onRefresh()
            },
            prefillStartPage = assignment.startPage,
            prefillEndPage = assignment.endPage,
            prefillPages = assignment.pages.takeIf { it > 0.0 },
            smartPlanId = snapshot.plan.id,
            smartPlanPhaseId = snapshot.phase?.id,
            smartPlanType = snapshot.plan.type,
            smartPlanDate = LocalDate.now().toString(),
            qcfLineKeys = assignment.lineKeys,
            prefillExactRange = assignment.exactRange,
            activityTypeOverride = when (assignment.kind) {
                "sard" -> "sard"
                "review" -> "review_near"
                "tathbit" -> "tathbit"
                "test" -> "test"
                else -> "new_hifz"
            },
        )
    }

    if (confirmRollMonth) {
        HalaqatiAlertDialog(
            onDismissRequest = { if (!rollingMonth) confirmRollMonth = false },
            title = { Text("بدء دورة شهر جديدة") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val rollMonth = LocalDate.now().withDayOfMonth(1).plusMonths(if (rollNext) 1 else 0)
                    Text("اختر الشهر الذي تريد بدءه. سيغلق النظام مراحل الشهر السابق ويحفظها في أرشيف كل طالب، ثم ينشئ أو يصلح خطة الشهر المختار لكل طالب بشكل فردي.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProFilterChip(!rollNext, { rollNext = false }, "هذا الشهر (${LocalDate.now().year}-${LocalDate.now().monthValue.toString().padStart(2, '0')})", showCheckIcon = false)
                        val nextMonth = LocalDate.now().withDayOfMonth(1).plusMonths(1)
                        ProFilterChip(rollNext, { rollNext = true }, "الشهر القادم (${nextMonth.year}-${nextMonth.monthValue.toString().padStart(2, '0')})", showCheckIcon = false)
                    }
                    Text("الشهر المحدد: ${rollMonth.year}-${rollMonth.monthValue.toString().padStart(2, '0')}", fontWeight = FontWeight.Bold, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
                    rollError?.let { StateNotice("تعذر التنفيذ: $it", kind = "error") }
                    StateNotice("الحفظ: 1–22 · هدف كل طالب = هدفه الشخصي السابق. السرد: 23–نهاية الشهر · 25 صفحة للجميع.", kind = "info")
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !rollingMonth) { autoRebaseAfterRoll = !autoRebaseAfterRoll },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(
                                checked = autoRebaseAfterRoll,
                                onCheckedChange = { autoRebaseAfterRoll = it },
                                enabled = !rollingMonth,
                            )
                            Text(
                                text = "مواصلة النطاق تلقائياً من آخر نقطة وصلها كل طالب",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    val preview = rows.filter { it.student.track != "tathbit" }.distinctBy { it.student.id }.take(8)
                    if (preview.isNotEmpty()) {
                        Text("معاينة الأهداف", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        preview.forEach { item ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                OneLineName(item.student.fullName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("حفظ ${plainNumber(item.plan.target)} ص · سرد 25 ص", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (rows.distinctBy { it.student.id }.size > preview.size) Text("… وباقي الطلاب حسب أهدافهم الشخصية", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("بعد التنفيذ سيتم فحص كل طالب؛ لن تعتبر العملية ناجحة لمجرد وجود خطة، بل يجب وجود مرحلتي الحفظ والسرد بالتواريخ الصحيحة. طلاب التثبيت يبقون على محرك التثبيت الشهري المستقل.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!rollingMonth) scope.launch {
                            rollingMonth = true
                            try {
                                rollError = null
                                val targetMonth = LocalDate.now().withDayOfMonth(1).plusMonths(if (rollNext) 1 else 0)
                                val result = withContext(Dispatchers.IO) { AppGraph.repo.rollMonthlySmartPlans(targetMonth) }
                                var rebaseNote = ""
                                if (autoRebaseAfterRoll) {
                                    try {
                                        val previews = withContext(Dispatchers.IO) { AppGraph.repo.planRangeRebasePreviews(planScope.selectedId) }
                                        val eligible = previews.filter { it.canApply }
                                        rebaseNote = if (eligible.isNotEmpty()) {
                                            val rebasedCount = withContext(Dispatchers.IO) { AppGraph.repo.applyPlanRangeRebase(eligible) }
                                            " · تم تحديث نطاق ${rebasedCount} خطة"
                                        } else {
                                            " · لا توجد نطاقات بحاجة لتعديل"
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        rebaseNote = " · تعذر مواصلة النطاق تلقائياً (${e.message ?: "يمكنك ضبطه يدوياً"})"
                                    }
                                }
                                reload(force = true)
                                messageKind = "success"
                                message = "تم فحص ${result.optInt("students_checked", 0)} طالب · ${result.optInt("verified_students", 0)} خطة سليمة · ${result.optInt("repaired_phases", 0)} مرحلة تم إصلاحها · ${result.optInt("archived_duplicate_plans", 0)} تعارض مؤرشف$rebaseNote"
                                confirmRollMonth = false
                                onRefresh()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                messageKind = "error"
                                rollError = e.message ?: "تعذر بدء دورة الشهر الجديدة"
                                message = rollError
                            } finally { rollingMonth = false }
                        }
                    },
                    enabled = !rollingMonth,
                ) { Text(if (rollingMonth) "جاري التنفيذ…" else "تأكيد وإنشاء الشهر") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRollMonth = false }, enabled = !rollingMonth) { Text("إلغاء") }
            },
        )
    }

    if (showPlanActions) {
        ModalBottomSheet(onDismissRequest = { showPlanActions = false }) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val secondaryColor = MaterialTheme.colorScheme.secondary
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiDecoratedSheetHeader(
                    title = "إدارة الخطط",
                    subtitle = "تجديد الشهر، الإدارة الجماعية، والأرشيف",
                    iconVector = Icons.Default.Tune,
                    onClose = { showPlanActions = false },
                )
                HalaqatiDecoratedActionRow(
                    title = "تجديد الشهر",
                    subtitle = "اعتماد دورة شهر جديدة مع مواصلة النطاق تلقائياً",
                    iconVector = Icons.Default.Autorenew,
                    gradientColors = listOf(HalaqatiDesignColors.Hero, HalaqatiDesignColors.Gold),
                    enabled = !rollingMonth,
                    onClick = {
                        showPlanActions = false
                        rollError = null
                        rollNext = LocalDate.now().dayOfMonth >= 26
                        confirmRollMonth = true
                    },
                )
                HalaqatiDecoratedActionRow(
                    title = "إدارة السرد والحفظ الجماعي",
                    subtitle = "إغلاق مرحلة الحفظ وجدولة السرد لجميع الطلاب",
                    iconVector = Icons.Default.Groups,
                    gradientColors = listOf(primaryColor, HalaqatiDesignColors.Hero),
                    onClick = {
                        showPlanActions = false
                        showBulkCycleManager = true
                    },
                )
                HalaqatiDecoratedActionRow(
                    title = "أرشيف وحالات الخطط",
                    subtitle = "تفعيل، إيقاف، أرشفة وتعديل الخطط الفردية",
                    iconVector = Icons.Default.Inventory2,
                    gradientColors = listOf(HalaqatiDesignColors.Hero, secondaryColor),
                    onClick = {
                        showPlanActions = false
                        showManager = true
                    },
                )
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("تصفية الخطط", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (planScope.showSwitcher) {
                    Text("الحلقة", style = MaterialTheme.typography.labelLarge)
                    HalaqaScopeBar(
                        halaqas = planHalaqaChoices,
                        selectedId = planScope.selectedId,
                        onSelect = { AppGraph.halaqaScope.select(plansUserId, it) },
                        allLabel = "كل الحلقات (مجمّعة)",
                    )
                }
                Text("المسار", style = MaterialTheme.typography.labelLarge)
                ResponsiveChipGrid(items = listOf("all" to "الكل", "general_hifz" to "الحفظ العام", "tathbit" to "التثبيت"), minItemWidth = 112.dp, maxColumns = 3) { pair, itemModifier ->
                    ProFilterChip(track == pair.first, { track = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                }
                Text("مستوى المتابعة", style = MaterialTheme.typography.labelLarge)
                ResponsiveChipGrid(items = listOf("all", "متقدم", "على المسار", "يحتاج انتباه", "يحتاج متابعة"), minItemWidth = 118.dp, maxColumns = 2) { label, itemModifier ->
                    val n = if (label == "all") rows.size else rows.count { it.progress.healthLabel == label }
                    ProFilterChip(performanceFilter == label, { performanceFilter = label }, (if (label == "all") "الكل" else label) + " ($n)", itemModifier.fillMaxWidth(), showCheckIcon = false)
                }
                Button(
                    onClick = { showFilters = false },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("تطبيق") }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    if (showBulkCycleManager) {
        SmartPlanBulkCycleManagerSheet(
            plans = allPlans,
            students = students,
            snapshots = rows,
            onDismiss = { showBulkCycleManager = false },
            onChanged = {
                scope.launch { reload(force = true) }
                onRefresh()
            },
        )
    }

    if (showManager) {
        PlansManagerSheet(
            plans = allPlans,
            students = students,
            halaqas = halaqas,
            categories = categories,
            onDismiss = { showManager = false },
            onAdd = { showManager = false; editPlan = null; showEditor = true },
            onEdit = { plan ->
                showManager = false
                overrideParent = null
                editPlan = plan
                showEditor = true
            },
            onOverride = { plan -> showManager = false; editPlan = null; overrideParent = plan; showEditor = true },
            onPhases = { plan -> showManager = false; phasePlan = plan },
            onStatus = { plan, status ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { AppGraph.repo.setPlanStatus(plan.id, status) }
                        reload()
                        messageKind = "success"
                        message = when (status) {
                            "archived" -> "تمت أرشفة الخطة"
                            "paused" -> "تم إيقاف الخطة مؤقتاً"
                            "active" -> "تم تفعيل الخطة"
                            else -> "تم تحديث حالة الخطة"
                        }
                        onRefresh()
                    } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                        message = e.message ?: "تعذر تحديث الخطة"
                        messageKind = "error"
                    }
                }
            },
        )
    }


    phasePlan?.let { plan ->
        SmartPlanPhasesManagerSheet(
            plan = plan,
            snapshots = rows.filter { it.plan.id == plan.id },
            directEdit = phaseDirect,
            onDismiss = { phasePlan = null; phaseDirect = false },
            onChanged = {
                scope.launch { reload(false) }
                onRefresh()
            },
        )
    }

    if (showEditor) {
        SmartPlanEditorDialog(
            current = editPlan,
            template = overrideParent,
            students = students,
            halaqas = halaqas,
            categories = categories,
            onDismiss = { showEditor = false; editPlan = null; overrideParent = null },
            onSave = { draft ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { AppGraph.repo.saveSmartPlan(draft) }
                        showEditor = false
                        editPlan = null
                        overrideParent = null
                        reload()
                        message = "تم حفظ الخطة الذكية"
                        com.mohammedsamir.halaqati.ui.components.HalaqatiMotionEvents.saved()
                        messageKind = "success"
                        onRefresh()
                    } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                        message = e.message ?: "تعذر حفظ الخطة"
                        messageKind = "error"
                    }
                }
            },
        )
    }
}

@Composable
private fun PlanMonthHistorySheet(student: Student, close: () -> Unit) {
    var rows by remember(student.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember(student.id) { mutableStateOf(true) }
    var message by remember(student.id) { mutableStateOf<String?>(null) }
    var fresh by remember(student.id) { mutableStateOf(false) }
    var verifiedAt by remember(student.id) { mutableStateOf<String?>(null) }
    var revision by remember(student.id) { mutableIntStateOf(0) }
    LaunchedEffect(student.id, revision) {
        loading = true
        try {
            val result = withContext(Dispatchers.IO) { AppGraph.repo.studentPlanMonthHistoryResult(student.id) }
            val arr = result.rows
            rows = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            fresh = result.fresh
            verifiedAt = result.verifiedAt
            message = result.notice
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            rows = emptyList()
            fresh = false
            verifiedAt = null
            message = "تعذر تحميل أرشيف الخطط"
        } finally { loading = false }
    }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("أرشيف خطط ${student.fullName}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("كل شهر محفوظ كما انتهى، ولا يتغير عند بدء الخطة التالية.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = close, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Close, contentDescription = "إغلاق") }
            }
            Spacer(Modifier.height(8.dp))
            verifiedAt?.let { Text("آخر تحقق: ${it.take(16).replace('T', ' ')} (غزة)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            message?.let { StateNotice(it, kind = "warning") }
            if (!loading && !fresh) TextButton(onClick = { revision++ }) { Text("إعادة المحاولة") }
            if (loading) LoadingSkeleton(rows = 3)
            if (!loading && fresh && rows.isEmpty()) EmptyState("لا يوجد شهر مؤرشف بعد؛ سيظهر الأرشيف بعد إغلاق أول خطة شهرية.")
            LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
            ) {
                items(rows, key = { it.optString("id") }) { row ->
                    val month = row.optString("period_month").take(7).replace('-', '/')
                    val target = row.optDouble("target_pages", 0.0)
                    val done = row.optDouble("done_pages").takeIf { it.isFinite() && it >= 0 }
                    val sardTarget = row.optDouble("sard_target_pages", 0.0)
                    val sardDone = row.optDouble("sard_done_pages").takeIf { it.isFinite() && it >= 0 }
                    val planType = row.optString("plan_type")
                    val snapshot = row.optJSONObject("snapshot")
                    val needsReview = snapshot?.optString("verification") == "requires_android_parity" || done == null || (sardTarget > .001 && sardDone == null)
                    val percent = if (target > .001 && done != null) done * 100.0 / target else null
                    val sardPercent = if (sardTarget > .001 && sardDone != null) sardDone * 100.0 / sardTarget else null
                    val complete = !needsReview && target > .001 && done != null && done + .001 >= target && (sardTarget <= .001 || sardDone != null && sardDone + .001 >= sardTarget)
                    var expanded by rememberSaveable(row.optString("id")) { mutableStateOf(false) }
                    fun anchorLabel(anchor: JSONObject?): String? {
                        val a = anchor ?: return null
                        val first = a.optInt("start_surah")
                        val firstAyah = a.optInt("start_ayah")
                        val last = a.optInt("end_surah")
                        val lastAyah = a.optInt("end_ayah")
                        return if (first in 1..114 && firstAyah > 0 && last in 1..114 && lastAyah > 0)
                            "${first}:${firstAyah} – ${last}:${lastAyah}" else null
                    }
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(month.ifBlank { "شهر سابق" }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    Text(row.optString("title", if (planType == "tathbit") "خطة التثبيت" else "الخطة الذكية"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(if (needsReview || target <= .001) "تحتاج مراجعة" else if (complete) "مكتملة" else "منتهية", if (complete) "success" else "warning")
                            }
                            if (percent != null && done != null) {
                                AnimatedLinearProgress(progress = (percent / 100.0).coerceIn(0.0, 1.0).toFloat(), modifier = Modifier.fillMaxWidth().height(6.dp))
                                Text("${if (planType == "tathbit") "التثبيت" else "الحفظ"}: ${plainNumber(done)} / ${plainNumber(target)} ص · ${plainNumber(percent)}٪", style = MaterialTheme.typography.bodyMedium)
                            } else {
                                Text(if (done == null && target > .001) "الإنجاز غير متحقق منه · الهدف ${plainNumber(target)} ص" else "هدف الخطة غير متاح أو يحتاج مراجعة", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (sardPercent != null && sardDone != null) {
                                AnimatedLinearProgress(progress = (sardPercent / 100.0).coerceIn(0.0, 1.0).toFloat(), modifier = Modifier.fillMaxWidth().height(6.dp))
                                Text("السرد: ${plainNumber(sardDone)} / ${plainNumber(sardTarget)} ص · ${plainNumber(sardPercent)}٪", style = MaterialTheme.typography.bodyMedium)
                            } else if (sardTarget > .001) {
                                Text("السرد: الإنجاز غير متحقق منه · الهدف ${plainNumber(sardTarget)} ص", style = MaterialTheme.typography.bodyMedium)
                            } else if (sardDone != null && sardDone > .001) {
                                Text("السرد: ${plainNumber(sardDone)} ص · الهدف غير متاح", style = MaterialTheme.typography.bodyMedium)
                            }
                            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (expanded) "إخفاء التفاصيل" else "عرض تفاصيل الشهر")
                            }
                            if (expanded) {
                                HorizontalDivider()
                                val from = snapshot?.optString("start_date").orEmpty()
                                val to = snapshot?.optString("end_date").orEmpty()
                                if (from.isNotBlank() && to.isNotBlank()) Text("مدة الخطة: $from – $to", style = MaterialTheme.typography.bodySmall)
                                anchorLabel(row.optJSONObject("start_anchor"))?.let { Text("أول تسميع: $it", style = MaterialTheme.typography.bodySmall) }
                                anchorLabel(row.optJSONObject("end_anchor"))?.let { Text("آخر تسميع: $it", style = MaterialTheme.typography.bodySmall) }
                                if (done != null && target > .001 && done > target) Text("إنجاز إضافي: ${plainNumber(done - target)} ص", style = MaterialTheme.typography.bodySmall)
                                if (sardDone != null && sardTarget > .001 && sardDone > sardTarget) Text("سرد إضافي: ${plainNumber(sardDone - sardTarget)} ص", style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PlanStatTile("الحضور", if (row.isNull("present")) "—" else row.optInt("present").toString(), Modifier.weight(1f))
                                    PlanStatTile("الغياب", if (row.isNull("absent")) "—" else row.optInt("absent").toString(), Modifier.weight(1f))
                                    PlanStatTile("الجودة", if (row.has("quality") && !row.isNull("quality")) "${plainNumber(row.optDouble("quality"))}%" else "—", Modifier.weight(1f))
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
private fun PlansManagerSheet(
    plans: List<PlanRow>,
    students: List<Student>,
    halaqas: List<JSONObject>,
    categories: List<JSONObject>,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (PlanRow) -> Unit,
    onOverride: (PlanRow) -> Unit,
    onPhases: (PlanRow) -> Unit,
    onStatus: (PlanRow, String) -> Unit,
) {
    var status by remember { mutableStateOf("all") }
    val filtered = plans.filter { status == "all" || it.status == status }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("إدارة الخطط", style = MaterialTheme.typography.titleLarge)
                    Text("إنشاء وتعديل وإيقاف وأرشفة واستعادة الخطط", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledIconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "خطة جديدة")
                }
            }
            Spacer(Modifier.height(8.dp))
            ResponsiveChipGrid(items = listOf("all" to "الكل", "active" to "فعالة", "paused" to "موقفة", "completed" to "مكتملة", "archived" to "الأرشيف"), minItemWidth = 105.dp, maxColumns = 3) { pair, itemModifier ->
                ProFilterChip(status == pair.first, { status = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
            }
            Spacer(Modifier.height(8.dp))
            if (filtered.isEmpty()) {
                EmptyState("لا توجد خطط في هذه الحالة")
            } else {
                LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                    modifier = Modifier.heightIn(max = 610.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    items(filtered, key = { it.id }) { plan ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(plan.title.ifBlank { planTypeAr(plan.type) }, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                        Text(
                                            planScopeLabel(plan, students, halaqas, categories),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        shape = MaterialTheme.shapes.extraLarge,
                                    ) {
                                        Text(
                                            planStatusAr(plan.status),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                                Text("${planTypeAr(plan.type)} · ${plainNumber(plan.target)} صفحة · من ${plan.startDate} إلى ${plan.endDate}", style = MaterialTheme.typography.bodySmall)
                                val planActions = buildList {
                                    add("phases")
                                    add("edit")
                                    if (plan.scopeType != "student" && plan.status != "archived") add("override")
                                    if (plan.status == "active") add("pause") else if (plan.status in setOf("paused", "archived", "draft")) add("activate")
                                    if (plan.status != "archived") add("archive")
                                }
                                ResponsiveChipGrid(items = planActions, minItemWidth = 118.dp, maxColumns = 2) { action, itemModifier ->
                                    OutlinedButton(
                                        onClick = {
                                            when (action) {
                                                "phases" -> onPhases(plan)
                                                "edit" -> onEdit(plan)
                                                "override" -> onOverride(plan)
                                                "pause" -> onStatus(plan, "paused")
                                                "activate" -> onStatus(plan, "active")
                                                else -> onStatus(plan, "archived")
                                            }
                                        },
                                        modifier = itemModifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Icon(when (action) { "phases" -> Icons.Default.Timeline; "edit" -> Icons.Default.Edit; "override" -> Icons.Default.PersonAddAlt; "archive" -> Icons.Default.Archive; "pause" -> Icons.Default.PauseCircle; else -> Icons.Default.PlayCircle }, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(when (action) { "phases" -> "المراحل"; "edit" -> "تعديل"; "override" -> "تجاوز للطالب"; "pause" -> "إيقاف"; "activate" -> if (plan.status == "archived") "استعادة" else "تفعيل"; else -> "أرشفة" })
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

private fun planStatusAr(value: String) = when (value) {
    "draft" -> "مسودة"
    "active" -> "فعالة"
    "paused" -> "موقفة"
    "completed" -> "مكتملة"
    "archived" -> "مؤرشفة"
    else -> value
}

private fun planScopeLabel(
    plan: PlanRow,
    students: List<Student>,
    halaqas: List<JSONObject>,
    categories: List<JSONObject>,
): String = when (plan.scopeType) {
    "student" -> students.firstOrNull { it.id == plan.studentId }?.fullName ?: "طالب محدد"
    "category" -> categories.firstOrNull { it.optString("id") == plan.categoryId }?.optString("name") ?: "فئة محددة"
    else -> halaqas.firstOrNull { it.optString("id") == plan.halaqaId }?.optString("name") ?: "الحلقة كلها"
}

@Composable
private fun SmartPlanSearchChoiceField(
    label: String,
    selectedId: String?,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    var query by remember(open) { mutableStateOf("") }
    val selected = options.firstOrNull { it.first == selectedId }?.second ?: "اختر $label"
    OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Icon(Icons.Default.Search, contentDescription = null)
        Spacer(Modifier.width(7.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(selected, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
    }
    if (open) {
        val filtered = options.filter { (_, name) -> query.isBlank() || name.contains(query, ignoreCase = true) }.take(100)
        HalaqatiAlertDialog(
            onDismissRequest = { open = false },
            title = { Text("اختيار $label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("ابحث عن $label") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.first }) { (id, name) ->
                            TextButton(onClick = { onSelected(id); open = false }, modifier = Modifier.fillMaxWidth()) {
                                Icon(if (id == selectedId) Icons.Default.CheckCircle else Icons.Default.Circle, null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(name, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (filtered.isEmpty()) item { Text("لا توجد نتيجة مطابقة", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("إغلاق") } },
        )
    }
}

@Composable
private fun SmartPlanEditorDialog(
    current: PlanRow?,
    template: PlanRow? = null,
    students: List<Student>,
    halaqas: List<JSONObject>,
    categories: List<JSONObject>,
    onDismiss: () -> Unit,
    onSave: (SmartPlanDraft) -> Unit,
) {
    val today = LocalDate.now()
    val source = current ?: template
    val isStudentOverride = current == null && template != null
    val planKey = current?.id ?: template?.id?.let { "student_override:$it" }
    var scopeType by remember(planKey) { mutableStateOf(if (isStudentOverride) "student" else (source?.scopeType ?: "student")) }
    var halaqaId by remember(planKey) { initialPlanHalaqaId(source, halaqas) }
    var studentId by remember(planKey) { initialPlanStudentId(source, students, halaqaId) }
    var categoryId by remember(planKey) { initialPlanCategoryId(source, categories, halaqaId) }
    var type by remember(planKey) { initialPlanType(source) }
    var title by remember(planKey) { mutableStateOf(if (isStudentOverride) "${source?.title.orEmpty()} · تخصيص" else initialPlanTitle(source).value) }
    var target by remember(planKey) { initialPlanTarget(source) }
    var startDate by remember(planKey) { initialPlanStartDate(source, today) }
    var endDate by remember(planKey) { initialPlanEndDate(source, today) }
    var weekdays by remember(planKey) { initialPlanWeekdays(source) }
    var catchUp by remember(planKey) { initialPlanCatchUp(source) }
    var rangeStartPage by remember(planKey) { initialPlanRangeStartPage(source) }
    var rangeEndPage by remember(planKey) { initialPlanRangeEndPage(source) }
    var rangeStartSurah by remember(planKey) { initialPlanRangeStartSurah(source) }
    var rangeStartAyah by remember(planKey) { initialPlanRangeStartAyah(source) }
    var rangeEndSurah by remember(planKey) { initialPlanRangeEndSurah(source) }
    var rangeEndAyah by remember(planKey) { initialPlanRangeEndAyah(source) }
    var rangeLineKeys by remember(planKey) { mutableStateOf(source?.settings?.memorizationLineKeys.orEmpty()) }
    var reviewTier by remember(planKey) { initialPlanReviewTier(source) }
    var nearPages by remember(planKey) { initialPlanNearPages(source) }
    var farPages by remember(planKey) { initialPlanFarPages(source) }
    var minEvaluation by remember(planKey) { initialPlanMinEvaluation(source) }
    var dailyCap by remember(planKey) { initialPlanDailyCap(source) }
    val milestone = "none"
    var delayDays by remember(planKey) { initialPlanDelayDays(source) }
    var qualityGate by remember(planKey) { initialPlanQualityGate(source) }
    var autoExtend by remember(planKey) { initialPlanAutoExtend(source) }
    val milestoneApproval = false
    var homePrepPush by remember(planKey) { initialPlanHomePrepPush(source) }
    var note by remember(planKey) { initialPlanNote(source) }
    var routeDirection by remember(planKey) { initialPlanRouteDirection(source) }
    var enabledActivities by remember(planKey) {
        mutableStateOf(SmartPlanActivityRules.enabledActivities(source?.type ?: type, source?.settings?.enabledActivities.orEmpty()).toSet())
    }
    var sardTarget by remember(planKey) { mutableStateOf(source?.settings?.sardTargetPages?.takeIf { it > 0.0 }?.let(::plainNumber).orEmpty()) }
    var sardRouteDirection by remember(planKey) { mutableStateOf(source?.settings?.sardRouteDirection ?: if ((source?.type ?: type) == "hifz") "reverse_surahs_forward_ayahs" else "forward_surahs_forward_ayahs") }
    var showRangePicker by remember { mutableStateOf(false) }
    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var phaseManaged by remember(planKey) { mutableStateOf(false) }
    var latestPlanAnchor by remember(planKey, studentId, type) { mutableStateOf<SmartPlanEngine.Recitation?>(null) }
    var loadingPlanAnchor by remember(planKey, studentId, type) { mutableStateOf(false) }

    LaunchedEffect(current?.id) {
        phaseManaged = current?.id?.let { id ->
            withContext(Dispatchers.IO) { AppGraph.repo.planPhases(id).any { it.status != "archived" } }
        } ?: false
    }

    val scopedStudents = students.filter { st ->
        st.halaqaId == halaqaId && st.status == "active" && AppGraph.repo.isSmartPlanEligible(st.halaqaId) &&
            (!isStudentOverride || template?.scopeType != "category" || st.categoryId == template.categoryId)
    }
    val scopedCategories = categories.filter { it.optString("halaqa_id") == halaqaId && it.optBoolean("active", true) }
    val selectedStudent = students.firstOrNull { it.id == studentId }
    val selectedStudentIsTathbit = selectedStudent?.let { com.mohammedsamir.halaqati.data.TrackActivityPolicy.isTathbit(it.track) } == true
    val effectiveStudentTrack = if (selectedStudentIsTathbit || (scopeType != "student" && type == "tathbit")) "tathbit" else "general_hifz"
    val weekdayLabels = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")

    LaunchedEffect(scopeType, studentId, selectedStudentIsTathbit, phaseManaged) {
        if (!phaseManaged && scopeType == "student" && studentId != null) {
            when {
                selectedStudentIsTathbit && type != "tathbit" -> {
                    type = "tathbit"
                    enabledActivities = setOf("tathbit")
                    if (current == null) routeDirection = defaultSmartPlanRouteDirection("tathbit")
                }
                !selectedStudentIsTathbit && type == "tathbit" -> {
                    type = "hifz"
                    enabledActivities = setOf("hifz")
                    if (current == null) routeDirection = defaultSmartPlanRouteDirection("hifz")
                }
            }
        }
    }

    LaunchedEffect(scopeType, studentId, type, current?.id) {
        latestPlanAnchor = null
        if (scopeType == "student" && !studentId.isNullOrBlank() && type in setOf("hifz", "tathbit")) {
            loadingPlanAnchor = true
            latestPlanAnchor = withContext(Dispatchers.IO) {
                AppGraph.repo.latestAcceptedActivityRecitation(
                    studentId = studentId!!,
                    activity = if (type == "tathbit") "tathbit" else "hifz",
                    planId = current?.id,
                    forceRefresh = true,
                )
            }
            loadingPlanAnchor = false
        } else {
            loadingPlanAnchor = false
        }
    }

    fun applyLatestPlanAnchor() {
        val last = latestPlanAnchor ?: error("لا يوجد تسميع سابق معتمد لهذا الطالب")
        val surah = last.endSurah ?: error("آخر تسميع لا يحتوي نهاية آية دقيقة")
        val ayah = last.endAyah ?: error("آخر تسميع لا يحتوي نهاية آية دقيقة")
        val next = SmartPlanActivityRules.nextLocation(QuranLocation(surah, ayah), routeDirection)
            ?: error("وصل الطالب إلى نهاية المسار المحدد")
        val traversal = planTraversalDirection(routeDirection)
        val activityType = if (type == "tathbit") "tathbit" else "new_hifz"
        val end = when {
            rangeEndSurah != null && rangeEndAyah != null -> QuranLocation(rangeEndSurah!!, rangeEndAyah!!)
            rangeEndPage != null -> QuranMetadata.pageEnd(rangeEndPage!!)
            else -> null
        }
        val calculated = runCatching {
            if (end != null) {
                QuranCore.engine().calculate(
                    QuranRangeRequest(
                        track = effectiveStudentTrack,
                        activityType = activityType,
                        selection = QuranSelection.Ayahs(next, end),
                        direction = traversal,
                    )
                )
            } else {
                val pages = target.toDoubleOrNull()?.takeIf { it > 0.0 } ?: error("حدد هدف الخطة أولاً")
                QuranCore.engine().previewPagesFrom(next, pages, effectiveStudentTrack, activityType, traversal)
            }
        }.getOrElse { throw IllegalArgumentException("تعذر بناء النطاق من آخر تسميع: ${it.message.orEmpty()}") }
        val calcStart = calculated.start ?: error("تعذر تحديد بداية النطاق")
        val calcEnd = calculated.end ?: error("تعذر تحديد نهاية النطاق")
        rangeStartPage = calculated.startPage
        rangeEndPage = calculated.endPage
        rangeStartSurah = calcStart.surah
        rangeStartAyah = calcStart.ayah
        rangeEndSurah = calcEnd.surah
        rangeEndAyah = calcEnd.ayah
        rangeLineKeys = calculated.qcfLineKeys
    }

    fun buildDraft(): SmartPlanDraft {
        val parsedTarget = target.toDoubleOrNull() ?: error("أدخل هدفاً صحيحاً بالصفحات")
        val parsedDailyCap = dailyCap.toDoubleOrNull() ?: error("أقصى زيادة يومية غير صالحة")
        val parsedDelay = delayDays.toIntOrNull() ?: error("أيام تنبيه التأخر غير صالحة")
        val parsedNear = nearPages.toDoubleOrNull() ?: 0.0
        val parsedFar = farPages.toDoubleOrNull() ?: 0.0
        val settings = editorPlanSettings(source)
        val effectiveScope = if (isStudentOverride) "student" else scopeType
        val resolvedTitle = title.trim().ifBlank {
            val typeLabel = planTypeAr(type)
            val scopeLabel = when (effectiveScope) {
                "student" -> selectedStudent?.fullName?.takeIf { it.isNotBlank() }
                "category" -> scopedCategories.firstOrNull { it.optString("id") == categoryId }?.optString("name")?.takeIf { it.isNotBlank() }
                else -> halaqas.firstOrNull { it.optString("id") == halaqaId }?.optString("name")?.takeIf { it.isNotBlank() }
            }
            val monthLabel = runCatching { LocalDate.parse(startDate) }.getOrDefault(today)
                .let { "${it.year}-${it.monthValue.toString().padStart(2, '0')}" }
            listOfNotNull("خطة ${typeLabel}", scopeLabel, monthLabel).joinToString(" · ")
        }
        return SmartPlanDraft(
            id = current?.id,
            scopeType = effectiveScope,
            halaqaId = halaqaId,
            studentId = studentId,
            categoryId = categoryId,
            parentPlanId = if (isStudentOverride) template?.id else current?.parentPlanId,
            type = type,
            reviewTier = if (type == "review") reviewTier else "none",
            title = resolvedTitle,
            targetPages = parsedTarget,
            startDate = startDate,
            endDate = endDate,
            scheduleWeekdays = weekdays.sorted(),
            catchUpWeekday = catchUp,
            maxDailyMultiplier = parsedDailyCap,
            autoExtend = autoExtend,
            qualityGateEnabled = qualityGate,
            minimumEvaluation = minEvaluation,
            rangeStartPage = rangeStartPage,
            rangeEndPage = rangeEndPage,
            rangeStartSurah = rangeStartSurah,
            rangeStartAyah = rangeStartAyah,
            rangeEndSurah = rangeEndSurah,
            rangeEndAyah = rangeEndAyah,
            nearRevisionPages = parsedNear,
            farRevisionPages = parsedFar,
            milestoneMode = milestone,
            milestoneRequiresApproval = milestoneApproval,
            delayAlertDays = parsedDelay,
            homePrepPush = homePrepPush,
            status = current?.status?.takeUnless { it == "archived" } ?: "active",
            note = note,
            minimumDailyMode = settings.minimumDailyMode,
            minimumDailyPages = settings.minimumDailyPages,
            intensiveWeekFrom = settings.intensiveWeekFrom,
            intensiveWeekTo = settings.intensiveWeekTo,
            intensiveWeekdays = settings.intensiveWeekdays,
            memorizationLineKeys = rangeLineKeys,
            routeDirection = routeDirection,
            enabledActivities = SmartPlanActivityRules.enabledActivities(type, enabledActivities.toList()),
            sardTargetPages = sardTarget.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
            sardRouteDirection = sardRouteDirection,
        )
    }

    HalaqatiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when { isStudentOverride -> "تجاوز خاص بالطالب"; current == null -> "خطة ذكية جديدة"; phaseManaged -> "تعديل بيانات الخطة"; else -> "تعديل الخطة الذكية" }) },
        text = {
            LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (phaseManaged) item {
                    StateNotice(
                        "هذه الشاشة تعدّل بيانات الخطة العامة مثل الاسم والسياسات. أهداف الحفظ/السرد والتواريخ والأيام والنطاقات تُعدّل من «مراحل الخطة» بشكل مستقل.",
                        "info",
                    )
                }
                item {
                    Text("نطاق التطبيق", style = MaterialTheme.typography.titleSmall)
                    if (isStudentOverride) {
                        StateNotice("هذه خطة ابن مرتبطة بالخطة الأصلية ${template?.title.orEmpty()}. يرث الطالب الإعدادات ويمكن تخصيص هدفه أو نطاقه دون تغيير الخطة الجماعية.", "info")
                    } else {
                        ResponsiveChipGrid(
                            items = listOf("student" to "طالب", "category" to "فئة", "halaqa" to "الحلقة"),
                            minItemWidth = 104.dp,
                            maxColumns = 3,
                        ) { pair, itemModifier ->
                            ProFilterChip(scopeType == pair.first, { if (!phaseManaged) scopeType = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                    }
                }
                item {
                    SmartPlanSearchChoiceField(
                        label = "الحلقة",
                        selectedId = halaqaId,
                        options = halaqas.filter { it.optBoolean("active", true) || it.optString("id") == halaqaId }
                            .map { it.optString("id") to it.optString("name", "حلقة") },
                        onSelected = { id ->
                            if (!phaseManaged) {
                                halaqaId = id
                                studentId = students.firstOrNull { it.halaqaId == id && it.status == "active" }?.id
                                categoryId = categories.firstOrNull { it.optString("halaqa_id") == id && it.optBoolean("active", true) }?.optString("id")
                            }
                        },
                        enabled = !phaseManaged,
                    )
                }
                if (scopeType == "student") item {
                    SmartPlanSearchChoiceField(
                        label = "الطالب",
                        selectedId = studentId,
                        options = scopedStudents.map { it.id to it.fullName },
                        onSelected = { studentId = it },
                        enabled = !phaseManaged,
                    )
                    if (scopedStudents.isEmpty()) Text("لا يوجد طلاب فعالون في الحلقة", color = MaterialTheme.colorScheme.error)
                }
                if (scopeType == "category") item {
                    HalaqatiLazySelectField(
                        label = "الفئة",
                        selectedKey = categoryId,
                        options = scopedCategories.map { it.optString("id") to it.optString("name", "فئة") },
                        onSelected = { if (!phaseManaged) categoryId = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !phaseManaged,
                        searchable = scopedCategories.size > 8,
                    )
                    if (scopedCategories.isEmpty()) Text("لا توجد فئات فعالة في الحلقة", color = MaterialTheme.colorScheme.error)
                }
                if (!(scopeType == "student" && selectedStudentIsTathbit)) item {
                    SmartPlanPresetsBar(
                        selected = SmartPlanQuickPreset.fromState(
                            type = type,
                            enabledActivities = enabledActivities,
                        ),
                        enabled = !phaseManaged,
                        onSelect = { preset ->
                            if (!phaseManaged) {
                                type = preset.planType
                                enabledActivities = preset.enabledActivities
                                if (current == null && template == null) {
                                    routeDirection = defaultSmartPlanRouteDirection(preset.planType)
                                }
                            }
                        },
                    )
                } else item {
                    Text(
                        "طالب التثبيت يملك خطة تثبيت فقط؛ السرد ليس مساراً مستقلاً.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    OutlinedTextField(target, { target = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("المطلوب خلال الخطة بالصفحات") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !phaseManaged)
                }
                if (scopeType == "student" && type in setOf("hifz", "tathbit")) item {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .55f)),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (type == "tathbit") "الاستمرار من آخر تثبيت" else "الاستمرار من آخر حفظ", fontWeight = FontWeight.Bold)
                            when {
                                loadingPlanAnchor -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                latestPlanAnchor != null -> {
                                    Text("آخر موضع: ${recitationRangeLabel(latestPlanAnchor!!)} · ${latestPlanAnchor!!.date}")
                                    val loc = latestPlanAnchor?.let { r ->
                                        if (r.endSurah != null && r.endAyah != null) SmartPlanActivityRules.nextLocation(QuranLocation(r.endSurah, r.endAyah), routeDirection) else null
                                    }
                                    loc?.let { Text("البداية المقترحة: ${quranLocationLabel(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                    Button(
                                        onClick = {
                                            try { error = null; applyLatestPlanAnchor() }
                                            catch (e: Exception) { error = e.message ?: "تعذر استخدام آخر تسميع" }
                                        },
                                        enabled = !phaseManaged,
                                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) { Text("استخدم النقطة التالية") }
                                }
                                else -> Text("لا يوجد تسميع سابق معتمد لهذا النشاط؛ يمكنك تحديد البداية يدويًا من نطاق القرآن.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = { showRangePicker = true }, enabled = !phaseManaged, modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                        Icon(Icons.Default.MenuBook, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("نطاق القرآن: ${RecitationParityRules.quranRangeLabel(rangeStartSurah, rangeStartAyah, rangeEndSurah, rangeEndAyah, rangeStartPage, rangeEndPage)}")
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HalaqatiDateField(
                            label = "تاريخ البدء",
                            value = runCatching { LocalDate.parse(startDate) }.getOrDefault(today.withDayOfMonth(1)),
                            onClick = { showStartDatePicker = true },
                            modifier = Modifier.weight(1f),
                            enabled = !phaseManaged,
                        )
                        HalaqatiDateField(
                            label = "تاريخ الانتهاء",
                            value = runCatching { LocalDate.parse(endDate) }.getOrDefault(YearMonth.from(today).atEndOfMonth()),
                            onClick = { showEndDatePicker = true },
                            modifier = Modifier.weight(1f),
                            enabled = !phaseManaged,
                        )
                    }
                }
                item {
                    SmartPlanAdvancedToggleRow(
                        expanded = showAdvanced,
                        onToggle = { showAdvanced = !showAdvanced },
                        subtitle = "العنوان، الأيام، الاستدراك، الاتجاه، التقييم، والملاحظات",
                    )
                }
                if (showAdvanced) {
                    item {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("عنوان الخطة") },
                            supportingText = { Text("يُنشأ تلقائياً إذا تُرك فارغاً") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                    if (type == "hifz" && "sard" in enabledActivities) item {
                        OutlinedTextField(
                            value = sardTarget,
                            onValueChange = { sardTarget = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text("هدف السرد خلال الخطة بالصفحات") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = !phaseManaged,
                        )
                    }
                    item {
                        Text("أيام الدوام", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(items = weekdayLabels.mapIndexed { index, label -> index to label }, minItemWidth = 104.dp, maxColumns = 3) { pair, itemModifier ->
                            ProFilterChip(
                                selected = pair.first in weekdays,
                                onClick = { if (!phaseManaged) weekdays = if (pair.first in weekdays) weekdays - pair.first else weekdays + pair.first },
                                label = pair.second,
                                modifier = itemModifier.fillMaxWidth(),
                                showCheckIcon = false,
                            )
                        }
                    }
                    item {
                        Text("يوم الاستدراك", style = MaterialTheme.typography.labelLarge)
                        val catchupOptions = listOf(-1 to "بدون") + weekdayLabels.mapIndexed { index, label -> index to label }
                        ResponsiveChipGrid(items = catchupOptions, minItemWidth = 104.dp, maxColumns = 3) { pair, itemModifier ->
                            ProFilterChip(
                                selected = if (pair.first == -1) catchUp == null else catchUp == pair.first,
                                onClick = { if (!phaseManaged) catchUp = pair.first.takeIf { it >= 0 } },
                                label = pair.second,
                                modifier = itemModifier.fillMaxWidth(),
                                showCheckIcon = false,
                            )
                        }
                    }
                    if (type in setOf("hifz", "tathbit", "sard")) item {
                        Text("اتجاه الحفظ / التقدم", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(
                            items = listOf("reverse_surahs_forward_ayahs" to "من الناس إلى البقرة", "forward_surahs_forward_ayahs" to "من البقرة إلى الناس"),
                            minItemWidth = 160.dp,
                            maxColumns = 2,
                        ) { pair, itemModifier ->
                            ProFilterChip(
                                selected = routeDirection == pair.first,
                                onClick = { if (!phaseManaged) routeDirection = pair.first },
                                label = pair.second,
                                modifier = itemModifier.fillMaxWidth(),
                                showCheckIcon = false,
                            )
                        }
                        Text(
                            if (routeDirection == "reverse_surahs_forward_ayahs") "داخل كل سورة تبقى الآيات من الأصغر إلى الأكبر، ثم ننتقل إلى السورة السابقة رقمًا."
                            else "داخل كل سورة تبقى الآيات من الأصغر إلى الأكبر، ثم ننتقل إلى السورة التالية في ترتيب المصحف.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (type == "review") item {
                        Text("مسار المراجعة", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(items = listOf("near" to "قريبة", "far" to "بعيدة", "both" to "قريبة + بعيدة"), minItemWidth = 110.dp, maxColumns = 3) { pair, itemModifier ->
                            ProFilterChip(reviewTier == pair.first, { reviewTier = pair.first }, pair.second, modifier = itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(nearPages, { nearPages = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("قريبة يومياً") }, modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(farPages, { farPages = it.filter { ch -> ch.isDigit() || ch == '.' } }, label = { Text("دورة بعيدة") }, modifier = Modifier.weight(1f), singleLine = true)
                        }
                    }
                    if (type == "hifz" && "sard" in enabledActivities) {
                        item {
                            Text("اتجاه السرد", style = MaterialTheme.typography.labelLarge)
                            ResponsiveChipGrid(
                                items = listOf(
                                    "forward_surahs_forward_ayahs" to "من البقرة إلى الناس",
                                    "reverse_surahs_forward_ayahs" to "من الناس إلى البقرة",
                                ),
                                minItemWidth = 160.dp,
                                maxColumns = 2,
                            ) { pair, itemModifier ->
                                ProFilterChip(
                                    selected = sardRouteDirection == pair.first,
                                    onClick = { if (!phaseManaged) sardRouteDirection = pair.first },
                                    label = pair.second,
                                    modifier = itemModifier.fillMaxWidth(),
                                    showCheckIcon = false,
                                )
                            }
                        }
                    }
                    item {
                        Text("أقل تقييم للاجتياز", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(items = listOf("excellent" to "ممتاز", "very_good" to "جيد جداً", "good" to "جيد"), minItemWidth = 105.dp, maxColumns = 3) { pair, itemModifier ->
                            ProFilterChip(minEvaluation == pair.first, { minEvaluation = pair.first }, pair.second, itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                    }
                    item {
                        Text("أقصى زيادة يومية", style = MaterialTheme.typography.labelLarge)
                        ResponsiveChipGrid(items = listOf("1.25", "1.5", "1.75", "2.0"), minItemWidth = 92.dp, maxColumns = 4) { value, itemModifier ->
                            ProFilterChip(dailyCap == value || dailyCap == value.removeSuffix(".0"), { dailyCap = value }, "${(value.toDouble() * 100).toInt()}%", itemModifier.fillMaxWidth(), showCheckIcon = false)
                        }
                    }
                    item { OutlinedTextField(delayDays, { delayDays = it.filter(Char::isDigit) }, label = { Text("تنبيه التأخر بعد أيام دوام") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { SwitchRow("لا يتقدم قبل اجتياز التقييم", qualityGate) { qualityGate = it } }
                    item { SwitchRow("تنبيه التحضير المنزلي لولي الأمر", homePrepPush) { homePrepPush = it } }
                    item { OutlinedTextField(note, { note = it }, label = { Text("ملاحظة للمحفّظ وولي الأمر") }, modifier = Modifier.fillMaxWidth(), minLines = 2) }
                }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    try {
                        error = null
                        onSave(buildDraft())
                    } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                        error = e.message ?: "تحقق من بيانات الخطة"
                    }
                },
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) { Text("حفظ الخطة") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إلغاء") } },
        modifier = Modifier.fillMaxWidth(.94f),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    )

    if (showStartDatePicker) {
        HalaqatiDatePickerDialog(
            initial = runCatching { LocalDate.parse(startDate) }.getOrDefault(today),
            title = "اختر تاريخ بدء الخطة",
            onDismiss = { showStartDatePicker = false },
            onConfirm = { selected -> startDate = selected.toString(); if (runCatching { LocalDate.parse(endDate) }.getOrDefault(selected) < selected) endDate = selected.toString(); showStartDatePicker = false },
        )
    }
    if (showEndDatePicker) {
        HalaqatiDatePickerDialog(
            initial = runCatching { LocalDate.parse(endDate) }.getOrDefault(today.plusMonths(1)),
            title = "اختر تاريخ انتهاء الخطة",
            onDismiss = { showEndDatePicker = false },
            onConfirm = { selected -> endDate = maxOf(selected, runCatching { LocalDate.parse(startDate) }.getOrDefault(today)).toString(); showEndDatePicker = false },
        )
    }

    if (showRangePicker) {
        QuranRangePickerDialog(
            initialStartPage = rangeStartPage,
            initialEndPage = rangeEndPage,
            initialStartSurah = rangeStartSurah,
            initialStartAyah = rangeStartAyah,
            initialEndSurah = rangeEndSurah,
            initialEndAyah = rangeEndAyah,
            track = effectiveStudentTrack,
            activityType = when (type) {
                "hifz" -> "new_hifz"
                "sard" -> "sard"
                "tathbit" -> "tathbit"
                else -> "review_near"
            },
            direction = planTraversalDirection(routeDirection),
            onDismiss = { showRangePicker = false },
            onConfirm = { selected ->
                rangeStartPage = selected.startPage
                rangeEndPage = selected.endPage
                rangeStartSurah = selected.start?.surah
                rangeStartAyah = selected.start?.ayah
                rangeEndSurah = selected.end?.surah
                rangeEndAyah = selected.end?.ayah
                rangeLineKeys = selected.qcfLineKeys
                showRangePicker = false
            },
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SmartPlanOverviewCard(snapshot: PlanSnapshot) {
    val core = snapshot.coreState
    val schedulePercent = SmartPlanUiRules.schedulePerformancePercent(core.completedPages, core.requiredByToday)
    val performanceBand = if (core.status == com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.NOT_STARTED) {
        SmartPlanUiRules.PerformanceBand("لم تبدأ", SmartPlanUiRules.Tone.NEUTRAL)
    } else SmartPlanUiRules.performanceBand(schedulePercent)
    val toneContainer = when (performanceBand.tone) {
        SmartPlanUiRules.Tone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant
        SmartPlanUiRules.Tone.PRIMARY -> MaterialTheme.colorScheme.primaryContainer
        SmartPlanUiRules.Tone.SUCCESS -> MaterialTheme.colorScheme.secondaryContainer
        SmartPlanUiRules.Tone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val toneContent = when (performanceBand.tone) {
        SmartPlanUiRules.Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
        SmartPlanUiRules.Tone.PRIMARY -> MaterialTheme.colorScheme.onPrimaryContainer
        SmartPlanUiRules.Tone.SUCCESS -> MaterialTheme.colorScheme.onSecondaryContainer
        SmartPlanUiRules.Tone.WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
    }
    val statusIcon = when (core.status) {
        com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.COMPLETE_EARLY,
        com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.COMPLETE -> Icons.Default.Verified
        com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.BEHIND -> Icons.Default.WarningAmber
        com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.AHEAD -> Icons.Default.TrendingUp
        com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.NOT_STARTED -> Icons.Default.Schedule
        else -> Icons.Default.TrackChanges
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(shape = RoundedCornerShape(15.dp), color = toneContainer, modifier = Modifier.size(46.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(statusIcon, contentDescription = null, tint = toneContent, modifier = Modifier.size(24.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    snapshot.student.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    snapshot.plan.title.ifBlank { planTypeAr(snapshot.plan.type) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = toneContainer, contentColor = toneContent, shape = RoundedCornerShape(100.dp)) {
                Text(
                    performanceBand.label,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                when {
                    core.completedEarly -> "أتم الخطة مبكرًا${if (core.surplusPages > 0.001) " · +${plainNumber(core.surplusPages)} ص" else ""}"
                    core.behindBySchedule > 0.001 -> "متأخر ${plainNumber(core.behindBySchedule)} ص"
                    core.aheadBySchedule > 0.001 -> "متقدم +${plainNumber(core.aheadBySchedule)} ص"
                    core.status == com.mohammedsamir.halaqati.plans.SmartPlanCoreStateEngine.StatusCode.NOT_STARTED -> "لم تبدأ الخطة"
                    else -> "على الخطة"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LinearProgressIndicator(
            drawStopIndicator = {}, progress = { (core.completionPercentage / 100.0).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(9.dp).graphicsLayer(scaleX = -1f),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            PlanStatTile("الهدف", "${plainNumber(core.targetPages)} ص", Modifier.weight(1f))
            PlanStatTile("المنجز", "${plainNumber(core.completedPages)} ص", Modifier.weight(1f))
            PlanStatTile(
                if (core.surplusPages > 0.001) "الإنجاز الإضافي" else "المتبقي",
                if (core.surplusPages > 0.001) "+${plainNumber(core.surplusPages)} ص" else "${plainNumber(core.remainingPages)} ص",
                Modifier.weight(1f),
            )
        }

        val requiredToday = snapshot.progress.dailyTarget.coerceAtLeast(0.0)
        val completedToday = snapshot.progress.completedToday.coerceAtLeast(0.0)
        val remainingToday = (requiredToday - completedToday).coerceAtLeast(0.0)
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = .96f),
            shape = RoundedCornerShape(15.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                PlanMetric("مطلوب اليوم", "${plainNumber(requiredToday)} ص")
                PlanMetric("المنجز اليوم", "${plainNumber(completedToday)} ص")
                PlanMetric("المتبقي اليوم", "${plainNumber(remainingToday)} ص")
            }
        }
        // RC44: say where the daily figure comes from so a manager can spot a wrong setting.
        if (snapshot.progress.plannedToday > 0.001) {
            Text(
                "أساسي ${plainNumber(snapshot.progress.plannedToday)} ص" +
                    (if (snapshot.progress.recoveryShare > 0.001) " + استدراك ${plainNumber(snapshot.progress.recoveryShare)} ص" else "") +
                    " = ${plainNumber(requiredToday)} ص",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (core.completedEarly) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .72f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Column(Modifier.weight(1f)) {
                        Text("أتم الخطة مبكرًا", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelLarge)
                        Text(
                            "بقي ${core.daysRemainingInPlan} يومًا على نهاية الخطة · الإنجاز الإضافي ${if (core.surplusPages > 0.001) "+${plainNumber(core.surplusPages)} ص" else "يبدأ من التسميع التالي"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        val week = core.weekly
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .50f), shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                    Text("هذا الأسبوع", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("${plainNumber(week.completed)} / ${plainNumber(week.target)} ص", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                }
                val weekProgress = if (week.target <= 0.001) 0f else (week.completed / week.target).toFloat().coerceIn(0f, 1f)
                AnimatedLinearProgress(progress = weekProgress, modifier = Modifier.fillMaxWidth().height(6.dp).graphicsLayer(scaleX = -1f))
                Text(
                    when {
                        week.behindBy > 0.001 -> "متبقي على المطلوب حتى اليوم ${plainNumber(week.behindBy)} ص"
                        week.aheadBy > 0.001 -> "متقدم هذا الأسبوع ${plainNumber(week.aheadBy)} ص"
                        else -> "التقدم الأسبوعي متوافق مع الخطة"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlanHealthSummaryChip(health: String, count: Int, label: String) {
    val (bg, fg) = planHealthColors(health)
    Surface(shape = RoundedCornerShape(999.dp), color = bg, contentColor = fg) {
        Row(
            Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.size(7.dp).background(fg, RoundedCornerShape(50)))
            Text("$count", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun planHealthColors(health: String): Pair<Color, Color> = com.mohammedsamir.halaqati.ui.theme.statusColors(
    when (health) {
        SmartPlanHealthRules.BLUE -> "info"
        SmartPlanHealthRules.GREEN -> "success"
        SmartPlanHealthRules.YELLOW -> "warning"
        SmartPlanHealthRules.RED -> "error"
        else -> "neutral"
    },
)

private fun planCurrentPhaseLabel(snapshot: PlanSnapshot): String {
    if (snapshot.student.track == "tathbit" || snapshot.plan.type == "tathbit") return "التثبيت الآن"
    snapshot.phase?.let { phase ->
        return when (phase.phaseType) {
            "sard" -> "السرد الآن"
            "hifz" -> "الحفظ الآن"
            else -> "${phase.title} الآن"
        }
    }
    return "بانتظار المرحلة الحالية"
}

@Composable
private fun MonthlyPhaseMiniCard(
    title: String,
    dates: String,
    target: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .68f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f),
    ) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (active) Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)))
                if (active) Spacer(Modifier.width(5.dp))
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Text(dates, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(target, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SmartPlanAccordionCard(
    snapshot: PlanSnapshot,
    expanded: Boolean,
    canManage: Boolean,
    busy: Boolean,
    onToggle: () -> Unit,
    onDetails: () -> Unit,
    onHistory: () -> Unit,
    onEdit: () -> Unit,
    onPhases: () -> Unit,
    onRecite: () -> Unit,
    onEditPhase: () -> Unit = onPhases,
) {
    // While the student is in the Sard phase the card shows the Sard phase itself (its own target and scheduled days), not the month's
    // Hifz progress measured against the Sard target (that showed "25 / 15.73 · 0.63 behind" for a student who had not started).
    val sardPhase = snapshot.phase?.phaseType == "sard"
    val phaseProgress = snapshot.phaseProgress?.takeIf { sardPhase }
    val sardPace = phaseProgress?.let {
        com.mohammedsamir.halaqati.plans.PhaseDaysRules.sardPace(it.targetPages, it.completedPages, it.scheduledDays, it.remainingScheduledDays)
    }
    val progress = if (sardPace != null && phaseProgress != null) snapshot.progress.copy(
        completed = phaseProgress.completedPages,
        remaining = phaseProgress.remainingPages ?: 0.0,
        plannedByToday = sardPace.expected,
        behindBy = sardPace.behind,
        aheadBy = sardPace.ahead,
    ) else snapshot.progress
    val health = SmartPlanHealthRules.fromProgress(
        completed = progress.completed,
        requiredByToday = progress.plannedByToday,
        paused = snapshot.plan.status == "paused",
    )
    val currentPhase = planCurrentPhaseLabel(snapshot)
    val displayPhases = snapshot.displayPhases.filter {
        it.status != "archived" && it.phaseType in setOf("hifz", "sard")
    }.sortedBy { it.phaseOrder }
    val activeTarget = if (sardPhase) (phaseProgress?.targetPages ?: snapshot.plan.target) else snapshot.plan.target
    val monthlyProgress = if (activeTarget <= .001) 0f else (progress.completed / activeTarget).toFloat().coerceIn(0f, 1f)
    val assignment = progress.assignment
    val assignmentText = when {
        assignment.blockedByRetry -> "إعادة تثبيت · ${planAssignmentText(assignment).substringAfter(": ", planAssignmentText(assignment))}"
        assignment.pages <= 0.0 -> if (progress.remaining <= 0.0) "تم إكمال الهدف الحالي" else "لا يوجد مقرر اليوم"
        else -> planAssignmentText(assignment)
    }

    val (dotBg, _) = planHealthColors(health.code)
    Surface(
        modifier = Modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(36.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(dotBg),
                )
                com.mohammedsamir.halaqati.ui.components.StudentAvatar(snapshot.student.photoPath, snapshot.student.fullName, 38.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        snapshot.student.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PlanHealthBadge(health.code, health.label)
                        if (expanded) {
                            Text(
                                currentPhase,
                                style = MaterialTheme.typography.labelSmall,
                                color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(onClick = onToggle, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "طي الخطة" else "عرض الخطة",
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${plainNumber(progress.completed)} / ${plainNumber(activeTarget)} ص", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        progress.behindBy > .001 -> "متأخر ${plainNumber(progress.behindBy)} ص"
                        progress.aheadBy > .001 -> "متقدم ${plainNumber(progress.aheadBy)} ص"
                        else -> "مطابق للمطلوب حتى اليوم"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (progress.behindBy > .001) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedLinearProgress(
                progress = monthlyProgress,
                color = dotBg,
                modifier = Modifier.fillMaxWidth().height(6.dp),
            )

            if (expanded) {
                if (snapshot.student.track == "tathbit" || snapshot.plan.type == "tathbit") {
                    MonthlyPhaseMiniCard("التثبيت", "${snapshot.plan.startDate} – ${snapshot.plan.endDate}", "الهدف ${plainNumber(snapshot.plan.target)} ص", true, Modifier.fillMaxWidth())
                } else {
                    if (displayPhases.isEmpty()) {
                        Text("تواريخ المراحل غير متاحة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        displayPhases.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                pair.forEach { phase ->
                                    val state = snapshot.displayPhaseStates.firstOrNull { it.phaseId == phase.id && it.studentId == snapshot.student.id }
                                    val dates = PlanPhaseCardDisplay.dateLabel(phase.startDate, phase.endDate, state?.startDateOverride, state?.endDateOverride)
                                    val target = PlanPhaseCardDisplay.targetPages(phase.targetPages, state?.targetPagesOverride, phase.goalMode, phase.targetUnits, state?.carryShortfallPages)
                                    MonthlyPhaseMiniCard(
                                        if (phase.phaseType == "hifz") "الحفظ" else "السرد",
                                        dates, target?.let { "${plainNumber(it)} ص" } ?: "هدف غير محدد بالصفحات",
                                        snapshot.phase?.id == phase.id, Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Default.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "مقرر اليوم",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    assignmentText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            AnimatedVisibility(visible = expanded, enter = motionEnter(expandVertically() + fadeIn()), exit = motionExit(shrinkVertically() + fadeOut())) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    snapshot.lastRecitation?.let { last ->
                        PlanInfoBlock(
                            "آخر تسميع · ${SessionDisplayRules.formatArabicSessionDate(last.date.toString())}",
                            "${assignmentKindAr(last.activityType)} · ${smartRecitationRangeText(last)} · ${plainNumber(last.pagesCount)} ص",
                            Icons.Default.History,
                        )
                    } ?: PlanInfoBlock("آخر تسميع", "لا يوجد تسميع مرتبط بالخطة بعد", Icons.Default.History)

                    if (health.code == SmartPlanHealthRules.RED || health.code == SmartPlanHealthRules.YELLOW) {
                        val recovery = progress.recoveryShare
                        StateNotice(
                            if (health.code == SmartPlanHealthRules.RED)
                                "يحتاج متابعة: متأخر أكثر من 25% عن المطلوب حتى اليوم." +
                                    if (recovery > .001) " الاستدراك المقترح اليوم: ${plainNumber(recovery)} ص إضافية." else ""
                            else "يحتاج انتباه: يوجد تأخر عن المسار المتوقع حتى اليوم.",
                            kind = if (health.code == SmartPlanHealthRules.RED) "error" else "warning",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("الأرشيف")
                        }
                        OutlinedButton(onClick = onDetails, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("التفاصيل")
                        }
                    }
                    if (canManage) {
                        val hasActivePhase = snapshot.displayPhases.any { it.status != "archived" }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { if (hasActivePhase) onEditPhase() else onEdit() },
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("تعديل الخطة", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            TextButton(
                                onClick = onPhases,
                                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("أدوات متقدمة", maxLines = 1)
                            }
                        }
                        Button(
                            onClick = onRecite,
                            enabled = !busy && assignment.pages > 0.0,
                            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) {
                            Icon(Icons.Default.RecordVoiceOver, contentDescription = null)
                            Spacer(Modifier.width(7.dp))
                            Text(if (busy) "جاري التجهيز…" else "تسميع المقرر")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanHealthBadge(health: String, label: String) {
    val colors = planHealthColors(health)
    Surface(color = colors.first, contentColor = colors.second, shape = MaterialTheme.shapes.extraLarge) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PlanStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(horizontal = 7.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun PlanInfoBlock(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val container = when {
        title.startsWith("آخر") -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .45f)
        title.contains("القادم") -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = .55f)
        title.startsWith("هذا الأسبوع") -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .70f)
        title.startsWith("لماذا") -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = .42f)
        else -> MaterialTheme.colorScheme.surface
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        color = container,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun planWhyText(snapshot: PlanSnapshot): String {
    val progress = snapshot.progress
    val core = snapshot.coreState
    val phaseProgress = snapshot.phaseProgress
    if (snapshot.phase?.phaseType == "sard") {
        return when {
            phaseProgress?.targetPages == null -> "مرحلة السرد مفتوحة؛ المقرر يتابع من آخر Sard Anchor من دون فرض هدف يومي ثابت."
            phaseProgress.completedEarly -> "أتم الطالب هدف السرد مبكرًا؛ يمكنه الاستمرار ويُحسب ما بعد الهدف كإنجاز إضافي، أو إنهاء المرحلة."
            (phaseProgress.remainingPages ?: 0.0) <= .001 -> "اكتمل هدف مرحلة السرد الحالية."
            phaseProgress.suggestedTodayPages != null -> "استكمالًا من آخر سرد + توزيع ${plainNumber(phaseProgress.remainingPages ?: 0.0)} ص المتبقية على أيام السرد المتبقية بنمط ${if (snapshot.phase?.distributionMode == "equal") "متساوٍ" else "مرن"}."
            else -> "يستكمل السرد من آخر Sard Anchor المسجل لهذه المرحلة، مستقلًا عن موضع الحفظ."
        }
    }
    return when {
        core.completedEarly -> "أتم الطالب الهدف الشهري مبكرًا؛ المقرر الحالي استمرار طبيعي من آخر موضع، وما بعد الهدف يُحسب إنجازًا إضافيًا دون رفع هدف الشهر."
        core.surplusPages > 0.001 -> "الهدف مكتمل، والطالب متقدم +${plainNumber(core.surplusPages)} ص كإنجاز إضافي؛ يستمر التسلسل من آخر موضع محفوظ."
        progress.assignment.blockedByRetry -> "يوجد مقرر سابق يحتاج إعادة؛ بوابة الجودة تمنع التقدم حتى تثبيته."
        progress.behindBy > 0.01 && progress.recoveryShare > 0.001 -> "أنت متأخر ${plainNumber(progress.behindBy)} ص عن المسار؛ تعويض اليوم +${plainNumber(progress.recoveryShare)} ص ضمن الحد اليومي للخطة."
        progress.behindBy > 0.01 -> "أنت متأخر ${plainNumber(progress.behindBy)} ص عن المسار؛ سيُوزّع التعويض على أيام الخطة القادمة دون تجاوز الحد اليومي."
        progress.assignment.isCatchUp -> "هذا يوم تعويض مخصص لاستعادة المتأخر من الأيام السابقة."
        progress.aheadBy > 0.01 -> "الطالب متقدم ${plainNumber(progress.aheadBy)} ص؛ المقرر يحافظ على تسلسل الخطة دون مضاعفة غير لازمة."
        progress.assignment.pages <= 0.001 && progress.remaining <= 0.001 -> "اكتملت الخطة الحالية."
        progress.assignment.pages <= 0.001 -> "اليوم ليس يوم دوام للخطة؛ سيظهر المقرر في يوم الخطة التالي."
        else -> "المطلوب حتى اليوم ${plainNumber(progress.plannedByToday)} ص، والمنجز ${plainNumber(progress.completed)} ص؛ ورد اليوم محسوب وفق أيام الدوام والحد اليومي والتقدم الفعلي."
    }
}


@Composable
private fun PlanMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PlanDetailDialog(snapshot: PlanSnapshot, close: () -> Unit) {
    val p = snapshot.progress
    ModalBottomSheet(
        onDismissRequest = close,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تفاصيل الخطة الذكية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text("${snapshot.plan.startDate} ← ${snapshot.plan.endDate}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalIconButton(onClick = close, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }
            LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    ElevatedCard(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) { SmartPlanOverviewCard(snapshot) }
                    }
                }
                if (snapshot.phase != null) item { PlanPhaseTimelineInline(snapshot) }
                item {
                    PlanInfoBlock(
                        title = "مقرر اليوم",
                        value = when {
                            p.assignment.pages > 0.001 -> planAssignmentText(p.assignment)
                            snapshot.coreState.completedEarly -> "أُنجز الهدف الشهري؛ أي تسميع جديد يُحسب إنجازًا إضافيًا"
                            p.remaining <= 0.001 -> "الخطة مكتملة"
                            else -> if (snapshot.phase?.phaseType == "sard") "لا يوجد سرد مقرر اليوم" else "لا يوجد حفظ مقرر اليوم"
                        },
                        icon = Icons.Default.MenuBook,
                    )
                }
                snapshot.nextDuty?.let { next ->
                    item { PlanInfoBlock("المقرر القادم · ${next.date}", planAssignmentText(next.assignment), Icons.Default.EventAvailable) }
                }
                item { PlanInfoBlock("لماذا هذا المقرر؟", planWhyText(snapshot), Icons.Default.Lightbulb) }
                item { PlanInfoBlock("الحد اليومي", "${plainNumber(p.dailyCap)} صفحة · الحد الأدنى ${plainNumber(p.minimumDaily)} صفحة", Icons.Default.Speed) }
                item { PlanInfoBlock("المطلوب حتى اليوم", "${plainNumber(p.plannedByToday)} صفحة · العجز ${plainNumber(p.deficit)} صفحة", Icons.Default.TrackChanges) }
                item {
                    PlanInfoBlock(
                        "النطاق",
                        RecitationParityRules.quranRangeLabel(
                            snapshot.plan.rangeStartSurah, snapshot.plan.rangeStartAyah,
                            snapshot.plan.rangeEndSurah, snapshot.plan.rangeEndAyah,
                            snapshot.plan.rangeStartPage, snapshot.plan.rangeEndPage,
                        ),
                        Icons.Default.AutoStories,
                    )
                }
                if (p.retryPages.isNotEmpty()) item { PlanInfoBlock("صفحات تحتاج إعادة", p.retryPages.joinToString(", "), Icons.Default.Replay) }
                snapshot.plan.note.takeIf { it.isNotBlank() && it != "null" }?.let { note -> item { PlanInfoBlock("ملاحظة الخطة", note, Icons.Default.StickyNote2) } }
                item {
                    Button(onClick = close, modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                        Icon(Icons.Default.Done, contentDescription = null)
                        Spacer(Modifier.width(7.dp))
                        Text("إغلاق التفاصيل")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanDetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun assignmentKindAr(value: String) = when (value) {
    "hifz", "new_hifz" -> "حفظ جديد"
    "review", "review_near" -> "مراجعة قريبة"
    "review_far", "tathbit" -> "تثبيت"
    "sard" -> "سرد"
    "tilawah" -> "تلاوة"
    "test" -> "اختبار"
    else -> value
}

private fun pageRangeLabel(start: Int?, end: Int?): String = when {
    start == null && end == null -> "يُحدد حسب الخطة"
    else -> RecitationParityRules.pageRangeQuranLabel(start, end)
}

internal fun plainNumber(value: Double): String {
    val rounded = kotlin.math.round(value * 100.0) / 100.0
    return if (kotlin.math.abs(rounded - rounded.toInt()) < 0.000001) rounded.toInt().toString()
    else rounded.toString().trimEnd('0').trimEnd('.')
}

fun planTypeAr(value: String) = when (value) {
    "hifz" -> "حفظ"
    "review" -> "مراجعة"
    "sard" -> "سرد"
    "tathbit" -> "تثبيت"
    else -> value
}


@Composable
fun UsersScreen(pending: Int, onRefresh: () -> Unit, openApprovals: () -> Unit, tabs: @Composable () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("approved") }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var messageKind by remember { mutableStateOf("success") }
    var rejectUser by remember { mutableStateOf<JSONObject?>(null) }
    var roleUser by remember { mutableStateOf<JSONObject?>(null) }
    var deleteUser by remember { mutableStateOf<JSONObject?>(null) }
    var linkGuardian by remember { mutableStateOf(false) }
    var busyId by remember { mutableStateOf<String?>(null) }

    fun friendlyAccountError(raw: String?, fallback: String): String {
        val msg = raw.orEmpty()
        return when {
            msg.contains("entitlements_account_id_fkey", ignoreCase = true) ||
                (msg.contains("entitlements", ignoreCase = true) && msg.contains("fkey", ignoreCase = true)) ->
                "لا يمكن حذف الحساب لارتباطه بسجلات اشتراك أو استحقاقات. يمكنك تجميده أو إيقافه بدلاً من الحذف."
            msg.contains("foreign key", ignoreCase = true) || msg.contains("23503") || msg.contains("_fkey", ignoreCase = true) ->
                "لا يمكن حذف هذا الحساب لأنه مرتبط بسجلات أخرى في النظام. يمكنك تجميده أو إيقافه بدلاً من الحذف."
            msg.contains("duplicate key", ignoreCase = true) || msg.contains("23505") ->
                "توجد بيانات مكررة لهذا الحساب."
            msg.contains("permission denied", ignoreCase = true) || msg.contains("42501") ->
                "لا تملك الصلاحية لتنفيذ هذا الإجراء."
            msg.isBlank() -> fallback
            else -> msg
        }
    }

    suspend fun reload(force: Boolean = false) {
        loading = rows.isEmpty()
        try {
            val arr = withContext(Dispatchers.IO) { AppGraph.repo.accountProfiles(forceRefresh = force) }
            rows = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            message = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            messageKind = "error"
            message = friendlyAccountError(e.message, "تعذر تحميل الحسابات")
        } finally {
            loading = false
        }
    }

    fun runAccountAction(userId: String, action: () -> Unit, success: String) {
        busyId = userId
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                messageKind = "success"
                message = success
                if (success.contains("اعتماد")) com.mohammedsamir.halaqati.ui.components.HalaqatiMotionEvents.celebrate()
                reload(force = true)
                onRefresh()
            } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
                messageKind = "error"
                message = friendlyAccountError(e.message, "تعذر تنفيذ العملية")
            } finally {
                busyId = null
            }
        }
    }

    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    LaunchedEffect(syncEpoch) { if (syncEpoch > 0L) reload() }

    LaunchedEffect(Unit) { reload() }
    val filtered = rows.filter { row ->
        (status == "all" || row.optString("approval_status") == status) &&
            (query.isBlank() || row.optString("full_name").contains(query, true) || row.optString("email").contains(query, true))
    }

    val photoContext = androidx.compose.ui.platform.LocalContext.current
    var photoTarget by remember { mutableStateOf<String?>(null) }
    val photoPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        val target = photoTarget
        photoTarget = null
        if (uri != null && target != null) {
            val data = com.mohammedsamir.halaqati.documents.DocumentImageEncoder.uriJpeg(photoContext, uri, maxDimension = 256, quality = 80, squareCrop = true)
            if (data != null) runAccountAction(target, { AppGraph.repo.setAvatar(target, data) }, "تم تحديث الصورة")
            else {
                messageKind = "error"
                message = "تعذر قراءة الصورة"
            }
        }
    }
    var expandedUser by remember { mutableStateOf<String?>(null) }
    var freezeUser by remember { mutableStateOf<JSONObject?>(null) }

    Column {
        AppTopBar(
            title = "الحسابات والصلاحيات",
            onRefresh = { scope.launch { reload(force = true) }; onRefresh() },
            pending = pending,
        )
        tabs()
        // RC53: one slim search row + one scrolling chip strip (the old 2x2 chip grid and the big link button took a third of the screen).
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            com.mohammedsamir.halaqati.ui.components.CompactSearchField(
                value = query, onValueChange = { query = it }, placeholder = "بحث بالاسم أو البريد",
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { linkGuardian = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.FamilyRestroom, contentDescription = "إدارة ارتباطات أولياء الأمور")
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("approved" to "معتمدة", "rejected" to "مرفوضة", "all" to "الكل").forEach { pair ->
                ProFilterChip(status == pair.first, { status = pair.first }, pair.second, showCheckIcon = false)
            }
        }
        message?.let {
            StateNotice(
                it,
                kind = messageKind,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        if (loading && rows.isEmpty()) LoadingSkeleton(rows = 4, modifier = Modifier.padding(12.dp))
        if (!loading && filtered.isEmpty()) EmptyState("لا توجد حسابات في هذا التصنيف")
        LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(filtered, key = { it.optString("id") }) { row ->
                val id = row.optString("id")
                val isAdmin = row.optString("role") == "admin"
                val approval = row.optString("approval_status")
                val active = row.optBoolean("active", true)
                val frozen = row.optBoolean("frozen", false)
                val staff = row.optString("role") in setOf("teacher", "supervisor")
                val requested = row.optString("requested_role").ifBlank { row.optString("role", "guardian") }
                val open = expandedUser == id
                val photo = row.optString("avatar_path").takeIf { it.isNotBlank() && it != "null" }
                val reducedMotion = com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion.current
                val chevronTurn by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (open) 180f else 0f,
                    animationSpec = androidx.compose.animation.core.tween(if (reducedMotion) 0 else 260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    label = "accountChevron",
                )
                com.mohammedsamir.halaqati.ui.components.BorderedCard(
                    modifier = (if (reducedMotion) Modifier else Modifier.animateItem(
                        fadeInSpec = androidx.compose.animation.core.tween(240),
                        placementSpec = androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 380f),
                        fadeOutSpec = androidx.compose.animation.core.tween(160),
                    )).then(
                        if (reducedMotion) Modifier else Modifier.animateContentSize(
                            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 420f),
                        ),
                    ),
                    accent = if (frozen) MaterialTheme.colorScheme.error else null,
                    onClick = { expandedUser = if (open) null else id },
                    padding = 8.dp,
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        com.mohammedsamir.halaqati.ui.components.StudentAvatar(photo, row.optString("full_name").ifBlank { "؟" }, 38.dp)
                        Column(Modifier.weight(1f)) {
                            Text(row.optString("full_name").ifBlank { "مستخدم" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (isAdmin) (if (com.mohammedsamir.halaqati.ui.components.PlatformOwnerState.isOwner) "مسؤول النظام" else "مسؤول الجمعية") else roleAr(row.optString("role")), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (frozen) StatusPill("مجمّد", kind = "danger")
                        AccountStatusBadge(approval, active, isAdmin)
                        Icon(Icons.Default.ExpandMore, contentDescription = if (open) "طي" else "فتح", modifier = Modifier.graphicsLayer { rotationZ = chevronTurn })
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = open,
                        enter = com.mohammedsamir.halaqati.ui.theme.motionEnter(
                            androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 60)),
                        ),
                        exit = com.mohammedsamir.halaqati.ui.theme.motionExit(
                            androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(200, easing = androidx.compose.animation.core.FastOutSlowInEasing)) +
                                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)),
                        ),
                    ) {
                      Column {
                        Spacer(Modifier.height(6.dp))
                        Text(row.optString("email").ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("الطلب: ${roleAr(requested)}", style = MaterialTheme.typography.labelMedium)
                        if (approval == "rejected") row.optString("rejection_reason").takeIf { it.isNotBlank() && it != "null" }?.let { reason ->
                            Text("سبب الرفض: $reason", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!isAdmin) {
                            val guardianRequest = requested == "guardian"
                            val accountActions = buildList {
                                when (approval) {
                                    "pending" -> add("review_link")
                                    "rejected" -> add(if (guardianRequest) "review_link" else "approve_again")
                                    else -> { add("toggle"); add("freeze"); add("role"); if (staff) add("photo") }
                                }
                                add("delete")
                            }
                            Spacer(Modifier.height(6.dp))
                            ResponsiveChipGrid(items = accountActions, minItemWidth = 110.dp, maxColumns = 3) { action, itemModifier ->
                                OutlinedButton(
                                    onClick = {
                                        when (action) {
                                            "review_link" -> openApprovals()
                                            "approve" -> runAccountAction(id, { AppGraph.repo.approveAccount(id, requested) }, "تم اعتماد الحساب")
                                            "reject" -> rejectUser = row
                                            "approve_again" -> runAccountAction(id, { AppGraph.repo.approveAccount(id, requested) }, "تم اعتماد الحساب من جديد")
                                            "toggle" -> runAccountAction(id, { AppGraph.repo.setAccountActive(id, !active) }, if (active) "تم إيقاف الحساب" else "تم تفعيل الحساب")
                                            "freeze" -> if (frozen) runAccountAction(id, { AppGraph.repo.setAccountFrozen(id, false) }, "تم فك تجميد الحساب") else freezeUser = row
                                            "role" -> roleUser = row
                                            "photo" -> { photoTarget = id; photoPicker.launch("image/*") }
                                            else -> deleteUser = row
                                        }
                                    },
                                    enabled = busyId == null,
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    modifier = itemModifier.fillMaxWidth().heightIn(min = 44.dp),
                                ) {
                                    if (action == "delete") Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    Text(
                                        when (action) {
                                            "review_link" -> "طلبات الاعتماد"
                                            "approve" -> if (busyId == id) "جاري…" else "اعتماد"
                                            "reject" -> "رفض"
                                            "approve_again" -> "اعتماد من جديد"
                                            "toggle" -> if (active) "إيقاف" else "تفعيل"
                                            "freeze" -> if (frozen) "فك التجميد" else "تجميد"
                                            "role" -> "الصلاحية"
                                            "photo" -> if (photo == null) "إضافة صورة" else "تغيير الصورة"
                                            else -> "حذف"
                                        },
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelLarge,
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

    freezeUser?.let { row ->
        var reason by remember(row) { mutableStateOf("") }
        HalaqatiAlertDialog(
            onDismissRequest = { freezeUser = null },
            title = { Text("تجميد حساب ${row.optString("full_name")}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("عند الدخول سيرى صاحب الحساب أن حسابه مجمّد ولن يصل لأي بيانات حتى تفك التجميد أنت.")
                    OutlinedTextField(reason, { reason = it }, label = { Text("ملاحظة داخلية (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = { val id = row.optString("id"); val r = reason.trim(); freezeUser = null; runAccountAction(id, { AppGraph.repo.setAccountFrozen(id, true, r) }, "تم تجميد الحساب") },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) { Text("تجميد") }
            },
            dismissButton = { TextButton(onClick = { freezeUser = null }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إلغاء") } },
        )
    }
    rejectUser?.let { row ->
        RejectAccountDialog(
            name = row.optString("full_name"),
            close = { rejectUser = null },
            save = { reason ->
                val id = row.optString("id")
                rejectUser = null
                runAccountAction(id, { AppGraph.repo.rejectAccount(id, reason) }, "تم رفض طلب الحساب")
            },
        )
    }
    roleUser?.let { row ->
        RoleAccountDialog(
            name = row.optString("full_name"),
            current = row.optString("role", "guardian"),
            close = { roleUser = null },
            save = { role ->
                val id = row.optString("id")
                roleUser = null
                runAccountAction(id, { AppGraph.repo.changeAccountRole(id, role) }, "تم تغيير الصلاحية")
            },
        )
    }
    deleteUser?.let { row ->
        DeleteAccountDialog(
            name = row.optString("full_name"),
            close = { deleteUser = null },
            confirm = {
                val id = row.optString("id")
                deleteUser = null
                runAccountAction(id, { AppGraph.repo.deleteAccountPermanently(id) }, "تم حذف الحساب نهائيًا")
            },
        )
    }
    if (linkGuardian) {
        GuardianLinkDialog(
            close = { linkGuardian = false },
            onSaved = {
                messageKind = "success"
                message = "تم تحديث ربط ولي الأمر"
                onRefresh()
            },
        )
    }
}

@Composable
private fun AccountStatusBadge(approval: String, active: Boolean, admin: Boolean) {
    val (label, container, content) = when {
        admin -> Triple("مسؤول", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        approval == "pending" -> Triple("بانتظار الاعتماد", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        approval == "rejected" -> Triple("مرفوض", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        !active -> Triple("موقوف", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        else -> Triple("نشط", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.extraLarge) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium)
    }
}

private fun roleAr(value: String) = when (value) {
    "admin" -> if (com.mohammedsamir.halaqati.ui.components.PlatformOwnerState.isOwner) "مسؤول النظام" else "مسؤول الجمعية"
    "supervisor" -> "مشرف الحلقات"
    "teacher" -> "محفّظ الحلقة"
    "guardian" -> "ولي أمر"
    "student" -> "طالب"
    "observer" -> "مانح"
    else -> "غير محدد"
}

@Composable
private fun RejectAccountDialog(name: String, close: () -> Unit, save: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    HalaqatiAlertDialog(
        onDismissRequest = close,
        title = { Text("رفض حساب $name") },
        text = { OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("سبب الرفض (اختياري)") }, minLines = 2, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(onClick = { save(reason.trim()) }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("رفض الحساب") } },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إلغاء") } },
    )
}

@Composable
private fun RoleAccountDialog(name: String, current: String, close: () -> Unit, save: (String) -> Unit) {
    val isOwner = com.mohammedsamir.halaqati.ui.components.PlatformOwnerState.isOwner
    val roles = buildList { add("guardian"); add("teacher"); add("supervisor"); add("observer"); if (isOwner) add("admin") }
    var role by remember { mutableStateOf(current.takeIf { it in roles } ?: "guardian") }
    HalaqatiAlertDialog(
        onDismissRequest = close,
        title = { Text("صلاحية $name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                roles.forEach { value ->
                    ProFilterChip(role == value, { role = value }, if (value == "admin") "مسؤول جمعية" else roleAr(value), modifier = Modifier.fillMaxWidth())
                }
                androidx.compose.animation.AnimatedVisibility(visible = role == "admin") {
                    Text(
                        "يدير جمعية كاملة: مشرفوها ومحفّظوها وحلقاتها. بعد الحفظ عيّنه على جمعية من شاشة «الهيكل الإداري».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { save(role) }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إلغاء") } },
    )
}

@Composable
private fun DeleteAccountDialog(name: String, close: () -> Unit, confirm: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    HalaqatiAlertDialog(
        onDismissRequest = close,
        title = { Text("حذف الحساب نهائيًا") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سيتم حذف حساب «$name» نهائيًا. اكتب حذف للتأكيد.", color = MaterialTheme.colorScheme.error)
                OutlinedTextField(value = typed, onValueChange = { typed = it }, label = { Text("اكتب: حذف") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = confirm, enabled = typed.trim() == "حذف", modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("حذف نهائي") } },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إلغاء") } },
    )
}


@Composable
private fun GuardianLinkDialog(close: () -> Unit, onSaved: () -> Unit, initialStudentId: String? = null) {
    val scope = rememberCoroutineScope()
    val online by AppGraph.connectivity.online.collectAsState()
    var students by remember { mutableStateOf<List<Student>>(emptyList()) }
    var guardianAccounts by remember { mutableStateOf<List<StudentGuardianRules.GuardianOption>>(emptyList()) }
    var studentId by remember { mutableStateOf<String?>(null) }
    var selectedGuardianId by remember { mutableStateOf("") }
    var links by remember { mutableStateOf<List<StudentGuardianRules.GuardianOption>>(emptyList()) }
    var loadedFor by remember { mutableStateOf<String?>(null) }
    var studentsLoading by remember { mutableStateOf(true) }
    var linksLoading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<StudentGuardianRules.GuardianOption?>(null) }
    val observedProfile by AppGraph.repo.observedProfile.collectAsState()
    val admin = observedProfile?.role == UserRole.ADMIN || runCatching { AppGraph.repo.cachedProfile()?.role == UserRole.ADMIN }.getOrDefault(false)
    var linksReloadTick by remember { mutableIntStateOf(0) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(initialStudentId) {
        studentsLoading = true
        error = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val st = AppGraph.repo.students()
                val ga = AppGraph.repo.guardianAccounts(forceRefresh = online)
                val opts = (0 until ga.length()).mapNotNull { i -> ga.optJSONObject(i) }.mapNotNull { row ->
                    val id = row.optString("id")
                    if (id.isBlank()) null else StudentGuardianRules.GuardianOption(
                        id = id,
                        fullName = row.optString("full_name").ifBlank { row.optString("email", "ولي أمر") },
                        email = row.optString("email").takeIf { it.isNotBlank() && it != "null" },
                        phone = row.optString("phone").takeIf { it.isNotBlank() && it != "null" },
                    )
                }
                st to opts
            }
            students = loaded.first
            guardianAccounts = loaded.second
            studentId = if (initialStudentId != null) {
                initialStudentId.takeIf { id -> students.any { it.id == id } }
            } else {
                students.singleOrNull()?.id
            }
            if (initialStudentId != null && studentId == null) error = "الطالب غير متاح ضمن صلاحياتك"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل بيانات الطلاب"
        } finally {
            studentsLoading = false
        }
    }

    LaunchedEffect(studentId, linksReloadTick) {
        val id = studentId ?: return@LaunchedEffect
        val switchingStudent = loadedFor != id
        linksLoading = true
        error = null
        if (switchingStudent) notice = null
        links = emptyList()
        loadedFor = null
        try {
            links = withContext(Dispatchers.IO) { AppGraph.repo.guardianLinks(id, forceRefresh = online) }
            loadedFor = id
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل الارتباطات"
        } finally {
            linksLoading = false
        }
    }

    val isLoading = studentsLoading || linksLoading

    ModalBottomSheet(
        onDismissRequest = { if (!saving) close() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("أولياء الأمور والربط", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "عرض الارتباطات الحالية أو ربط ولي أمر بالطالب",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = close, enabled = !saving, modifier = Modifier.size(HalaqatiUiTokens.TouchTarget)) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }

            if (!saving && removing == null && students.isNotEmpty()) {
                CompactFilterSelect(
                    label = "الطالب",
                    value = studentId.orEmpty(),
                    options = students.map { it.id to it.fullName },
                    onSelected = { studentId = it; selectedGuardianId = "" },
                )
            } else if (studentId != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(
                        students.firstOrNull { it.id == studentId }?.fullName.orEmpty(),
                        modifier = Modifier.padding(12.dp),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            error?.let { StateNotice(it, "error") }
            notice?.let { StateNotice(it, "success") }
            if (!online) StateNotice("دون اتصال · ستُحفظ عملية الربط محليًا وتُزامن عند عودة الإنترنت.", "warning")

            if (isLoading) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("جارٍ تحميل البيانات…", style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Current linked guardians list
            if (!isLoading && error == null && loadedFor == studentId && studentId != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "الارتباطات المعتمدة (${links.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (links.isEmpty()) {
                            Text(
                                if (online) "لا توجد ارتباطات معتمدة لهذا الطالب بعد." else "لا توجد بيانات ارتباطات محفوظة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        links.forEachIndexed { index, link ->
                            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(link.fullName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val contact = listOfNotNull(link.phone, link.email).joinToString(" · ")
                                    if (contact.isNotBlank()) {
                                        Text(contact, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (admin && online && link.metadataAvailable) {
                                    OutlinedButton(
                                        onClick = { removing = link },
                                        enabled = !saving,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 38.dp),
                                    ) { Text("إزالة", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                        if (links.any { !it.metadataAvailable }) {
                            Text(
                                "تعذر إظهار بيانات بعض الحسابات؛ حدّث البيانات قبل إزالة أي ارتباط غير محدد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Admin guardian linking panel (adds an additional equal guardian link via rc_admin_link_guardian)
            if (admin && studentId != null && !studentsLoading) {
                val linkedIds = links.map { it.id }.toSet()
                val availableGuardians = guardianAccounts.filterNot { it.id in linkedIds }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.55f)),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (links.isEmpty()) "ربط ولي أمر بالطالب" else "إضافة ولي أمر إضافي للطالب",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (availableGuardians.isEmpty()) {
                            Text(
                                if (guardianAccounts.isEmpty()) "لا توجد حسابات أولياء أمور محمّلة. حدّث القائمة وأعد المحاولة."
                                else "جميع حسابات أولياء الأمور المتاحة مرتبطة بهذا الطالب بالفعل.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val guardianOptions = availableGuardians.map { it.id to StudentGuardianRules.label(it) }
                            HalaqatiLazySelectField(
                                label = "حساب ولي الأمر",
                                selectedKey = selectedGuardianId,
                                options = guardianOptions,
                                onSelected = { selectedGuardianId = it },
                                modifier = Modifier.fillMaxWidth(),
                                searchable = true,
                            )
                            Text(
                                "يُضاف ولي الأمر بصلاحيات متساوية مع الارتباطات الحالية دون حذف أو استبدال أي ولي أمر مرتبط مسبقًا.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = {
                                    val targetStudent = studentId ?: return@Button
                                    val targetGuardian = selectedGuardianId.takeIf { it.isNotBlank() } ?: return@Button
                                    saving = true
                                    error = null
                                    notice = null
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                AppGraph.repo.adminLinkGuardian(targetStudent, targetGuardian)
                                            }
                                            notice = "تم ربط ولي الأمر بنجاح."
                                            selectedGuardianId = ""
                                            linksReloadTick++
                                            onSaved()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            error = e.message ?: "تعذر ربط ولي الأمر"
                                        } finally {
                                            saving = false
                                        }
                                    }
                                },
                                enabled = !saving && online && selectedGuardianId.isNotBlank(),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text(if (saving) "جارٍ الربط…" else "إضافة ولي الأمر", fontWeight = FontWeight.Bold)
                            }
                            if (!online) {
                                Text(
                                    "إضافة ارتباط جديد تحتاج اتصالًا بالإنترنت لتأكيد الخادم.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = close,
                enabled = !saving,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("إغلاق") }
        }
    }

    removing?.let { link ->
        val id = studentId ?: return@let
        var reason by remember(id, link.id) { mutableStateOf("") }
        HalaqatiAlertDialog(
            onDismissRequest = { if (!saving) removing = null },
            title = { Text("إزالة ارتباط ولي أمر") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("إزالة ارتباط ${link.fullName} فقط. لن تُحذف ارتباطات أولياء الأمور الآخرين أو بيانات الطالب.")
                    OutlinedTextField(reason, { reason = it }, label = { Text("سبب الإزالة") }, modifier = Modifier.fillMaxWidth())
                    error?.let { StateNotice(it, "error") }
                }
            },
            confirmButton = {
                Button(enabled = !saving && reason.isNotBlank(), onClick = {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { AppGraph.repo.unlinkGuardian(id, link.id, reason) }
                            removing = null
                            linksReloadTick++
                            onSaved()
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.message ?: "تعذر إزالة الارتباط" }
                        finally { saving = false }
                    }
                }) { Text(if (saving) "جارٍ الإزالة…" else "تأكيد الإزالة") }
            },
            dismissButton = { TextButton(onClick = { removing = null }, enabled = !saving) { Text("إلغاء") } },
        )
    }
}

// Keep nullable field initialization in separate FIR control-flow graphs.
private fun initialPlanScopeType(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.scopeType ?: "student")

private fun initialPlanHalaqaId(current: PlanRow?, halaqas: List<JSONObject>): MutableState<String> =
    mutableStateOf(current?.halaqaId ?: halaqas.firstOrNull()?.optString("id").orEmpty())

private fun initialPlanStudentId(current: PlanRow?, students: List<Student>, halaqaId: String): MutableState<String?> =
    mutableStateOf(current?.studentId ?: students.firstOrNull { it.halaqaId == halaqaId }?.id)

private fun initialPlanCategoryId(current: PlanRow?, categories: List<JSONObject>, halaqaId: String): MutableState<String?> =
    mutableStateOf(current?.categoryId ?: categories.firstOrNull { it.optString("halaqa_id") == halaqaId }?.optString("id"))

private fun initialPlanType(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.type ?: "hifz")

private fun initialPlanTitle(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.title.orEmpty())

private fun initialPlanTarget(current: PlanRow?): MutableState<String> =
    mutableStateOf((current?.target ?: 20.0).toString())

private fun initialPlanStartDate(current: PlanRow?, today: LocalDate): MutableState<String> =
    mutableStateOf(current?.startDate ?: today.withDayOfMonth(1).toString())

private fun initialPlanEndDate(current: PlanRow?, today: LocalDate): MutableState<String> =
    mutableStateOf(current?.endDate ?: YearMonth.from(today).atEndOfMonth().toString())

private fun initialPlanWeekdays(current: PlanRow?): MutableState<Set<Int>> =
    mutableStateOf((current?.scheduleWeekdays?.toSet()?.takeIf { it.isNotEmpty() } ?: setOf(0, 1, 2, 3, 4)))

private fun initialPlanCatchUp(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.catchUpWeekday)

private fun initialPlanRangeStartPage(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.rangeStartPage)

private fun initialPlanRangeEndPage(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.rangeEndPage)

private fun initialPlanRangeStartSurah(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.rangeStartSurah)

private fun initialPlanRangeStartAyah(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.rangeStartAyah)

private fun initialPlanRangeEndSurah(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.rangeEndSurah)

private fun initialPlanRangeEndAyah(current: PlanRow?): MutableState<Int?> =
    mutableStateOf(current?.rangeEndAyah)

private fun initialPlanReviewTier(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.reviewTier ?: "none")

private fun initialPlanNearPages(current: PlanRow?): MutableState<String> =
    mutableStateOf((current?.nearRevisionPages ?: 7.0).toString())

private fun initialPlanFarPages(current: PlanRow?): MutableState<String> =
    mutableStateOf((current?.farRevisionPages ?: 20.0).toString())

private fun initialPlanMinEvaluation(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.minimumEvaluation ?: "good")

private fun initialPlanDailyCap(current: PlanRow?): MutableState<String> =
    mutableStateOf((current?.maxDailyMultiplier ?: 1.5).toString())

private fun initialPlanMilestone(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.milestoneMode ?: "juz")

private fun initialPlanDelayDays(current: PlanRow?): MutableState<String> =
    mutableStateOf((current?.delayAlertDays ?: 3).toString())

private fun initialPlanQualityGate(current: PlanRow?): MutableState<Boolean> =
    mutableStateOf(current?.qualityGateEnabled ?: true)

private fun initialPlanAutoExtend(current: PlanRow?): MutableState<Boolean> =
    mutableStateOf(current?.autoExtend ?: true)

private fun initialPlanMilestoneApproval(current: PlanRow?): MutableState<Boolean> =
    mutableStateOf(current?.milestoneRequiresApproval ?: true)

private fun initialPlanHomePrepPush(current: PlanRow?): MutableState<Boolean> =
    mutableStateOf(current?.homePrepPush ?: true)

private fun initialPlanNote(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.note.orEmpty())

private fun defaultSmartPlanRouteDirection(planType: String): String = when (planType) {
    "hifz" -> "reverse_surahs_forward_ayahs"
    "tathbit", "review" -> "forward_surahs_forward_ayahs"
    else -> "forward_surahs_forward_ayahs"
}

private fun planTraversalDirection(routeDirection: String): QuranTraversalDirection = when (routeDirection) {
    "reverse_surahs_forward_ayahs" -> QuranTraversalDirection.REVERSE_SURAH_ORDER
    "forward_surahs_forward_ayahs" -> QuranTraversalDirection.FORWARD_QURAN
    else -> QuranTraversalDirection.AUTO_BY_ACTIVITY
}

private fun initialPlanRouteDirection(current: PlanRow?): MutableState<String> =
    mutableStateOf(current?.settings?.routeDirection ?: defaultSmartPlanRouteDirection(current?.type ?: "hifz"))

private fun editorPlanSettings(current: PlanRow?): PlanSettingsRow =
    current?.settings ?: PlanSettingsRow()


/** RC90: one small coloured number tile of the session summary row. */
@Composable
private fun SessionMiniTile(value: Int, label: String, kind: String, modifier: Modifier = Modifier) {
    val (bg, _) = com.mohammedsamir.halaqati.ui.theme.statusColors(kind)
    Column(modifier.padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(bg))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
