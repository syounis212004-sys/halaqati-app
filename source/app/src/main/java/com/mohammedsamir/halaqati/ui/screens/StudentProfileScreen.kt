@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.components.OneLineName
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import com.mohammedsamir.halaqati.ui.components.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import com.mohammedsamir.halaqati.ui.components.AnimatedLinearProgress
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.documents.DocumentImageEncoder
import com.mohammedsamir.halaqati.data.IncompletePlanEvidenceException
import com.mohammedsamir.halaqati.data.RefreshGate
import com.mohammedsamir.halaqati.data.TrackActivityPolicy
import com.mohammedsamir.halaqati.exams.ExamRules
import com.mohammedsamir.halaqati.ui.components.GazaTime
import com.mohammedsamir.halaqati.ui.components.HalaqatiEmeraldHeaderSurface
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.data.PlanEvidenceState
import com.mohammedsamir.halaqati.data.PlanSnapshot
import com.mohammedsamir.halaqati.data.StudentGuardianRules
import com.mohammedsamir.halaqati.data.StudentInsightEngine
import com.mohammedsamir.halaqati.model.Student
import com.mohammedsamir.halaqati.model.PlanRow
import com.mohammedsamir.halaqati.model.SmartPlanPhaseRow
import com.mohammedsamir.halaqati.model.SmartPlanPhaseStateRow
import com.mohammedsamir.halaqati.plans.SmartPlanEngine
import com.mohammedsamir.halaqati.quran.RecitationParityRules
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.dashboard.DailyOperationStateEngine
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import com.mohammedsamir.halaqati.ui.theme.statusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

private data class StudentProfileActivity(val id: String, val name: String, val program: Boolean, val primary: Boolean)

