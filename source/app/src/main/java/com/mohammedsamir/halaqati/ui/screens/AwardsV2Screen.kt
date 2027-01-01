package com.mohammedsamir.halaqati.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.documents.DocumentExportManager
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradients
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.PlatformOwnerState
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.StatusPill
import com.mohammedsamir.halaqati.ui.components.items
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.YearMonth

internal val awardMetricLabels = linkedMapOf(
    "hifz" to "الحفظ", "sard" to "السرد", "tathbit" to "التثبيت", "attendance" to "الحضور",
    "behavior" to "السلوك", "improvement" to "التحسن (نقاط مئوية)", "quality" to "جودة التسميع", "exam" to "الاختبارات", "education" to "التقييم التربوي",
)
internal fun awardV2State(state: String): String = when (state) {
    "eligible" -> "مؤهل"
    "ineligible" -> "غير مستوفٍ"
    "incomplete" -> "بيانات ناقصة"
    "excluded" -> "مستبعد"
    else -> "غير معروف"
}
private fun awardStateKind(state: String): String = when (state) {
    "eligible" -> "success"
    "ineligible" -> "warning"
    "incomplete" -> "warning"
    "excluded" -> "danger"
    else -> "neutral"
}
private fun trackLabel(track: String): String = when (track) {
    "general_hifz" -> "الحفظ والسرد"
    "tathbit" -> "التثبيت"
    "program" -> "البرنامج"
    "attendance" -> "الحضور المتميز"
    "behavior" -> "السلوك المتميز"
    "improvement" -> "الأكثر تحسنًا"
    else -> track
}
private fun nullableLong(row: JSONObject?, key: String): Long? =
    row?.takeUnless { it.isNull(key) }?.optLong(key, -1L)?.takeIf { it > 0 }
private fun nullableText(row: JSONObject, key: String): String =
    if (row.isNull(key)) "" else row.optString(key)
