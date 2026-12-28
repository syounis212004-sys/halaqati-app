@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.mohammedsamir.halaqati.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.contestV2AllowsStaleRead
import com.mohammedsamir.halaqati.ui.components.HalaqatiDatePickerDialog
import com.mohammedsamir.halaqati.ui.components.NourHeroColors
import com.mohammedsamir.halaqati.ui.components.NourStar
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.LocalHalaqatiSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

private val prayers = linkedMapOf("fajr" to "الفجر","dhuhr" to "الظهر","asr" to "العصر","maghrib" to "المغرب","isha" to "العشاء")
private val scopes = linkedMapOf("halaqa" to "حلقة","multiple_halaqas" to "عدة حلقات","center" to "مركز","association" to "جمعية")
private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings() = (0 until length()).map { getString(it) }.toSet()

/** Draft metadata is private to the active account. Server authorization is repeated at submission. */
@Composable
internal fun PrayerCompetitionSetupScreen(onBack: () -> Unit, onCreated: () -> Unit) {
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    val online by AppGraph.connectivity.online.collectAsState()
    // The operation payload must survive rotation. A submitted payload loaded from Room always wins.
    var draft by rememberSaveable(stateSaver = Saver<JSONObject, String>(save = { it.toString() }, restore = { JSONObject(it) })) {
        mutableStateOf(JSONObject())
    }
    var options by remember { mutableStateOf(JSONObject()) }
    var roster by remember { mutableStateOf(JSONObject()) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var dateField by rememberSaveable { mutableStateOf<String?>(null) }
    val spacing = LocalHalaqatiSpacing.current
    var busy by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var rosterLoading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var mosquesInput by rememberSaveable { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }
    var canSubmitOnline by remember { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    val meta = draft.optJSONObject("p_meta") ?: JSONObject()
    val rules = draft.optJSONObject("p_rules") ?: JSONObject()
    val kind = draft.optString("p_scope_kind","halaqa")
    val ids = draft.optJSONArray("p_scope_ids")?.strings().orEmpty()
    val selected = draft.optJSONArray("p_student_ids")?.strings()
    val chosenPrayers = rules.optJSONArray("prayers")?.strings().orEmpty()
    val submitted = draft.optBoolean("_submitted")
    fun edit(key: String, value: Any) { draft = JSONObject(draft.toString()).put(key,value) }
    fun editPart(part: String, key: String, value: Any) {
        val copy = JSONObject(draft.toString())
        val obj = copy.optJSONObject(part) ?: JSONObject()
        obj.put(key,value)
        draft = copy.put(part,obj)
    }
    fun persist(back: Boolean = false) {
        if (submitted) { if (back) onBack(); return }
        busy = true
        scope.launch {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2SaveDraft(draft) } }
                .onSuccess { if (back) onBack() else step++ }
                .onFailure { message = "تعذر حفظ المسودة محليًا" }
            busy = false
        }
    }
    BackHandler { if (!busy && ready && !permissionDenied) persist(true) else if (!busy) onBack() }
    LaunchedEffect(retry, online) {
        busy = true
        canSubmitOnline = false
        message = null
        if (!ready) {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Draft() } }.onSuccess { saved ->
                if (saved != null && (saved.optBoolean("_submitted") || !draft.has("p_op_id"))) {
                    draft = saved
                    mosquesInput = draft.optJSONObject("p_rules")?.optJSONArray("approved_mosques")?.strings()?.joinToString("، ").orEmpty()
                }
                ready = draft.has("p_op_id")
                if (draft.optBoolean("_submitted")) step = 2
            }.onFailure { message = "تعذر فتح المسودة المحلية." }
        }
        if (online) {
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Setup() } }.onSuccess { available ->
                options = available
                canSubmitOnline = available.optBoolean("can_create")
                permissionDenied = !canSubmitOnline
                if (permissionDenied) message = "لا يملك هذا الحساب صلاحية إنشاء المسابقة."
                if (!ready && canSubmitOnline) {
                    val today = LocalDate.now(ZoneId.of("Asia/Gaza"))
                    draft = JSONObject().put("p_op_id", UUID.randomUUID().toString())
                        .put("p_meta", JSONObject()).put("p_scope_kind", "halaqa").put("p_scope_ids", JSONArray())
                        .put("p_student_ids", JSONObject.NULL).put("p_rules", JSONObject()
                            .put("starts_on", today.toString()).put("ends_on", today.plusDays(39).toString())
                            .put("timezone", "Asia/Gaza").put("prayers", JSONArray(listOf("fajr")))
                            .put("excuse_policy", "keep_in_denom").put("tie_policy", "shared_rank")
                            .put("winners_count", 3).put("initial_grace_days", 7).put("edit_grace_days", 3)
                            .put("review_hours", 72).put("show_rank_to_guardian", false))
                    mosquesInput = ""
                    step = 0
                    preview = false
                    ready = true
                }
            }.onFailure { failure ->
                if (!contestV2AllowsStaleRead(failure)) {
                    permissionDenied = true
                    options = JSONObject()
                    roster = JSONObject()
                }
                message = if (ready && !permissionDenied) "تعذر التحقق من الصلاحيات الآن. يمكنك حفظ المسودة، والإرسال يحتاج اتصالًا." else "تعذر تحميل صلاحية الإنشاء."
            }
        } else {
            message = if (ready && !permissionDenied) "دون اتصال · يمكنك حفظ المسودة على الجهاز؛ الإرسال يحتاج اتصالًا."
                else "يلزم الاتصال للتحقق من صلاحية إنشاء مسابقة جديدة."
        }
        busy = false
    }
    LaunchedEffect(step > 0, kind, ids, submitted, canSubmitOnline, retry) {
        if (step > 0 && ids.isNotEmpty() && !submitted && canSubmitOnline) {
            rosterLoading = true
            runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Setup(kind, ids.sorted()) } }
                .onSuccess { roster = it }
                .onFailure {
                    if (!contestV2AllowsStaleRead(it)) roster = JSONObject()
                    message = "تعذر تحميل المشاركين ضمن النطاق."
                }
            rosterLoading = false
        } else rosterLoading = false
    }
    val dateStart = runCatching { LocalDate.parse(rules.optString("starts_on")) }.getOrNull()
    val dateEnd = runCatching { LocalDate.parse(rules.optString("ends_on")) }.getOrNull()
    val validDates = dateStart != null && dateEnd != null && !dateEnd.isBefore(dateStart) && !dateEnd.isAfter(dateStart.plusDays(364))
    val validInformation = chosenPrayers.isNotEmpty() &&
        meta.optString("name").trim().length in 3..80 && meta.optString("title").trim().length in 3..120 &&
        meta.optString("conditions").trim().length in 10..2000 && meta.optString("reward").trim().length in 3..500 && validDates
    val validScope = ids.isNotEmpty() && ids.size <= 500 && (kind == "multiple_halaqas" || ids.size == 1)
    val validParticipants = !rosterLoading && roster.optInt("participant_count") > 0 && (selected == null || selected.isNotEmpty())
    val validRules = chosenPrayers.isNotEmpty() && rules.optInt("initial_grace_days",-1) in 0..365 &&
        rules.optInt("edit_grace_days",-1) in 0..365 && rules.optInt("review_hours",-1) in 1..8760 &&
        rules.optInt("winners_count",-1) in 1..5000 &&
        listOf("min_rate","min_coverage").all { !rules.has(it) || rules.isNull(it) || rules.optInt(it,-1) in 0..100 } &&
        (rules.isNull("late_join_until") || runCatching { LocalDate.parse(rules.getString("late_join_until")) }.getOrNull()
            ?.let { dateStart != null && dateEnd != null && it in dateStart..dateEnd } == true)
    val valid = if (submitted) true else when (step) {
        0 -> validInformation
        1 -> validScope && validParticipants
        else -> validInformation && validScope && validParticipants && validRules
    }
    dateField?.let { field ->
        val initial = runCatching { LocalDate.parse(rules.optString(field)) }.getOrNull()
            ?: dateStart ?: LocalDate.now(ZoneId.of("Asia/Gaza"))
        HalaqatiDatePickerDialog(initial, when (field) {
            "starts_on" -> "تاريخ البداية"
            "ends_on" -> "تاريخ النهاية"
            else -> "آخر موعد للانضمام المتأخر"
        }, { dateField = null }) { chosen ->
            dateField = null
            editPart("p_rules", field, chosen.toString())
        }
    }
    Column(Modifier.fillMaxSize()) {
        val stepTitles = listOf("المعلومات والصلوات", "النطاق والمشاركون", "القواعد والمراجعة")
        val missingStep0 = buildList {
            if (meta.optString("name").trim().length < 3) add("اسم المسابقة (3 أحرف على الأقل)")
            if (meta.optString("title").trim().length < 3) add("العنوان (3 أحرف على الأقل)")
            if (meta.optString("conditions").trim().length < 10) add("الشروط (10 أحرف على الأقل)")
            if (meta.optString("reward").trim().length < 3) add("الجوائز (3 أحرف على الأقل)")
            if (!validDates) add("مدة صالحة (1–365 يومًا)")
            if (chosenPrayers.isEmpty()) add("صلاة واحدة على الأقل")
        }
        CompetitionEmeraldHeader(
            title = if (ready && !permissionDenied) stepTitles[step] else "إنشاء مسابقة صلاة",
            subtitle = if (ready && !permissionDenied) "إعداد مسابقة صلاة جديدة" else null,
            badgeText = if (ready && !permissionDenied) "خطوة ${step + 1} من 3" else null,
            badgeStatusKey = "pending",
            iconRes = R.drawable.ic_halaqati_mosque,
            subtitleIcon = null,
            onBack = { if (!busy) { if (ready && !permissionDenied) persist(true) else onBack() } },
            onRefresh = { if (!busy) retry++ },
        )
        if (ready && !permissionDenied) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "تقدم الإعداد",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (!submitted) {
                        TextButton(
                            enabled = !busy,
                            onClick = { discardDialog = true },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("حذف المسودة", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    } else if (canSubmitOnline) {
                        TextButton(
                            enabled = !busy,
                            onClick = { discardDialog = true },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("تعديل الطلب", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { i ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(6.dp)
                                .background(
                                    color = when {
                                        i < step -> MaterialTheme.colorScheme.primary
                                        i == step -> HalaqatiDesignColors.AntiqueGold
                                        else -> MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                ),
                        )
                    }
                }
            }
        }
        if (discardDialog) AlertDialog(
            onDismissRequest = { if (!busy) discardDialog = false },
            title = { Text(if (submitted) "التحقق من الطلب قبل تعديله" else "حذف المسودة؟") },
            text = { Text(if (submitted) "سيتحقق الخادم من عدم إنشاء المسابقة. إذا أُنشئت، ستعود إلى قائمة الطلبات دون إنشاء نسخة أخرى." else "ستحذف هذه المسودة المحلية فقط.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        runCatchingCancellable {
                            withContext(Dispatchers.IO) {
                                val op = draft.getString("p_op_id")
                                if (submitted) repo.contestV2EditSubmittedDraft(op)
                                else { repo.contestV2DiscardUnsentDraft(op); JSONObject().put("status", "discarded") }
                            }
                        }.onSuccess { result ->
                            discardDialog = false
                            if (result.optString("status") == "abandoned") { ready = false; retry++ }
                            else if (result.optString("status") == "submitted") onCreated()
                            else onBack()
                        }.onFailure { message = it.message ?: "تعذر التحقق من المسودة" }
                        busy = false
                    }
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { discardDialog = false }, enabled = !busy) { Text("إلغاء") } },
        )
        message?.let { com.mohammedsamir.halaqati.ui.components.StateNotice(it, "danger", modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        if (busy || rosterLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        key(step, preview) {
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (ready && !permissionDenied) when (step) {
                    0 -> {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    listOf(
                                        "name" to "اسم المسابقة *",
                                        "title" to "العنوان الفرعي / الوصف *",
                                        "conditions" to "الشروط * (10 أحرف على الأقل)",
                                        "reward" to "الجوائز والتكريم *",
                                    ).forEach { (k, v) ->
                                        OutlinedTextField(
                                            value = meta.optString(k),
                                            onValueChange = { editPart("p_meta", k, it) },
                                            label = { Text(v) },
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = k in setOf("name", "title"),
                                            minLines = if (k == "conditions") 2 else 1,
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                                        )
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CompetitionDateTile("تاريخ البداية *", rules.optString("starts_on"), Modifier.weight(1f)) { dateField = "starts_on" }
                                        CompetitionDateTile("تاريخ النهاية *", rules.optString("ends_on"), Modifier.weight(1f)) { dateField = "ends_on" }
                                    }
                                    if (!validDates) Text("اختر مدة بين يوم واحد و365 يومًا.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CompetitionSetupHeading("الصلوات المطلوبة *")
                                    val isFajrOnly = chosenPrayers == setOf("fajr")
                                    val isAllFive = chosenPrayers.size == prayers.size
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (isFajrOnly) {
                                            Button(onClick = { editPart("p_rules", "prayers", JSONArray(listOf("fajr"))) }, modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                                                Text("فرسان الفجر", fontWeight = FontWeight.Bold, maxLines = 1)
                                            }
                                        } else {
                                            OutlinedButton(onClick = { editPart("p_rules", "prayers", JSONArray(listOf("fajr"))) }, modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                                                Text("فرسان الفجر", maxLines = 1)
                                            }
                                        }
                                        if (isAllFive) {
                                            Button(onClick = { editPart("p_rules", "prayers", JSONArray(prayers.keys.toList())) }, modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                                                Text("الصلوات الخمس", fontWeight = FontWeight.Bold, maxLines = 1)
                                            }
                                        } else {
                                            OutlinedButton(onClick = { editPart("p_rules", "prayers", JSONArray(prayers.keys.toList())) }, modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget), shape = RoundedCornerShape(999.dp)) {
                                                Text("الصلوات الخمس", maxLines = 1)
                                            }
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        prayers.entries.forEach { (k, v) ->
                                            val active = k in chosenPrayers
                                            Surface(
                                                onClick = {
                                                    editPart("p_rules", "prayers", JSONArray((if (!active) chosenPrayers + k else chosenPrayers - k).sorted()))
                                                },
                                                modifier = Modifier.weight(1f).heightIn(min = 58.dp),
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                            ) {
                                                Column(
                                                    Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 2.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center,
                                                ) {
                                                    Text(v, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                                    Text(
                                                        if (active) "مختارة ✓" else "—",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = if (missingStep0.isEmpty()) MaterialTheme.colorScheme.primaryContainer else HalaqatiDesignColors.GoldSoft,
                                border = BorderStroke(
                                    1.dp,
                                    if (missingStep0.isEmpty()) MaterialTheme.colorScheme.primary else HalaqatiDesignColors.AntiqueGold,
                                ),
                            ) {
                                Text(
                                    if (missingStep0.isEmpty()) "حالة التحقق: جميع الحقول المطلوبة مكتملة، تم تفعيل زر «التالي» تلقائيًا."
                                    else "لتفعيل زر «التالي» أكمل: " + missingStep0.joinToString(" · "),
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (missingStep0.isEmpty()) MaterialTheme.colorScheme.onPrimaryContainer else HalaqatiDesignColors.Gold,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    1 -> {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CompetitionSetupHeading("1. حدد مستوى النطاق")
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        scopes.entries.forEach { (k, v) ->
                                            val isSelected = kind == k
                                            Surface(
                                                onClick = {
                                                    if (kind != k) {
                                                        roster = JSONObject()
                                                        draft = JSONObject(draft.toString()).put("p_scope_kind", k).put("p_scope_ids", JSONArray()).put("p_student_ids", JSONObject.NULL)
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                            ) {
                                                Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                                                    Text(v, style = MaterialTheme.typography.labelMedium, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            val source = when (kind) { "center" -> "centers"; "association" -> "associations"; else -> "halaqas" }
                            val scopeRows = options.optJSONArray(source)?.objects().orEmpty()
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        CompetitionSetupHeading("2. اختر ${scopes[kind].orEmpty()}")
                                        Spacer(Modifier.weight(1f))
                                        if (ids.isNotEmpty()) {
                                            Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                                Text("تم التحديد (${ids.size})", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                            }
                                        }
                                    }
                                    scopeRows.forEach { row ->
                                        val id = row.getString("id")
                                        val isPicked = id in ids
                                        Surface(
                                            onClick = {
                                                val chosen = if (isPicked) ids - id else if (kind == "multiple_halaqas") ids + id else setOf(id)
                                                roster = JSONObject()
                                                draft = JSONObject(draft.toString()).put("p_scope_ids", JSONArray(chosen.sorted())).put("p_student_ids", JSONObject.NULL)
                                            },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(1.dp, if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                        ) {
                                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = isPicked, onCheckedChange = null)
                                                Text(row.optString("name"), modifier = Modifier.padding(start = 10.dp), fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CompetitionSetupHeading("3. المشاركون المؤهلون (${roster.optInt("participant_count")})")
                                    if (ids.isEmpty()) {
                                        Text("اختر النطاق أعلاه أولًا لعرض المشاركين المؤهلين.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        CompetitionCheckRow("تحديد جميع المشاركين", selected == null, enabled = !roster.optBoolean("all_only")) { checked ->
                                            edit("p_student_ids", if (checked) JSONObject.NULL else JSONArray())
                                        }
                                        if (!roster.optBoolean("all_only") && selected != null) {
                                            roster.optJSONArray("students")?.objects().orEmpty().forEach { student ->
                                                val id = student.getString("id")
                                                CompetitionCheckRow(student.optString("name"), id in selected) { checked ->
                                                    edit("p_student_ids", JSONArray((if (checked) selected + id else selected - id).sorted()))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (!submitted && !preview) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CompetitionSetupHeading("التكريم والأهلية")
                                        listOf("winners_count" to "عدد المكرمين", "min_rate" to "الحد الأدنى للنسبة (اختياري)", "min_coverage" to "الحد الأدنى للتغطية (اختياري)").forEach { (k, v) ->
                                            OutlinedTextField(
                                                if (rules.isNull(k)) "" else rules.optString(k),
                                                { editPart("p_rules", k, if (it.isBlank() && k != "winners_count") JSONObject.NULL else it) },
                                                label = { Text(v) },
                                                modifier = Modifier.fillMaxWidth(),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                                            )
                                        }
                                        listOf("shared_rank" to "مراكز مشتركة", "streak_then_shared" to "الأطول استمرارًا ثم التعادل", "rate_then_shared" to "النسبة ثم التعادل").forEach { (k, v) ->
                                            CompetitionRadioRow(v, rules.optString("tie_policy") == k) { editPart("p_rules", "tie_policy", k) }
                                        }
                                        CompetitionCheckRow("إظهار ترتيب الابن لولي الأمر", rules.optBoolean("show_rank_to_guardian")) { editPart("p_rules", "show_rank_to_guardian", it) }
                                        CompetitionCheckRow("شهادات إنجاز للمؤهلين", rules.optBoolean("achievement_certificates")) { editPart("p_rules", "achievement_certificates", it) }
                                    }
                                }
                            }
                            item {
                                OutlinedButton(onClick = { advanced = !advanced }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                                    Text(if (advanced) "إخفاء إعدادات الرصد الإضافية" else "إعدادات الرصد والأعذار والانضمام المتأخر")
                                }
                            }
                            if (advanced) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CompetitionSetupHeading("الرصد والأعذار")
                                            OutlinedTextField(
                                                mosquesInput,
                                                { raw ->
                                                    mosquesInput = raw
                                                    val names = raw.split('،', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                                                    editPart("p_rules", "approved_mosques", if (names.isEmpty()) JSONObject.NULL else JSONArray(names))
                                                },
                                                label = { Text("المساجد المعتمدة") },
                                                supportingText = { Text("اتركه فارغًا للسماح بأي مسجد") },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                                            )
                                            listOf("keep_in_denom" to "احتساب العذر دون نقطة", "exclude_from_denom" to "استبعاد العذر من المقام").forEach { (k, v) ->
                                                CompetitionRadioRow(v, rules.optString("excuse_policy") == k) { editPart("p_rules", "excuse_policy", k) }
                                            }
                                            listOf("initial_grace_days" to "مهلة الرصد بالأيام", "edit_grace_days" to "مهلة التعديل بالأيام", "review_hours" to "مدة المراجعة بالساعات").forEach { (k, v) ->
                                                OutlinedTextField(
                                                    rules.optString(k),
                                                    { editPart("p_rules", k, it) },
                                                    label = { Text(v) },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                    singleLine = true,
                                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                                                )
                                            }
                                            CompetitionDateField("آخر موعد للانضمام المتأخر", if (rules.isNull("late_join_until")) "غير مفعّل" else rules.optString("late_join_until")) {
                                                dateField = "late_join_until"
                                            }
                                            if (!rules.isNull("late_join_until")) TextButton(onClick = { editPart("p_rules", "late_join_until", JSONObject.NULL) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("إلغاء الانضمام المتأخر") }
                                        }
                                    }
                                }
                            }
                            if (!validRules) item { Text("راجع حدود التكريم ومهل الرصد والموعد المتأخر ضمن مدة المسابقة.", color = MaterialTheme.colorScheme.error) }
                        } else {
                            item {
                                CompetitionHeroCrownCard(
                                    title = meta.optString("name"),
                                    crownColor = MaterialTheme.colorScheme.primary,
                                    borderColor = HalaqatiDesignColors.AntiqueGold,
                                    iconRes = R.drawable.ic_halaqati_mosque,
                                    badgeText = "ملخص الطلب",
                                    badgeStatusKey = "pending",
                                ) {
                                    Text(
                                        "المدة الموحّدة: ${rules.optString("starts_on")} ← ${rules.optString("ends_on")}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text("الصلوات: ${chosenPrayers.joinToString("، ") { prayers[it].orEmpty() }}", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "النطاق والمشاركون: ${scopes[kind]} (${ids.size}) · ${selected?.size ?: "الجميع"}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Text("الشروط: ${meta.optString("conditions")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "التكريم: ${meta.optString("reward")} · عدد المكرمين: ${rules.optString("winners_count")}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CompetitionSetupHeading("المهل والضوابط المعتمدة")
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf(
                                                "مهلة الرصد (أيام)" to rules.optString("initial_grace_days"),
                                                "مهلة التعديل (أيام)" to rules.optString("edit_grace_days"),
                                                "المراجعة (ساعات)" to rules.optString("review_hours"),
                                            ).forEach { (lbl, value) ->
                                                Surface(
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                ) {
                                                    Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                                        Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = HalaqatiDesignColors.GoldSoft,
                                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                ) {
                                    Text(
                                        if (submitted) "طلب محفوظ للإعادة بنفس المعرّف؛ لا يُنشأ طلب آخر." else "لن تُنشر المسابقة قبل اعتماد مسؤول النظام.",
                                        modifier = Modifier.padding(12.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HalaqatiDesignColors.Gold,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                if (ready && !permissionDenied && step > 0 && !submitted) {
                    OutlinedButton(
                        onClick = { if (preview) preview = false else step-- },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    ) { Text(if (preview) "تعديل القواعد" else "السابق") }
                } else if (ready && !submitted && !permissionDenied) {
                    OutlinedButton(
                        onClick = { persist(true) },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    ) { Text("حفظ كمسودة") }
                }
                Button(
                    onClick = {
                        message = null
                        if (step < 2) persist()
                        else if (!submitted && !preview) preview = true
                        else {
                            busy = true
                            scope.launch {
                                val request = JSONObject(draft.toString()).apply {
                                    remove("_submitted")
                                    val r = getJSONObject("p_rules")
                                    listOf("winners_count", "initial_grace_days", "edit_grace_days", "review_hours", "min_rate", "min_coverage").forEach { k -> if (r.has(k) && !r.isNull(k)) r.put(k, r.getString(k).toInt()) }
                                }
                                draft = JSONObject(request.toString()).put("_submitted", true)
                                runCatchingCancellable { withContext(Dispatchers.IO) { repo.contestV2Create(request) } }
                                    .onSuccess { onCreated() }.onFailure { message = "لم يتأكد إرسال الطلب. أعد المحاولة بنفس الطلب." }
                                busy = false
                            }
                        }
                    },
                    enabled = ready && !permissionDenied && valid && !busy && (!(submitted || preview) || (online && canSubmitOnline)),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                ) {
                    Text(
                        when {
                            submitted || preview -> "إرسال للاعتماد ✓"
                            step == 2 -> "مراجعة الطلب"
                            step == 0 -> "التالي: النطاق والمشاركون"
                            else -> "التالي: القواعد والمراجعة"
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(76.dp))
        }
    }
}

@Composable
private fun OrnateSetupIconMedallion(
    gradientColors: List<Color>,
    ringColor: Color = HalaqatiDesignColors.AntiqueGold,
    iconTint: Color = Color.White,
    iconVector: ImageVector? = null,
    iconRes: Int? = null,
    sizeDp: Dp = 32.dp,
    iconSizeDp: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(Brush.linearGradient(gradientColors)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, ringColor),
        ) {
            Box(contentAlignment = Alignment.Center) {
                when {
                    iconRes != null -> Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizeDp),
                    )
                    iconVector != null -> Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(iconSizeDp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ManagementSectionHeader(
    title: String,
    iconVector: ImageVector? = null,
    iconRes: Int? = null,
    count: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val emeraldGradient = remember(colors.primary) { NourHeroColors.stops(colors.primary) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OrnateSetupIconMedallion(
            gradientColors = emeraldGradient,
            ringColor = HalaqatiDesignColors.AntiqueGold,
            iconTint = Color.White,
            iconVector = iconVector,
            iconRes = iconRes,
            sizeDp = 28.dp,
            iconSizeDp = 15.dp,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun CompetitionDateTile(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val emeraldGradient = remember(colors.primary) { NourHeroColors.stops(colors.primary) }
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(PatternLevel.Subtle, colors.primary)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OrnateSetupIconMedallion(
                gradientColors = emeraldGradient,
                ringColor = HalaqatiDesignColors.AntiqueGold,
                iconTint = Color.White,
                iconVector = Icons.Default.CalendarToday,
                sizeDp = 32.dp,
                iconSizeDp = 16.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CompetitionSetupHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
}

@Composable
private fun CompetitionDateField(label: String, value: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget), shape = RoundedCornerShape(14.dp)) {
        Text("$label: $value", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun CompetitionCheckRow(label: String, checked: Boolean, enabled: Boolean = true, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChecked),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Text(label, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun CompetitionRadioRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 12.dp))
    }
}

private data class ManagementCommand(val title: String, val reasonRequired: Boolean, val execute: (String,String)->JSONObject)

@Composable
internal fun PrayerCompetitionManagementScreen(contest: JSONObject, onBack: () -> Unit) {
    val repo=AppGraph.repo
    val scope=rememberCoroutineScope()
    val online by AppGraph.connectivity.online.collectAsState()
    val spacing = LocalHalaqatiSpacing.current
    var dateField by rememberSaveable { mutableStateOf<String?>(null) }
    val id=contest.getString("id")
    val owner=contest.optBoolean("can_manage")
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf(JSONObject()) }
    var corrections by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var next by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var command by remember { mutableStateOf<ManagementCommand?>(null) }
    var staffId by remember { mutableStateOf("") }
    var halaqaId by remember { mutableStateOf("") }
    var prayerSet by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mosques by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedMosqueIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showAddMosqueDialog by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf(contest.optString("starts_on")) }
    var until by remember { mutableStateOf(contest.optString("ends_on")) }
    var day by remember { mutableStateOf(contest.optString("server_day")) }
    val validWindow = runCatching {
        val a=LocalDate.parse(from);val b=LocalDate.parse(until)
        a<=b && a>=LocalDate.parse(contest.getString("starts_on")) && b<=LocalDate.parse(contest.getString("ends_on"))
    }.getOrDefault(false)
    BackHandler(enabled = !busy && command == null && dateField == null && !showAddMosqueDialog, onBack = onBack)
    dateField?.let { field ->
        val value = when (field) { "from" -> from; "until" -> until; else -> day }
        val initial = runCatching { LocalDate.parse(value) }.getOrElse { LocalDate.now(ZoneId.of("Asia/Gaza")) }
        HalaqatiDatePickerDialog(initial, "اختر تاريخ الإجراء", { dateField = null }) { selected ->
            when (field) { "from" -> from = selected.toString(); "until" -> until = selected.toString(); else -> day = selected.toString() }
            dateField = null
        }
    }
    LaunchedEffect(tick,tab,online) {
        loading=true
        message=null
        data=JSONObject();corrections=emptyList();next=null
        if (tab == 2) {
            val cachedMosques = runCatchingCancellable {
                withContext(Dispatchers.IO) { repo.mosquesListCached() }
            }.getOrDefault(emptyList())
            mosques = cachedMosques.filter { it.optBoolean("active", true) }
        }
        if (!online) { loading = false; return@LaunchedEffect }
        runCatchingCancellable { withContext(Dispatchers.IO) {
            if(tab==0) repo.contestV2Corrections(id) else repo.contestV2Manage(id)
        } }.onSuccess {
            if(tab==0) {
                corrections=it.getJSONArray("rows").objects()
                next=it.optString("next_after").takeUnless { token->token.isBlank()||token=="null" }
            } else data=it
        }.onFailure { message="تعذر تحميل الإدارة؛ تحقق من صلاحياتك والاتصال." }
        if (tab == 2) {
            val remoteMosques = runCatchingCancellable {
                withContext(Dispatchers.IO) { repo.mosquesList(forceRefresh = true) }
            }.getOrNull()
            if (remoteMosques != null) {
                mosques = remoteMosques.filter { it.optBoolean("active", true) }
            }
        }
        loading=false
    }
    fun selectAction(title: String, reason: Boolean, execute: (String,String)->JSONObject) {
        command=ManagementCommand(title,reason,execute)
    }
    val mosqueNameById = remember(mosques) {
        mosques.mapNotNull { m ->
            val mid = m.optString("id").takeUnless { it.isBlank() || it == "null" }
            val mname = m.optString("name").takeUnless { it.isBlank() || it == "null" }
            if (mid != null && mname != null) mid to mname else null
        }.toMap()
    }
    Column(Modifier.fillMaxSize()) {
        val activeTabBadge = if (!owner) "متابعة" else when (tab) {
            0 -> "التصحيحات"
            1 -> "المشاركون"
            2 -> "الراصدون"
            else -> "التعليق"
        }
        val primaryColor = MaterialTheme.colorScheme.primary
        val emeraldGradient = remember(primaryColor) { NourHeroColors.stops(primaryColor) }
        CompetitionEmeraldHeader(
            title = "إدارة المسابقة",
            subtitle = contest.optString("name").ifBlank { "المشاركون والتصحيحات والتفويض" },
            badgeText = activeTabBadge,
            badgeStatusKey = "pending",
            iconRes = R.drawable.ic_halaqati_mosque,
            subtitleIcon = null,
            onBack = { if (!busy) onBack() },
            onRefresh = { if (!busy) tick++ },
        )
        if(owner) {
            SegmentedTabs(
                options = listOf("التصحيحات", "المشاركون", "الراصدون", "التعليق"),
                selected = tab.coerceIn(0, 3),
                onSelect = { if (!busy) { tab = it; query = ""; prayerSet = emptySet(); selectedMosqueIds = emptySet() } },
                modifier = Modifier.padding(horizontal = spacing.md, vertical = 8.dp),
            )
        }
        message?.let { StateNotice(it, "danger", modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp)) }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!online) StateNotice("إدارة المسابقة تحتاج اتصالًا للتحقق من الصلاحيات.", "warning", modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp))
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = spacing.md, end = spacing.md, top = 6.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (online && !loading && tab != 3) item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(if (tab == 2) "بحث باسم الراصد" else "بحث باسم الطالب") },
                    leadingIcon = {
                        OrnateSetupIconMedallion(
                            gradientColors = emeraldGradient,
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconTint = Color.White,
                            iconVector = Icons.Default.Search,
                            sizeDp = 28.dp,
                            iconSizeDp = 15.dp,
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (online && !loading && message == null) when(tab) {
                0 -> {
                    items(corrections.filter{it.optString("name_snapshot").contains(query,true)},key={it.getString("id")}) { q ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OrnateSetupIconMedallion(
                                        gradientColors = emeraldGradient,
                                        ringColor = HalaqatiDesignColors.AntiqueGold,
                                        iconTint = Color.White,
                                        iconVector = Icons.Default.Edit,
                                        sizeDp = 30.dp,
                                        iconSizeDp = 15.dp,
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(q.optString("name_snapshot"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            q.optString("day") + " · " + prayers[q.optString("prayer")].orEmpty(),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text("المقترح: " + when(q.optString("proposed_status")){
                                    "in_mosque"->"في المسجد";"outside_mosque"->"خارج المسجد";"not_prayed"->"لم يصلِّ";"excused"->"بعذر";"condition_unmet"->"لم يحقق الشروط";else->"إزالة الحكم الإضافي"
                                }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(when(q.optString("reason")){"revision_conflict"->"تعارض مع تعديل آخر";"past_window"->"انتهت مهلة التعديل";else->"بعد إغلاق الرصد"}, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if(q.optBoolean("can_decide")) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick={selectAction("اعتماد التصحيح",false){op,_->repo.contestV2DecideCorrection(q.getString("id"),op,true,q.getInt("current_revision"))}},
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ){Text("اعتماد", fontWeight = FontWeight.Bold)}
                                    OutlinedButton(
                                        onClick={selectAction("رفض التصحيح",false){op,_->repo.contestV2DecideCorrection(q.getString("id"),op,false,q.getInt("current_revision"))}},
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ){Text("رفض", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)}
                                }
                            }
                        }
                    }
                    if(corrections.isEmpty()) item {
                        StateNotice("لا توجد تصحيحات معلقة مرئية.", "info")
                    }
                    if(next!=null) item {
                        OutlinedButton(enabled=!busy, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget), onClick={
                            busy=true
                            scope.launch {
                                runCatchingCancellable { withContext(Dispatchers.IO){repo.contestV2Corrections(id,next)} }.onSuccess {
                                    corrections=(corrections+it.getJSONArray("rows").objects()).distinctBy{q->q.getString("id")}
                                    next=it.optString("next_after").takeUnless{n->n.isBlank()||n=="null"}
                                }.onFailure{message="تعذر تحميل الصفحة التالية"}
                                busy=false
                            }
                        }){Text("عرض المزيد")}
                    }
                }
                1 -> if(data.optBoolean("available")) {
                    val participantsList = data.optJSONArray("participants")?.objects().orEmpty().filter{it.optString("name").contains(query,true)}
                    val eligibleList = data.optJSONArray("eligible")?.objects().orEmpty().filter{it.optString("name").contains(query,true)}
                    item { ManagementSectionHeader("المشاركون المسجلون", iconVector = Icons.Default.Groups, count = participantsList.size) }
                    items(participantsList,key={"p:"+it.getString("id")}) { student ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(student.optString("name"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if(student.isNull("left_on")) "انضم: " + student.optString("joined_on") else "انسحب: " + student.optString("left_on"),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if(student.isNull("left_on") && student.optBoolean("live")) {
                                    OutlinedButton(
                                        onClick={selectAction("انسحاب "+student.optString("name"),true){op,reason->repo.contestV2Participation(id,op,listOf(student.getString("id")),"withdraw",reason)}},
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ){Text("انسحاب", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)}
                                }
                            }
                        }
                    }
                    item {
                        ManagementSectionHeader("طلاب يمكن إضافتهم وفق مهلة الانضمام", iconVector = Icons.Default.Add, count = eligibleList.size)
                    }
                    items(eligibleList,key={"e:"+it.getString("id")}) { student ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(student.optString("name"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Button(
                                    onClick={selectAction("إضافة "+student.optString("name"),true){op,reason->repo.contestV2Participation(id,op,listOf(student.getString("id")),"enroll",reason)}},
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                ){Text("إضافة", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)}
                            }
                        }
                    }
                }
                2 -> if(data.optBoolean("available")) {
                    val recordersList = data.optJSONArray("recorders")?.objects().orEmpty().filter{it.optString("name").contains(query,true)}
                    item { ManagementSectionHeader("التفويضات الحالية", iconRes = R.drawable.ic_halaqati_mosque, count = recordersList.size) }
                    items(recordersList,key={it.getString("actor_id")+it.getString("halaqa_id")}) { recorder ->
                        val assignedMosqueNames = buildList {
                            recorder.optJSONArray("mosque_names")?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    arr.optString(i).takeUnless { it.isBlank() || it == "null" }?.let(::add)
                                }
                            }
                            if (isEmpty()) {
                                recorder.optJSONArray("mosque_ids")?.let { arr ->
                                    for (i in 0 until arr.length()) {
                                        val mid = arr.optString(i).takeUnless { it.isBlank() || it == "null" } ?: continue
                                        add(mosqueNameById[mid] ?: mid)
                                    }
                                }
                            }
                            if (isEmpty()) {
                                recorder.optJSONArray("mosques")?.let { arr ->
                                    for (i in 0 until arr.length()) {
                                        val obj = arr.optJSONObject(i)
                                        if (obj != null) obj.optString("name").takeUnless { it.isBlank() || it == "null" }?.let(::add)
                                        else arr.optString(i).takeUnless { it.isBlank() || it == "null" }?.let(::add)
                                    }
                                }
                            }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (recorder.optBoolean("active")) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OrnateSetupIconMedallion(
                                        gradientColors = emeraldGradient,
                                        ringColor = HalaqatiDesignColors.AntiqueGold,
                                        iconTint = Color.White,
                                        iconRes = R.drawable.ic_halaqati_mosque,
                                        sizeDp = 28.dp,
                                        iconSizeDp = 15.dp,
                                    )
                                    Text(recorder.optString("name"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    CompetitionBadgePill(
                                        text = if (recorder.optBoolean("active")) "مفعّل" else "مسحوب",
                                        statusKey = if (recorder.optBoolean("active")) "active" else "danger",
                                    )
                                }
                                Text(
                                    recorder.optString("from") + " — " + recorder.optString("until"),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (assignedMosqueNames.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_halaqati_mosque),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            "المساجد المسندة: ${assignedMosqueNames.joinToString("، ")}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                if(recorder.optBoolean("active")) OutlinedButton(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    onClick={
                                        selectAction("سحب تفويض الراصد",false){op,_->repo.contestV2Assign(id,op,recorder.getString("actor_id"),recorder.getString("halaqa_id"),recorder.getJSONArray("prayers").strings().sorted(),recorder.getString("from"),recorder.getString("until"),false)}
                                    },
                                ){Text("سحب التفويض", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)}
                            }
                        }
                    }
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ManagementSectionHeader("تعيين راصد", iconVector = Icons.Default.Add)
                                Text("اختر الحلقة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                data.optJSONArray("scopes")?.objects().orEmpty().filter{!it.isNull("id")}.forEach { h ->
                                    CompetitionRadioRow(h.optString("name"), halaqaId == h.getString("id")) { halaqaId = h.getString("id") }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text("اختر الموظف", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                data.optJSONArray("staff")?.objects().orEmpty().filter{it.optString("name").contains(query,true)}.forEach { p ->
                                    CompetitionRadioRow(p.optString("name"), staffId == p.getString("id")) { staffId = p.getString("id") }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text("الصلوات المصرّح برصدها", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                data.optJSONArray("prayers")?.strings()?.toList().orEmpty().forEach { p ->
                                    CompetitionCheckRow(prayers[p].orEmpty(), p in prayerSet) { checked -> prayerSet = if (checked) prayerSet + p else prayerSet - p }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "المساجد المسندة للراصد (اتركه فارغًا لجميع مساجد المسابقة)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = { showAddMosqueDialog = true },
                                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("إضافة مسجد", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                                val assignableMosques = mosques.filter { m ->
                                    val mid = m.optString("id")
                                    mid.isNotBlank() && mid != "null" && m.optString("name").isNotBlank()
                                }
                                if (assignableMosques.isEmpty()) {
                                    StateNotice("لا توجد مساجد مسجلة على الخادم بعد. يمكنك إضافة مسجد أو تركه فارغًا للسماح بجميع المساجد.", "info")
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        assignableMosques.forEach { m ->
                                            val mid = m.getString("id")
                                            val isChecked = mid in selectedMosqueIds
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isChecked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                                border = BorderStroke(1.dp, if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                            ) {
                                                CompetitionCheckRow(m.optString("name"), isChecked) { checked ->
                                                    selectedMosqueIds = if (checked) selectedMosqueIds + mid else selectedMosqueIds - mid
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CompetitionDateTile("من تاريخ", from, Modifier.weight(1f)) { dateField = "from" }
                                    CompetitionDateTile("حتى تاريخ", until, Modifier.weight(1f)) { dateField = "until" }
                                }
                                if (!validWindow) Text("اختر المدة ضمن تواريخ المسابقة.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    enabled = staffId.isNotBlank() && halaqaId.isNotBlank() && prayerSet.isNotEmpty() && validWindow,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    onClick = {
                                        val actor = staffId
                                        val h = halaqaId
                                        val selected = prayerSet.sorted()
                                        val a = from
                                        val b = until
                                        val assignedMosques = selectedMosqueIds.takeIf { it.isNotEmpty() }?.sorted()
                                        selectAction("تأكيد تفويض الراصد", false) { op, _ ->
                                            repo.contestV2Assign(id, op, actor, h, selected, a, b, true, mosqueIds = assignedMosques)
                                        }
                                    },
                                ) { Text("تعيين الراصد", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
                3 -> if(data.optBoolean("available")){
                    item {
                        val colors = MaterialTheme.colorScheme
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .nourPattern(PatternLevel.Subtle, colors.primary)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ManagementSectionHeader(
                                    title = "تعليق فرص صلاة يوم محدد أو استئنافها",
                                    iconRes = R.drawable.ic_halaqati_mosque,
                                )
                                CompetitionDateTile("يوم التعليق أو الاستئناف", day, Modifier.fillMaxWidth()) { dateField = "day" }
                                HorizontalDivider(color = colors.outlineVariant)
                                Text("اختر الصلوات", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.primary)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    data.optJSONArray("prayers")?.strings()?.toList().orEmpty().forEach { p ->
                                        val isSelected = p in prayerSet
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) HalaqatiDesignColors.AntiqueGold else colors.outlineVariant,
                                            ),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = HalaqatiUiTokens.TouchTarget)
                                                    .toggleable(
                                                        value = isSelected,
                                                        role = Role.Checkbox,
                                                        onValueChange = { checked -> prayerSet = if (checked) prayerSet + p else prayerSet - p },
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                if (isSelected) {
                                                    OrnateSetupIconMedallion(
                                                        gradientColors = emeraldGradient,
                                                        ringColor = HalaqatiDesignColors.AntiqueGold,
                                                        iconTint = Color.White,
                                                        iconVector = Icons.Default.CheckCircle,
                                                        sizeDp = 30.dp,
                                                        iconSizeDp = 18.dp,
                                                    )
                                                } else {
                                                    Surface(
                                                        modifier = Modifier.size(30.dp),
                                                        shape = CircleShape,
                                                        color = colors.surfaceContainerHigh,
                                                        border = BorderStroke(1.5.dp, colors.outlineVariant),
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) {
                                                            Icon(
                                                                painter = painterResource(R.drawable.ic_halaqati_mosque),
                                                                contentDescription = null,
                                                                tint = colors.onSurfaceVariant,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    prayers[p].orEmpty(),
                                                    modifier = Modifier.weight(1f),
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                                                )
                                                if (isSelected) {
                                                    NourStar(
                                                        size = 14.dp,
                                                        color = HalaqatiDesignColors.AntiqueGold,
                                                        hole = colors.primaryContainer,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val canSuspend = prayerSet.isNotEmpty() && runCatching { LocalDate.parse(day) }.isSuccess
                                    Button(
                                        enabled = canSuspend,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        onClick = {
                                            val selected = prayerSet.sorted(); val target = day
                                            selectAction("تعليق الصلوات المحددة", true) { op, reason -> repo.contestV2Suspend(id, op, target, selected, true, reason) }
                                        },
                                    ) { Text("تعليق", fontWeight = FontWeight.Bold) }
                                    OutlinedButton(
                                        enabled = canSuspend,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, if (canSuspend) colors.primary else colors.outlineVariant),
                                        modifier = Modifier.weight(1f).heightIn(min = HalaqatiUiTokens.TouchTarget),
                                        onClick = {
                                            val selected = prayerSet.sorted(); val target = day
                                            selectAction("استئناف الصلوات المحددة", true) { op, reason -> repo.contestV2Suspend(id, op, target, selected, false, reason) }
                                        },
                                    ) { Text("استئناف", fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAddMosqueDialog) {
        var newName by remember { mutableStateOf("") }
        var savingMosque by remember { mutableStateOf(false) }
        var addError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!savingMosque) showAddMosqueDialog = false },
            title = { Text("إضافة مسجد جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it; addError = null },
                        label = { Text("اسم المسجد") },
                        singleLine = true,
                        enabled = !savingMosque,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    addError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !savingMosque && online && newName.trim().length >= 2,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                    onClick = {
                        savingMosque = true
                        scope.launch {
                            runCatchingCancellable { withContext(Dispatchers.IO) { repo.mosqueUpsert(newName.trim()) } }
                                .onSuccess { added ->
                                    val addedId = added.optString("id").takeUnless { it.isBlank() || it == "null" }
                                    mosques = (listOf(added) + mosques.filterNot { it.optString("id") == addedId })
                                    if (addedId != null) selectedMosqueIds = selectedMosqueIds + addedId
                                    showAddMosqueDialog = false
                                }
                                .onFailure { err ->
                                    val m = err.message.orEmpty()
                                    addError = if (m.contains("PGRST202", true) || m.contains("rc_mosque_upsert", true) || m.contains("Could not find", true)) {
                                        "ميزة قائمة المساجد لم تُفعّل على الخادم بعد."
                                    } else {
                                        err.message ?: "تعذر حفظ المسجد"
                                    }
                                }
                            savingMosque = false
                        }
                    },
                ) { Text(if (savingMosque) "جارٍ الحفظ…" else "حفظ") }
            },
            dismissButton = {
                TextButton(
                    enabled = !savingMosque,
                    modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                    onClick = { showAddMosqueDialog = false },
                ) { Text("إلغاء") }
            },
        )
    }
    command?.let { action ->
        val op=remember(action){UUID.randomUUID().toString()}
        var reason by remember(action){mutableStateOf("")}
        var error by remember(action){mutableStateOf<String?>(null)}
        AlertDialog(onDismissRequest={if(!busy)command=null},title={Text(action.title)},text={
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سيتم التحقق من القرار والصلاحيات على الخادم.")
                if(action.reasonRequired) OutlinedTextField(reason,{reason=it},label={Text("سبب الإجراء")},enabled=!busy, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
            }
        },confirmButton={TextButton(enabled=!busy&&(!action.reasonRequired||reason.trim().length in 3..500), modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget), onClick={
            busy=true
            scope.launch{
                runCatchingCancellable { withContext(Dispatchers.IO){action.execute(op,reason.trim())} }.onSuccess{command=null;tick++}
                    .onFailure{error=it.message?:"تعذر تنفيذ الإجراء"}
                busy=false
            }
        }){Text(if(busy)"جارٍ التحقق…" else "تأكيد")}},dismissButton={TextButton(onClick={command=null},enabled=!busy, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)){Text("إلغاء")}})
    }
}

