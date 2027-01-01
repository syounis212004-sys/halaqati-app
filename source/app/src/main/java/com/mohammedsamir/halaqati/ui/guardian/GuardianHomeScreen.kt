package com.mohammedsamir.halaqati.ui.guardian

import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import com.mohammedsamir.halaqati.ui.components.halaqatiPressable
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import com.mohammedsamir.halaqati.ui.components.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkspacePremium
import com.mohammedsamir.halaqati.ui.components.latticeOverlay
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.documents.DocumentImageEncoder
import com.mohammedsamir.halaqati.exams.ExamRules
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.GazaTime
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.statusColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

/** RC17.1 guardian home: explicit Hifz/Sard plan sections, RTL-first hierarchy and cache-first refresh. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardianHomeScreen(
    navigate: (String) -> Unit,
    vm: GuardianHomeViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.start() }
    val overview = state.overview
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showStudentMushaf by remember(state.selectedId, state.selectedActivity) { mutableStateOf(false) }
    var photoOverrides by remember { mutableStateOf<Map<String, String?>>(emptyMap()) }
    var photoBusy by remember { mutableStateOf(false) }
    var photoFeedback by remember(state.selectedId) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showPhotoDialog by remember(state.selectedId) { mutableStateOf(false) }

    val selectedChildId = state.selectedId
    val displayedChildPhoto = if (selectedChildId != null && selectedChildId in photoOverrides) {
        photoOverrides[selectedChildId]
    } else {
        overview?.childPhoto
    }

    suspend fun applyChildPhoto(targetStudentId: String, encoded: String?) {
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
            photoOverrides = photoOverrides + (targetStudentId to displayPath)
            photoFeedback = (if (encoded == null) "تمت إزالة صورة الطالب." else "تم تحديث صورة الطالب بنجاح.") to false
            vm.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            photoFeedback = (e.message?.takeIf { it.isNotBlank() } ?: "تعذّر تحديث صورة الطالب. تأكد من الاتصال بالإنترنت وحاول مرة أخرى.") to true
        } finally {
            photoBusy = false
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val targetStudentId = state.selectedId?.takeIf { it.isNotBlank() } ?: return@rememberLauncherForActivityResult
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
                    applyChildPhoto(targetStudentId, encoded)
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

    val onChangeChildPhoto: (() -> Unit)? = selectedChildId?.takeIf { it.isNotBlank() }?.let {
        {
            if (!photoBusy) {
                if (!displayedChildPhoto.isNullOrBlank()) {
                    showPhotoDialog = true
                } else {
                    photoPicker.launch("image/*")
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "اطمئن على رحلته", kicker = "ولي الأمر · متابعة الأبناء", onRefresh = vm::refresh)
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { vm.refresh() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = HalaqatiUiTokens.ScreenHorizontal,
                    end = HalaqatiUiTokens.ScreenHorizontal,
                    top = 4.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                photoFeedback?.let { (message, isError) ->
                    item(key = "photo-feedback", contentType = "notice") {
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
                }
                if (overview == null) {
                    if (state.children.isEmpty()) item(key = "role-welcome", contentType = "welcome") {
                        com.mohammedsamir.halaqati.ui.components.RoleWelcomeCard(com.mohammedsamir.halaqati.model.UserRole.GUARDIAN)
                    }
                    if (state.children.isNotEmpty()) item(key = "select-child-activity", contentType = "switcher") {
                        GuardianHomeSelectors(state, vm::select, vm::selectActivity, MaterialTheme.colorScheme.onSurface)
                    }
                    if (state.children.isEmpty() && !state.loadingFirst && !state.refreshing && state.message == null) {
                        item(key = "children-link", contentType = "shortcut") {
                            OutlinedButton(onClick = { navigate("guardian_profile") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("انتقل إلى أبنائي")
                            }
                        }
                    }
                    state.message?.let { msg -> item(key = "msg", contentType = "notice") { StateNotice(msg, kind = "error") } }
                }
                when {
                    overview == null && (state.loadingFirst || state.refreshing) ->
                        item(key = "loading", contentType = "loading") { LoadingSkeleton(rows = 3) }
                    overview == null && state.children.isEmpty() && state.message == null ->
                        item(key = "empty", contentType = "empty") { EmptyState("لا توجد ملفات طلاب مرتبطة بهذا الحساب") }
                    overview != null -> {
                        item(key = "today", contentType = "today") {
                            TodayCard(
                                o = overview,
                                activityListed = state.activities.isNotEmpty(),
                                photoPathOverride = displayedChildPhoto,
                                photoBusy = photoBusy,
                                onChangePhoto = onChangeChildPhoto,
                            ) {
                                GuardianHomeSelectors(state, vm::select, vm::selectActivity, androidx.compose.ui.graphics.Color.White)
                            }
                        }
                        if (state.stale) item(key = "stale", contentType = "notice") {
                            StateNotice("تعرض آخر بيانات محفوظة${overview.updatedAt?.let { " · " + shortTime(it) } ?: ""}", kind = "warning")
                        }
                        state.message?.let { msg -> item(key = "msg", contentType = "notice") { StateNotice(msg, kind = "error") } }
                        item(key = "today-detail", contentType = "today-detail") { TodayDetailGrid(overview) }
                        if (state.selectedId != null && state.selectedActivity != null) item(key = "student-mushaf") {
                            OutlinedButton(onClick = { showStudentMushaf = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Icon(Icons.Default.MenuBook, null)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("مصحف الطالب", style = MaterialTheme.typography.titleSmall)
                                    Text("المس العلامة للتفاصيل واضغط مطوّلًا للتكبير", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        if (overview.tilawahSummary.isNotEmpty()) item(key = "tilawah-summary", contentType = "tilawah-summary") {
                            ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("متابعة التلاوة والتصحيحات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    overview.tilawahSummary.forEach { line ->
                                        Text("${line.date} · ${line.quality?.let { num(it) + "٪" } ?: "غير مقيّم"}", fontWeight = FontWeight.SemiBold)
                                        Text("جلي: ${line.major}" + (line.minor?.let { " · خفي: $it" } ?: "") + " · صُحح: ${line.corrected} · متابعة: ${line.followed}", style = MaterialTheme.typography.bodySmall)
                                        line.wardReviewed?.let { Text(if (it) "راجع الورد" else "لم يراجع الورد", style = MaterialTheme.typography.bodySmall) }
                                        line.homeworkDone?.let { Text(if (it) "الواجب النظري: تم الحل" else "الواجب النظري: لم يُحل", style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                        }
                        GuardianPraise.lines(overview).takeIf { it.isNotEmpty() }?.let { praise ->
                            item(key = "praise", contentType = "praise") {
                                com.mohammedsamir.halaqati.ui.components.InsightCardShell(
                                    kind = "success",
                                    icon = Icons.Default.EmojiEvents,
                                    title = praise.first(),
                                    summary = praise.drop(1).joinToString(" · ").ifBlank { "بارك الله فيه وزاده حرصًا" },
                                )
                            }
                        }
                        if (overview.planTitle != null) item(key = "plan", contentType = "plan") { PlanCard(overview) }
                        item(key = "metrics", contentType = "metrics") { MetricsStrip(overview) }
                        item(key = "weekly", contentType = "weekly") { WeeklySummaryCard(overview) }
                        if (overview.education.isNotEmpty()) {
                            item(key = "education-title", contentType = "title") {
                                Text("الأنشطة التربوية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            items(overview.education.take(8), key = { "education-" + it.sessionId }, contentType = { "education" }) { assessment ->
                                GuardianEducationCard(assessment)
                            }
                        }
                        if (overview.latest.isNotEmpty()) {
                            item(key = "latest-title", contentType = "title") {
                                Text("آخر التسميعات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            items(overview.latest.withIndex().toList(), key = { "${it.index}:${it.value.date}:${it.value.activityLabel}:${it.value.range}" }, contentType = { "recitation" }) { indexed ->
                                val line = indexed.value
                                RecitationRow(line)
                            }
                        }
                        state.selectedId?.let { sid ->
                            item(key = "child-exams", contentType = "exams") { GuardianRecentExamsCard(sid) }
                        }
                        state.selectedId?.takeUnless { overview.program }?.let { sid ->
                            item(key = "badges", contentType = "badges") { GuardianBadgesCard(sid) }
                        }
                        item(key = "seasons", contentType = "seasons") {
                            com.mohammedsamir.halaqati.ui.components.SeasonsCard(canManage = false)
                        }
                        item(key = "share-report", contentType = "share") {
                            val context = LocalContext.current
                            OutlinedButton(
                                onClick = {
                                    val today = java.time.LocalDate.now()
                                    val text = GuardianReportText.build(overview, today.monthValue, today.year)
                                    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                        .setType("text/plain")
                                        .putExtra(android.content.Intent.EXTRA_TEXT, text)
                                    runCatching { context.startActivity(android.content.Intent.createChooser(send, "مشاركة تقرير الشهر")) }
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("مشاركة تقرير الشهر")
                            }
                        }
                        item(key = "shortcuts", contentType = "shortcuts") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { navigate(state.selectedId?.let { "guardian_profile:$it" } ?: "guardian_profile") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("ملف الابن") }
                                OutlinedButton(onClick = { navigate(state.selectedId?.let { "guardian_achievements:$it" } ?: "guardian_achievements") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("الإنجاز") }
                                OutlinedButton(onClick = { navigate(state.selectedId?.let { "guardian_competition:$it" } ?: "guardian_competition") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("المنافسة") }
                            }
                        }
                    }
                }
                if (com.mohammedsamir.halaqati.data.ContestsFeature.enabled) item(key = "contests-card", contentType = "contests") {
                    com.mohammedsamir.halaqati.ui.screens.ContestsHomeCard(navigate)
                }
            }
        }
    }
    if (showStudentMushaf && overview != null) {
        val child = state.selectedId
        val activity = state.selectedActivity
        if (child != null && activity != null)
            com.mohammedsamir.halaqati.ui.screens.StudentMushafErrorsDialog(
                studentId = child,
                halaqaId = activity,
                studentName = overview.childName,
                onDismiss = { showStudentMushaf = false },
            )
    }
    if (showPhotoDialog && selectedChildId != null) {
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
                            showPhotoDialog = false
                            if (!photoBusy) {
                                photoBusy = true
                                photoFeedback = null
                                scope.launch { applyChildPhoto(selectedChildId, null) }
                            }
                        },
                        enabled = !photoBusy,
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
private fun GuardianHomeSelectors(
    state: GuardianHomeUiState,
    onChild: (String) -> Unit,
    onActivity: (String) -> Unit,
    ink: androidx.compose.ui.graphics.Color,
) {
    if (state.children.size > 1) {
        GuardianHomeSelector(
            label = "الابن",
            options = state.children.map { it.id to it.name },
            selected = state.selectedId,
            onSelect = onChild,
            ink = ink,
        )
    }
    if (state.activities.size == 1) {
        Text(state.activities.single().name, color = ink, style = MaterialTheme.typography.labelLarge)
    } else if (state.activities.size > 1) {
        GuardianHomeSelector(
            label = "النشاط",
            options = state.activities.map { it.id to it.name },
            selected = state.selectedActivity,
            onSelect = onActivity,
            ink = ink,
        )
    }
}

@Composable
internal fun GuardianHomeSelector(
    label: String,
    options: List<Pair<String, String>>,
    selected: String?,
    onSelect: (String) -> Unit,
    ink: androidx.compose.ui.graphics.Color,
) {
    var open by remember(options) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = ink)
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { open = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
                border = BorderStroke(1.dp, ink.copy(alpha = .45f)),
            ) {
                Text(
                    options.firstOrNull { it.first == selected }?.second ?: "اختر $label",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Icon(androidx.compose.material.icons.Icons.Default.KeyboardArrowDown, contentDescription = null, tint = ink)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (id, name) ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = { open = false; if (id != selected) onSelect(id) },
                        trailingIcon = if (id == selected) {{ Icon(Icons.Default.CheckCircle, contentDescription = "محدد") }} else null,
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun TodayCard(
    o: GuardianOverview,
    activityListed: Boolean = false,
    photoPathOverride: String? = o.childPhoto,
    photoBusy: Boolean = false,
    onChangePhoto: (() -> Unit)? = null,
    selectors: @Composable () -> Unit,
) {
    val attendance = when (o.todayAttendance) {
        "present" -> "حضر اليوم"
        "late" -> "حضر اليوم (متأخر)"
        "absent" -> "غائب اليوم"
        "excused" -> "غائب بعذر اليوم"
        null -> when {
            o.todaySessionExists == false -> "لا توجد جلسة اليوم"
            o.todaySessionStarted == false -> "الجلسة لم تبدأ بعد"
            else -> "لم يُسجَّل الحضور بعد"
        }
        else -> "الحضور: ${o.todayAttendance}"
    }
    val onP = androidx.compose.ui.graphics.Color.White   // the hero fill is always dark (NourHeroColors), so its text is white in both themes
    val phrase = com.mohammedsamir.halaqati.ui.dashboard.RolePhrases.guardianVerse
    val greeting = remember { com.mohammedsamir.halaqati.ui.dashboard.RolePhrases.greeting(java.time.LocalTime.now().hour) }
    Card(
        Modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusHero),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = onP),
    ) {
        Box(Modifier.nourHeroFill(androidx.compose.material3.MaterialTheme.colorScheme.primary)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = HalaqatiUiTokens.TouchTarget, minHeight = HalaqatiUiTokens.TouchTarget)
                            .clip(CircleShape)
                            .let { mod ->
                                if (onChangePhoto != null) {
                                    mod.clickable(
                                        enabled = !photoBusy,
                                        role = Role.Button,
                                        onClickLabel = "تغيير الصورة",
                                        onClick = onChangePhoto,
                                    ).semantics {
                                        contentDescription = "تغيير صورة ${o.childName}"
                                    }
                                } else {
                                    mod
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.studentMedallion().padding(4.dp)) {
                            com.mohammedsamir.halaqati.ui.components.StudentAvatar(photoPathOverride, o.childName, 54.dp)
                        }
                        if (photoBusy) {
                            Surface(
                                shape = CircleShape,
                                color = HalaqatiDesignColors.Hero,
                                modifier = Modifier.size(30.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = HalaqatiDesignColors.GoldSoft,
                                    )
                                }
                            }
                        } else if (onChangePhoto != null) {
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
                    Column(Modifier.weight(1f)) {
                        Text("$greeting · ${o.trackLabel}".trimEnd(' ', '·'), style = MaterialTheme.typography.labelLarge)
                        Text(o.childName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        if (!activityListed && o.subtitle.isNotBlank()) Text(o.subtitle, style = MaterialTheme.typography.labelMedium)
                    }
                }
                selectors()
                Text(phrase.text, style = MaterialTheme.typography.bodyMedium, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                val activity = if (o.program) "التلاوة" else if (o.tathbit) "التثبيت" else "التسميع"
                // RC104: today's two states sit side by side under the child (they used to wrap into two tall rows beside the photo).
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(50), color = onP.copy(alpha = .2f)) {
                        Text(attendance, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Surface(Modifier.weight(1f), shape = RoundedCornerShape(50), color = onP.copy(alpha = if (o.todayRecited) .32f else .14f)) {
                        Text(
                            if (o.todayRecited) "أتمّ $activity" else "لم يُسجَّل $activity",
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Today's ward in a clear inset panel
                if (!o.program) Surface(shape = RoundedCornerShape(16.dp), color = onP.copy(alpha = .14f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        var expanded by remember(o) { mutableStateOf(false) }
                        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                        val reduced = LocalReducedMotion.current
                        Text("مقرر اليوم · ${o.todayWard ?: "لا يوجد مقرر اليوم"}",
                            Modifier.fillMaxWidth().calmContentSize()
                                .semantics { stateDescription = if (expanded) "مفتوح" else "مطوي" }
                                .halaqatiPressable(enabled = o.todayWard != null) {
                                    expanded = !expanded
                                    if (!reduced) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                }
                                .heightIn(min = 48.dp).padding(vertical = 10.dp),
                            maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (o.todayRecited) {
                            o.todayRange?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = onP.copy(alpha = .92f)) }
                            Text("${if (o.tathbit) "تثبيت" else "تسميع"} اليوم: ${num(o.todayPages)} صفحة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/** RC52: "اطمئن على رحلته" at a glance: today's ward, recited?, attendance, mistakes and quality of the same day. */
