@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import com.mohammedsamir.halaqati.ui.components.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.OfflineQueue
import com.mohammedsamir.halaqati.exams.ExamRules
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.QuranMetadata
import com.mohammedsamir.halaqati.ui.components.*
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import com.mohammedsamir.halaqati.ui.theme.statusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/* ============================== data ============================== */

private data class ExamStudent(val id: String, val name: String, val halaqaId: String?, val halaqaName: String)

/** Lays exams written offline (not uploaded yet) over the last server copy, marking them `_pending`. */
private object ExamOverlay {
    private val idInPath = Regex("(?:^|[?&])id=eq\\.([^&]+)")
    fun apply(server: List<JSONObject>, queue: List<OfflineQueue.SnapshotItem>): List<JSONObject> {
        val rows = LinkedHashMap<String, JSONObject>()
        server.forEach { rows[it.optString("id")] = JSONObject(it.toString()) }
        val pending = HashSet<String>()
        queue.filter { it.path.startsWith("/rest/v1/student_exams") }.sortedBy { it.created }.forEach { q ->
            val pathId = idInPath.find(q.path)?.groupValues?.getOrNull(1)
            when (q.method) {
                "POST" -> {
                    val body = runCatching { JSONObject(q.body ?: "") }.getOrNull()
                    val id = body?.optString("id").orEmpty()
                    if (body != null && id.isNotBlank()) { rows[id] = JSONObject(body.toString()); pending.add(id) }
                }
                "DELETE" -> if (pathId != null) { rows.remove(pathId); pending.remove(pathId) }
            }
        }
        pending.forEach { rows[it]?.put("_pending", true) }
        return rows.values.sortedWith(compareByDescending<JSONObject> { it.optString("exam_date") }.thenByDescending { it.optString("created_at") })
    }
}

private fun JSONObject.examNum(key: String): Double = if (!has(key) || isNull(key)) 0.0 else optDouble(key, 0.0)
private fun fmtScore(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)

/* ============================== screen ============================== */

object ExamCertHandoff {
    data class Item(val studentId: String, val fromJuz: Int?, val toJuz: Int?)
    @Volatile var item: Item? = null
    fun take(): Item? = item.also { item = null }
}

@Composable
fun SubscriptionBanner(visible: Boolean, online: Boolean) {
    var sub by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(online, visible) {
        if (visible && online) sub = withContext(Dispatchers.IO) { runCatching { AppGraph.repo.mySubscription() }.getOrNull() }
    }
    val s = sub ?: return
    val days = if (s.isNull("days_left")) null else s.optInt("days_left")
    val writable = s.optBoolean("writable", true)
    val text = when {
        !writable -> "انتهى اشتراك الجمعية وفترة السماح: التطبيق للقراءة فقط. تواصل مع الإدارة لتجديد الاشتراك."
        days != null && days < 0 -> "انتهى اشتراك الجمعية وأنت ضمن فترة السماح (${s.optInt("grace_days", 30) + days} يومًا متبقية). جدّد الاشتراك لتجنب القراءة فقط."
        days != null && days <= 15 -> "ينتهي اشتراك الجمعية بعد $days يومًا."
        else -> return
    }
    Surface(color = if (writable && (days ?: 0) >= 0) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            color = if (writable && (days ?: 0) >= 0) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onError)
    }
}

