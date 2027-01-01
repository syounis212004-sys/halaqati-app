package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.mohammedsamir.halaqati.data.AccountSnapshotStore
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.documents.DocumentImageEncoder
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.plans.ProgramKindRules
import com.mohammedsamir.halaqati.plans.SmartPlanEligibility
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.HalaqatiAmbient
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.StudentAvatar
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.dashboard.RolePhrases
import com.mohammedsamir.halaqati.ui.navigation.AppDestination
import com.mohammedsamir.halaqati.ui.navigation.RoleNavigationPolicy
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class StudentQuickAction(
    val destination: AppDestination,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val gradient: List<Color>,
)

private sealed interface StudentHomeLoadState {
    data object Loading : StudentHomeLoadState
    data object Loaded : StudentHomeLoadState
    data object Unlinked : StudentHomeLoadState
    data class Error(val message: String) : StudentHomeLoadState
}

private data class StudentHomeSummary(
    val studentId: String? = null,
    val studentName: String? = null,
    val photoPath: String? = null,
    val halaqaName: String? = null,
    val halaqaType: String? = null,
    val programName: String? = null,
    val trackCode: String? = null,
    val rankNo: Int? = null,
    val totalStudents: Int? = null,
    val hifzPages: Double? = null,
    val reviewPages: Double? = null,
    val sardPages: Double? = null,
    val tathbitPages: Double? = null,
    val presentSessions: Int? = null,
    val totalSessions: Int? = null,
)

private fun studentTrackLabel(
    trackCode: String?,
    halaqaType: String?,
    programName: String?,
): String? {
    if (!halaqaType.isNullOrBlank() && !SmartPlanEligibility.isHalaqaType(halaqaType)) {
        return when {
            !programName.isNullOrBlank() -> programName
            ProgramKindRules.isTilawahTajweed(halaqaType) -> ProgramKindRules.TILAWAH_TAJWEED_LABEL
            else -> "برنامج قرآني"
        }
    }
    return when (trackCode) {
        "tathbit" -> "مسار التثبيت"
        "general_hifz" -> "مسار الحفظ العام"
        else -> null
    }
}

private fun formatPages(value: Double?, isLoaded: Boolean, isLoading: Boolean): String {
    if (value == null || value.isNaN()) {
        return when {
            isLoading -> "…"
            isLoaded -> "0 ص"
            else -> "—"
        }
    }
    val numText = if (value % 1.0 == 0.0) String.format(Locale.US, "%.0f", value)
    else String.format(Locale.US, "%.1f", value)
    return "$numText ص"
}

private fun JSONObject.nonBlankString(key: String): String? =
    optString(key).trim().takeIf { it.isNotBlank() && it != "null" }

private fun JSONObject.optNonNegativeDouble(key: String): Double? =
    if (has(key) && !isNull(key)) optDouble(key).takeIf { !it.isNaN() && it >= 0.0 } else null

private fun JSONObject.optNonNegativeInt(key: String): Int? =
    if (has(key) && !isNull(key)) optInt(key).takeIf { it >= 0 } else null

private fun parseStudentRank(board: JSONArray?, studentId: String): Pair<Int?, Int?> {
    if (board == null || board.length() == 0) return null to null
    val myRow = (0 until board.length())
        .mapNotNull { board.optJSONObject(it) }
        .firstOrNull { row ->
            row.optBoolean("is_my_child", row.optBoolean("is_current", false)) ||
                row.optString("student_id") == studentId
        } ?: return null to null
    val rank = myRow.optInt("rank_no", myRow.optInt("rank", 0)).takeIf { it > 0 }
    val total = myRow.optInt("total_students", 0).takeIf { it > 0 }
    return rank to total
}

private const val STUDENT_HOME_SNAPSHOT_KEY = "student_home_summary"