@Composable
private fun StudentProfileEmeraldHeader(
    title: String,
    pending: Int,
    onBack: () -> Unit,
    onRefresh: (() -> Unit)? = null,
) {
    HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Session) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color.White,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pending > 0) {
                    Text(
                        text = "$pending عملية بانتظار المزامنة",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onRefresh != null) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "تحديث",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
fun StudentProfileScreen(studentId: String, pending: Int, onBack: () -> Unit, navigate: (String) -> Unit, initialActivityId: String? = null) {
    var activities by remember(studentId) { mutableStateOf<List<StudentProfileActivity>>(emptyList()) }
    var selected by rememberSaveable(studentId, initialActivityId) { mutableStateOf(initialActivityId) }
    var loadingScopes by remember(studentId) { mutableStateOf(true) }
    var scopeError by remember(studentId) { mutableStateOf<String?>(null) }
    var refreshScopes by remember(studentId) { mutableIntStateOf(0) }
    val epoch by AppGraph.connectivity.syncEpoch.collectAsState()
    LaunchedEffect(studentId, initialActivityId, epoch, refreshScopes) {
        val gateKey = "student-scopes:$studentId"
        val owner = AppGraph.repo.currentUserId()
        fun applyActivities(available: List<StudentProfileActivity>, reportMissingInitial: Boolean) {
            activities = available
            selected = selected?.takeIf { id -> available.any { it.id == id } }
                ?: if (initialActivityId == null) available.singleOrNull()?.id ?: available.firstOrNull { it.primary }?.id else null
            scopeError = if (reportMissingInitial && initialActivityId != null && available.none { it.id == initialActivityId }) {
                "النشاط المطلوب غير متاح لهذا الطالب"
            } else null
        }
        suspend fun fetchScopes(force: Boolean): List<StudentProfileActivity>? = withContext(Dispatchers.IO) {
            coroutineScope {
                val repo = AppGraph.repo
                val stDeferred = async { repo.students(forceRefresh = force).firstOrNull { it.id == studentId } }
                val secDeferred = async { repo.activeSecondaryHalaqaIds(studentId, forceRefresh = force) }
                val halaqasDeferred = async {
                    repo.table(
                        "halaqas",
                        "select=id,name,halaqa_type,active&order=name.asc&limit=400",
                        forceRefresh = force,
                        preferCache = !force,
                    )
                }
                val st = stDeferred.await()
                if (st == null) {
                    secDeferred.cancel()
                    halaqasDeferred.cancel()
                    return@coroutineScope null
                }
                val ids = secDeferred.await() + listOfNotNull(st.halaqaId)
                val rows = halaqasDeferred.await()
                (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                    .filter { it.optString("id") in ids }
                    .map { row ->
                        StudentProfileActivity(
                            id = row.optString("id"),
                            name = row.optString("name"),
                            program = com.mohammedsamir.halaqati.plans.WorkModeRules.isProgramType(row.optString("halaqa_type")),
                            primary = row.optString("id") == st.halaqaId,
                        )
                    }
                    .sortedByDescending { it.primary }
            }
        }
        try {
            val online = withContext(Dispatchers.IO) { AppGraph.repo.online() }
            val shouldRefresh = online && (refreshScopes > 0 || com.mohammedsamir.halaqati.data.RefreshGate.due(gateKey))
            if (refreshScopes == 0) {
                val cached = try {
                    fetchScopes(force = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (AppGraph.repo.currentUserId() != owner) return@LaunchedEffect
                if (!cached.isNullOrEmpty()) {
                    applyActivities(cached, reportMissingInitial = !shouldRefresh)
                    loadingScopes = false
                }
            }
            if (shouldRefresh || activities.isEmpty()) {
                val fresh = fetchScopes(force = shouldRefresh)
                if (AppGraph.repo.currentUserId() != owner) return@LaunchedEffect
                if (fresh == null) {
                    if (activities.isEmpty()) error("ملف الطالب غير متاح")
                } else {
                    if (fresh.isNotEmpty() || activities.isEmpty()) {
                        applyActivities(fresh, reportMissingInitial = true)
                    } else {
                        scopeError = if (initialActivityId != null && activities.none { it.id == initialActivityId }) {
                            "النشاط المطلوب غير متاح لهذا الطالب"
                        } else null
                    }
                    if (shouldRefresh) com.mohammedsamir.halaqati.data.RefreshGate.mark(gateKey)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (activities.isEmpty()) {
                selected = null
                scopeError = e.message ?: "تعذر تحميل العضويات"
            }
        } finally {
            loadingScopes = false
        }
    }
    val activity = activities.firstOrNull { it.id == selected }
    if (activity == null) {
        Column(Modifier.fillMaxSize()) {
            StudentProfileEmeraldHeader(
                title = "ملف الطالب",
                pending = pending,
                onBack = onBack,
                onRefresh = { refreshScopes++ },
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (loadingScopes) LoadingSkeleton(rows = 3)
                else {
                    scopeError?.let { StateNotice(it, "warning") }
                    if (activities.isEmpty()) EmptyState("لا يوجد نشاط متاح لهذا الطالب")
                    else {
                        Text("اختر الحلقة أو البرنامج", style = MaterialTheme.typography.titleMedium)
                        activities.forEach { a -> OutlinedButton(onClick = { selected = a.id }, modifier = Modifier.fillMaxWidth()) { Text(a.name) } }
                    }
                    TextButton(onClick = { refreshScopes++ }) { Text("تحديث العضويات") }
                }
            }
        }
        return
    }
    key(studentId, activity.id) {
        ScopedStudentProfile(studentId, pending, onBack, navigate, activity, activities, { selected = it })
    }
}

@Composable
private fun ScopedStudentProfile(
    studentId: String,
    pending: Int,
    onBack: () -> Unit,
    navigate: (String) -> Unit,
    activity: StudentProfileActivity,
    activities: List<StudentProfileActivity>,
    onSelect: (String) -> Unit,
) {
    var profileTab by rememberSaveable(studentId) { mutableIntStateOf(0) }
    var showStudentMushaf by remember(studentId, activity.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var student by remember(studentId) { mutableStateOf<Student?>(null) }
    var snapshots by remember(studentId) { mutableStateOf<List<PlanSnapshot>>(emptyList()) }
    var upcomingPlan by remember(studentId) { mutableStateOf<PlanRow?>(null) }
    var planUnavailable by remember(studentId) { mutableStateOf(false) }
    var phases by remember(studentId) { mutableStateOf<List<SmartPlanPhaseRow>>(emptyList()) }
    var phaseStates by remember(studentId) { mutableStateOf<List<SmartPlanPhaseStateRow>>(emptyList()) }
    var recitations by remember(studentId) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var attendance by remember(studentId) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var weekSessions by remember(studentId) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var guardians by remember(studentId) { mutableStateOf<List<StudentGuardianRules.GuardianOption>>(emptyList()) }
    var monthlyComment by remember(studentId) { mutableStateOf<JSONObject?>(null) }
    var editFollowUpNote by remember(studentId) { mutableStateOf(false) }
    var loading by remember(studentId) { mutableStateOf(true) }
    // Header shown at once from the copy already on the device, while the full profile loads.
    var earlyStudent by remember(studentId) { mutableStateOf<Student?>(null) }
    var refreshing by remember(studentId) { mutableStateOf(false) }
    var error by remember(studentId) { mutableStateOf<String?>(null) }
    val observedProfile by AppGraph.repo.observedProfile.collectAsState()
    val canEditPhoto = observedProfile?.role in setOf(
        com.mohammedsamir.halaqati.model.UserRole.ADMIN,
        com.mohammedsamir.halaqati.model.UserRole.SUPERVISOR,
        com.mohammedsamir.halaqati.model.UserRole.TEACHER,
        com.mohammedsamir.halaqati.model.UserRole.GUARDIAN,
        com.mohammedsamir.halaqati.model.UserRole.STUDENT,
    )
    val photoContext = LocalContext.current
    var photoBusy by remember(studentId) { mutableStateOf(false) }
    var photoFeedback by remember(studentId) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showPhotoDialog by remember(studentId) { mutableStateOf(false) }
    val currentPhotoPath = student?.photoPath ?: earlyStudent?.photoPath

    suspend fun applyStudentPhoto(encoded: String?) {
        val ownerId = AppGraph.repo.currentUserId()
        try {
            val online = withContext(Dispatchers.IO) {
                runCatchingCancellable { AppGraph.repo.online() }.getOrDefault(false)
            }
            if (!online) {
                photoFeedback = "لا يوجد اتصال بالإنترنت. اتصل بالشبكة لتحديث صورة الطالب." to true
                return
            }
            val updated = withContext(Dispatchers.IO) {
                AppGraph.repo.updateStudentPhotoSelf(studentId, encoded)
            }
            if (AppGraph.repo.currentUserId() != ownerId) return
            if (encoded != null && updated.isNullOrBlank()) {
                photoFeedback = "تعذّر حفظ الصورة. حاول مرة أخرى." to true
                return
            }
            val displayPath = when {
                encoded == null -> null
                updated != null && (updated.startsWith("data:image/") || updated.startsWith("https://") || updated.startsWith("http://")) -> updated
                else -> encoded
            }
            student = student?.copy(photoPath = displayPath)
            earlyStudent = earlyStudent?.copy(photoPath = displayPath)
            photoFeedback = (if (encoded == null) "تمت إزالة الصورة." else "تم تحديث الصورة بنجاح.") to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            photoFeedback = (e.message?.takeIf { it.isNotBlank() } ?: "تعذّر تحديث الصورة. تأكد من الاتصال بالإنترنت وحاول مرة أخرى.") to true
        } finally {
            photoBusy = false
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        photoBusy = true
        photoFeedback = null
        scope.launch {
            try {
                val encoded = withContext(Dispatchers.IO) {
                    DocumentImageEncoder.uriJpeg(photoContext, uri, squareCrop = true)
                }
                if (encoded == null) {
                    photoBusy = false
                    photoFeedback = "تعذّر قراءة الصورة. اختر صورة أخرى." to true
                } else {
                    applyStudentPhoto(encoded)
                }
            } catch (e: CancellationException) {
                photoBusy = false
                throw e
            } catch (_: Exception) {
                photoBusy = false
                photoFeedback = "تعذّر معالجة الصورة. اختر صورة أخرى." to true
            }
        }
    }

    val onChangePhoto: () -> Unit = {
        if (canEditPhoto && !photoBusy) {
            if (!currentPhotoPath.isNullOrBlank()) {
                showPhotoDialog = true
            } else {
                photoPicker.launch("image/*")
            }
        }
    }

    fun applyPayload(result: ProfilePayload) {
        student = result.student
        snapshots = result.snapshots
        upcomingPlan = result.upcomingPlan
        planUnavailable = result.planUnavailable
        phases = result.phases
        phaseStates = result.phaseStates
        recitations = result.recitations
        attendance = result.attendance
        weekSessions = result.weekSessions
        guardians = result.guardians
        monthlyComment = result.monthlyComment
    }

    suspend fun fetchPayload(force: Boolean): ProfilePayload = withContext(Dispatchers.IO) {
        coroutineScope {
            val today = LocalDate.now(GazaTime.zone)
            val monthStartDate = YearMonth.from(today).atDay(1)
            val currentWeekStart = today.minusDays(SmartPlanEngine.weekday(today).toLong())
            val currentWeekEnd = currentWeekStart.plusDays(6)
            val historyFrom = minOf(monthStartDate, currentWeekStart.minusWeeks(3)).toString()
            val monthStart = monthStartDate.toString()
            val expectActive = earlyStudent == null || earlyStudent?.status == "active"

            val studentsDeferred = async { AppGraph.repo.students(forceRefresh = force) }
            val plansDeferred = async { if (activity.program) emptyList() else AppGraph.repo.plans(forceRefresh = force) }
            val phaseStatesDeferred = async { if (activity.program) emptyList() else AppGraph.repo.planPhaseStates(studentId, forceRefresh = force) }
            val batchDeferred = if (!activity.program && expectActive) {
                async {
                    try {
                        AppGraph.repo.planSnapshotsForDisplay(today, forceRefresh = force)
                    } catch (_: IncompletePlanEvidenceException) {
                        null
                    }
                }
            } else null
            val recitationDeferred = async {
                AppGraph.repo.table(
                    "recitation_entries",
                    "select=id,phase_id,plan_id,activity_type,start_surah,start_ayah,end_surah,end_ayah,start_page,end_page,pages_count,evaluation,mistakes,prompts,safety_percentage,created_at," +
                        "sessions!inner(session_date,session_type,title,halaqa_id,status)" +
                        "&student_id=eq.$studentId&sessions.halaqa_id=eq.${activity.id}&sessions.session_date=gte.$historyFrom&sessions.session_date=lte.${today}" +
                        "&order=created_at.desc&limit=1000",
                    forceRefresh = force, preferCache = !force,
                )
            }
            val attendanceDeferred = async {
                AppGraph.repo.table(
                    "attendance_records",
                    "select=status,arrival_minutes_late,excuse_reason,recorded_at,sessions!inner(session_date,halaqa_id)" +
                        "&student_id=eq.$studentId&sessions.halaqa_id=eq.${activity.id}&sessions.session_date=gte.$historyFrom&sessions.session_date=lte.${today}" +
                        "&order=recorded_at.desc&limit=1000",
                    forceRefresh = force, preferCache = !force,
                )
            }
            val sessionsDeferred = async {
                AppGraph.repo.table(
                    "sessions",
                    "select=id,session_date,session_type,title,status&halaqa_id=eq.${activity.id}" +
                        "&session_date=gte.${currentWeekStart}&session_date=lte.${currentWeekEnd}&order=session_date.asc&limit=100",
                    forceRefresh = force, preferCache = !force,
                )
            }
            val commentDeferred = async {
                if (!activity.primary) org.json.JSONArray() else AppGraph.repo.table(
                    "monthly_comments",
                    "select=id,student_id,month_start,teacher_comment,supervisor_comment,overall_rating,updated_at" +
                        "&student_id=eq.$studentId&month_start=eq.$monthStart&limit=1",
                    forceRefresh = force, preferCache = !force,
                )
            }
            val guardiansDeferred = async {
                if (activity.primary) AppGraph.repo.guardianLinks(studentId, forceRefresh = force) else emptyList()
            }
            val queueDeferred = async { AppGraph.repo.queueSnapshot(500) }

            val st = studentsDeferred.await().firstOrNull { it.id == studentId } ?: error("لم يتم العثور على الطالب")
            val allPlans = plansDeferred.await()
            val scopePriority = mapOf("halaqa" to 1, "category" to 2, "student" to 3)
            val currentPlan = allPlans.filter { p ->
                val ps = runCatching { LocalDate.parse(p.startDate) }.getOrNull()
                val pe = runCatching { LocalDate.parse(p.endDate) }.getOrNull()
                st.status == "active" && ps != null && pe != null && p.status == "active" && ps <= today && pe >= monthStartDate && p.halaqaId == activity.id && p.type in TrackActivityPolicy.allowedPlanTypes(st.track) &&
                    when (p.scopeType) {
                        "student" -> p.studentId == st.id
                        "category" -> !p.categoryId.isNullOrBlank() && p.categoryId == st.categoryId
                        "halaqa" -> true
                        else -> false
                    }
            }.maxWithOrNull(compareBy<PlanRow> { it.endDate >= today.toString() }
                .thenBy { scopePriority[it.scopeType] ?: 0 }
                .thenBy { it.updatedAt.ifBlank { it.createdAt } })
            val phasesDeferred = currentPlan?.let { plan ->
                async { AppGraph.repo.planPhases(plan.id, forceRefresh = force) }
            }

            val nextPlan = if (st.status == "active") StudentProfilePlanTiming.nextUpcoming(allPlans, st, today, activity.id) else null
            val batch = if (activity.program || st.status != "active") null
            else if (batchDeferred != null) batchDeferred.await()
            else try {
                AppGraph.repo.planSnapshotsForDisplay(today, forceRefresh = force)
            } catch (_: IncompletePlanEvidenceException) {
                null
            }
            if (force && currentPlan != null) {
                com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    AppGraph.repo.reconcilePlanPhaseLifecycle(currentPlan.id, today)
                }
            }
            val studentSnapshots = batch?.snapshots.orEmpty().filter {
                it.student.id == studentId && it.plan.halaqaId == activity.id && it.plan.type in TrackActivityPolicy.allowedPlanTypes(st.track)
            }
            val activeToday = currentPlan?.endDate?.let { it >= today.toString() } == true
            val unavailable = !activity.program && st.status == "active" && (batch == null || studentId in batch.unavailableStudentIds ||
                (activeToday && studentSnapshots.isEmpty()))
            val studentPhases = phasesDeferred?.await().orEmpty()
                .filter { it.phaseType in TrackActivityPolicy.allowedPhaseTypes(st.track) }
            val studentPhaseStates = phaseStatesDeferred.await()
                .filter { state -> studentPhases.any { it.id == state.phaseId } }
            val recitationArray = recitationDeferred.await()
            val attendanceArray = attendanceDeferred.await()
            val sessionsArray = sessionsDeferred.await()
            val commentArray = commentDeferred.await()
            val guardianOptions = guardiansDeferred.await()
            val pendingComment = queueDeferred.await()
                .filter { it.dedupe == "student-followup:$studentId:$monthStart" }
                .maxByOrNull { it.created }
                ?.body
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ProfilePayload(
                st,
                studentSnapshots,
                nextPlan.takeUnless { unavailable && activeToday },
                unavailable,
                studentPhases,
                studentPhaseStates,
                (0 until recitationArray.length()).mapNotNull { recitationArray.optJSONObject(it) },
                (0 until attendanceArray.length()).mapNotNull { attendanceArray.optJSONObject(it) },
                (0 until sessionsArray.length()).mapNotNull { sessionsArray.optJSONObject(it) },
                guardianOptions,
                if (activity.primary) pendingComment ?: commentArray.optJSONObject(0) else null,
            )
        }
    }

    suspend fun reload(forceRequested: Boolean) {
        // RC79: opening the profile reads the copy stored on the device. The server is asked once per cycle
        // (after 20:00 Gaza time, or after this device saved new session data) or when the user pulls to refresh.
        val gateKey = "student:$studentId:${activity.id}"
        val owner = AppGraph.repo.currentUserId()
        if (forceRequested) refreshing = true else loading = student == null
        try {
            if (!forceRequested && student == null) {
                val cached = try {
                    fetchPayload(force = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (cached != null && AppGraph.repo.currentUserId() == owner) {
                    applyPayload(cached)
                    loading = false
                }
            }
            val online = withContext(Dispatchers.IO) { AppGraph.repo.online() }
            val shouldForce = forceRequested || (online && com.mohammedsamir.halaqati.data.RefreshGate.due(gateKey))
            if (!shouldForce && student != null) return
            val result = fetchPayload(force = shouldForce)
            if (AppGraph.repo.currentUserId() == owner) {
                applyPayload(result)
                if (shouldForce && online) com.mohammedsamir.halaqati.data.RefreshGate.mark(gateKey)
                error = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "تعذر تحميل ملف الطالب"
        } finally {
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(studentId) {
        earlyStudent = withContext(Dispatchers.IO) {
            runCatching { AppGraph.repo.store.load()?.userId?.let { AppGraph.repo.cachedStudents(it) }?.firstOrNull { it.id == studentId } }.getOrNull()
        }
    }
    LaunchedEffect(studentId) { reload(false) }
    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    LaunchedEffect(syncEpoch) { if (syncEpoch > 0L) reload(false) }

    var exams by remember(studentId) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var examSettings by remember(studentId) { mutableStateOf(ExamRules.Settings()) }
    var examinerNames by remember(studentId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var examsLoading by remember(studentId) { mutableStateOf(true) }
    var examsError by remember(studentId) { mutableStateOf(false) }
    LaunchedEffect(studentId, syncEpoch) {
        val safeIdRegex = Regex("^[A-Za-z0-9-]+$")
        if (!safeIdRegex.matches(studentId)) {
            examsLoading = false
            return@LaunchedEffect
        }
        val owner = AppGraph.repo.currentUserId()
        examsLoading = exams.isEmpty()
        examsError = false
        val examQuery = "select=*&student_id=eq.$studentId&order=exam_date.desc,created_at.desc&limit=20"
        suspend fun resolveExaminers(rows: List<JSONObject>, allowNetwork: Boolean): Map<String, String> {
            val ids = rows.mapNotNull { row ->
                row.supStr("examiner_id").ifBlank { row.supStr("created_by") }
                    .takeIf { it.isNotBlank() && safeIdRegex.matches(it) }
            }.distinct()
            if (ids.isEmpty()) return emptyMap()
            return withContext(Dispatchers.IO) {
                runCatchingCancellable {
                    val cached = AppGraph.repo.table(
                        table = "profiles",
                        query = "select=id,full_name&id=in.(${ids.joinToString(",")})&limit=${ids.size}",
                        forceRefresh = false,
                        preferCache = true,
                    ).let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) } }
                        .associate { it.optString("id") to it.supStr("full_name").trim() }
                        .filterValues { it.isNotBlank() }
                    val missing = ids.filter { it !in cached }
                    if (missing.isNotEmpty() && allowNetwork) {
                        val fetched = AppGraph.repo.table(
                            table = "profiles",
                            query = "select=id,full_name&id=in.(${missing.joinToString(",")})&limit=${missing.size}",
                            forceRefresh = true,
                            preferCache = false,
                        ).let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) } }
                            .associate { it.optString("id") to it.supStr("full_name").trim() }
                            .filterValues { it.isNotBlank() }
                        cached + fetched
                    } else cached
                }.getOrDefault(emptyMap())
            }
        }
        try {
            val cachedPair = withContext(Dispatchers.IO) {
                val settingsRow = runCatchingCancellable {
                    val arr = AppGraph.repo.table(
                        table = "exam_settings",
                        query = "select=*&limit=1",
                        forceRefresh = false,
                        preferCache = true,
                    )
                    arr.optJSONObject(0)
                }.getOrNull()
                val examResult = runCatchingCancellable {
                    val arr = AppGraph.repo.table(
                        table = "student_exams",
                        query = examQuery,
                        forceRefresh = false,
                        preferCache = true,
                    )
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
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
            val gateKey = "student-exams:$studentId"
            val finalList = if (isOnline && RefreshGate.due(gateKey)) {
                val freshResult = withContext(Dispatchers.IO) {
                    runCatchingCancellable {
                        val arr = AppGraph.repo.table(
                            table = "student_exams",
                            query = examQuery,
                            forceRefresh = true,
                            preferCache = false,
                        )
                        RefreshGate.mark(gateKey)
                        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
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

    val primarySnapshot = snapshots.firstOrNull { it.plan.type in setOf("hifz", "tathbit") } ?: snapshots.firstOrNull()
    val monthStartForMetrics = YearMonth.from(LocalDate.now(GazaTime.zone)).atDay(1)
    val monthRecitations = recitations.filter { row ->
        row.optJSONObject("sessions")?.optString("session_date")
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let { !it.isBefore(monthStartForMetrics) } == true
    }
    val qualityRows = monthRecitations.filter {
        it.has("safety_percentage") && !it.isNull("safety_percentage") &&
            !com.mohammedsamir.halaqati.plans.RecitationQualityRules.isPlaceholder(it.optString("evaluation"), it.optDouble("safety_percentage"), it.optDouble("pages_count", 0.0))
    }
    val averageSafety = qualityRows.takeIf { it.isNotEmpty() }?.map { it.optDouble("safety_percentage") }?.average()
    val mistakes = monthRecitations.sumOf { it.optInt("mistakes", 0) }
    val prompts = monthRecitations.sumOf { it.optInt("prompts", 0) }
    // RC79: the loaded attendance reaches back to the previous weeks for the timeline; the monthly counts must only use this month.
    val monthAttendance = attendance.filter { row ->
        row.optJSONObject("sessions")?.optString("session_date")
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let { !it.isBefore(monthStartForMetrics) } == true
    }
    val present = monthAttendance.count { it.optString("status") == "present" }
    val late = monthAttendance.count { it.optString("status") == "late" }
    val absent = monthAttendance.count { it.optString("status") == "absent" }
    val excused = monthAttendance.count { it.optString("status") == "excused" }
    val insight = StudentInsightEngine.build(
        requiredToDate = primarySnapshot?.progress?.plannedByToday ?: 0.0,
        completed = primarySnapshot?.progress?.completed ?: 0.0,
        averageSafety = averageSafety,
        mistakes = mistakes,
        prompts = prompts,
        present = present,
        absent = absent,
        excused = excused,
        late = late,
        missedActivityDays = primarySnapshot?.progress?.consecutiveMissed ?: 0,
    )

    Scaffold(
        // Parent app Scaffold already applies system insets to this nested screen.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            StudentProfileEmeraldHeader(
                title = student?.fullName ?: earlyStudent?.fullName ?: "ملف الطالب",
                pending = pending,
                onBack = onBack,
                onRefresh = { scope.launch { reload(true) } },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { reload(true) } },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            if (loading && student == null) {
                Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    earlyStudent?.let { es ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EditableStudentAvatar(
                                photoPath = es.photoPath,
                                name = es.fullName,
                                canEdit = canEditPhoto,
                                busy = photoBusy,
                                onClick = onChangePhoto,
                            )
                            Text(es.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        }
                    }
                    photoFeedback?.let { (message, isError) ->
                        StateNotice(message, if (isError) "warning" else "success")
                    }
                    LoadingSkeleton(rows = if (earlyStudent != null) 3 else 6)
                }
            } else {
                LazyColumn(
        state = androidx.compose.foundation.lazy.rememberLazyListState(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    error?.let { item { StateNotice(it, "warning") } }
                    photoFeedback?.let { (message, isError) ->
                        item(key = "student-photo-feedback") {
                            StateNotice(message, if (isError) "warning" else "success")
                        }
                    }
                    student?.let { st ->
                        item {
                            StudentHero(
                                student = st,
                                insight = insight,
                                snapshot = primarySnapshot,
                                program = activity.program,
                                activityName = activity.name,
                                upcomingPlan = upcomingPlan.takeIf { primarySnapshot == null },
                                planUnavailable = planUnavailable,
                                canEditPhoto = canEditPhoto,
                                photoBusy = photoBusy,
                                onChangePhoto = onChangePhoto,
                            )
                        }
                        item {
                            OutlinedButton(onClick = { showStudentMushaf = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("مصحف الطالب · مواضع الأخطاء والتلقين")
                            }
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("النشاط المعروض", style = MaterialTheme.typography.labelMedium)
                                com.mohammedsamir.halaqati.ui.components.ResponsiveChipGrid(items = activities, minItemWidth = 140.dp, maxColumns = 2) { a, itemModifier ->
                                    com.mohammedsamir.halaqati.ui.components.ProFilterChip(a.id == activity.id, { onSelect(a.id) }, a.name, itemModifier.fillMaxWidth(), showCheckIcon = true)
                                }
                            }
                        }
                        item {
                            val tabs = if (activity.program) listOf(0 to "نظرة عامة", 2 to "السجل", 3 to "العضوية") else listOf(0 to "نظرة عامة", 1 to "الخطة والتقدم", 2 to "السجل", 3 to "البيانات")
                            ScrollableTabRow(
                                selectedTabIndex = tabs.indexOfFirst { it.first == profileTab }.coerceAtLeast(0),
                                edgePadding = 0.dp,
                                containerColor = MaterialTheme.colorScheme.background,
                                divider = {},
                            ) {
                                tabs.forEach { (index, label) ->
                                    Tab(selected = profileTab == index, onClick = { profileTab = index },
                                        text = { Text(label, style = MaterialTheme.typography.labelLarge) })
                                }
                            }
                        }
                        when (profileTab) {
                            0 -> {
                                if (!activity.program) item { ProgressOverview(primarySnapshot, AppGraph.repo.isSmartPlanEligible(activity.id), upcomingPlan.takeIf { primarySnapshot == null }, planUnavailable) }
                                item { QualityAttendanceCard(insight, activity.program) }
                                if (!activity.program && !planUnavailable && (primarySnapshot != null || upcomingPlan == null)) item { FollowUpCard(insight) }
                                item { LastMeaningfulActivityCard(recitations, attendance, activity.program) }
                                item(key = "student-profile-exams") {
                                    StudentProfileExamsCard(
                                        exams = exams,
                                        loading = examsLoading,
                                        loadFailed = examsError,
                                        settings = examSettings,
                                        examinerNames = examinerNames,
                                    )
                                }
                                if (!activity.program) {
                                    item(key = "student-profile-sard-juz") {
                                        val sardRows = remember(recitations) {
                                            recitations.mapNotNull { row ->
                                                runCatching { com.mohammedsamir.halaqati.model.RecitationRow.from(row) }.getOrNull()
                                            }.filter { it.activityType == "sard" }
                                        }
                                        val canApproveJuz = observedProfile?.role !in setOf(
                                            com.mohammedsamir.halaqati.model.UserRole.GUARDIAN,
                                            com.mohammedsamir.halaqati.model.UserRole.STUDENT,
                                            null,
                                        )
                                        SardJuzApprovalsCard(
                                            studentId = st.id,
                                            halaqaId = st.halaqaId,
                                            sardRecitations = sardRows,
                                            canApprove = canApproveJuz,
                                            refreshKey = sardRows.size,
                                        )
                                    }
                                }
                            }
                            1 -> if (!activity.program) {
                                if (!TrackActivityPolicy.isTathbit(st.track)) item { MonthlyPhaseSummaryCard(phases, phaseStates, snapshots, recitations) }
                                item { ProgressOverview(primarySnapshot, AppGraph.repo.isSmartPlanEligible(activity.id), upcomingPlan.takeIf { primarySnapshot == null }, planUnavailable) }
                                item { WeeklyTimeline(phases, phaseStates, recitations, attendance, weekSessions) }
                                item { FourWeekProgress(primarySnapshot, recitations) }
                                item {
                                    Button(onClick = { navigate("plans") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Icon(Icons.Default.AutoGraph, null, Modifier.size(20.dp))
                                        Spacer(Modifier.width(8.dp)); Text("إدارة الخطة الذكية")
                                    }
                                }
                            }
                            2 -> {
                                item { com.mohammedsamir.halaqati.ui.components.NourSectionTitle(if (activity.program) "آخر أنشطة البرنامج" else "آخر التسميعات") }
                                if (recitations.isEmpty()) item { EmptyState(if (activity.program) "لا توجد أنشطة مسجلة في هذا النطاق" else "لا توجد تسميعات مسجلة هذا الشهر") }
                                items(recitations.take(8), key = { it.optString("id") }) { row -> RecitationCompactRow(row) }
                                item { QualityAttendanceCard(insight, activity.program) }
                            }
                            3 -> if (activity.primary) {
                                item { GuardianCard(guardians, st) }
                                item { DataHealthCard(st, guardians, primarySnapshot, attendance, recitations, upcomingPlan == null && !planUnavailable) }
                                item { FollowUpNoteCard(comment = monthlyComment?.optString("teacher_comment").orEmpty(), onEdit = { editFollowUpNote = true }) }
                                item {
                                    OutlinedButton(onClick = { navigate("students:${st.id}") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp)); Text("إدارة بيانات الطالب")
                                    }
                                }
                            } else {
                                item { StateNotice("هذا نشاط إضافي. تُدار بيانات الطالب الشخصية وملاحظته العامة من ملف النشاط الأساسي.", "info") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStudentMushaf) StudentMushafErrorsDialog(
        studentId = studentId,
        halaqaId = activity.id,
        studentName = student?.fullName ?: earlyStudent?.fullName ?: "الطالب",
        onDismiss = { showStudentMushaf = false },
    )

    if (editFollowUpNote && activity.primary) {
        FollowUpNoteDialog(
            initial = monthlyComment?.optString("teacher_comment").orEmpty(),
            close = { editFollowUpNote = false },
            save = { value ->
                editFollowUpNote = false
                scope.launch {
                    try {
                        val saved = withContext(Dispatchers.IO) {
                            val monthStart = YearMonth.now().atDay(1).toString()
                            val id = monthlyComment?.optString("id")?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString()
                            AppGraph.repo.write(
                                table = "monthly_comments",
                                obj = JSONObject()
                                    .put("id", id)
                                    .put("student_id", studentId)
                                    .put("month_start", monthStart)
                                    .put("teacher_comment", value.trim()),
                                onConflict = "student_id,month_start",
                                dedupe = "student-followup:$studentId:$monthStart",
                            )
                            JSONObject()
                                .put("id", id)
                                .put("student_id", studentId)
                                .put("month_start", monthStart)
                                .put("teacher_comment", value.trim())
                        }
                        monthlyComment = saved
                        error = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = e.message ?: "تعذر حفظ ملاحظة المتابعة"
                    }
                }
            },
        )
    }

    if (showPhotoDialog && canEditPhoto) {
        AlertDialog(
            onDismissRequest = { showPhotoDialog = false },
            title = { Text("صورة الطالب", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "يمكنك اختيار صورة جديدة أو إزالة الصورة الحالية.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!currentPhotoPath.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                showPhotoDialog = false
                                if (!photoBusy) {
                                    photoBusy = true
                                    photoFeedback = null
                                    scope.launch { applyStudentPhoto(null) }
                                }
                            },
                            enabled = !photoBusy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("إزالة الصورة")
                        }
                    }
                }
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        showPhotoDialog = false
                        photoPicker.launch("image/*")
                    },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = HalaqatiDesignColors.Hero,
                        contentColor = HalaqatiDesignColors.GoldSoft,
                    ),
                ) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("تغيير الصورة")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPhotoDialog = false },
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                ) {
                    Text("إلغاء")
                }
            },
        )
    }
}

@Composable
private fun EditableStudentAvatar(
    photoPath: String?,
    name: String,
    canEdit: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .sizeIn(minWidth = HalaqatiUiTokens.TouchTarget, minHeight = HalaqatiUiTokens.TouchTarget)
            .clip(RoundedCornerShape(18.dp))
            .let { mod ->
                if (canEdit) {
                    mod.clickable(
                        enabled = !busy,
                        role = Role.Button,
                        onClickLabel = "تغيير الصورة",
                        onClick = onClick,
                    ).semantics {
                        contentDescription = "تغيير صورة الطالب ${name}"
                    }
                } else {
                    mod
                }
            }
            .padding(2.dp),
    ) {
        Box(
            modifier = Modifier.size(72.dp),
            contentAlignment = Alignment.Center,
        ) {
            com.mohammedsamir.halaqati.ui.components.StudentAvatar(photoPath, name, 72.dp)
            if (busy) {
                Surface(
                    shape = CircleShape,
                    color = HalaqatiDesignColors.Hero,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = HalaqatiDesignColors.GoldSoft,
                        )
                    }
                }
            } else if (canEdit) {
                Surface(
                    shape = CircleShape,
                    color = HalaqatiDesignColors.GoldCtaBg,
                    border = BorderStroke(1.5.dp, HalaqatiDesignColors.Hero),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = HalaqatiDesignColors.GoldCtaInk,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        if (canEdit) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = HalaqatiDesignColors.Hero,
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            ) {
                Text(
                    text = if (busy) "جارٍ الحفظ…" else "تغيير الصورة",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = HalaqatiDesignColors.GoldSoft,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun StudentHero(
    student: Student,
    insight: StudentInsightEngine.State,
    snapshot: PlanSnapshot?,
    program: Boolean,
    activityName: String,
    upcomingPlan: PlanRow?,
    planUnavailable: Boolean,
    canEditPhoto: Boolean = false,
    photoBusy: Boolean = false,
    onChangePhoto: () -> Unit = {},
) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EditableStudentAvatar(
                    photoPath = student.photoPath,
                    name = student.fullName,
                    canEdit = canEditPhoto,
                    busy = photoBusy,
                    onClick = onChangePhoto,
                )
                Column(Modifier.weight(1f)) {
                    Text(student.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        listOf(activityName, if (program) "برنامج تعليمي" else if (student.track == "tathbit") "التثبيت" else "الحفظ العام", studentStatusLabel(student.status)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!program) FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBadge(Icons.Default.Star, when { snapshot == null && upcomingPlan != null -> "لم تبدأ الخطة"; snapshot == null && planUnavailable -> "بيانات الخطة غير مكتملة"; else -> insight.performanceLevel.label })
                val delay = snapshot?.progress?.behindBy ?: 0.0
                val planLabel = when {
                    snapshot == null && upcomingPlan != null -> "تبدأ ${upcomingPlan.startDate}"
                    snapshot == null && planUnavailable -> "لم يُحتسب التأخر"
                    snapshot == null -> if (AppGraph.repo.isSmartPlanEligible(student.halaqaId)) "لا توجد خطة" else "برنامج بلا خطة ذكية"
                    snapshot.coreState.completedEarly -> "أتم الخطة"
                    snapshot.progress.aheadBy > 0.01 -> "متقدم +${n(snapshot.progress.aheadBy)} ص"
                    delay > 0.01 -> "متأخر ${n(delay)} ص"
                    else -> "على الخطة"
                }
                StatusBadge(Icons.Default.Timeline, planLabel)
            }
        }
    }
}


@Composable
private fun StatusBadge(icon: ImageVector, text: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun ProgressOverview(snapshot: PlanSnapshot?, eligible: Boolean = true, upcomingPlan: PlanRow? = null, planUnavailable: Boolean = false) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(if (snapshot == null && upcomingPlan != null) "الخطة المجدولة" else when (snapshot?.phase?.phaseType) {
                "hifz" -> "الخطة الشهرية · مرحلة الحفظ"
                "sard" -> "الخطة الشهرية · مرحلة السرد"
                else -> "الخطة الشهرية"
            }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (snapshot == null) {
                if (upcomingPlan != null) {
                    Text(
                        "خطة مجدولة: ${upcomingPlan.title} · تبدأ ${upcomingPlan.startDate} وتنتهي ${upcomingPlan.endDate}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniMetric("الهدف", "${n(upcomingPlan.target)} ص", Modifier.weight(1f))
                        MiniMetric("المطلوب", "0 ص", Modifier.weight(1f))
                        MiniMetric("المنجز", "0 ص", Modifier.weight(1f))
                        MiniMetric("المتبقي", "${n(upcomingPlan.target)} ص", Modifier.weight(1f))
                    }
                    Text("لم يبدأ موعد الخطة بعد؛ لا يُحتسب أي تأخر قبل تاريخ البداية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (planUnavailable) {
                    StateNotice("بيانات الخطة غير مكتملة محليًا؛ لم يُحتسب التأخر أو المقرر.", "warning")
                } else {
                    Text(if (eligible) "لا توجد خطة فعالة لهذا الطالب" else "هذا الطالب في برنامج غير حلقي، ولا تُطبَّق عليه الخطط الذكية", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                return@Column
            }
            if (snapshot.evidenceState == PlanEvidenceState.StaleComplete || snapshot.evidenceState == PlanEvidenceState.LocalContinuation) {
                Text("من البيانات المحفوظة على الجهاز", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val values = listOf(
                "الهدف" to snapshot.plan.target,
                "المطلوب" to snapshot.progress.plannedByToday,
                "المنجز" to snapshot.progress.completed,
                (if (snapshot.progress.aheadBy > 0.01) "الزائد" else "المتبقي") to (if (snapshot.progress.aheadBy > 0.01) snapshot.progress.aheadBy else snapshot.progress.remaining),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                values.forEach { (label, value) -> MiniMetric(label, "${n(value)} ص", Modifier.weight(1f)) }
            }
            val fraction = if (snapshot.plan.target <= 0.0) 0f else (snapshot.progress.completed / snapshot.plan.target).coerceIn(0.0, 1.0).toFloat()
            AnimatedLinearProgress(progress = fraction, modifier = Modifier.fillMaxWidth().height(6.dp))
            snapshot.progress.originalDaily.takeIf { it > 0.001 && snapshot.progress.plannedByToday > 0.0 }?.let { daily ->
                val totalDays = snapshot.plan.target / daily
                val elapsed = snapshot.progress.plannedByToday / daily
                Text(
                    "المطلوب = ${n(daily)} ص يوميًا × ${n(elapsed)} يوم دوام مضى (من ${n(totalDays)} يوم في الخطة)" +
                        if (snapshot.progress.aheadBy > 0.01) "، والزائد = المنجز − المطلوب" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            snapshot.progress.assignment.takeIf { it.pages > 0.0 }?.let { a ->
                Text("المقرر القادم: ${assignmentRangeLabel(a)} · ${n(a.pages)} ص", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MiniMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeeklyTimeline(
    phases: List<SmartPlanPhaseRow>,
    states: List<SmartPlanPhaseStateRow>,
    recitations: List<JSONObject>,
    attendance: List<JSONObject>,
    sessions: List<JSONObject>,
) {
    val today = LocalDate.now(GazaTime.zone)
    val weekStart = today.minusDays(SmartPlanEngine.weekday(today).toLong())
    val recitationByDate = recitations.groupBy { it.optJSONObject("sessions")?.optString("session_date").orEmpty() }
    val attendanceByDate = attendance.groupBy { it.optJSONObject("sessions")?.optString("session_date").orEmpty() }
    val sessionByDate = sessions.groupBy { it.optString("session_date") }
    val stateByPhase = states.associateBy { it.phaseId }

    fun effectivePhase(date: LocalDate): SmartPlanPhaseRow? = phases
        .asSequence()
        .filter { it.status != "archived" }
        .filter { stateByPhase[it.id]?.status != "skipped" }
        .filter { phase ->
            val state = stateByPhase[phase.id]
            val start = state?.startDateOverride?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: runCatching { LocalDate.parse(phase.startDate) }.getOrNull()
            val end = state?.endDateOverride?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: runCatching { LocalDate.parse(phase.endDate) }.getOrNull()
            start != null && end != null && date in start..end
        }
        .sortedBy { it.phaseOrder }
        .firstOrNull()

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("هذا الأسبوع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("الإجازة لا تُستنتج من غياب التسميع. السبت إجازة ثابتة؛ وبقية الأيام بلا جلسة تظهر «لا توجد جلسة» بدل «إجازة».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            (0..6).forEach { offset ->
                val date = weekStart.plusDays(offset.toLong())
                val phase = effectivePhase(date)
                val scheduled = phase != null && (date.dayOfWeek.value % 7) in phase.scheduleWeekdays
                val sessionRows = sessionByDate[date.toString()].orEmpty()
                val rows = recitationByDate[date.toString()].orEmpty()
                val attendanceRows = attendanceByDate[date.toString()].orEmpty()
                val completed = rows.sumOf { it.optDouble("pages_count", 0.0).coerceAtLeast(0.0) }
                val activity = when {
                    rows.isNotEmpty() -> activityLabel(rows.first().optString("activity_type"))
                    phase?.phaseType == "tathbit" && scheduled -> "تثبيت"
                    phase?.phaseType == "sard" && scheduled -> "سرد"
                    phase?.phaseType == "hifz" && scheduled -> "حفظ"
                    sessionRows.isNotEmpty() -> activityLabel(sessionRows.first().optString("session_type"))
                    else -> "—"
                }
                val attendanceStatus = attendanceRows.firstOrNull()?.optString("status")
                val status = when {
                    date > today && (scheduled || sessionRows.isNotEmpty()) -> "قادم"
                    date > today -> "غير مجدول"
                    rows.isNotEmpty() -> "تم التسميع"
                    attendanceStatus == "absent" -> "غائب"
                    attendanceStatus == "excused" -> "بعذر"
                    attendanceStatus == "late" -> "حاضر متأخر ولم يسمّع"
                    attendanceStatus == "present" -> "حاضر لم يسمّع"
                    sessionRows.isNotEmpty() -> "لا يوجد سجل حضور/تسميع"
                    scheduled -> "لا توجد جلسة"
                    (date.dayOfWeek.value % 7) == 6 -> "إجازة" // السبت هو يوم الإجازة الثابت في الحلقة
                    else -> "لا توجد جلسة"
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dayLabel(date), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(72.dp))
                    Text(activity, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (completed <= 0.0) "—" else "${n(completed)} ص", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(58.dp))
                    Text(status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.widthIn(min = 88.dp), color = when {
                        status == "تم التسميع" -> MaterialTheme.colorScheme.primary
                        status in setOf("غائب", "لا توجد جلسة") -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    })
                }
                if (offset < 6) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
            }
        }
    }
}

@Composable
private fun FourWeekProgress(snapshot: PlanSnapshot?, recitations: List<JSONObject>) {
    if (snapshot == null) return
    val today = LocalDate.now(GazaTime.zone)
    val currentStart = today.minusDays(SmartPlanEngine.weekday(today).toLong())
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("آخر 4 أسابيع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            (3 downTo 0).forEach { back ->
                val start = currentStart.minusWeeks(back.toLong())
                val end = start.plusDays(6)
                val completed = recitations.filter { row ->
                    val d = row.optJSONObject("sessions")?.optString("session_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    d != null && d in start..end
                }.sumOf { it.optDouble("pages_count", 0.0) }
                val target = snapshot.coreState.weekly.target.takeIf { it > 0.0 } ?: snapshot.progress.weekly.target
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (back == 0) "الحالي" else "قبل $back", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(58.dp))
                    LinearProgressIndicator(
                        drawStopIndicator = {}, progress = { if (target <= 0.0) 0f else (completed / target).coerceIn(0.0, 1.0).toFloat() },
                        modifier = Modifier.weight(1f).height(6.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("${n(completed)} / ${n(target)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(72.dp))
                }
            }
        }
    }
}

@Composable
private fun QualityAttendanceCard(insight: StudentInsightEngine.State, program: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ElevatedCard(Modifier.weight(1f)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.Verified, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(if (program) "جودة التلاوة" else "جودة التسميع", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(insight.averageSafety?.let { "${n(it)}%" } ?: "—", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily))
                Text("${insight.mistakes} خطأ · ${insight.prompts} تلقين", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ElevatedCard(Modifier.weight(1f)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Default.EventAvailable, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text("الحضور", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("${insight.present + insight.late} حاضر", style = MaterialTheme.typography.headlineSmall.copy(fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily))
                Text("${insight.absent} غائب · ${insight.excused} بعذر · ${insight.late} متأخر", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


@Composable
private fun GuardianCard(guardians: List<StudentGuardianRules.GuardianOption>, student: Student) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.SupervisorAccount, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text("أولياء الأمور المرتبطون (${guardians.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            if (guardians.isEmpty()) Text("لا توجد ارتباطات معروضة", style = MaterialTheme.typography.bodyMedium)
            guardians.forEach { guardian ->
                Text(guardian.fullName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                val details = listOfNotNull(guardian.phone, guardian.email).joinToString(" · ")
                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val contact = listOfNotNull(student.guardianPhone, student.guardianEmail).joinToString(" · ")
            if (contact.isNotBlank()) Text("بيانات التواصل المسجلة: $contact", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FollowUpCard(insight: StudentInsightEngine.State) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("لماذا يحتاج متابعة؟", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (insight.followUpReasons.isEmpty()) {
                Text("لا توجد أسباب متابعة حرجة حاليًا", color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
            } else insight.followUpReasons.forEach { reason ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.WarningAmber, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Text(reason.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun FollowUpNoteCard(comment: String, onEdit: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(Icons.Default.StickyNote2, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text("ملاحظة متابعة الشهر", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(comment.ifBlank { "لا توجد ملاحظة متابعة" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onEdit) { Text(if (comment.isBlank()) "إضافة" else "تعديل") }
        }
    }
}

@Composable
private fun FollowUpNoteDialog(initial: String, close: () -> Unit, save: (String) -> Unit) {
    var value by remember(initial) { mutableStateOf(initial) }
    QuickActionSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ملاحظة متابعة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(value, { value = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                label = { Text("ملاحظة المحفّظ لهذا الشهر") })
            Button(onClick = { save(value) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("حفظ الملاحظة") }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("إلغاء") }
        }
    }
}

@Composable
private fun LastMeaningfulActivityCard(recitations: List<JSONObject>, attendance: List<JSONObject>, program: Boolean = false) {
    val lastRecitation = recitations.firstOrNull()?.optJSONObject("sessions")?.optString("session_date").orEmpty()
    val lastAttendance = attendance.firstOrNull()?.optJSONObject("sessions")?.optString("session_date").orEmpty()
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("آخر نشاط فعلي", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text("${if (program) "آخر نشاط" else "آخر تسميع"}: ${lastRecitation.ifBlank { "لا يوجد" }}", style = MaterialTheme.typography.bodySmall)
            Text("آخر حضور: ${lastAttendance.ifBlank { "لا يوجد" }}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MonthlyPhaseSummaryCard(
    phases: List<SmartPlanPhaseRow>,
    states: List<SmartPlanPhaseStateRow>,
    snapshots: List<PlanSnapshot>,
    recitations: List<JSONObject>,
) {
    val ordered = phases.filter { it.status != "archived" }.sortedBy { it.phaseOrder }
    if (ordered.isEmpty()) return
    val stateByPhase = states.associateBy { it.phaseId }

    fun targetFor(phase: SmartPlanPhaseRow): Double? {
        val state = stateByPhase[phase.id]
        state?.frozenTargetPages?.let { return it }
        val base = state?.targetPagesOverride ?: phase.targetPages
            ?: if (phase.goalMode == "juz") phase.targetUnits?.times(20.0) else null
        return base?.plus(state?.carryShortfallPages ?: 0.0)
    }
    fun recitationPagesFor(phase: SmartPlanPhaseRow, taggedOnly: Boolean = false): Double {
        val state = stateByPhase[phase.id]
        val start = runCatching { LocalDate.parse(state?.startDateOverride ?: phase.startDate) }.getOrNull() ?: return 0.0
        val end = runCatching { LocalDate.parse(state?.endDateOverride ?: phase.endDate) }.getOrNull() ?: return 0.0
        return recitations.filter { row ->
            val date = row.optJSONObject("sessions")?.optString("session_date")
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val tagged = if (row.isNull("phase_id")) "" else row.optString("phase_id")
            val planId = if (row.isNull("plan_id")) "" else row.optString("plan_id")
            val activity = row.optString("activity_type")
            val typeMatches = if (phase.phaseType == "sard") activity == "sard" else activity in setOf("new_hifz", "hifz")
            typeMatches && date != null && date in start..end &&
                row.optJSONObject("sessions")?.optString("status") != "cancelled" &&
                (planId.isBlank() || planId == phase.planId) &&
                (tagged == phase.id || (!taggedOnly && tagged.isBlank()))
        }.sumOf { it.optDouble("pages_count", 0.0).coerceAtLeast(0.0) }
    }
    fun completedFor(phase: SmartPlanPhaseRow): Double {
        val state = stateByPhase[phase.id]
        val evidence = recitationPagesFor(phase, taggedOnly = true)
        com.mohammedsamir.halaqati.plans.SmartPlanPhaseEngine.recoverFrozenZero(state?.frozenCompletedPages, evidence)?.let { return it }
        val computed = snapshots.firstOrNull { it.phase?.id == phase.id }?.phaseProgress?.completedPages
        return com.mohammedsamir.halaqati.plans.SmartPlanPhaseEngine.recoverFrozenZero(computed, evidence)
            ?: recitationPagesFor(phase)
    }
    fun statusFor(phase: SmartPlanPhaseRow): String {
        val state = stateByPhase[phase.id]
        return when (state?.status) {
            "completed" -> "مكتملة"
            "active" -> "نشطة"
            "skipped" -> "مستثناة"
            else -> {
                val today = LocalDate.now(GazaTime.zone)
                val start = runCatching { LocalDate.parse(state?.startDateOverride ?: phase.startDate) }.getOrNull()
                val end = runCatching { LocalDate.parse(state?.endDateOverride ?: phase.endDate) }.getOrNull()
                when {
                    snapshots.any { it.phase?.id == phase.id && start != null && end != null && today in start..end } -> "نشطة"
                    end != null && today > end -> "منتهية"
                    start != null && today < start -> "مجدولة"
                    else -> "غير نشطة"
                }
            }
        }
    }

    val hifz = ordered.firstOrNull { it.phaseType == "hifz" }
    val sard = ordered.firstOrNull { it.phaseType == "sard" }
    val lastSard = recitations.filter { it.optString("activity_type") == "sard" }.maxWithOrNull(
        compareBy<JSONObject> { row -> row.optJSONObject("sessions")?.optString("session_date").orEmpty() }
            .thenBy { it.optString("created_at") }
    )

    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Timeline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(7.dp))
                Text("مراحل الشهر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            hifz?.let { phase ->
                val target = targetFor(phase)
                val completed = completedFor(phase)
                PhaseProfileLine(
                    icon = Icons.Default.MenuBook,
                    title = "الحفظ · ${statusFor(phase)}",
                    value = if (target != null) "${n(completed)} / ${n(target)} ص · ${n((completed / target.coerceAtLeast(.001) * 100.0))}%" else "${n(completed)} ص",
                )
            }
            sard?.let { phase ->
                val target = targetFor(phase)
                val completed = completedFor(phase)
                PhaseProfileLine(
                    icon = Icons.Default.RecordVoiceOver,
                    title = "السرد · ${statusFor(phase)}",
                    value = if (target != null) "${n(completed)} / ${n(target)} ص · ${n((completed / target.coerceAtLeast(.001) * 100.0))}%" else "سرد مفتوح · ${n(completed)} ص",
                )
                lastSard?.let { row ->
                    val range = RecitationParityRules.quranRangeLabel(
                        nullableInt(row, "start_surah"), nullableInt(row, "start_ayah"),
                        nullableInt(row, "end_surah"), nullableInt(row, "end_ayah"),
                        nullableInt(row, "start_page"), nullableInt(row, "end_page"),
                    )
                    val date = row.optJSONObject("sessions")?.optString("session_date").orEmpty()
                    Text("آخر سرد: $range${date.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PhaseProfileLine(icon: ImageVector, title: String, value: String) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DataHealthCard(student: Student, guardians: List<StudentGuardianRules.GuardianOption>, snapshot: PlanSnapshot?, attendance: List<JSONObject>, recitations: List<JSONObject>, showMissingPlan: Boolean) {
    val issues = buildList {
        if (guardians.isEmpty()) add("لا توجد ارتباطات معروضة لأولياء الأمور")
        if (showMissingPlan && snapshot == null && student.status == "active" && AppGraph.repo.isSmartPlanEligible(student.halaqaId)) add("لا توجد خطة ذكية فعالة")
        if (attendance.isEmpty()) add("لا توجد بيانات حضور هذا الشهر")
        if (recitations.isEmpty()) add("لا توجد تسميعات هذا الشهر")
    }
    if (issues.isEmpty()) return
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("صحة البيانات", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            issues.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun RecitationCompactRow(row: JSONObject) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(Icons.Default.MenuBook, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                val sessionDate = row.optJSONObject("sessions")?.optString("session_date").orEmpty()
                Text("$sessionDate · ${activityLabel(row.optString("activity_type"))}", style = MaterialTheme.typography.labelLarge)
                Text(
                    RecitationParityRules.quranRangeLabel(
                        nullableInt(row, "start_surah"), nullableInt(row, "start_ayah"), nullableInt(row, "end_surah"), nullableInt(row, "end_ayah"), nullableInt(row, "start_page"), nullableInt(row, "end_page")
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${n(row.optDouble("pages_count", 0.0))} ص", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (row.has("safety_percentage") && !row.isNull("safety_percentage")) Text("${n(row.optDouble("safety_percentage"))}%", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private data class ProfilePayload(
    val student: Student,
    val snapshots: List<PlanSnapshot>,
    val upcomingPlan: PlanRow?,
    val planUnavailable: Boolean,
    val phases: List<SmartPlanPhaseRow>,
    val phaseStates: List<SmartPlanPhaseStateRow>,
    val recitations: List<JSONObject>,
    val attendance: List<JSONObject>,
    val weekSessions: List<JSONObject>,
    val guardians: List<StudentGuardianRules.GuardianOption>,
    val monthlyComment: JSONObject?,
)


private fun isPlanScheduledOn(plan: PlanRow, date: LocalDate): Boolean {
    val start = runCatching { LocalDate.parse(plan.startDate) }.getOrNull() ?: return false
    val end = runCatching { LocalDate.parse(plan.endDate) }.getOrNull() ?: return false
    val pauses = plan.settings.pauseRanges.mapNotNull { (fromText, toText) ->
        val from = runCatching { LocalDate.parse(fromText) }.getOrNull() ?: return@mapNotNull null
        val to = runCatching { LocalDate.parse(toText) }.getOrNull() ?: return@mapNotNull null
        from to to
    }
    val intensiveFrom = plan.settings.intensiveWeekFrom?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val intensiveTo = plan.settings.intensiveWeekTo?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val intensiveRange = if (intensiveFrom != null && intensiveTo != null) intensiveFrom to intensiveTo else null
    return DailyOperationStateEngine.isScheduledDay(
        date = date,
        start = start,
        end = end,
        scheduleWeekdays = plan.scheduleWeekdays.toSet(),
        catchUpWeekday = plan.catchUpWeekday,
        pauseRanges = pauses,
        intensiveRange = intensiveRange,
        intensiveWeekdays = plan.settings.intensiveWeekdays.toSet(),
        intensiveEnabled = plan.type == "sard",
    )
}

private fun nullableInt(row: JSONObject, key: String): Int? = if (!row.has(key) || row.isNull(key)) null else row.optInt(key)
private fun assignmentRangeLabel(a: SmartPlanEngine.Assignment): String = when {
    a.startPage != null -> com.mohammedsamir.halaqati.quran.RecitationParityRules.pageRangeQuranLabel(
        minOf(a.startPage, a.endPage ?: a.startPage), maxOf(a.startPage, a.endPage ?: a.startPage),
    )
    else -> "المقرر الذكي"
}
private fun n(v: Double): String = if (kotlin.math.abs(v - v.toInt()) < 0.005) v.toInt().toString() else "%.1f".format(java.util.Locale.US, v)
private fun studentStatusLabel(value: String) = when(value) { "active" -> "نشط"; "inactive" -> "غير نشط"; "suspended" -> "موقوف"; "withdrawn" -> "منسحب"; else -> value }
private fun planActivityLabel(value: String) = when(value) { "hifz" -> "حفظ"; "sard" -> "سرد"; "review" -> "مراجعة"; "tathbit" -> "تثبيت"; else -> value }
private fun activityLabel(value: String) = when(value) { "new_hifz" -> "حفظ"; "tathbit" -> "تثبيت"; "sard" -> "سرد"; "review_near", "review_far" -> "مراجعة"; "test" -> "اختبار"; else -> value }
private fun dayLabel(date: LocalDate) = when(date.dayOfWeek.value) { 7 -> "الأحد"; 1 -> "الإثنين"; 2 -> "الثلاثاء"; 3 -> "الأربعاء"; 4 -> "الخميس"; 5 -> "الجمعة"; else -> "السبت" }

@Composable
private fun StudentProfileExamsCard(
    exams: List<JSONObject>,
    loading: Boolean,
    loadFailed: Boolean,
    settings: ExamRules.Settings,
    examinerNames: Map<String, String>,
) {
    var showAll by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val visibleExams = if (showAll) exams else exams.take(3)
    Surface(
        modifier = Modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(size = HalaqatiUiTokens.RadiusCard),
        color = cs.surface,
        border = BorderStroke(width = 1.dp, color = HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .nourHeroFill(primary = cs.primary)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiDesignColors.Hero, cs.primary),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconVector = Icons.Default.WorkspacePremium,
                    sizeDp = 32.dp,
                    iconSizeDp = 17.dp,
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
                        shape = RoundedCornerShape(percent = 50),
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
                    .background(color = HalaqatiDesignColors.AntiqueGold),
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
                            color = cs.primary,
                        )
                        Text(
                            text = "جاري تحميل الاختبارات…",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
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
                            tint = cs.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "تعذر تحميل الاختبارات حاليًا",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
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
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "لا توجد اختبارات مسجلة لهذا الطالب بعد",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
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
                                ExamRules.passed(score = score, s = settings)
                            }
                            val (badgeBg, badgeFg) = statusColors(if (passed) "success" else "danger")
                            val rawDate = exam.supStr("exam_date").ifBlank { exam.supStr("created_at") }
                            val examDate = if (rawDate.isNotBlank()) GazaTime.dayOnly(rawDate) else "—"
                            val attempt = exam.optInt("attempt", 1)
                            val dateLine = if (attempt > 1) "$examDate · المحاولة $attempt" else examDate
                            val examinerId = exam.supStr("examiner_id").ifBlank { exam.supStr("created_by") }
                            val examinerName = examinerNames[examinerId]?.takeIf { it.isNotBlank() } ?: "مختبِر الحلقة"

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(size = 12.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(width = 1.dp, color = cs.outlineVariant),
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
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = titleText,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Text(
                                                text = dateLine,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = "·",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                            )
                                            Icon(
                                                imageVector = Icons.Default.VerifiedUser,
                                                contentDescription = null,
                                                tint = HalaqatiDesignColors.Gold,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = examinerName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(percent = 50),
                                        color = badgeBg,
                                        contentColor = badgeFg,
                                        border = if (passed) BorderStroke(width = 1.dp, color = HalaqatiDesignColors.AntiqueGold) else null,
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
                                                text = if (hasScore) ExamRules.gradeAr(score = score, s = settings) else if (passed) "ناجح" else "لم يجتز",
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
                        if (exams.size > 3) {
                            TextButton(
                                onClick = { showAll = !showAll },
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Text(
                                    text = if (showAll) "عرض أحدث 3 اختبارات" else "عرض جميع الاختبارات (${exams.size})",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