private fun categoryMismatchWarning(row: JSONObject): String? {
    val saved = nullableText(row, "category_name").trim()
    val current = nullableText(row, "current_category_name").trim()
    val stale = row.optBoolean("category_stale", false)
    return when {
        current.isNotBlank() && current != saved -> "تغيّرت الفئة الحالية إلى: $current — أعد الحساب"
        stale -> "تغيّرت الفئة الحالية — أعد الحساب"
        else -> null
    }
}
private fun reasonText(g: JSONObject): String {
    val missing = g.optJSONArray("missing")
    val unmet = g.optJSONArray("unmet")
    fun labels(a: org.json.JSONArray?): String = (0 until (a?.length() ?: 0)).joinToString("، ") {
        val key = a?.optString(it).orEmpty()
        awardMetricLabels[key] ?: if (key == "absences") "الغياب" else key
    }
    return listOfNotNull(
        labels(missing).takeIf { it.isNotBlank() }?.let { "بيانات غير متاحة لهذا الشهر: $it" },
        labels(unmet).takeIf { it.isNotBlank() }?.let { "لم يتحقق: $it" },
        nullableText(g, "exclusion_reason").takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}

private fun awardErrorText(err: Throwable, fallback: String): String {
    val raw = err.message.orEmpty()
    val lower = raw.lowercase()
    return if (
        lower.contains("canceling statement") ||
        lower.contains("statement timeout") ||
        lower.contains("57014") ||
        lower.contains("timeout")
    ) {
        "انتهت مهلة حساب النتائج، يرجى المحاولة مرة أخرى الآن."
    } else {
        raw.ifBlank { fallback }
    }
}

@Composable
fun AwardPortal(profile: Profile, pending: Int, onRefresh: () -> Unit, legacy: @Composable (onBack: () -> Unit) -> Unit) {
    var archive by rememberSaveable(profile.id) { mutableStateOf(false) }
    if (!archive) {
        AwardsV2Screen(profile, pending, onRefresh, onOpenArchive = { archive = true })
    } else {
        legacy { archive = false }
    }
}

@Composable
private fun AwardSelection(
    label: String,
    selected: String,
    choices: List<Pair<String, String>>,
    leadingIcon: ImageVector = Icons.Default.Category,
    tone: String = "primary",
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val interactive = enabled && choices.isNotEmpty()
    val currentLabel = choices.firstOrNull { it.first == selected }?.second ?: "اختر"
    val (iconBg, iconFg) = when (tone) {
        "danger" -> cs.errorContainer to cs.onErrorContainer
        "warning", "tertiary" -> cs.tertiaryContainer to cs.onTertiaryContainer
        "secondary" -> cs.secondaryContainer to cs.onSecondaryContainer
        "neutral" -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }
    Box(modifier) {
        Surface(
            onClick = { open = true },
            enabled = interactive,
            shape = RoundedCornerShape(if (compact) 14.dp else 16.dp),
            color = if (interactive) cs.surfaceContainerLow else cs.surfaceContainer,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) HalaqatiUiTokens.TouchTarget else 56.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 6.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (interactive) iconBg else cs.surfaceContainerHighest,
                    contentColor = if (interactive) iconFg else cs.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 28.dp else 32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 4.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = currentLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (interactive) cs.onSurface else cs.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        if (open) {
            QuickActionSheet(onDismissRequest = { open = false }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    choices.forEach { (key, title) ->
                        TextButton(
                            onClick = { open = false; onSelect(key) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                        ) {
                            Icon(
                                imageVector = if (key == selected) Icons.Default.CheckCircle else leadingIcon,
                                contentDescription = null,
                                tint = if (key == selected) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = title,
                                modifier = Modifier.weight(1f),
                                color = if (key == selected) cs.primary else cs.onSurface,
                                fontWeight = if (key == selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun CategoryMismatchBadge(text: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = cs.tertiaryContainer,
        contentColor = cs.onTertiaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Default.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AwardKpiTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: String = "neutral",
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < .5f
    val (bg, fg) = when (tone) {
        "success" -> cs.primaryContainer to cs.onPrimaryContainer
        "gold" -> if (isDark) cs.tertiaryContainer to cs.onTertiaryContainer else HalaqatiDesignColors.GoldSoft to HalaqatiDesignColors.Gold
        "warning" -> cs.tertiaryContainer to cs.onTertiaryContainer
        "danger" -> cs.errorContainer to cs.onErrorContainer
        else -> cs.surfaceContainerHigh to cs.onSurface
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = bg,
        contentColor = fg,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (tone == "neutral") cs.onSurfaceVariant else fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class ReviewRequest(val action: String, val student: String? = null)

@Composable
fun AwardsV2Screen(profile: Profile, pending: Int, onRefresh: () -> Unit, onOpenArchive: (() -> Unit)? = null) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val prefs = remember(profile.id) { context.getSharedPreferences("awards_v2_" + profile.id, Context.MODE_PRIVATE) }
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    val draftExit = com.mohammedsamir.halaqati.ui.navigation.LocalDraftExitGuard.current
    fun changeSelection(action: () -> Unit) { if (draftExit != null) draftExit.request(action) else action() }
    val online by AppGraph.connectivity.online.collectAsState()
    var month by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("month", null)?.let { runCatching { YearMonth.parse(it) }.getOrNull() }?.takeUnless { it.isAfter(YearMonth.now()) }?.toString() ?: YearMonth.now().minusMonths(1).toString()) }
    var userPickedMonth by rememberSaveable(profile.id) { mutableStateOf(false) }
    var latestApprovedMonth by remember(profile.id) { mutableStateOf<String?>(null) }
    var autoJumpedToApproved by remember(profile.id) { mutableStateOf(false) }
    var halaqa by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("halaqa", "").orEmpty()) }
    var track by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("track", "general_hifz").orEmpty()) }
    var category by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("category", "").orEmpty()) }
    var query by rememberSaveable(profile.id) { mutableStateOf(prefs.getString("query", "").orEmpty()) }
    var tab by rememberSaveable(profile.id) { mutableIntStateOf(prefs.getInt("tab", 0).coerceIn(0,4)) }
    var revision by remember(profile.id) { mutableIntStateOf(0) }
    var scopes by remember(profile.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var contextLoading by remember(profile.id) { mutableStateOf(true) }
    var contextError by remember(profile.id) { mutableStateOf<String?>(null) }
    var snapshot by remember(profile.id, month, halaqa, track, revision, online) { mutableStateOf<JSONObject?>(null) }
    var loading by remember(profile.id, month, halaqa, track, revision, online) { mutableStateOf(true) }
    var message by remember(profile.id) { mutableStateOf<String?>(null) }
    var busy by remember(profile.id) { mutableStateOf(false) }
    var detail by remember(profile.id, month, halaqa, track, revision) { mutableStateOf<JSONObject?>(null) }
    var review by remember(profile.id, month, halaqa, track, revision) { mutableStateOf<ReviewRequest?>(null) }
    var reason by remember { mutableStateOf("") }
    var exportData by remember(profile.id) { mutableStateOf<NativeReportExport.Table?>(null) }
    var exportTitle by remember(profile.id) { mutableStateOf("") }
    LaunchedEffect(profile.id, month, halaqa, track, category, query, tab) {
        prefs.edit().putString("month", month).putString("halaqa", halaqa).putString("track", track)
            .putString("category", category).putString("query", query).putInt("tab", tab).apply()
    }
    LaunchedEffect(profile.id, revision, online) {
        if (!online) return@LaunchedEffect
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardMonths() } }
            .onSuccess { list ->
                latestApprovedMonth = list
                    .filter { row -> row.optString("status").let { s -> s.isBlank() || s == "approved" } }
                    .mapNotNull { row -> row.optString("month").take(7).takeIf { m -> runCatching { YearMonth.parse(m) }.isSuccess } }
                    .maxOrNull()
            }
    }
    LaunchedEffect(profile.id, revision, online) {
        contextLoading = true
        scopes = emptyList()
        contextError = null
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardV2Context().awardObjects() } }
            .onSuccess { rows ->
                scopes = rows
                if (rows.none { it.optString("id") == halaqa }) halaqa = rows.firstOrNull()?.optString("id").orEmpty()
            }.onFailure {
                contextError = if (it is com.mohammedsamir.halaqati.data.SupabaseException && it.status == 404) {
                    "محرك التكريم المطور لم يُفعّل على الخادم بعد."
                } else {
                    awardErrorText(it, "تعذر تحميل النطاقات")
                }
            }
        contextLoading = false
    }
    val selected = scopes.firstOrNull { it.optString("id") == halaqa }
    val access = selected?.optString("role").orEmpty()
    val admin = access == "admin"
    val staff = access == "staff"
    val allowedTracks = if (selected?.optString("type") == "regular")
        listOf("general_hifz", "tathbit", "attendance", "behavior", "improvement") else listOf("program", "attendance", "behavior", "improvement")
    LaunchedEffect(halaqa, selected?.optString("type")) {
        if (selected != null && track !in allowedTracks) track = allowedTracks.first()
    }
    LaunchedEffect(profile.id, month, halaqa, track, selected?.optString("id"), revision, online) {
        snapshot = null
        if (selected == null || track !in allowedTracks) { loading = false; return@LaunchedEffect }
        loading = true
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardV2Snapshot("$month-01", halaqa, track) } }
            .onSuccess { row ->
                if (row.optString("month").take(7) == month && row.optString("halaqa_id") == halaqa && row.optString("track") == track) snapshot = row
                else message = "استلم التطبيق نتيجة لنطاق مختلف"
            }.onFailure { message = awardErrorText(it, "تعذر تحميل النتيجة") }
        loading = false
    }
    val rows = snapshot?.optJSONArray("rows")?.awardObjects().orEmpty()
    val categories = rows.associate { nullableText(it, "category_id") to nullableText(it, "category_name").ifBlank { "غير مصنف" } }
    LaunchedEffect(snapshot, category) { if (snapshot != null && category.isNotBlank() && category !in categories) category = "" }
    val filtered = rows.filter { (category.isBlank() || nullableText(it, "category_id") == category) && it.optString("name").contains(query.trim(), ignoreCase = true) }
    val incompleteCount = rows.count { row ->
        val grade = row.optJSONObject("grade")
        grade == null || (grade.optString("state") != "excluded" && (grade.optString("state") !in setOf("eligible", "ineligible") || (grade.optJSONArray("missing")?.length() ?: 0) > 0))
    }
    val staleCategoryCount = rows.count { categoryMismatchWarning(it) != null }
    var eligibilityFilter by remember(profile.id, month, halaqa, track) { mutableStateOf("all") }
    val currentRun = nullableLong(snapshot, "run_id")
    val status = snapshot?.optString("status").orEmpty()
    val staleDraft = status == "draft" && snapshot?.optBoolean("needs_recompute") == true
    val writable = online && !busy && !loading && !contextLoading && selected != null && snapshot != null
    LaunchedEffect(admin, userPickedMonth, autoJumpedToApproved, loading, status, latestApprovedMonth, month) {
        val latest = latestApprovedMonth ?: return@LaunchedEffect
        if (!admin && !userPickedMonth && !autoJumpedToApproved && !loading && (status == "unavailable" || status == "draft") && latest != month) {
            autoJumpedToApproved = true
            month = latest
        }
    }
    val approvalReady = writable && status == "draft" && currentRun != null && YearMonth.parse(month) < YearMonth.now() && rows.isNotEmpty() && !staleDraft
    com.mohammedsamir.halaqati.ui.navigation.RegisterDraftExit(dirty = false, saving = busy)
    val xlsxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
        val data = exportData
        if (uri != null && data != null && repo.currentUserId() == profile.id) DocumentExportManager.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { NativeReportExport.exportXlsx(context, uri, data, "التكريم") } }
                .onFailure { message = it.message ?: "تعذر حفظ التقرير" }
        }
        exportData = null
    }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val data = exportData
        val title = exportTitle
        if (uri != null && data != null && repo.currentUserId() == profile.id) DocumentExportManager.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { AwardsV2Export.pdf(context, uri, data, title) } }
                .onFailure { message = it.message ?: "تعذر حفظ التقرير" }
        }
        exportData = null
    }
    fun issueCertificates(chosen: List<JSONObject>) {
        val run = currentRun ?: return
        if (!writable || !admin || status != "approved" || chosen.isEmpty()) return
        val ids = chosen.filter { it.optBoolean("certificate") && it.optBoolean("winner") }.map { it.optString("student_id") }.filter { it.isNotBlank() }.distinct()
        if (ids.isEmpty()) return
        busy = true
        scope.launch {
            var exported = 0
            var failed = 0
            try {
                for (id in ids) {
                    if (repo.currentUserId() != profile.id) break
                    runCatchingCancellable {
                        val result = withContext(Dispatchers.IO) { repo.issueAwardV2Certificate(run,id) }
                        require(repo.currentUserId() == profile.id) { "تغيّر الحساب النشط" }
                        val record = com.mohammedsamir.halaqati.model.CertificateRecord.from(result.getJSONObject("record"))
                        val revisionRow = com.mohammedsamir.halaqati.model.CertificateRevisionRow.from(result.getJSONObject("revision"))
                        val draft = NativeCertificate.draftFromRevision(record,revisionRow)
                        NativeCertificate.archive(context,profile.id,listOf(draft))
                        NativeCertificate.exportToDownloads(context,profile.id,draft)
                    }.onSuccess { exported++ }.onFailure { failed++; message = awardErrorText(it, "تعذر إصدار شهادة") }
                }
                message = "تم حفظ $exported شهادة PDF، وتعذر $failed. إعادة الطلب لا تخصص رقمًا جديدًا للشهادة نفسها."
            } finally { busy = false }
        }
    }
    fun perform(action: String, student: String? = null, explanation: String? = null) {
        if (!writable || (action == "approve" && !approvalReady)) return
        val m = month; val h = halaqa; val t = track; val expected = currentRun
        busy = true
        scope.launch {
            runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    if (action == "compute" || action == "reopen") repo.computeAwardV2("$m-01", h, t, expected, explanation)
                    else repo.reviewAwardV2("$m-01", h, t, requireNotNull(expected), action, student, requireNotNull(explanation))
                }
            }.onSuccess { message = "تم تأكيد العملية من الخادم"; revision++ }
                .onFailure { message = awardErrorText(it, "تعذر تنفيذ العملية") }
            busy = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "التكريم الشهري", pending = pending, onRefresh = { if (!busy) changeSelection { revision++; onRefresh() } })
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!online) item { StateNotice("آخر نسخة محلية مصرح بها سابقًا. التعديلات تحتاج الإنترنت.", "warning") }
            message?.let { item { StateNotice(it, "info") } }
            contextError?.let { item { StateNotice(it, "warning") } }
            if (contextLoading) item { LoadingSkeleton(rows = 3) }
            if (!contextLoading && contextError == null && scopes.isEmpty()) item { Text("لا توجد حلقات مصرح بها.") }
            if (scopes.isNotEmpty()) {
                item {
                    val prevEnabled = !busy && YearMonth.parse(month).year > 2000
                    val nextEnabled = !busy && YearMonth.parse(month) < YearMonth.now()
                    val disabledArrowTint = Color(0xFFB0B8B5)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .nourHeroFill(cs.primary)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // RTL: right arrow navigates to the previous month (matches MonthPicker).
                            IconButton(
                                enabled = prevEnabled,
                                onClick = { changeSelection { userPickedMonth = true; month = YearMonth.parse(month).minusMonths(1).toString() } },
                                modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "الشهر السابق",
                                    tint = if (prevEnabled) Color.White else disabledArrowTint,
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = awardMonthLabel(month),
                                    style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                selected?.optString("name")?.takeIf { it.isNotBlank() }?.let { scopeName ->
                                    Text(
                                        text = "$scopeName · ${trackLabel(track)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = HalaqatiDesignColors.GoldSoft,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(
                                enabled = nextEnabled,
                                onClick = { changeSelection { userPickedMonth = true; month = YearMonth.parse(month).plusMonths(1).toString() } },
                                modifier = Modifier.size(HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ChevronLeft,
                                    contentDescription = "الشهر التالي",
                                    tint = if (nextEnabled) Color.White else disabledArrowTint,
                                )
                            }
                        }
                        Image(
                            painter = painterResource(id = R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.5f).height(10.dp),
                        )
                        val heroStatus = when {
                            staleDraft -> Triple("تحتاج إعادة حساب", Icons.Default.WarningAmber, cs.errorContainer to cs.onErrorContainer)
                            status == "approved" -> Triple("معتمد", Icons.Default.Verified, HalaqatiDesignColors.GoldCtaBg to HalaqatiDesignColors.GoldCtaInk)
                            status == "draft" -> Triple("مسودة", Icons.Default.HourglassEmpty, cs.surfaceContainerLowest to cs.onSurface)
                            status == "unavailable" -> Triple("غير محسوب", Icons.Default.HourglassEmpty, cs.surfaceContainerHighest to cs.onSurfaceVariant)
                            loading -> Triple("جارٍ التحميل", Icons.Default.HourglassEmpty, cs.surfaceContainerLowest to cs.onSurface)
                            else -> null
                        }
                        heroStatus?.let { (badgeText, badgeIcon, colors) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.first,
                                    contentColor = colors.second,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(badgeIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!loading && snapshot != null && status != "unavailable") {
                                    Text(
                                        text = "${rows.size} طالبًا",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surface,
                        border = cardHairline(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AwardSelection(
                                label = "الحلقة أو البرنامج",
                                selected = halaqa,
                                choices = scopes.map { it.optString("id") to it.optString("name") },
                                leadingIcon = Icons.Default.Groups,
                                tone = "primary",
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                                compact = true,
                            ) { value ->
                                changeSelection { halaqa = value; category = "" }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AwardSelection(
                                    label = "نوع التكريم",
                                    selected = track,
                                    choices = allowedTracks.map { it to trackLabel(it) },
                                    leadingIcon = Icons.Default.EmojiEvents,
                                    tone = "tertiary",
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    compact = true,
                                ) { value ->
                                    changeSelection { track = value; category = "" }
                                }
                                AwardSelection(
                                    label = "العرض",
                                    selected = tab.toString(),
                                    choices = listOf("0" to "الملخص", "1" to "الترتيب", "2" to "الأهلية", "3" to "الإعدادات", "4" to "الإدارة"),
                                    leadingIcon = Icons.Default.Visibility,
                                    tone = "secondary",
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    compact = true,
                                ) { value ->
                                    changeSelection { tab = value.toInt() }
                                }
                            }
                        }
                    }
                }
                if (admin && (tab in 0..2 || staleDraft)) item {
                    val recomputeLabel = if (status == "approved") "إعادة فتح" else if (currentRun != null) "إعادة حساب النتائج" else "حساب النتائج"
                    val recomputePrimary = staleDraft || currentRun == null
                    val ctaPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (recomputePrimary) {
                            Button(
                                enabled = writable,
                                onClick = {
                                    if (status == "approved") { review = ReviewRequest("reopen"); reason = "" } else perform("compute")
                                },
                                shape = CircleShape,
                                contentPadding = ctaPadding,
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(recomputeLabel, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                enabled = approvalReady,
                                onClick = { review = ReviewRequest("approve"); reason = "" },
                                shape = CircleShape,
                                contentPadding = ctaPadding,
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("اعتماد النطاق", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            OutlinedButton(
                                enabled = writable,
                                onClick = {
                                    if (status == "approved") { review = ReviewRequest("reopen"); reason = "" } else perform("compute")
                                },
                                shape = CircleShape,
                                contentPadding = ctaPadding,
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(recomputeLabel, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                enabled = approvalReady,
                                onClick = { review = ReviewRequest("approve"); reason = "" },
                                shape = CircleShape,
                                contentPadding = ctaPadding,
                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                            ) {
                                Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("اعتماد النطاق", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (staleDraft) item { StateNotice("تغيرت بيانات الشهر بعد حساب المسودة. أعد الحساب لعرض النتائج الصحيحة؛ لا يمكن اعتماد المسودة القديمة.", "warning") }
                if (tab == 4 && selected != null) item {
                    AwardOperationsPanel(month, halaqa, track, admin, online, busy, onChanged = { revision++ })
                }
                if (tab == 4 && onOpenArchive != null) item {
                    Surface(
                        onClick = { changeSelection { onOpenArchive() } },
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surface,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "التكريم المعتمد سابقًا",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text("‹", style = MaterialTheme.typography.titleMedium, color = cs.primary)
                        }
                    }
                }
                if (loading && tab in 0..2) item { LoadingSkeleton(rows = 3) }
                if (!loading && status == "unavailable" && tab in 0..2) item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surface,
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.45f)),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HalaqatiGradientIconMedallion(
                                gradientColors = listOf(HalaqatiGradients.Gold.a, HalaqatiGradients.Gold.b),
                                iconVector = Icons.Default.EmojiEvents,
                                sizeDp = 44.dp,
                                iconSizeDp = 24.dp,
                            )
                            Text(
                                text = if (!admin) "لم يُعتمد تكريم هذا الشهر بعد" else "لا توجد نسخة محسوبة لهذا النطاق",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = if (!admin) "اختر شهرًا آخر أو انتقل مباشرةً إلى آخر شهر معتمد." else "يمكنك حساب النتائج لهذا الشهر أو الانتقال لآخر شهر معتمد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            latestApprovedMonth?.takeIf { it != month }?.let { latest ->
                                Button(
                                    onClick = { changeSelection { userPickedMonth = true; month = latest } },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = "الانتقال لآخر شهر معتمد (${awardMonthLabel(latest)})",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                if (!loading && !admin && status == "draft" && tab in 0..2) {
                    latestApprovedMonth?.takeIf { it != month }?.let { latest ->
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = cs.secondaryContainer,
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold.copy(alpha = 0.45f)),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "لم يُعتمد تكريم هذا الشهر بعد (مسودة أولية).",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSecondaryContainer,
                                    )
                                    Button(
                                        onClick = { changeSelection { userPickedMonth = true; month = latest } },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = "الانتقال لآخر شهر معتمد (${awardMonthLabel(latest)})",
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
                if (tab == 3 && selected != null) item {
                    if (admin) AwardPolicyEditor(profile, halaqa, track, revision, online, busy, onSaved = { message = "حُفظت نسخة المعايير. أعد الحساب لتطبيقها على المسودة."; revision++ })
                    else Text("لا تملك صلاحية تعديل المعايير.")
                }
                if (!loading && !staleDraft && snapshot != null && status != "unavailable" && tab in 0..2) {
                    if (staleCategoryCount > 0 && (admin || staff)) item {
                        StateNotice("تغيّرت الفئة الحالية لـ $staleCategoryCount من الطلاب بعد حساب النتائج — أعد الحساب لتحديث الترتيب.", "warning")
                    }
                    if (tab == 0) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                border = cardHairline(),
                                colors = CardDefaults.cardColors(containerColor = cs.surface),
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.hq_tile_trophy),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(48.dp),
                                        )
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = "ملخص النتائج",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = if (status == "approved") "نتائج معتمدة · ${trackLabel(track)}" else "مسودة · نتائج أولية · ${trackLabel(track)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AwardKpiTile("الطلاب الظاهرون", rows.size.toString(), Modifier.weight(1f), tone = "neutral")
                                        AwardKpiTile("المؤهلون", rows.count { it.optJSONObject("grade")?.optString("state") == "eligible" }.toString(), Modifier.weight(1f), tone = "success")
                                    }
                                    AwardKpiTile("المكرّمون", rows.count { it.optBoolean("winner") }.toString(), Modifier.fillMaxWidth(), tone = "gold")
                                    if (admin || staff) {
                                        val excludedCount = rows.count { it.optJSONObject("grade")?.optString("state") == "excluded" }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            AwardKpiTile("البيانات الناقصة", incompleteCount.toString(), Modifier.weight(1f), tone = if (incompleteCount > 0) "warning" else "neutral")
                                            AwardKpiTile("المستبعدون", excludedCount.toString(), Modifier.weight(1f), tone = if (excludedCount > 0) "danger" else "neutral")
                                        }
                                        if (incompleteCount > 0 && status == "draft") StateNotice("راجع البيانات الناقصة في تبويب الأهلية قبل الاعتماد.", "warning")
                                    }
                                }
                            }
                        }
                        if (admin && status == "approved") item {
                            val entitled = filtered.filter { it.optBoolean("certificate") && it.optBoolean("winner") }
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                border = cardHairline(),
                                colors = CardDefaults.cardColors(containerColor = cs.surface),
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.hq_tile_certificate),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.size(44.dp),
                                        )
                                        Text(
                                            text = "الشهادات المعتمدة للمستحقين الظاهرين (${entitled.size})",
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Button(
                                        enabled = writable && entitled.isNotEmpty(),
                                        onClick = { issueCertificates(entitled) },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) {
                                        Text("إصدار ${entitled.size} شهادة للمستحقين الظاهرين")
                                    }
                                }
                            }
                        }
                        if (admin || staff) item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(
                                    enabled = online && !busy && rows.isNotEmpty() && exportData == null,
                                    onClick = {
                                        exportData = AwardsV2Export.table(snapshot!!, filtered); xlsxLauncher.launch("Halaqati-awards-$month.xlsx")
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Excel")
                                }
                                OutlinedButton(
                                    enabled = online && !busy && rows.isNotEmpty() && exportData == null,
                                    onClick = {
                                        exportData = AwardsV2Export.table(snapshot!!, filtered); exportTitle = "تكريم ${awardMonthLabel(month)} · ${selected?.optString("name").orEmpty()}"; pdfLauncher.launch("Halaqati-awards-$month.pdf")
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("PDF")
                                }
                            }
                        }
                    } else {
                        item {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                label = { Text("البحث بالاسم") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                            )
                        }
                        item {
                            AwardSelection(
                                label = "الفئة",
                                selected = category,
                                choices = listOf("" to "كل الفئات") + categories.entries.filter { it.key.isNotBlank() }.map { it.key to it.value },
                                leadingIcon = Icons.Default.Category,
                                tone = "secondary",
                            ) { category = it }
                        }
                        if (tab == 2) item {
                            val filterTone = when (eligibilityFilter) {
                                "eligible" -> "primary"
                                "ineligible", "incomplete" -> "tertiary"
                                "excluded" -> "danger"
                                else -> "neutral"
                            }
                            AwardSelection(
                                label = "حالة الأهلية",
                                selected = eligibilityFilter,
                                choices = listOf("all" to "الجميع", "eligible" to "مؤهل", "ineligible" to "غير مستوفٍ", "incomplete" to "بيانات ناقصة", "excluded" to "مستبعد"),
                                leadingIcon = Icons.Default.Tune,
                                tone = filterTone,
                            ) { eligibilityFilter = it }
                        }
                        if (tab == 1) {
                            val groups = filtered.filter { it.optBoolean("winner") && it.optInt("rank") in 1..3 }.groupBy { nullableText(it, "category_id") }
                            items(groups.values.toList()) { group ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(24.dp),
                                    border = cardHairline(),
                                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                                ) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                                                .nourHeroFill(cs.primary)
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Text(
                                                    text = nullableText(group.first(), "category_name").ifBlank { "غير مصنف" },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = HalaqatiDesignColors.GoldCtaBg,
                                                    contentColor = HalaqatiDesignColors.GoldCtaInk,
                                                ) {
                                                    Text(
                                                        text = "${group.size} طالبًا",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                            Image(
                                                painter = painterResource(id = R.drawable.hq_divider_gold),
                                                contentDescription = null,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxWidth(0.55f).height(12.dp),
                                            )
                                        }
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            group.sortedBy { it.optInt("rank") }.forEach { row ->
                                                val rank = row.optInt("rank")
                                                val mismatch = categoryMismatchWarning(row)
                                                Surface(
                                                    onClick = { detail = row },
                                                    shape = RoundedCornerShape(16.dp),
                                                    color = cs.surfaceContainerLow,
                                                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                    ) {
                                                        AwardRankMedallion(rank)
                                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            Text(row.optString("name"), fontWeight = FontWeight.Bold, color = cs.onSurface)
                                                            Text(
                                                                text = "المركز $rank",
                                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                                color = cs.primary,
                                                            )
                                                            mismatch?.let { CategoryMismatchBadge(it) }
                                                        }
                                                        Text(
                                                            text = awardNum(row.optJSONObject("grade")?.optDouble("score") ?: Double.NaN),
                                                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = cs.primary,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val visibleRows = when {
                            tab == 1 -> filtered.filter { !it.isNull("rank") && !it.optBoolean("winner") }
                            eligibilityFilter != "all" -> filtered.filter { it.optJSONObject("grade")?.optString("state") == eligibilityFilter }
                            else -> filtered
                        }
                        if (visibleRows.isEmpty() && (tab != 1 || filtered.none { !it.isNull("rank") })) item {
                            Text(if (tab == 1) "لا يوجد ترتيب مؤهل حاليًا؛ راجع الأهلية." else "لا توجد نتائج مطابقة لهذا الاختيار.")
                        }
                        items(visibleRows) { row ->
                            val g = row.optJSONObject("grade") ?: JSONObject()
                            val state = g.optString("state")
                            val mismatch = categoryMismatchWarning(row)
                            Card(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { detail = row },
                                shape = RoundedCornerShape(16.dp),
                                border = cardHairline(),
                                colors = CardDefaults.cardColors(containerColor = cs.surface),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(row.optString("name"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                                        Text(
                                            text = awardNum(g.optDouble("score")),
                                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = cs.primary,
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        StatusPill(text = awardV2State(state), kind = awardStateKind(state))
                                        if (!row.isNull("rank")) {
                                            Text(
                                                text = "المركز ${row.optInt("rank")}",
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    mismatch?.let { CategoryMismatchBadge(it) }
                                    reasonText(g).takeIf { it.isNotBlank() }?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    detail?.let { row ->
        val grade = row.optJSONObject("grade") ?: JSONObject()
        val breakdown = grade.optJSONObject("breakdown") ?: JSONObject()
        val mismatch = categoryMismatchWarning(row)
        HalaqatiAlertDialog(onDismissRequest = { detail = null }, title = { Text(row.optString("name")) }, text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${awardV2State(grade.optString("state"))} · ${awardNum(grade.optDouble("score"))} / 100",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                )
                mismatch?.let { StateNotice(it, "warning") }
                awardMetricLabels.forEach { (key, label) -> breakdown.optJSONObject(key)?.let { item ->
                    Text(
                        text = "$label: ${awardNum(item.optDouble("value"))}٪ · ${awardNum(item.optDouble("points"))} / ${awardNum(item.optDouble("weight"))}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    )
                } }
                reasonText(grade).takeIf { it.isNotBlank() }?.let { Text(it) }
                if (status == "approved" && admin && row.optBoolean("certificate") && row.optBoolean("winner")) {
                    TextButton(
                        enabled = writable,
                        onClick = { detail = null; issueCertificates(listOf(row)) },
                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                    ) { Text("إصدار شهادة الطالب") }
                }
                if (status == "approved" && row.optBoolean("winner") && access in setOf("guardian","donor")) {
                    AwardContactPanel(access, row.optString("student_id"), halaqa, month, track, online)
                }
            }
        }, confirmButton = {
            TextButton(onClick = { detail = null }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إغلاق") }
        }, dismissButton = {
            if (writable && currentRun != null && (staff || admin && status == "draft")) TextButton(
                onClick = {
                    review = ReviewRequest(if (staff) "suggest" else if (grade.optString("state") == "excluded") "restore" else "exclude", row.optString("student_id")); reason = ""; detail = null
                },
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) { Text(if (staff) "اقتراح تصحيح" else if (grade.optString("state") == "excluded") "إلغاء الاستبعاد" else "استبعاد") }
        })
    }
    review?.let { req ->
        val isExceptionalApprove = req.action == "approve" && incompleteCount > 0
        HalaqatiAlertDialog(onDismissRequest = { review = null }, title = { Text(if (req.action == "approve") (if (isExceptionalApprove) "اعتماد استثنائي للنتائج" else "اعتماد نتائج الشهر") else "تأكيد العملية") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (req.action == "approve") Text(
                    text = "${awardMonthLabel(month)} · ${rows.size} طالبًا · ${rows.count { it.optBoolean("winner") }} مكرّمًا",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                )
                if (isExceptionalApprove) StateNotice(
                    "يوجد ${incompleteCount} طالبًا لديهم بيانات ناقصة غير مستبعدين. اكتب سبب الاعتماد الاستثنائي للمتابعة.",
                    "warning",
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(if (isExceptionalApprove) "سبب الاعتماد الاستثنائي" else "السبب") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }, confirmButton = {
            TextButton(
                enabled = writable && (req.action != "approve" || approvalReady) && reason.trim().length in 3..1000,
                onClick = { review = null; perform(req.action, req.student, reason.trim()) },
                modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            ) { Text("تأكيد") }
        }, dismissButton = {
            TextButton(onClick = { review = null }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) { Text("إلغاء") }
        })
    }
}

@Composable
private fun AwardPolicyEditor(profile: Profile, halaqa: String, track: String, revision: Int, online: Boolean, parentBusy: Boolean, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    val repo = AppGraph.repo
    var global by remember(halaqa, track) { mutableStateOf(false) }
    val target = if (global) null else halaqa
    val draftExit = com.mohammedsamir.halaqati.ui.navigation.LocalDraftExitGuard.current
    var payload by remember(profile.id, target, track, revision, online) { mutableStateOf<JSONObject?>(null) }
    var error by remember(profile.id, target, track, revision) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val keys = when (track) {
        "general_hifz" -> listOf("hifz","sard","attendance","behavior","quality","exam","education")
        "tathbit" -> listOf("tathbit","attendance","behavior","quality","exam","education")
        "program" -> listOf("attendance","behavior","quality","exam","education")
        else -> listOf(track)
    }
    val required = when (track) { "general_hifz" -> setOf("hifz","sard"); "tathbit" -> setOf("tathbit"); else -> emptySet() }
    var weights by remember(payload, track) { mutableStateOf(keys.associateWith { key -> payload?.optJSONObject("policy")?.optJSONObject("weights")?.optInt(key,0)?.toString() ?: "0" }) }
    var thresholds by remember(payload, track) { mutableStateOf(keys.associateWith { key -> payload?.optJSONObject("policy")?.optJSONObject("minimums")?.let { nullableText(it,key) }.orEmpty() }) }
    var absences by remember(payload) { mutableStateOf(payload?.optJSONObject("policy")?.let { nullableText(it,"max_absences") }.orEmpty()) }
    var winners by remember(payload) { mutableStateOf(payload?.optJSONObject("policy")?.let { nullableText(it,"winner_count") }?.ifBlank { "3" } ?: "3") }
    var certificates by remember(payload) { mutableStateOf(payload?.optJSONObject("policy")?.let { nullableText(it,"certificate_count") }.orEmpty()) }
    LaunchedEffect(profile.id, target, track, revision, online) {
        payload = null; error = null
        runCatchingCancellable { withContext(Dispatchers.IO) { repo.awardV2Policy(target, track) } }
            .onSuccess { payload = it }.onFailure { error = awardErrorText(it, "تعذر تحميل المعايير") }
    }
    val baseline = payload?.optJSONObject("policy")
    val initialWeights = keys.associateWith { key -> baseline?.optJSONObject("weights")?.optInt(key,0)?.toString() ?: "0" }
    val initialThresholds = keys.associateWith { key -> baseline?.optJSONObject("minimums")?.let { nullableText(it,key) }.orEmpty() }
    val dirty = payload != null && (weights != initialWeights || thresholds != initialThresholds ||
        absences != baseline?.let { nullableText(it,"max_absences") }.orEmpty() ||
        winners != (baseline?.let { nullableText(it,"winner_count") }?.ifBlank { "3" } ?: "3") ||
        certificates != baseline?.let { nullableText(it,"certificate_count") }.orEmpty())
    com.mohammedsamir.halaqati.ui.navigation.RegisterDraftExit(dirty, busy)
    fun switchScope(next: Boolean) {
        if (next == global || busy) return
        if (draftExit != null) draftExit.request { global = next } else global = next
    }
    val total = weights.values.sumOf { it.toIntOrNull() ?: 0 }
    val valid = weights.values.all { (it.toIntOrNull() ?: -1) in 0..100 } && total == 100 &&
        thresholds.all { (k,v) -> if (v.isBlank()) k !in required else v.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..100.0 } == true } &&
        (absences.toIntOrNull() ?: -1) in 0..1000 && (winners.toIntOrNull() ?: -1) in 1..1000 &&
        certificates.toIntOrNull()?.let { it in 0..(winners.toIntOrNull() ?: -1) } == true
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (PlatformOwnerState.isOwner) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProFilterChip(!global, { switchScope(false) }, "الحلقة")
            ProFilterChip(global, { switchScope(true) }, "عام")
        }
        error?.let { StateNotice(it,"warning") }
        if (payload == null) { if (error == null) LoadingSkeleton(rows = 2); return@Column }
        Text("مجموع الأوزان: $total / 100", style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
        Text("الحد الفارغ يعني عدم اشتراطه، باستثناء الخطط المطلوبة للمسار. البيانات غير المرصودة لا تُقدّر تلقائيًا.", style = MaterialTheme.typography.bodySmall)
        keys.forEach { key ->
            Text(awardMetricLabels[key] ?: key, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = weights[key].orEmpty(), onValueChange = { weights = weights + (key to it.take(3)) }, label = { Text("الوزن") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
                OutlinedTextField(value = thresholds[key].orEmpty(), onValueChange = { thresholds = thresholds + (key to it.take(6)) }, label = { Text("حد التأهل") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), enabled = online && !busy && !parentBusy)
            }
        }
        OutlinedTextField(value = absences, onValueChange = { absences = it.take(4) }, label = { Text("أقصى غياب دون عذر") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
        OutlinedTextField(value = winners, onValueChange = { winners = it.take(4) }, label = { Text("عدد المكرمين") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
        OutlinedTextField(value = certificates, onValueChange = { certificates = it.take(4) }, label = { Text("عدد المستحقين للشهادات") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), enabled = online && !busy && !parentBusy)
        Button(
            enabled = online && valid && !busy && !parentBusy,
            shape = CircleShape,
            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
            onClick = {
                val p = JSONObject().put("weights", JSONObject().apply { weights.forEach { (k,v) -> put(k,v.toInt()) } })
                    .put("minimums", JSONObject().apply { thresholds.filterValues { it.isNotBlank() }.forEach { (k,v) -> put(k,v.toDouble()) } })
                    .put("max_absences", absences.toInt()).put("winner_count", winners.toInt()).put("certificate_count", certificates.toInt())
                val expected = nullableLong(payload, "local_version")
                busy = true
                scope.launch {
                    runCatchingCancellable { withContext(Dispatchers.IO) { repo.saveAwardV2Policy(target, track, p, expected) } }
                        .onSuccess { onSaved() }.onFailure { error = awardErrorText(it, "تعذر حفظ المعايير") }
                    busy = false
                }
            },
        ) { Text("حفظ المعايير") }
    }
}