private fun StudentHomeSummary.toJson(): JSONObject = JSONObject().apply {
    studentId?.let { put("student_id", it) }
    studentName?.let { put("student_name", it) }
    photoPath?.let { put("photo_path", it) }
    halaqaName?.let { put("halaqa_name", it) }
    halaqaType?.let { put("halaqa_type", it) }
    programName?.let { put("program_name", it) }
    trackCode?.let { put("track_code", it) }
    rankNo?.let { put("rank_no", it) }
    totalStudents?.let { put("total_students", it) }
    hifzPages?.let { put("hifz_pages", it) }
    reviewPages?.let { put("review_pages", it) }
    sardPages?.let { put("sard_pages", it) }
    tathbitPages?.let { put("tathbit_pages", it) }
    presentSessions?.let { put("present_sessions", it) }
    totalSessions?.let { put("total_sessions", it) }
}

private fun studentHomeSummaryFromJson(raw: String): StudentHomeSummary? = runCatching {
    val obj = JSONObject(raw)
    StudentHomeSummary(
        studentId = obj.nonBlankString("student_id"),
        studentName = obj.nonBlankString("student_name"),
        photoPath = obj.nonBlankString("photo_path"),
        halaqaName = obj.nonBlankString("halaqa_name"),
        halaqaType = obj.nonBlankString("halaqa_type"),
        programName = obj.nonBlankString("program_name"),
        trackCode = obj.nonBlankString("track_code"),
        rankNo = obj.optInt("rank_no", 0).takeIf { it > 0 },
        totalStudents = obj.optInt("total_students", 0).takeIf { it > 0 },
        hifzPages = obj.optNonNegativeDouble("hifz_pages"),
        reviewPages = obj.optNonNegativeDouble("review_pages"),
        sardPages = obj.optNonNegativeDouble("sard_pages"),
        tathbitPages = obj.optNonNegativeDouble("tathbit_pages"),
        presentSessions = obj.optNonNegativeInt("present_sessions"),
        totalSessions = obj.optNonNegativeInt("total_sessions"),
    )
}.getOrNull()