@Composable
internal fun TodayDetailGrid(o: GuardianOverview) {
    val last = o.lastActual
    Card(
        Modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("حالة آخر جلسة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(o.lastSession ?: if (o.historyAvailable) "لا توجد جلسة مكتملة" else "حالة الجلسة غير متاحة")
            HorizontalDivider()
            Text("آخر تسميع فعلي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (last == null) {
                Text(if (o.historyAvailable) "لم يُسجّل تسميع بعد" else "لا تتوفر بيانات التسميع")
                return@Column
            }
            Text("${last.activityLabel} · ${last.date}", color = MaterialTheme.colorScheme.primary)
            Text(listOfNotNull(last.range, last.pageRange, "${num(last.pages)} صفحة").joinToString(" · "))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailTile("الأخطاء", last.mistakes?.let(::num) ?: "—", if ((last.mistakes ?: 0.0) > 3) "warn" else "ok", Modifier.weight(1f))
                DetailTile("التلقين", last.prompts?.let(::num) ?: "—", "ok", Modifier.weight(1f))
                DetailTile("الجودة", last.quality?.let { "${num(it)}٪" } ?: "—", "ok", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DetailTile(label: String, value: String, tone: String, modifier: Modifier) {
    val color = when (tone) {
        "ok" -> MaterialTheme.colorScheme.primary
        "bad" -> MaterialTheme.colorScheme.error
        "warn" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val emphasis = remember { androidx.compose.animation.core.Animatable(1f) }
            val reduced = LocalReducedMotion.current
            LaunchedEffect(value, reduced) {
                emphasis.snapTo(if (reduced) 1f else .94f)
                if (!reduced) emphasis.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .78f))
            }
            Text(value, Modifier.graphicsLayer { scaleX = emphasis.value; scaleY = emphasis.value },
                fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun PlanCard(o: GuardianOverview) {
    Card(
        Modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(o.planTitle.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (o.planActivities.size > 1) "الحفظ والسرد محسوبان كلٌّ على حدة" else "التقدم بحسب هدف هذا الشهر",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (o.planComplete) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (o.planActivities.isEmpty()) {
                Text("لا توجد تفاصيل تقدم متاحة للخطة", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                o.planActivities.forEach { activity -> PlanActivityRow(activity) }
            }
        }
    }
}

@Composable
private fun PlanActivityRow(activity: GuardianPlanActivity) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .62f),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(activity.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    if (activity.hasTarget) "${num(activity.done)} / ${num(activity.target)} ص" else "${num(activity.done)} ص",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (activity.hasTarget) {
                LinearProgressIndicator(
                    drawStopIndicator = {}, progress = { (activity.percent / 100.0).toFloat() },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${num(activity.percent)}٪", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    when {
                        activity.surplus > 0.0001 -> {
                            Icon(Icons.Default.TrendingUp, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text("+${num(activity.surplus)} ص فوق الهدف", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        activity.complete -> Text("مكتمل", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        else -> Text("المتبقي ${num(activity.remaining)} ص", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Text("إنجاز مسجل · لم يحدد للخطة هدف سرد مستقل على هذا الخادم", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MetricsStrip(o: GuardianOverview) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!o.program) Metric(o.monthMainLabel, "${num(o.monthMain)} ص", Modifier.weight(1f))
        Metric("الحضور", "${o.monthPresent}/${o.monthSessions}", Modifier.weight(1f))
        Metric("الجودة", o.quality?.let { "${num(it)}٪" } ?: "—", Modifier.weight(1f))
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(HalaqatiUiTokens.RadiusMetric), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun RecitationRow(line: GuardianRecitationLine) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${line.activityLabel} · ${line.date}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                Text("${num(line.pages)} ص${line.quality?.let { " · ${num(it)}٪" } ?: ""}", style = MaterialTheme.typography.labelMedium)
            }
            Text(line.range, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun num(v: Double): String {
    val r = kotlin.math.round(v * 100) / 100
    return if (kotlin.math.abs(r - r.toLong()) < 1e-6) r.toLong().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
}

private fun shortTime(iso: String): String = com.mohammedsamir.halaqati.ui.components.GazaTime.shortDateTime(iso).takeIf { iso.isNotBlank() }.orEmpty()


@Composable
private fun GuardianEducationCard(a: GuardianEducationAssessment) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.School, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(a.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(listOf(a.date,a.halaqaName).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall)
                }
                a.scores["general"]?.let { Text("$it/5", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
            }
            com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules.detailed.forEach { (key,label) ->
                a.scores[key]?.let { score ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, style = MaterialTheme.typography.bodySmall)
                        Text("$score/5 · ${com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules.label(score)}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

internal fun Modifier.studentMedallion(): Modifier = shadow(6.dp, CircleShape)
    .background(Brush.radialGradient(
        listOf(Color(0xFFFFF1B8), Color(0xFFE9C170), Color(0xFF986632)),
        center = androidx.compose.ui.geometry.Offset.Zero, radius = 160f
    ), CircleShape)

private data class GuardianExamItem(
    val id: String,
    val label: String,
    val modeLabel: String,
    val score: Double,
    val passed: Boolean,
    val date: String,
    val examinerName: String,
)

private val safeUuidIdRegex = Regex("""^[A-Za-z0-9-]+$""")

/** Non-blocking recent exams card for the selected linked child; stays hidden offline when uncached or empty. */
@Composable
private fun GuardianRecentExamsCard(studentId: String) {
    var items by remember(studentId) { mutableStateOf<List<GuardianExamItem>>(emptyList()) }
    var settings by remember(studentId) { mutableStateOf(ExamRules.Settings()) }
    var showAll by remember(studentId) { mutableStateOf(false) }

    LaunchedEffect(studentId) {
        if (!safeUuidIdRegex.matches(studentId)) return@LaunchedEffect
        val loaded = runCatchingCancellable {
            withContext(Dispatchers.IO) {
                val repo = AppGraph.repo
                val preferCache = !repo.online()
                val arr = repo.table(
                    table = "student_exams",
                    query = "select=*&student_id=eq.$studentId&order=exam_date.desc,created_at.desc&limit=10",
                    preferCache = preferCache,
                )
                val rows = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                if (rows.isEmpty()) return@withContext emptyList<GuardianExamItem>() to ExamRules.Settings()
                val parsedSettings = runCatchingCancellable {
                    val sArr = repo.table("exam_settings", "select=*&limit=1", preferCache = preferCache)
                    ExamRules.settingsFrom(sArr.optJSONObject(0))
                }.getOrDefault(ExamRules.Settings())
                val examinerIds = rows.mapNotNull { row ->
                    val raw = row.optString("examiner_id").ifBlank { row.optString("created_by") }
                    raw.takeIf { it.isNotBlank() && it != "null" && safeUuidIdRegex.matches(it) }
                }.distinct().take(20)
                val examinerNames = if (examinerIds.isNotEmpty()) {
                    runCatchingCancellable {
                        val pArr = repo.table(
                            table = "profiles",
                            query = "select=id,full_name&id=in.(${examinerIds.joinToString(",")})&limit=${examinerIds.size}",
                            preferCache = preferCache,
                        )
                        buildMap {
                            for (i in 0 until pArr.length()) {
                                val o = pArr.optJSONObject(i) ?: continue
                                val id = o.optString("id")
                                val name = o.optString("full_name").trim()
                                if (id.isNotBlank() && name.isNotBlank() && name != "null") put(id, name)
                            }
                        }
                    }.getOrDefault(emptyMap())
                } else emptyMap()
                val mapped = rows.map { row ->
                    val examinerId = row.optString("examiner_id").ifBlank { row.optString("created_by") }
                    val score = if (row.has("score") && !row.isNull("score")) row.optDouble("score", 0.0) else 0.0
                    GuardianExamItem(
                        id = row.optString("id").ifBlank { "${row.optString("exam_date")}:${row.optString("label")}" },
                        label = row.optString("label").takeIf { it.isNotBlank() && it != "null" } ?: "اختبار",
                        modeLabel = ExamRules.modeAr(row.optString("mode")),
                        score = score,
                        passed = row.optBoolean("passed", ExamRules.passed(score, parsedSettings)),
                        date = GazaTime.dayOnly(row.optString("exam_date")),
                        examinerName = examinerNames[examinerId].orEmpty().ifBlank { "مختبِر الحلقة" },
                    )
                }
                mapped to parsedSettings
            }
        }.getOrNull() ?: return@LaunchedEffect
        items = loaded.first
        settings = loaded.second
    }

    if (items.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val visible = if (showAll) items else items.take(3)
    Card(
        modifier = Modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiDesignColors.Hero, cs.primary),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconVector = Icons.Default.WorkspacePremium,
                    sizeDp = 34.dp,
                    iconSizeDp = 18.dp,
                )
                Text(
                    text = "الاختبارات",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = cs.surfaceContainerLow,
                    contentColor = cs.primary,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                ) {
                    Text(
                        text = items.size.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
            visible.forEach { exam ->
                val badge = statusColors(if (exam.passed) "success" else "danger")
                val scoreText = if (exam.score == kotlin.math.floor(exam.score)) exam.score.toLong().toString()
                    else String.format(Locale.US, "%.1f", exam.score)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = listOf(exam.label, exam.modeLabel).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = exam.date,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant,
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
                                    text = exam.examinerName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badge.first,
                            contentColor = badge.second,
                            border = if (exam.passed) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = scoreText,
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    text = ExamRules.gradeAr(exam.score, settings),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (items.size > 3) {
                TextButton(
                    onClick = { showAll = !showAll },
                    modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (showAll) "عرض أقل" else "عرض جميع الاختبارات (${items.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