@Composable
fun ExamsScreen(profile: Profile, pending: Int, onRefresh: () -> Unit, navigate: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val canExam = profile.role == UserRole.ADMIN || profile.role == UserRole.SUPERVISOR || profile.role == UserRole.TEACHER
    val isAdmin = profile.role == UserRole.ADMIN
    var exams by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var settings by remember { mutableStateOf(ExamRules.Settings()) }
    var students by remember { mutableStateOf<List<ExamStudent>>(emptyList()) }
    var examinerNames by remember(profile.id) { mutableStateOf(mapOf(profile.id to profile.fullName)) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var showNew by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showExaminers by remember { mutableStateOf(false) }

    data class ExamLoadBundle(
        val settings: JSONObject?,
        val exams: List<JSONObject>,
        val students: List<ExamStudent>,
        val examinerNames: Map<String, String>,
    )

    suspend fun reload() {
        try {
            val r = withContext(Dispatchers.IO) {
                val repo = AppGraph.repo
                val st = repo.table("exam_settings", "select=*&limit=1").sRows().firstOrNull()
                val ex = ExamOverlay.apply(
                    repo.table("student_exams", "select=*&order=exam_date.desc,created_at.desc&limit=400", forceRefresh = repo.online()).sRows(),
                    repo.queueSnapshot(500),
                )
                val stu = repo.examStudents().map { ExamStudent(it.optString("id"), it.optString("full_name"), it.supStr("halaqa_id").ifBlank { null }, it.supStr("halaqa_name")) }
                val profRows = com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                    repo.table("profiles", "select=id,full_name&limit=300", preferCache = !repo.online()).sRows()
                }.getOrElse {
                    com.mohammedsamir.halaqati.ui.runCatchingCancellable { staffProfiles(forceRefresh = false) }.getOrDefault(emptyList())
                }
                val names = buildMap {
                    if (profile.fullName.isNotBlank()) put(profile.id, profile.fullName)
                    profRows.forEach { row ->
                        val id = row.supStr("id")
                        val fullName = row.supStr("full_name").trim()
                        if (id.isNotBlank() && fullName.isNotBlank()) put(id, fullName)
                    }
                }
                ExamLoadBundle(settings = st, exams = ex, students = stu, examinerNames = names)
            }
            settings = ExamRules.settingsFrom(r.settings)
            exams = r.exams
            students = r.students
            examinerNames = r.examinerNames
            message = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val m = e.message.orEmpty()
            message = if (m.contains("student_exams") || m.contains("exam_settings") || m.contains("42P01") || m.contains("404")) "لم يُطبَّق تحديث قاعدة البيانات الخاص بالاختبارات (RC65) بعد." else (m.ifBlank { "تعذر تحميل الاختبارات" })
        }
        loading = false
    }
    val syncEpoch by AppGraph.connectivity.syncEpoch.collectAsState()
    LaunchedEffect(syncEpoch) { reload() }

    val studentById = remember(students) { students.associateBy { it.id } }
    val nameOf = remember(students) { students.associate { it.id to it.name } }
    fun examinerNameOf(e: JSONObject): String {
        val id = e.supStr("examiner_id").ifBlank { e.supStr("created_by") }
        return examinerNames[id].orEmpty().ifBlank { if (id.isNotBlank()) "مختبِر الحلقة" else "" }
    }
    val shown = exams.filter { e ->
        (filter == "all" || (filter == "passed") == e.optBoolean("passed")) &&
            (query.isBlank() || (nameOf[e.optString("student_id")].orEmpty() + " " + e.optString("label")).contains(query.trim()))
    }
    val monthPrefix = LocalDate.now().toString().take(7)
    val monthExams = exams.filter { it.optString("exam_date").startsWith(monthPrefix) }
    val monthPassed = monthExams.count { it.optBoolean("passed") }

    Column(Modifier.fillMaxSize()) {
        AppTopBar("الاختبارات", onRefresh = { scope.launch { reload() }; onRefresh() }, pending = pending)
        message?.let { StateNotice(it, kind = "error", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactSearchField(value = query, onValueChange = { query = it }, placeholder = "بحث باسم الطالب أو الجزء", modifier = Modifier.weight(1f))
            if (isAdmin) {
                IconButton(onClick = { showSettings = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Tune, contentDescription = "إعدادات الاختبار") }
                IconButton(onClick = { showExaminers = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.SupervisorAccount, contentDescription = "المختبِرون المستقلون") }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ProFilterChip(filter == "all", { filter = "all" }, "الكل (${exams.size})", showCheckIcon = false)
            ProFilterChip(filter == "passed", { filter = "passed" }, "ناجح (${exams.count { it.optBoolean("passed") }})", showCheckIcon = false)
            ProFilterChip(filter == "failed", { filter = "failed" }, "لم يجتز (${exams.count { !it.optBoolean("passed") }})", showCheckIcon = false)
        }
        if (loading && exams.isEmpty()) LoadingSkeleton(rows = 3, modifier = Modifier.padding(16.dp))
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // RC98: scrolls with the list (was fixed above it).
            item(key = "exams-strip", contentType = "strip") {
                NourStatStrip(
                    listOf(
                        Triple(monthExams.size.toString(), "اختبارات هذا الشهر", false),
                        Triple(monthPassed.toString(), "ناجحون", false),
                        Triple((monthExams.size - monthPassed).toString(), "لم يجتازوا", monthExams.size - monthPassed > 0),
                    ),
                )
            }
            if (!loading && shown.isEmpty() && message == null) {
                item(key = "exams-empty") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = cardHairline(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.hq_tile_check),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                text = if (exams.isEmpty()) "لا توجد اختبارات بعد" else "لا توجد نتائج مطابقة",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (exams.isEmpty() && canExam) {
                                Text(
                                    text = "ابدأ بتوثيق أول اختبار للطالب لعرض التقدير وإصدار الشهادات.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            items(shown, key = { it.optString("id") }) { e ->
                val studentId = e.optString("student_id")
                ExamCard(
                    e = e,
                    student = nameOf[studentId] ?: "طالب",
                    s = settings,
                    halaqaName = studentById[studentId]?.halaqaName.orEmpty(),
                    examinerName = examinerNameOf(e),
                    onClick = { detail = e },
                )
            }
        }
        if (canExam) {
            Button(
                onClick = { showNew = true },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 52.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("اختبار جديد", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showNew) {
        NewExamSheet(profile, students, exams, settings, onDismiss = { showNew = false }, onSaved = { showNew = false; scope.launch { reload() }; onRefresh() })
    }
    detail?.let { e ->
        val studentId = e.optString("student_id")
        ExamDetailSheet(
            e = e,
            student = nameOf[studentId] ?: "طالب",
            s = settings,
            halaqaName = studentById[studentId]?.halaqaName.orEmpty(),
            examinerName = examinerNameOf(e),
            canCertify = profile.role == UserRole.ADMIN || profile.role == UserRole.TEACHER,
            onCertify = {
                ExamCertHandoff.item = ExamCertHandoff.Item(
                    studentId,
                    if (e.isNull("from_juz")) null else e.optInt("from_juz"),
                    if (e.isNull("to_juz")) null else e.optInt("to_juz"),
                )
                detail = null
                navigate("certificates")
            },
            canDelete = isAdmin || e.optString("examiner_id") == profile.id,
            onDismiss = { detail = null },
            onDeleted = { detail = null; scope.launch { reload() }; onRefresh() },
        )
    }
    if (showSettings) ExamSettingsSheet(settings, onDismiss = { showSettings = false }, onSaved = { showSettings = false; scope.launch { reload() } })
    if (showExaminers) ExaminersSheet(onDismiss = { showExaminers = false })
}

@Composable
private fun ExamTile(label: String, value: String, tint: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.5.dp, tint)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            Column {
                Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily, fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ExamMetaBadge(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    goldAccent: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    val container = if (goldAccent) cs.tertiaryContainer else cs.surfaceContainerLow
    val content = if (goldAccent) cs.onTertiaryContainer else cs.primary
    val border = if (goldAccent) HalaqatiDesignColors.AntiqueGold else cs.outlineVariant
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ExamCard(
    e: JSONObject,
    student: String,
    s: ExamRules.Settings,
    halaqaName: String = "",
    examinerName: String = "",
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val passed = e.optBoolean("passed")
    val score = e.examNum("score")
    val accent = if (passed) cs.primary else cs.error
    val badgeColors = statusColors(if (passed) "success" else "danger")
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        color = cs.surface,
        border = cardHairline(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RubStar(
                (score / 100.0).toFloat(),
                starSize = 56.dp,
                fill = accent,
                track = cs.surfaceContainerLow,
                outline = accent,
                description = "الدرجة ${fmtScore(score)}",
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    student,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    e.optString("label") + " · " + ExamRules.modeAr(e.optString("mode")),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (halaqaName.isNotBlank() || examinerName.isNotBlank()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (halaqaName.isNotBlank()) {
                            ExamMetaBadge(label = halaqaName, icon = Icons.Default.Groups, goldAccent = false)
                        }
                        if (examinerName.isNotBlank()) {
                            ExamMetaBadge(label = examinerName, icon = Icons.Default.VerifiedUser, goldAccent = true)
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        GazaTime.dayOnly(e.optString("exam_date")) + (if (e.optInt("attempt", 1) > 1) " · المحاولة ${e.optInt("attempt")}" else ""),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = cs.onSurfaceVariant,
                    )
                    if (e.optBoolean("_pending")) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = cs.tertiaryContainer,
                            contentColor = cs.onTertiaryContainer,
                        ) {
                            Text(
                                "بانتظار الرفع",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = badgeColors.first,
                contentColor = badgeColors.second,
                border = if (passed) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        fmtScore(score),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        ExamRules.gradeAr(score, s),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/* ============================== new exam ============================== */

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit, min: Int, max: Int, modifier: Modifier = Modifier, horizontal: Boolean = false) {
    val controls: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalIconButton(onClick = { if (value > min) onChange(value - 1) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Remove, contentDescription = "إنقاص $label") }
            Text(
                value.toString(),
                Modifier.widthIn(min = 40.dp),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.ExtraBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            FilledTonalIconButton(onClick = { if (value < max) onChange(value + 1) }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Add, contentDescription = "زيادة $label") }
        }
    }
    if (horizontal) {
        Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface)
            controls()
        }
    } else {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            controls()
        }
    }
}

private data class ExamMushafRange(
    val startPage: Int,
    val endPage: Int?,
    val rangeStartPage: Int?,
    val inRange: (surah: Int, ayah: Int, page: Int) -> Boolean,
    val pageCount: Double,
)

private fun resolveExamMushafRange(kind: String, fromJuz: Int, toJuz: Int, custom: String): ExamMushafRange {
    if (kind == "juz" || kind == "juz_range") {
        val lo = minOf(fromJuz, if (kind == "juz") fromJuz else toJuz).coerceIn(1, QuranMetadata.JUZ_COUNT)
        val hi = maxOf(fromJuz, if (kind == "juz") fromJuz else toJuz).coerceIn(1, QuranMetadata.JUZ_COUNT)
        val startLoc = QuranMetadata.juzStart(lo)
        val endLoc = QuranMetadata.juzEnd(hi)
        val startGlobal = QuranMetadata.globalAyah(startLoc.surah, startLoc.ayah)
        val endGlobal = QuranMetadata.globalAyah(endLoc.surah, endLoc.ayah)
        val startPage = QuranMetadata.pageFor(startLoc.surah, startLoc.ayah)
        val endPage = QuranMetadata.pageFor(endLoc.surah, endLoc.ayah)
        return ExamMushafRange(
            startPage = startPage,
            endPage = endPage,
            rangeStartPage = startPage,
            inRange = { surah, ayah, _ ->
                surah in 1..QuranMetadata.SURAH_COUNT &&
                    ayah in 1..QuranMetadata.maxAyah(surah) &&
                    QuranMetadata.globalAyah(surah, ayah) in startGlobal..endGlobal
            },
            pageCount = (endPage - startPage + 1).coerceAtLeast(1).toDouble(),
        )
    }
    val normalized = custom.trim().removePrefix("سورة").trim()
    val matchedSurah = if (normalized.isNotBlank()) {
        (1..QuranMetadata.SURAH_COUNT).firstOrNull { QuranMetadata.surahName(it) == normalized }
    } else null
    if (matchedSurah != null) {
        val startPage = QuranMetadata.pageFor(matchedSurah, 1)
        val endPage = QuranMetadata.pageFor(matchedSurah, QuranMetadata.maxAyah(matchedSurah))
        return ExamMushafRange(
            startPage = startPage,
            endPage = endPage,
            rangeStartPage = startPage,
            inRange = { surah, _, _ -> surah == matchedSurah },
            pageCount = (endPage - startPage + 1).coerceAtLeast(1).toDouble(),
        )
    }
    return ExamMushafRange(
        startPage = 1,
        endPage = null,
        rangeStartPage = null,
        inRange = { _, _, _ -> true },
        pageCount = 0.0,
    )
}

private fun formatExamMushafNote(marks: List<MushafEngine.Mark>): String? {
    if (marks.isEmpty()) return null
    val grouped = LinkedHashMap<Pair<Int, Int>, MutableSet<MushafEngine.MarkType>>()
    val sorted = marks.mapNotNull { m ->
        MushafEngine.parseWordId(m.id)?.let { Triple(it.first, it.second, m.type) }
    }.sortedWith(compareBy({ it.first }, { it.second }))
    for ((s, a, t) in sorted) {
        grouped.getOrPut(s to a) { linkedSetOf() }.add(t)
    }
    if (grouped.isEmpty()) return null
    val entries = grouped.entries.toList()
    val maxItems = 8
    val body = entries.take(maxItems).joinToString("، ") { (loc, types) ->
        val kind = when {
            MushafEngine.MarkType.Mistake in types && MushafEngine.MarkType.Prompt in types -> "خطأ/تلقين"
            MushafEngine.MarkType.Mistake in types -> "خطأ"
            else -> "تلقين"
        }
        "${QuranMetadata.surahName(loc.first)}:${loc.second} ($kind)"
    }
    val extra = entries.size - maxItems
    return if (extra > 0) "مواضع المصحف: $body، و+$extra مواضع" else "مواضع المصحف: $body"
}

@Composable
private fun NewExamSheet(
    profile: Profile,
    students: List<ExamStudent>,
    existing: List<JSONObject>,
    settings: ExamRules.Settings,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    var studentId by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("juz") }
    var fromJuz by remember { mutableIntStateOf(30) }
    var toJuz by remember { mutableIntStateOf(30) }
    var custom by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("hifz") }
    var scoring by remember { mutableStateOf("deduction") }
    var mistakes by remember { mutableIntStateOf(0) }
    var hesitations by remember { mutableIntStateOf(0) }
    var prompts by remember { mutableIntStateOf(0) }
    var qCount by remember { mutableIntStateOf(5) }
    val qScores = remember { mutableStateListOf("", "", "", "", "") }
    var notes by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showMushaf by remember { mutableStateOf(false) }
    var mushafTick by remember { mutableIntStateOf(0) }
    var lastMushafNoteLine by remember { mutableStateOf<String?>(null) }

    val examRange = remember(kind, fromJuz, toJuz, custom) {
        resolveExamMushafRange(kind, fromJuz, toJuz, custom)
    }
    val mushafSession = remember { MushafEngine.Session(examRange.startPage) }
    val mushafTally = remember(mushafSession, mushafTick) { mushafSession.totals() }

    fun syncNotesFromMushaf(marks: List<MushafEngine.Mark>) {
        val nextLine = formatExamMushafNote(marks)
        val prev = lastMushafNoteLine
        notes = when {
            prev != null && notes.contains(prev) -> {
                if (nextLine != null) notes.replace(prev, nextLine)
                else notes.replace("$prev\n", "").replace("\n$prev", "").replace(prev, "").trimEnd()
            }
            nextLine != null -> if (notes.isBlank()) nextLine else notes.trimEnd() + "\n" + nextLine
            else -> notes
        }
        lastMushafNoteLine = nextLine
    }

    val label = ExamRules.labelFor(kind, fromJuz, toJuz, custom)
    val perQuestion = 100.0 / qCount
    val parts = (0 until qCount).map { i -> (qScores.getOrNull(i)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0) to perQuestion }
    val score = if (scoring == "deduction") ExamRules.deductionScore(mistakes, hesitations, prompts, settings) else ExamRules.questionsScore(parts)
    val passed = ExamRules.passed(score, settings)
    val student = students.firstOrNull { it.id == studentId }
    val attempt = existing.count { it.optString("student_id") == studentId && it.optString("label") == label } + 1
    val canSave = !saving && student != null && (kind != "range" || custom.isNotBlank())

    fun submitExam() {
        val st = student ?: return
        saving = true
        error = null
        val obj = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("student_id", st.id)
            .put("halaqa_id", st.halaqaId ?: JSONObject.NULL)
            .put("examiner_id", profile.id)
            .put("exam_date", LocalDate.now(GazaTime.zone).toString())
            .put("kind", kind)
            .put("from_juz", if (kind == "range") JSONObject.NULL else fromJuz)
            .put("to_juz", if (kind == "range") JSONObject.NULL else toJuz)
            .put("label", label)
            .put("mode", mode)
            .put("scoring", scoring)
            .put("mistakes", if (scoring == "deduction") mistakes else 0)
            .put("hesitations", if (scoring == "deduction") hesitations else 0)
            .put("prompts", if (scoring == "deduction") prompts else 0)
            .put("questions", if (scoring == "questions") JSONArray().also { arr -> parts.forEach { p -> arr.put(JSONObject().put("score", p.first).put("max", Math.round(p.second * 10.0) / 10.0)) } } else JSONObject.NULL)
            .put("score", score)
            .put("pass_mark", settings.passMark)
            .put("passed", passed)
            .put("attempt", attempt)
            .put("notes", notes.trim().ifBlank { JSONObject.NULL })
        scope.launch {
            com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    AppGraph.repo.write("student_exams", obj, dedupe = "exam:${obj.optString("id")}")
                }
            }
                .onSuccess { onSaved() }
                .onFailure { error = it.message ?: "تعذر حفظ الاختبار" }
            saving = false
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        BackHandler(enabled = !saving) { onDismiss() }
        Surface(Modifier.fillMaxSize(), color = cs.background) {
            Column(Modifier.fillMaxSize().imePadding()) {
                // Emerald Islamic patterned header matching the approved "جلسة الطالب" identity.
                HalaqatiEmeraldHeaderSurface(style = HalaqatiHeaderStyle.Session) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(
                                onClick = { if (!saving) onDismiss() },
                                enabled = !saving,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "رجوع",
                                    tint = Color.White,
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = HalaqatiDesignColors.Hero,
                                border = BorderStroke(1.5.dp, HalaqatiDesignColors.AntiqueGold),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Image(
                                        painter = painterResource(id = R.drawable.hq_tile_check),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "اختبار جديد",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$label · ${ExamRules.modeAr(mode)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = HalaqatiDesignColors.GoldCtaBg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Image(
                            painter = painterResource(id = R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.55f).height(10.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Card 1: Student & Range.
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surface,
                        border = cardHairline(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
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
                                    text = "الطالب ونطاق الاختبار",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                )
                            }
                            HalaqatiLazySelectField(
                                label = "الطالب",
                                selectedKey = studentId.ifBlank { null },
                                options = students.map { it.id to (it.name + if (it.halaqaName.isNotBlank()) " · ${it.halaqaName}" else "") },
                                onSelected = { studentId = it },
                                modifier = Modifier.fillMaxWidth(),
                                searchable = true,
                            )
                            Text("نطاق الاختبار", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProFilterChip(kind == "juz", { kind = "juz" }, "جزء كامل", showCheckIcon = false)
                                ProFilterChip(kind == "juz_range", { kind = "juz_range" }, "أجزاء مجتمعة", showCheckIcon = false)
                                ProFilterChip(kind == "range", { kind = "range" }, "نطاق مخصص", showCheckIcon = false)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(Modifier.fillMaxWidth().padding(12.dp)) {
                                    when (kind) {
                                        "juz" -> Stepper("رقم الجزء", fromJuz, { fromJuz = it; toJuz = it }, 1, 30, Modifier.fillMaxWidth())
                                        "juz_range" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                            Stepper("من الجزء", fromJuz, { fromJuz = it; if (toJuz < it) toJuz = it }, 1, 30)
                                            Stepper("إلى الجزء", toJuz, { toJuz = it; if (fromJuz > it) fromJuz = it }, 1, 30)
                                        }
                                        else -> OutlinedTextField(
                                            custom,
                                            { custom = it },
                                            label = { Text("وصف النطاق (مثال: سورة الكهف)") },
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Card 2: Mode & Scoring.
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surface,
                        border = cardHairline(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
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
                                    text = "نمط الاختبار والدرجة",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                )
                            }
                            Text("نمط الاختبار", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("hifz", "tajweed", "hifz_tajweed", "sard").forEach { m ->
                                    ProFilterChip(mode == m, { mode = m }, ExamRules.modeAr(m), showCheckIcon = false)
                                }
                            }
                            Text("طريقة الدرجة", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProFilterChip(scoring == "deduction", { scoring = "deduction" }, "خصم بالأخطاء", showCheckIcon = false)
                                ProFilterChip(scoring == "questions", { scoring = "questions" }, "بالأسئلة", showCheckIcon = false)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (scoring == "deduction") {
                                        Stepper("أخطاء (−${fmtScore(settings.mistakeWeight)})", mistakes, { mistakes = it }, mushafTally.mistakes, 99, horizontal = true)
                                        HorizontalDivider(color = cs.outlineVariant)
                                        Stepper("ترددات (−${fmtScore(settings.hesitationWeight)})", hesitations, { hesitations = it }, 0, 99, horizontal = true)
                                        HorizontalDivider(color = cs.outlineVariant)
                                        Stepper("تنبيهات (−${fmtScore(settings.promptWeight)})", prompts, { prompts = it }, mushafTally.prompts, 99, horizontal = true)
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Stepper("عدد الأسئلة", qCount, { n -> qCount = n; while (qScores.size < n) qScores.add("") }, 1, 10)
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = cs.tertiaryContainer,
                                                contentColor = cs.onTertiaryContainer,
                                            ) {
                                                Text(
                                                    "كل سؤال من ${fmtScore(Math.round(perQuestion * 10.0) / 10.0)}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        (0 until qCount).chunked(5).forEach { rowIdx ->
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                rowIdx.forEach { i ->
                                                    OutlinedTextField(
                                                        value = qScores.getOrNull(i).orEmpty(),
                                                        onValueChange = { v -> if (i < qScores.size) qScores[i] = v.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5) },
                                                        label = { Text("س${i + 1}") },
                                                        singleLine = true,
                                                        shape = RoundedCornerShape(12.dp),
                                                        modifier = Modifier.weight(1f),
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    )
                                                }
                                                repeat(5 - rowIdx.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                    }
                                }
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    mushafSession.setPage(examRange.startPage)
                                    showMushaf = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, cs.primary),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = cs.surfaceContainerLow,
                                    contentColor = cs.primary,
                                ),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "فتح المصحف ورصد الأخطاء",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            if (mushafTally.mistakes > 0 || mushafTally.prompts > 0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.primaryContainer,
                                    contentColor = cs.onPrimaryContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "رُصد من المصحف: ${mushafTally.mistakes} أخطاء · ${mushafTally.prompts} تلقين",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Card 3: Live Score Preview Hero Card.
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surface,
                        border = cardHairline(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            val previewHeaderMod = if (passed) {
                                Modifier.fillMaxWidth().nourHeroFill(cs.primary)
                            } else {
                                Modifier.fillMaxWidth().background(cs.error)
                            }
                            Column(
                                modifier = previewHeaderMod.padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (passed) {
                                        Image(
                                            painter = painterResource(id = R.drawable.hq_quran_gold),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Cancel,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Text(
                                        text = "معاينة النتيجة",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )
                                }
                                if (passed) {
                                    Image(
                                        painter = painterResource(id = R.drawable.hq_divider_gold),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxWidth(0.5f).height(10.dp),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(top = 4.dp),
                                ) {
                                    Text(
                                        text = fmtScore(score),
                                        style = MaterialTheme.typography.displaySmall.copy(
                                            fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (passed) cs.tertiaryContainer else cs.errorContainer,
                                        contentColor = if (passed) cs.onTertiaryContainer else cs.onErrorContainer,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.Cancel,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = ExamRules.gradeAr(score, settings) + " · " + if (passed) "ناجح" else "لم يجتز",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(cs.surfaceContainerLow)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "حد النجاح: ${fmtScore(settings.passMark)}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = cs.onSurfaceVariant,
                                )
                                Text(
                                    text = if (attempt > 1) "المحاولة $attempt" else "المحاولة الأولى",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                )
                            }
                        }
                    }

                    // Card 4: Notes.
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surface,
                        border = cardHairline(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Notes,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = "ملاحظات",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = cs.surfaceContainerLow,
                                    contentColor = cs.onSurfaceVariant,
                                ) {
                                    Text(
                                        text = "اختياري",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            OutlinedTextField(
                                notes,
                                { notes = it },
                                label = { Text("ملاحظات (اختياري)") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(14.dp),
                            )
                        }
                    }

                    error?.let { StateNotice(it, kind = "error") }
                }

                // Sticky bottom save bar.
                Surface(color = cs.surface, tonalElevation = 0.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                        HorizontalDivider(color = cs.outlineVariant)
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Button(
                                enabled = canSave,
                                onClick = { submitExam() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            ) {
                                if (saving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = cs.onPrimary,
                                    )
                                } else {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (saving) "جارٍ الحفظ…" else "حفظ الاختبار",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (showMushaf) {
        MushafMarkingDialog(
            session = mushafSession,
            rangeStartPage = examRange.rangeStartPage,
            rangeEndPage = examRange.endPage,
            counters = { mistakes to prompts },
            score = {
                MushafScore(
                    safety = score,
                    label = ExamRules.gradeAr(score, settings),
                    pages = examRange.pageCount,
                )
            },
            inRange = examRange.inRange,
            wordAllowed = { id, pg ->
                MushafEngine.parseWordId(id)?.let { (s, a, _) -> examRange.inRange(s, a, pg) } ?: false
            },
            onMark = { dm, dp ->
                mistakes = (mistakes + dm).coerceIn(0, 99)
                prompts = (prompts + dp).coerceIn(0, 99)
                mushafTick++
            },
            onDismiss = {
                val tally = mushafSession.totals()
                mistakes = maxOf(mistakes, tally.mistakes).coerceIn(0, 99)
                prompts = maxOf(prompts, tally.prompts).coerceIn(0, 99)
                syncNotesFromMushaf(mushafSession.marksSnapshot())
                mushafTick++
                showMushaf = false
            },
        )
    }
}

/* ============================== details, settings, examiners ============================== */

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ExamDetailSheet(
    e: JSONObject,
    student: String,
    s: ExamRules.Settings,
    halaqaName: String = "",
    examinerName: String = "",
    canCertify: Boolean,
    onCertify: () -> Unit,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val score = e.examNum("score")
    val passed = e.optBoolean("passed")
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(student, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text(e.optString("label") + " · " + ExamRules.modeAr(e.optString("mode")), style = MaterialTheme.typography.titleMedium)
            if (halaqaName.isNotBlank() || examinerName.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (halaqaName.isNotBlank()) {
                        ExamMetaBadge(label = "الحلقة: $halaqaName", icon = Icons.Default.Groups, goldAccent = false)
                    }
                    if (examinerName.isNotBlank()) {
                        ExamMetaBadge(label = "المختبِر: $examinerName", icon = Icons.Default.VerifiedUser, goldAccent = true)
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                border = if (passed) BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold) else null,
            ) {
                Text(
                    "${fmtScore(score)} · ${ExamRules.gradeAr(score, s)}",
                    Modifier.fillMaxWidth().padding(16.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Text(
                "التاريخ: ${GazaTime.dayOnly(e.optString("exam_date"))}  ·  المحاولة ${e.optInt("attempt", 1)}  ·  حد النجاح ${fmtScore(e.examNum("pass_mark"))}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            )
            if (e.optString("scoring") == "deduction") {
                Text(
                    "أخطاء ${e.optInt("mistakes")} · ترددات ${e.optInt("hesitations")} · تنبيهات ${e.optInt("prompts")}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
            } else {
                val q = e.optJSONArray("questions")
                if (q != null) Text(
                    "الأسئلة: " + (0 until q.length()).joinToString(" · ") { i -> val o = q.optJSONObject(i); "${fmtScore(o?.optDouble("score", 0.0) ?: 0.0)}/${fmtScore(o?.optDouble("max", 0.0) ?: 0.0)}" },
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
            }
            e.supStr("notes").takeIf { it.isNotBlank() }?.let { Text("ملاحظات: $it", style = MaterialTheme.typography.bodyMedium) }
            if (passed && canCertify) Button(onClick = onCertify, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Default.WorkspacePremium, null); Spacer(Modifier.width(6.dp)); Text("إصدار شهادة اجتياز (تعبئة تلقائية)", fontWeight = FontWeight.Bold) }
            else if (passed) Text("اجتاز الاختبار: تُصدر الشهادة من صفحة «الشهادات».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            error?.let { StateNotice(it, kind = "error") }
            if (canDelete) {
                if (!confirm) OutlinedButton(onClick = { confirm = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("حذف الاختبار") }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.delete("student_exams", "id=eq.${e.optString("id")}", dedupe = "exam:${e.optString("id")}:delete") } }
                                    .onSuccess { onDeleted() }.onFailure { error = it.message ?: "تعذر الحذف" }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("تأكيد الحذف") }
                    OutlinedButton(onClick = { confirm = false }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("إلغاء") }
                }
            }
        }
    }
}

@Composable
private fun ExamSettingsSheet(s: ExamRules.Settings, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf(fmtScore(s.passMark)) }
    var ex by remember { mutableStateOf(fmtScore(s.excellent)) }
    var vg by remember { mutableStateOf(fmtScore(s.veryGood)) }
    var good by remember { mutableStateOf(fmtScore(s.good)) }
    var wm by remember { mutableStateOf(fmtScore(s.mistakeWeight)) }
    var wh by remember { mutableStateOf(fmtScore(s.hesitationWeight)) }
    var wp by remember { mutableStateOf(fmtScore(s.promptWeight)) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { if (!saving) onDismiss() }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("إعدادات الاختبار", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text("حد النجاح والتقديرات", style = MaterialTheme.typography.labelLarge)
            NumField("حد النجاح", pass) { pass = it }
            NumField("ممتاز من", ex) { ex = it }
            NumField("جيد جدًا من", vg) { vg = it }
            NumField("جيد من", good) { good = it }
            Text("قيم الخصم", style = MaterialTheme.typography.labelLarge)
            NumField("الخطأ", wm) { wm = it }
            NumField("التردد", wh) { wh = it }
            NumField("التنبيه", wp) { wp = it }
            error?.let { StateNotice(it, kind = "error") }
            Button(
                enabled = !saving,
                onClick = {
                    val p = pass.toDoubleOrNull(); val e1 = ex.toDoubleOrNull(); val v = vg.toDoubleOrNull(); val g = good.toDoubleOrNull()
                    val a = wm.toDoubleOrNull(); val b = wh.toDoubleOrNull(); val c = wp.toDoubleOrNull()
                    if (p == null || e1 == null || v == null || g == null || a == null || b == null || c == null) { error = "تحقق من الأرقام"; return@Button }
                    if (!(p <= g && g <= v && v <= e1 && e1 <= 100.0)) { error = "رتّب الحدود: النجاح ≤ جيد ≤ جيد جدًا ≤ ممتاز ≤ 100"; return@Button }
                    saving = true; error = null
                    scope.launch {
                        com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                            withContext(Dispatchers.IO) {
                                AppGraph.repo.patchConfirmed("exam_settings", "id=eq.1", JSONObject().put("pass_mark", p).put("excellent", e1).put("very_good", v).put("good", g).put("mistake_weight", a).put("hesitation_weight", b).put("prompt_weight", c))
                            }
                        }.onSuccess { onSaved() }.onFailure { error = it.message ?: "تعذر الحفظ" }
                        saving = false
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(if (saving) "جارٍ الحفظ…" else "حفظ", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun ExaminersSheet(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var staff by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var halaqas by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var userId by remember { mutableStateOf("") }
    var halaqaId by remember { mutableStateOf("all") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reload() {
        com.mohammedsamir.halaqati.ui.runCatchingCancellable {
            withContext(Dispatchers.IO) {
                val repo = AppGraph.repo
                Triple(
                    repo.table("exam_examiners", "select=*&active=eq.true&order=created_at.desc&limit=200", forceRefresh = repo.online()).sRows(),
                    staffProfiles(),
                    repo.table("halaqas", "select=id,name,active&active=eq.true&order=name.asc&limit=200").sRows(),
                )
            }
        }.onSuccess { rows = it.first; staff = it.second; halaqas = it.third; error = null }
            .onFailure { error = it.message ?: "تعذر التحميل" }
    }
    LaunchedEffect(Unit) { reload() }
    val staffName = staff.associate { it.optString("id") to it.optString("full_name") }
    val hqName = halaqas.associate { it.optString("id") to it.optString("name") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("المختبِرون المستقلون", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text("حساب محفّظ أو مشرف يُسمح له باختبار طلاب حلقة من خارجها.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HalaqatiLazySelectField(
                label = "الحساب", selectedKey = userId.ifBlank { null },
                options = staff.map { it.optString("id") to it.optString("full_name") }, onSelected = { userId = it },
                modifier = Modifier.fillMaxWidth(), searchable = true,
            )
            HalaqatiLazySelectField(
                label = "الحلقة", selectedKey = halaqaId,
                options = listOf("all" to "كل الحلقات") + halaqas.map { it.optString("id") to it.optString("name") },
                onSelected = { halaqaId = it }, modifier = Modifier.fillMaxWidth(),
            )
            error?.let { StateNotice(it, kind = "error") }
            Button(
                enabled = !busy && userId.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                            withContext(Dispatchers.IO) {
                                AppGraph.repo.write("exam_examiners", JSONObject().put("id", UUID.randomUUID().toString()).put("user_id", userId).put("halaqa_id", if (halaqaId == "all") JSONObject.NULL else halaqaId).put("active", true))
                            }
                        }.onSuccess { userId = ""; reload() }.onFailure { error = it.message ?: "تعذر الإضافة" }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("إضافة مختبِر", fontWeight = FontWeight.Bold) }
            HorizontalDivider()
            if (rows.isEmpty()) Text("لا يوجد مختبِرون مستقلون بعد", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            rows.forEach { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(staffName[r.optString("user_id")] ?: "حساب", fontWeight = FontWeight.Bold)
                        Text(if (r.supStr("halaqa_id").isBlank()) "كل الحلقات" else (hqName[r.optString("halaqa_id")] ?: "حلقة"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.delete("exam_examiners", "id=eq.${r.optString("id")}", dedupe = "examiner:${r.optString("id")}:delete") } }
                                .onSuccess { reload() }.onFailure { error = it.message ?: "تعذر الإزالة" }
                        }
                    }) { Text("إزالة", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

@Composable
private fun NumField(label: String, v: String, set: (String) -> Unit) {
    OutlinedTextField(v, { x -> set(x.filter { c -> c.isDigit() || c == '.' }.take(5)) }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}