@Composable
fun StudentHomeScreen(
    profile: Profile,
    pending: Int,
    onRefresh: () -> Unit,
    navigate: (String) -> Unit,
) {
    val greeting = remember { RolePhrases.greeting(LocalTime.now().hour) }
    val phrase = remember { RolePhrases.forRole("student", LocalDate.now().toEpochDay()) }
    val initialSnapshot = remember(profile.id) {
        AccountSnapshotStore.get<StudentHomeSummary>(profile.id, STUDENT_HOME_SNAPSHOT_KEY)
    }
    var refreshTick by remember { mutableIntStateOf(0) }
    var loadState by remember(profile.id) {
        mutableStateOf<StudentHomeLoadState>(
            if (initialSnapshot != null) StudentHomeLoadState.Loaded else StudentHomeLoadState.Loading,
        )
    }
    var summary by remember(profile.id) {
        mutableStateOf(
            initialSnapshot ?: StudentHomeSummary(
                studentName = profile.fullName.trim().ifBlank { null },
                photoPath = profile.avatarPath.takeIf { it.isNotBlank() && it != "null" },
            ),
        )
    }

    LaunchedEffect(profile.id, refreshTick) {
        val expectedOwner = profile.id
        if (AppGraph.repo.currentUserId() != expectedOwner) return@LaunchedEffect

        var hasSnapshot = AccountSnapshotStore.get<StudentHomeSummary>(expectedOwner, STUDENT_HOME_SNAPSHOT_KEY) != null
        if (!hasSnapshot) {
            val diskSnapshot = withContext(Dispatchers.IO) {
                AccountSnapshotStore.getJson(expectedOwner, STUDENT_HOME_SNAPSHOT_KEY)
                    ?.let(::studentHomeSummaryFromJson)
            }
            if (AppGraph.repo.currentUserId() != expectedOwner) return@LaunchedEffect
            if (diskSnapshot != null) {
                AccountSnapshotStore.put(expectedOwner, STUDENT_HOME_SNAPSHOT_KEY, diskSnapshot)
                summary = diskSnapshot
                loadState = StudentHomeLoadState.Loaded
                hasSnapshot = true
            }
        }

        if (hasSnapshot && refreshTick == 0 && !AccountSnapshotStore.isStale(expectedOwner, STUDENT_HOME_SNAPSHOT_KEY)) {
            if (summary.studentId.isNullOrBlank()) {
                val cachedStudentId = withContext(Dispatchers.IO) {
                    runCatchingCancellable {
                        AppGraph.repo.guardianChildren(forceRefresh = false, requireFresh = false)
                            .firstOrNull { it.status == "active" }?.id
                    }.getOrNull()
                }
                if (AppGraph.repo.currentUserId() == expectedOwner && !cachedStudentId.isNullOrBlank()) {
                    summary = summary.copy(studentId = cachedStudentId)
                }
            }
            loadState = StudentHomeLoadState.Loaded
            return@LaunchedEffect
        }

        if (!hasSnapshot) {
            loadState = StudentHomeLoadState.Loading
        }

        val online = withContext(Dispatchers.IO) {
            runCatchingCancellable { AppGraph.repo.online() }.getOrDefault(false)
        }
        val childrenResult = withContext(Dispatchers.IO) {
            runCatchingCancellable {
                AppGraph.repo.guardianChildren(
                    forceRefresh = online && refreshTick > 0,
                    requireFresh = false,
                )
            }
        }
        if (AppGraph.repo.currentUserId() != expectedOwner) return@LaunchedEffect

        val children = childrenResult.getOrNull()
        if (children == null) {
            if (!hasSnapshot || refreshTick > 0) {
                val errorMsg = if (!online) {
                    "لا يوجد اتصال بالإنترنت حاليًا. تعذّر تحميل بيانات الطالب."
                } else {
                    childrenResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                        ?: "تعذّر تحميل بيانات الطالب. حاول مرة أخرى."
                }
                loadState = StudentHomeLoadState.Error(errorMsg)
            }
            return@LaunchedEffect
        }

        val student = children.firstOrNull { it.status == "active" }
        if (student == null) {
            AccountSnapshotStore.clearOwner(expectedOwner)
            summary = StudentHomeSummary(
                studentName = profile.fullName.trim().ifBlank { null },
                photoPath = profile.avatarPath.takeIf { it.isNotBlank() && it != "null" },
            )
            loadState = StudentHomeLoadState.Unlinked
            return@LaunchedEffect
        }

        val initialTrack = student.track.takeIf { it.isNotBlank() }
        val initialPhoto = student.photoPath?.takeIf { it.isNotBlank() && it != "null" }
            ?: profile.avatarPath.takeIf { it.isNotBlank() && it != "null" }
        val initialName = student.fullName.trim().ifBlank { profile.fullName.trim().ifBlank { null } }

        // Only emit partial identity before RPCs when no cached snapshot is already on screen.
        if (!hasSnapshot) {
            summary = summary.copy(
                studentId = student.id,
                studentName = initialName,
                photoPath = initialPhoto,
                programName = student.programName?.takeIf { it.isNotBlank() && it != "null" },
                trackCode = initialTrack,
            )
        } else if (summary.studentId.isNullOrBlank()) {
            summary = summary.copy(studentId = student.id)
        }

        val compTrackKey = if (initialTrack == "tathbit") "tathbit" else "hifz"
        val now = LocalDate.now()
        val monthStart = YearMonth.now().atDay(1).toString()
        val today = now.toString()

        val (overviewResult, boardResult) = withContext(Dispatchers.IO) {
            coroutineScope {
                val overviewDeferred = async {
                    runCatchingCancellable { AppGraph.repo.guardianChildOverview(student.id) }
                }
                val competitionDeferred = async {
                    runCatchingCancellable {
                        AppGraph.repo.guardianCompetition(
                            studentId = student.id,
                            track = compTrackKey,
                            scope = "halaqa",
                            from = monthStart,
                            to = today,
                        )
                    }
                }
                overviewDeferred.await() to competitionDeferred.await()
            }
        }
        if (AppGraph.repo.currentUserId() != expectedOwner) return@LaunchedEffect

        val overview = overviewResult.getOrNull()
        val studentJson = overview?.optJSONObject("student")
        val monthJson = overview?.optJSONObject("month")
        val board = boardResult.getOrNull()
        val (rankNo, totalStudents) = parseStudentRank(board, student.id)

        val resolvedTrack = studentJson?.nonBlankString("track_code") ?: initialTrack
        val resolvedHalaqaType = studentJson?.nonBlankString("halaqa_type")
        val resolvedProgramName = studentJson?.nonBlankString("program_name")
            ?: student.programName?.takeIf { it.isNotBlank() && it != "null" }

        if (overview != null) {
            val freshSummary = StudentHomeSummary(
                studentId = student.id,
                studentName = studentJson?.nonBlankString("full_name") ?: initialName,
                photoPath = studentJson?.nonBlankString("photo_path") ?: initialPhoto,
                halaqaName = studentJson?.nonBlankString("halaqa_name") ?: summary.halaqaName,
                halaqaType = resolvedHalaqaType ?: summary.halaqaType,
                programName = resolvedProgramName,
                trackCode = resolvedTrack,
                rankNo = rankNo ?: summary.rankNo,
                totalStudents = totalStudents ?: summary.totalStudents,
                hifzPages = monthJson?.optNonNegativeDouble("hifz") ?: 0.0,
                reviewPages = monthJson?.optNonNegativeDouble("review") ?: 0.0,
                sardPages = monthJson?.optNonNegativeDouble("sard") ?: 0.0,
                tathbitPages = monthJson?.optNonNegativeDouble("tathbit") ?: 0.0,
                presentSessions = monthJson?.optNonNegativeInt("present") ?: 0,
                totalSessions = monthJson?.optNonNegativeInt("sessions") ?: 0,
            )
            summary = freshSummary
            AccountSnapshotStore.put(expectedOwner, STUDENT_HOME_SNAPSHOT_KEY, freshSummary)
            withContext(Dispatchers.IO) {
                if (AppGraph.repo.currentUserId() == expectedOwner) {
                    AccountSnapshotStore.putJson(
                        ownerId = expectedOwner,
                        key = STUDENT_HOME_SNAPSHOT_KEY,
                        json = freshSummary.toJson().toString(),
                    )
                }
            }
        } else if (!hasSnapshot && rankNo != null) {
            summary = summary.copy(rankNo = rankNo, totalStudents = totalStudents)
        }

        loadState = when {
            hasSnapshot && overview == null && refreshTick == 0 -> StudentHomeLoadState.Loaded
            overviewResult.isFailure && boardResult.isFailure -> {
                val msg = if (!online) {
                    "لا يوجد اتصال بالإنترنت حاليًا. تعذّر تحديث إحصائياتك."
                } else {
                    overviewResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                        ?: "تعذّر تحميل الإحصائيات حاليًا."
                }
                StudentHomeLoadState.Error(msg)
            }
            overviewResult.isFailure -> {
                val msg = if (!online) {
                    "تعذّر تحديث ملخص الحفظ والحضور بدون اتصال."
                } else {
                    overviewResult.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                        ?: "تعذّر تحميل ملخص الحفظ والحضور حاليًا."
                }
                StudentHomeLoadState.Error(msg)
            }
            overview == null -> {
                StudentHomeLoadState.Error(
                    if (!online) "لا توجد بيانات محفوظة لهذا الحساب بدون اتصال."
                    else "تعذّر قراءة ملخص الطالب حاليًا.",
                )
            }
            else -> StudentHomeLoadState.Loaded
        }
    }

    val displayName = summary.studentName ?: profile.fullName.trim().ifBlank { "طالب القرآن" }
    val trackLabel = studentTrackLabel(
        trackCode = summary.trackCode,
        halaqaType = summary.halaqaType,
        programName = summary.programName,
    )
    val isTathbit = summary.trackCode == "tathbit"
    val isLoaded = loadState is StudentHomeLoadState.Loaded
    val isLoading = loadState is StudentHomeLoadState.Loading
    val rankValue = when {
        summary.rankNo != null && summary.totalStudents != null -> "#${summary.rankNo}/${summary.totalStudents}"
        summary.rankNo != null -> "#${summary.rankNo}"
        isLoading -> "…"
        isLoaded -> "لا يوجد"
        else -> "—"
    }
    val totalSess = summary.totalSessions
    val presentSess = summary.presentSessions
    val attendanceValue = when {
        presentSess != null && totalSess != null && totalSess > 0 -> "$presentSess/$totalSess"
        presentSess != null && presentSess > 0 -> "$presentSess"
        presentSess != null && totalSess != null -> "0/$totalSess"
        isLoading -> "…"
        isLoaded -> "0/0"
        else -> "—"
    }

    val quickActions = remember {
        listOf(
            StudentQuickAction(
                destination = AppDestination.GuardianProfile,
                title = "ملفي والتقارير",
                subtitle = "الأداء والاختبارات",
                icon = Icons.Default.Person,
                gradient = listOf(Color(0xFF0F4C3A), Color(0xFF1A6B52)),
            ),
            StudentQuickAction(
                destination = AppDestination.Mushaf,
                title = "مصحف أخطائي",
                subtitle = "التلاوة والتصحيح",
                icon = Icons.Default.MenuBook,
                gradient = listOf(Color(0xFF134E4A), Color(0xFF0F766E)),
            ),
            StudentQuickAction(
                destination = AppDestination.GuardianCompetition,
                title = "المنافسة",
                subtitle = "ترتيبي في الحلقة",
                icon = Icons.Default.EmojiEvents,
                gradient = listOf(Color(0xFF86621F), Color(0xFFB58934)),
            ),
            StudentQuickAction(
                destination = AppDestination.Settings,
                title = "الإعدادات",
                subtitle = "الحساب والمظهر",
                icon = Icons.Default.Settings,
                gradient = listOf(Color(0xFF1E3A34), Color(0xFF335C52)),
            ),
        ).filter { RoleNavigationPolicy.canOpen(UserRole.STUDENT, it.destination) }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photoBusy by remember(profile.id) { mutableStateOf(false) }
    var photoFeedback by remember(profile.id) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showPhotoDialog by remember(profile.id) { mutableStateOf(false) }

    suspend fun applyStudentPhoto(targetStudentId: String, encoded: String?) {
        val ownerId = profile.id
        try {
            val online = withContext(Dispatchers.IO) {
                runCatchingCancellable { AppGraph.repo.online() }.getOrDefault(false)
            }
            if (!online) {
                photoFeedback = "لا يوجد اتصال بالإنترنت. اتصل بالشبكة لتحديث الصورة." to true
                return
            }
            val updated = withContext(Dispatchers.IO) {
                AppGraph.repo.updateStudentPhotoSelf(targetStudentId, encoded)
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
            val updatedSummary = summary.copy(photoPath = displayPath)
            summary = updatedSummary
            AccountSnapshotStore.put(ownerId, STUDENT_HOME_SNAPSHOT_KEY, updatedSummary)
            withContext(Dispatchers.IO) {
                if (AppGraph.repo.currentUserId() == ownerId) {
                    AccountSnapshotStore.putJson(
                        ownerId = ownerId,
                        key = STUDENT_HOME_SNAPSHOT_KEY,
                        json = updatedSummary.toJson().toString(),
                    )
                }
            }
            photoFeedback = (if (encoded == null) "تمت إزالة الصورة." else "تم تحديث الصورة بنجاح.") to false
            onRefresh()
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
        val targetStudentId = summary.studentId?.takeIf { it.isNotBlank() } ?: run {
            photoFeedback = "تعذّر تحديد ملف الطالب حاليًا، حدّث الصفحة." to true
            return@rememberLauncherForActivityResult
        }
        photoBusy = true
        photoFeedback = null
        scope.launch {
            try {
                val encoded = withContext(Dispatchers.IO) {
                    DocumentImageEncoder.uriJpeg(context, uri, squareCrop = true)
                }
                if (encoded == null) {
                    photoBusy = false
                    photoFeedback = "تعذّر قراءة الصورة. اختر صورة أخرى." to true
                } else {
                    applyStudentPhoto(targetStudentId, encoded)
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

    val canEditPhoto = !summary.studentId.isNullOrBlank()
    val onAvatarTap: () -> Unit = {
        if (!photoBusy && canEditPhoto) {
            if (!summary.photoPath.isNullOrBlank()) {
                showPhotoDialog = true
            } else {
                photoPicker.launch("image/*")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AppTopBar(
            title = "الرئيسية",
            kicker = "أهلًا بك، $displayName",
            pending = pending,
            onRefresh = {
                refreshTick++
                onRefresh()
            },
            headerStyle = HalaqatiHeaderStyle.Home,
            avatarName = displayName,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HalaqatiUiTokens.ScreenHorizontal, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Compact emerald + antique-gold student hero card.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(HalaqatiUiTokens.RadiusXl))
                    .nourHeroFill(MaterialTheme.colorScheme.primary),
            ) {
                HalaqatiAmbient(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = 64.dp)
                        .size(180.dp),
                    onBand = true,
                    strength = 0.16f,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .sizeIn(
                                    minWidth = HalaqatiUiTokens.TouchTarget,
                                    minHeight = HalaqatiUiTokens.TouchTarget,
                                )
                                .clip(RoundedCornerShape(18.dp))
                                .clickable(
                                    enabled = !photoBusy && canEditPhoto,
                                    role = Role.Button,
                                    onClickLabel = "تغيير الصورة",
                                    onClick = onAvatarTap,
                                )
                                .semantics {
                                    contentDescription = "تغيير صورة ${displayName}"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            StudentAvatar(
                                photoPath = summary.photoPath,
                                name = displayName,
                                size = 56.dp,
                            )
                            if (photoBusy) {
                                Surface(
                                    shape = CircleShape,
                                    color = HalaqatiDesignColors.Hero,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = HalaqatiDesignColors.GoldSoft,
                                        )
                                    }
                                }
                            } else if (canEditPhoto) {
                                Surface(
                                    shape = CircleShape,
                                    color = HalaqatiDesignColors.GoldCtaBg,
                                    border = BorderStroke(1.5.dp, HalaqatiDesignColors.Hero),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(22.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.PhotoCamera,
                                            contentDescription = null,
                                            tint = HalaqatiDesignColors.GoldCtaInk,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = greeting,
                                style = MaterialTheme.typography.labelMedium,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val metaLine = listOfNotNull(summary.halaqaName, trackLabel)
                                .joinToString(" · ")
                                .takeIf { it.isNotBlank() }
                            if (metaLine != null) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HalaqatiDesignColors.GoldSoft,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF144D3D),
                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        ) {
                            Text(
                                text = "طالب",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = phrase.text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                        )
                        Text(
                            text = phrase.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = HalaqatiDesignColors.GoldSoft,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            photoFeedback?.let { (message, isError) ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
                    color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { photoFeedback = null },
                            modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "إغلاق",
                                tint = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            // Live stats tiles (tabular numerals, single-line labels, emerald+gold medallions).
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StudentStatTile(
                        label = "الترتيب",
                        value = rankValue,
                        accent = HalaqatiDesignColors.AntiqueGold,
                        icon = Icons.Default.EmojiEvents,
                        iconGradient = listOf(Color(0xFF86621F), Color(0xFFB58934)),
                        modifier = Modifier.weight(1f),
                    )
                    StudentStatTile(
                        label = "الحضور",
                        value = attendanceValue,
                        accent = MaterialTheme.colorScheme.primary,
                        icon = Icons.Default.EventAvailable,
                        iconGradient = listOf(Color(0xFF0F4C3A), Color(0xFF1A6B52)),
                        modifier = Modifier.weight(1f),
                    )
                }

                if (isTathbit) {
                    StudentStatTile(
                        label = "التثبيت",
                        value = formatPages(summary.tathbitPages, isLoaded = isLoaded, isLoading = isLoading),
                        accent = MaterialTheme.colorScheme.primary,
                        icon = Icons.Default.Verified,
                        iconGradient = listOf(Color(0xFF0F4C3A), Color(0xFF1A6B52)),
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StudentStatTile(
                            label = "الحفظ",
                            value = formatPages(summary.hifzPages, isLoaded = isLoaded, isLoading = isLoading),
                            accent = MaterialTheme.colorScheme.primary,
                            icon = Icons.Default.MenuBook,
                            iconGradient = listOf(Color(0xFF0F4C3A), Color(0xFF1A6B52)),
                            modifier = Modifier.weight(1f),
                        )
                        StudentStatTile(
                            label = "المراجعة",
                            value = formatPages(summary.reviewPages, isLoaded = isLoaded, isLoading = isLoading),
                            accent = MaterialTheme.colorScheme.secondary,
                            icon = Icons.Default.Replay,
                            iconGradient = listOf(Color(0xFF134E4A), Color(0xFF0F766E)),
                            modifier = Modifier.weight(1f),
                        )
                        StudentStatTile(
                            label = "السرد",
                            value = formatPages(summary.sardPages, isLoaded = isLoaded, isLoading = isLoading),
                            accent = HalaqatiDesignColors.AntiqueGold,
                            icon = Icons.Default.AutoStories,
                            iconGradient = listOf(Color(0xFF86621F), Color(0xFFB58934)),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Text(
                text = "الوصول السريع",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )

            quickActions.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { action ->
                        StudentQuickActionCard(
                            action = action,
                            onClick = { navigate(action.destination.route) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            when (val state = loadState) {
                is StudentHomeLoadState.Error -> {
                    StudentStatusCard(
                        icon = Icons.Default.ErrorOutline,
                        title = "تعذّر تحديث البيانات",
                        message = state.message,
                        accent = MaterialTheme.colorScheme.error,
                        onRetry = {
                            refreshTick++
                            onRefresh()
                        },
                    )
                }
                StudentHomeLoadState.Unlinked -> {
                    StudentStatusCard(
                        icon = Icons.Default.LinkOff,
                        title = "الحساب غير مرتبط بملف طالب",
                        message = "لا يوجد ملف طالب نشط مرتبط بهذا الحساب بعد. تواصل مع إدارة الحلقة لإتمام الربط ثم أعد المحاولة.",
                        accent = HalaqatiDesignColors.AntiqueGold,
                        onRetry = {
                            refreshTick++
                            onRefresh()
                        },
                    )
                }
                StudentHomeLoadState.Loading -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "جارٍ تحميل بيانات حلقتك وإحصائياتك…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
                StudentHomeLoadState.Loaded -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "تتحدّث بيانات الحفظ والحضور تلقائيًا عند تسجيلها في حلقتك.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }

    if (showPhotoDialog) {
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
                    TextButton(
                        onClick = {
                            val targetStudentId = summary.studentId?.takeIf { it.isNotBlank() }
                            showPhotoDialog = false
                            if (targetStudentId != null && !photoBusy) {
                                photoBusy = true
                                photoFeedback = null
                                scope.launch { applyStudentPhoto(targetStudentId, null) }
                            }
                        },
                        enabled = !photoBusy && !summary.studentId.isNullOrBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("إزالة الصورة")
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
                    Spacer(Modifier.size(8.dp))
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
private fun StudentStatusCard(
    icon: ImageVector,
    title: String,
    message: String,
    accent: Color,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "إعادة المحاولة",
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

@Composable
private fun StudentStatTile(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    iconGradient: List<Color>,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = 76.dp),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = iconGradient,
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconVector = icon,
                    sizeDp = 24.dp,
                    iconSizeDp = 13.dp,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StudentQuickActionCard(
    action: StudentQuickAction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 112.dp),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusLarge),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            HalaqatiGradientIconMedallion(
                gradientColors = action.gradient,
                ringColor = HalaqatiDesignColors.AntiqueGold,
                iconVector = action.icon,
                sizeDp = 42.dp,
                iconSizeDp = 22.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = action.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
