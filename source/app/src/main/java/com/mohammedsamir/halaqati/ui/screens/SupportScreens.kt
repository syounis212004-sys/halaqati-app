@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image as ImageIcon
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.ui.components.GazaTime
import com.mohammedsamir.halaqati.ui.components.GradientIcon
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradients
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEffectsSpring
import com.mohammedsamir.halaqati.ui.theme.HalaqatiPressSpring
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.documents.DocumentImageEncoder
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.halaqatiEnter
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.YearMonth

/**
 * RC48: support cards. The admin publishes a need (support for teachers or the system admin, hospitality for students,
 * prizes); a donor pledges one or more periods; money moves outside the app. The admin confirms receipt and then records
 * the delivery with a written note and/or a photo, which the donor sees under "كفالاتي".
 */
private val SUPPORT_KINDS = listOf(
    "teacher" to "دعم المحفّظين", "admin" to "دعم مسؤول النظام", "hospitality" to "ضيافة للطلاب", "award" to "جوائز الطلاب", "other" to "أخرى",
)
private val RECURRENCES = listOf("once" to "مرة واحدة", "weekly" to "أسبوعي", "monthly" to "شهري")

private fun kindLabel(k: String) = SUPPORT_KINDS.firstOrNull { it.first == k }?.second ?: k
private fun recurrenceLabel(r: String) = RECURRENCES.firstOrNull { it.first == r }?.second ?: r
private fun pledgeStatusLabel(s: String) = when (s) {
    "pledged" -> "متعهَّد · بانتظار الاستلام"
    "received" -> "تم استلام الدعم"
    "delivered" -> "وصل إلى مستحقيه"
    else -> s
}

private fun defaultPeriods(recurrence: String): String = when (recurrence) {
    "weekly" -> "الأسبوع الأول\nالأسبوع الثاني\nالأسبوع الثالث\nالأسبوع الرابع"
    "monthly" -> (0..2).joinToString("\n") { awardMonthLabel(YearMonth.now().plusMonths(it.toLong()).toString()) }
    else -> ""
}

private fun JSONArray.objs(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
private fun JSONObject.str(key: String): String = optString(key).takeIf { it != "null" }.orEmpty()

private data class SupportAdminLoad(
    val cards: List<JSONObject>,
    val donors: List<JSONObject>,
    val halaqas: List<JSONObject>,
    val defaults: JSONObject?,
    val defaultsError: Throwable?,
    val news: List<JSONObject>,
    val suggestions: List<JSONObject>,
)

@Composable
fun SupportAdminScreen(profile: Profile, pending: Int, onRefresh: () -> Unit) {
    val scope = rememberCoroutineScope()
    val online by AppGraph.connectivity.online.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var cards by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var donors by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var halaqas by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deliverFor by remember { mutableStateOf<JSONObject?>(null) }
    var assignFor by remember { mutableStateOf<JSONObject?>(null) }
    var proofFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var threadFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var directChatFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var openingChatFor by remember { mutableStateOf<String?>(null) }
    var defaults by remember { mutableStateOf<JSONObject?>(null) }
    var defaultsError by remember { mutableStateOf<String?>(null) }
    var showDefaults by remember { mutableStateOf(false) }
    var news by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var suggestions by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var newsTitle by remember { mutableStateOf("") }
    var newsBody by remember { mutableStateOf("") }

    // RC86: the lists are read once and kept on the device; they are fetched again only on a manual refresh or after an edit.
    fun reload(force: Boolean = false) {
        scope.launch {
            loading = true
            com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    val c = AppGraph.repo.supportCards(force)
                    val d = AppGraph.repo.donors(force)
                    val h = AppGraph.repo.table("halaqas", "select=id,name,active,halaqa_type&order=name.asc&limit=200").objs().filter { it.optBoolean("active", true) }
                    val defRes = runCatching { AppGraph.repo.supportDefaults(force) }
                    val nw = runCatching { AppGraph.repo.donorNews(force) }.getOrDefault(emptyList())
                    val sg = runCatching { AppGraph.repo.donorSuggestions(force) }.getOrDefault(emptyList())
                    SupportAdminLoad(
                        cards = c,
                        donors = d,
                        halaqas = h,
                        defaults = defRes.getOrNull(),
                        defaultsError = defRes.exceptionOrNull(),
                        news = nw,
                        suggestions = sg,
                    )
                }
            }.onSuccess { loaded ->
                cards = loaded.cards
                donors = loaded.donors
                halaqas = loaded.halaqas
                if (loaded.defaultsError != null) {
                    Log.w("SupportAdmin", "Failed to load support defaults", loaded.defaultsError)
                    defaultsError = if (online) "تعذر تحميل بيانات الحساب الافتراضي، أعد المحاولة من زر التحديث." else null
                } else {
                    defaults = loaded.defaults
                    defaultsError = null
                }
                news = loaded.news
                suggestions = loaded.suggestions
                if (isError) message = null
            }.onFailure { message = it.message ?: "تعذر التحميل"; isError = true }
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    fun act(okText: String, block: () -> Unit) {
        scope.launch {
            com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { block() } }
                .onSuccess { message = okText; isError = false; reload(true) }
                .onFailure { message = it.message ?: "تعذر التنفيذ"; isError = true }
        }
    }

    val hasDefaultAccount = defaults.payField("account").isNotBlank()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "الدعم والمانحون", onRefresh = { reload(true); onRefresh() }, pending = pending)
        SegmentedTabs(listOf("البطاقات", "المانحون", "أخبار", "المكافآت"), tab, { tab = it }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        if (tab == 3) AdminRewardsPanel(Modifier.weight(1f)) else LazyColumn(
            state = rememberLazyListState(), modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            message?.let { item { StateNotice(it, if (isError) "danger" else "success") } }
            defaultsError?.let { if (tab == 0) item { StateNotice(it, "warning") } }
            if (loading && cards.isEmpty() && donors.isEmpty()) item { LoadingSkeleton(rows = 3) }
            if (tab == 0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { editing = null; showEditor = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text("بطاقة دعم جديدة", maxLines = 2, textAlign = TextAlign.Center)
                        }
                        OutlinedButton(
                            onClick = { showDefaults = true },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            border = BorderStroke(
                                1.dp,
                                if (hasDefaultAccount) MaterialTheme.colorScheme.primary else HalaqatiDesignColors.AntiqueGold,
                            ),
                        ) {
                            Icon(
                                imageVector = if (hasDefaultAccount) Icons.Default.CheckCircle else Icons.Default.AccountBalance,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (hasDefaultAccount) "الحساب الافتراضي · مضبوط" else "ضبط الحساب الافتراضي",
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                item {
                    DefaultAccountSummaryCard(
                        defaults = defaults,
                        onEdit = { showDefaults = true },
                    )
                }
                if (cards.isNotEmpty()) item {
                    val cardsLabel = when (cards.size) { 1 -> "بطاقة دعم"; 2 -> "بطاقتا دعم"; else -> "بطاقات دعم" }
                    val donorsLabel = when (donors.size) { 1 -> "مانح"; 2 -> "مانحان"; else -> "مانحون" }
                    com.mohammedsamir.halaqati.ui.components.NourStatStrip(listOf(
                        Triple(cards.size.toString(), cardsLabel, false),
                        Triple((0 until cards.size).count { cards[it].optString("status") == "open" }.toString(), "مفتوحة", false),
                        Triple(donors.size.toString(), donorsLabel, false),
                    ))
                }
                if (!loading && cards.isEmpty()) item { EmptyState("لا توجد بطاقات دعم بعد. أنشئ بطاقة (ضيافة، دعم المحفّظين...) ليتكفّل بها المانحون.") }
                items(cards.size) { i ->
                    val c = cards[i]
                    SupportCardAdmin(
                        c, onEdit = { editing = c; showEditor = true },
                        onToggle = { act(if (c.optString("status") == "open") "أُغلقت البطاقة" else "أُعيد فتح البطاقة") { AppGraph.repo.supportSaveCard(JSONObject(c.toString()).put("status", if (c.optString("status") == "open") "closed" else "open").put("periods", c.optJSONArray("periods")?.let { arr -> JSONArray((0 until arr.length()).map { arr.getJSONObject(it).optString("period") }) } ?: JSONArray())) } },
                        onConfirm = { id -> act("تم تأكيد الاستلام وأُرسل شكر للمانح") { AppGraph.repo.supportConfirm(id) } },
                        onDeliver = { deliverFor = it },
                        onCancel = { id -> act("أُلغيت الكفالة") { AppGraph.repo.supportCancel(id) } },
                        onProof = { id, kind -> proofFor = id to kind },
                        onThread = { id, title -> threadFor = id to title },
                    )
                }
            } else if (tab == 1) {
                item { Text("حدّد الحلقات التي يراها كل مانح. من لم تُحدَّد له حلقة يرى كل الحلقات.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (!loading && donors.isEmpty()) item { EmptyState("لا يوجد مانحون معتمدون بعد.") }
                items(donors.size) { i ->
                    val d = donors[i]
                    val ids = d.optJSONArray("halaqa_ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                    val names = halaqas.filter { it.optString("id") in ids }.joinToString("، ") { it.optString("name") }
                    DonorRow(d, if (ids.isEmpty()) "كل الحلقات" else names, i) { assignFor = d }
                }
            } else {
                item {
                    Surface(Modifier.fillMaxWidth().halaqatiEnter(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, border = cardHairline()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("خبر جديد للمانحين", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(newsTitle, { newsTitle = it }, label = { Text("العنوان") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(newsBody, { newsBody = it }, label = { Text("النص") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                            Button(enabled = newsTitle.trim().length >= 2, onClick = {
                                val t = newsTitle.trim(); val b = newsBody.trim(); newsTitle = ""; newsBody = ""
                                act("نُشر الخبر وأُشعر المانحون") { AppGraph.repo.saveNews(JSONObject().put("title", t).put("body", b).put("active", true)) }
                            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("نشر") }
                        }
                    }
                }
                items(news.size) { i ->
                    val n = news[i]
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, border = cardHairline()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(n.optString("title"), style = MaterialTheme.typography.titleSmall)
                                n.str("body").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            TextButton(onClick = {
                                act(if (n.optBoolean("active")) "أُخفي الخبر" else "أُظهر الخبر") {
                                    AppGraph.repo.saveNews(JSONObject().put("id", n.optString("id")).put("title", n.optString("title")).put("body", n.str("body")).put("active", !n.optBoolean("active")))
                                }
                            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (n.optBoolean("active")) "إخفاء" else "إظهار") }
                        }
                    }
                }
                item { Text("اقتراحات المانحين", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                if (suggestions.isEmpty()) item { EmptyState("لا توجد اقتراحات بعد.") }
                items(suggestions.size) { i ->
                    val sg = suggestions[i]
                    val donorId = sg.str("donor_id")
                    val donorName = sg.str("donor_name").ifBlank { "مانح" }
                    DonorSuggestionCard(
                        sg = sg,
                        openingChat = openingChatFor == (donorId.ifBlank { "row-$i" }),
                        onReply = {
                            if (donorId.isBlank()) {
                                message = "تعذر تحديد حساب المانح لهذا الاقتراح."
                                isError = true
                                return@DonorSuggestionCard
                            }
                            openingChatFor = donorId
                            scope.launch {
                                com.mohammedsamir.halaqati.ui.runCatchingCancellable {
                                    withContext(Dispatchers.IO) { AppGraph.repo.chatOpenDirect(donorId) }
                                }.onSuccess { tid ->
                                    if (tid.isBlank() || tid == "null") {
                                        message = "تعذر فتح المحادثة مع المانح."
                                        isError = true
                                    } else {
                                        directChatFor = tid to "$donorName · محادثة عامة"
                                        if (isError) message = null
                                    }
                                }.onFailure { err ->
                                    message = err.message ?: "تعذر فتح المحادثة"
                                    isError = true
                                }
                                openingChatFor = null
                            }
                        },
                    )
                }
            }
        }
    }
    if (showDefaults) DefaultsDialog(
        initial = defaults, onDismiss = { showDefaults = false },
        onSave = { json -> showDefaults = false; act("حُفظ حساب الدعم الافتراضي") { AppGraph.repo.setSupportDefaults(json) } },
    )

    if (showEditor) SupportCardEditor(
        initial = editing, halaqas = halaqas, onDismiss = { showEditor = false },
        onSave = { json -> showEditor = false; act("تم حفظ البطاقة") { AppGraph.repo.supportSaveCard(json) } },
    )
    deliverFor?.let { pl ->
        DeliverDialog(
            pledge = pl, onDismiss = { deliverFor = null },
            onSubmit = { text, image, thanks -> deliverFor = null; act("سُجّل التسليم وأُشعر المانح") { AppGraph.repo.supportDeliver(pl.optString("id"), text, image, thanks) } },
        )
    }
    assignFor?.let { d ->
        val current = d.optJSONArray("halaqa_ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().toSet()
        HalaqaAssignDialog(
            donorName = d.optString("name"), halaqas = halaqas, initial = current, onDismiss = { assignFor = null },
            onSave = { ids -> assignFor = null; act("تم تحديد حلقات المانح") { AppGraph.repo.setDonorHalaqas(d.optString("donor_id"), ids) } },
        )
    }
    proofFor?.let { ProofDialog(it.first, it.second) { proofFor = null } }
    threadFor?.let { t -> ThreadSheet("pledge", t.first, t.second, onDismiss = { threadFor = null }) }
    directChatFor?.let { t -> ChatSheet(threadId = t.first, title = t.second, onDismiss = { directChatFor = null }) }
}

@Composable
private fun DefaultAccountSummaryCard(defaults: JSONObject?, onEdit: () -> Unit) {
    val account = defaults.payField("account")
    val provider = defaults.payField("provider")
    val holder = defaults.payField("holder")
    val method = payMethodLabel(defaults.payField("method"))
    val currency = defaults?.str("currency")?.takeIf { it.isNotBlank() } ?: "ILS"
    val configured = account.isNotBlank()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (configured) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HalaqatiGradientIconMedallion(
                gradientColors = if (configured) {
                    listOf(HalaqatiGradients.Emerald.a, HalaqatiGradients.Emerald.b)
                } else {
                    listOf(HalaqatiGradients.Slate.a, HalaqatiGradients.Slate.b)
                },
                ringColor = if (configured) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outline,
                iconTint = Color.White,
                iconVector = Icons.Default.AccountBalance,
                sizeDp = 36.dp,
                iconSizeDp = 18.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (configured) listOf(method, provider).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "الحساب الافتراضي مضبوط" }
                    else "لم يُضبط الحساب الافتراضي بعد",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (configured) {
                    Text(
                        account,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        holder.takeIf { it.isNotBlank() }?.let { "باسم: $it" },
                        currencySymbol(currency),
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(
                        "اضغط «ضبط الحساب الافتراضي» لإظهار بيانات التحويل للمانحين.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (configured) "تعديل" else "إعداد")
            }
        }
    }
}

@Composable
private fun DonorSuggestionCard(
    sg: JSONObject,
    openingChat: Boolean,
    onReply: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val reducedMotion = LocalReducedMotion.current
    val donorId = sg.str("donor_id")
    val donorName = sg.str("donor_name").ifBlank { "مانح" }
    val body = sg.str("body")
    val rawDate = listOf("created_at", "inserted_at", "updated_at").firstNotNullOfOrNull { sg.str(it).takeIf { v -> v.isNotBlank() } }.orEmpty()
    val dateText = if (rawDate.isNotBlank()) GazaTime.dateTime(rawDate) else ""
    var copied by remember(sg.str("id"), body) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }

    val copyScale by animateFloatAsState(
        targetValue = if (copied) 1.1f else 1f,
        animationSpec = HalaqatiPressSpring,
        label = "suggestion_copy_scale",
    )
    val copyTint by animateColorAsState(
        targetValue = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            stiffness = 500f,
        ),
        label = "suggestion_copy_tint",
    )

    Surface(
        modifier = Modifier.fillMaxWidth().halaqatiEnter(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiGradients.Emerald.a, HalaqatiGradients.Emerald.b),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconTint = Color.White,
                    iconVector = Icons.Default.MailOutline,
                    sizeDp = 38.dp,
                    iconSizeDp = 19.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        donorName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (dateText.isNotBlank()) {
                        Text(
                            dateText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(body))
                        copied = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer {
                            val s = if (reducedMotion) 1f else copyScale
                            scaleX = s
                            scaleY = s
                        },
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = if (copied) "تم نسخ الاقتراح" else "نسخ الاقتراح",
                        tint = copyTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Button(
                onClick = onReply,
                enabled = donorId.isNotBlank() && !openingChat,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        openingChat -> "جارٍ فتح المحادثة..."
                        donorId.isBlank() -> "تعذر تحديد حساب المانح"
                        else -> "رد ومراسلة المانح"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SupportCardAdmin(
    c: JSONObject, onEdit: () -> Unit, onToggle: () -> Unit, onConfirm: (String) -> Unit,
    onDeliver: (JSONObject) -> Unit, onCancel: (String) -> Unit, onProof: (String, String) -> Unit, onThread: (String, String) -> Unit = { _, _ -> },
) {
    val pledges = c.optJSONArray("pledges")?.objs().orEmpty()
    val periods = c.optJSONArray("periods")?.objs().orEmpty()
    val open = c.optString("status") == "open"
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copiedRef by remember { mutableStateOf<String?>(null) }
    val kind = c.optString("kind")
    val headerIcon = when (kind) {
        "award" -> Icons.Default.CardGiftcard
        "teacher", "admin" -> Icons.Default.Groups
        else -> Icons.Default.Favorite
    }
    Surface(
        Modifier.fillMaxWidth().halaqatiEnter(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (open) HalaqatiDesignColors.AntiqueGold
            else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(Modifier.fillMaxWidth()) {
            // Emerald-crowned hero header when open; calm muted header when closed
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (open) Modifier.nourHeroFill(MaterialTheme.colorScheme.primary)
                        else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (open) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(HalaqatiGradients.Gold.brush())
                                    .border(1.5.dp, HalaqatiDesignColors.AntiqueGold, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.hq_tile_heart),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        } else {
                            GradientIcon(
                                icon = headerIcon,
                                pair = HalaqatiGradients.Slate,
                                tile = 44.dp,
                                glyph = 22.dp,
                            )
                        }
                        Text(
                            kindLabel(kind) + " · " + recurrenceLabel(c.optString("recurrence")),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (open) HalaqatiDesignColors.GoldCtaBg else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (open) HalaqatiDesignColors.GoldCtaBg else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                if (open) "مفتوحة" else "مغلقة",
                                Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (open) HalaqatiDesignColors.GoldCtaInk else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        c.optString("title"),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (open) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (open) {
                    Image(
                        painter = painterResource(id = R.drawable.hq_divider_gold),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(0.42f).height(8.dp).align(Alignment.CenterHorizontally),
                    )
                }

                c.str("description").takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                val metaItems = listOfNotNull(
                    c.amountOrNull()?.let { Triple(Icons.Default.Verified, HalaqatiGradients.Gold, it) },
                    c.str("amount_text").takeIf { it.isNotBlank() }?.let { Triple(Icons.Default.CardGiftcard, HalaqatiGradients.Emerald, it) },
                    c.optInt("beneficiaries", -1).takeIf { it >= 0 }?.let { Triple(Icons.Default.Groups, HalaqatiGradients.Teal, "$it طالبًا مستفيدًا") },
                    c.str("halaqa_name").takeIf { it.isNotBlank() }?.let { Triple(Icons.Default.Favorite, HalaqatiGradients.Rose, it) },
                )
                if (metaItems.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        metaItems.forEach { (icon, gradient, label) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    GradientIcon(icon = icon, pair = gradient, tile = 22.dp, glyph = 13.dp)
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                if (periods.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        periods.forEach { p ->
                            val full = p.optInt("taken") >= c.optInt("slots", 1)
                            AssistChipLike("${p.optString("period")} · ${p.optInt("taken")}/${c.optInt("slots", 1)}", full)
                        }
                    }
                }

                val groupedPledges = pledges.groupBy { pl ->
                    pl.optString("donor_name") + "|" + pl.optBoolean("anonymous")
                }.values.toList()
                var expandedPledgeGroup by remember { mutableStateOf<String?>(null) }
                groupedPledges.forEach { group ->
                    val pl = group.first()
                    val groupKey = pl.optString("donor_name") + "|" + pl.optBoolean("anonymous")
                    val ref = group.map { it.str("transfer_ref") }.firstOrNull { it.isNotBlank() }.orEmpty()
                    val shortRef = if (ref.length > 10) "${ref.take(4)}…${ref.takeLast(4)}" else ref
                    val isGroupExpanded = expandedPledgeGroup == groupKey
                    val st = pl.optString("status")
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GradientIcon(
                                    icon = Icons.Default.Person,
                                    pair = when (st) {
                                        "delivered" -> HalaqatiGradients.Emerald
                                        "received" -> HalaqatiGradients.Blue
                                        else -> HalaqatiGradients.Gold
                                    },
                                    tile = 38.dp,
                                    glyph = 20.dp,
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        pl.optString("donor_name") + if (pl.optBoolean("anonymous")) " (يظهر مجهولًا)" else "",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (group.size > 1) "غطّى ${group.size} فترات · " + pledgeStatusLabel(st)
                                        else pl.optString("period") + " · " + pledgeStatusLabel(st),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (group.size > 1) {
                                    Surface(
                                        onClick = { expandedPledgeGroup = if (isGroupExpanded) null else groupKey },
                                        shape = RoundedCornerShape(999.dp),
                                        color = HalaqatiDesignColors.GoldSoft,
                                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                                    ) {
                                        Text(
                                            "×${group.size}",
                                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = HalaqatiDesignColors.Gold,
                                        )
                                    }
                                }
                            }
                            if (ref.isNotBlank() || group.any { it.str("transfer_submitted_at").isNotBlank() }) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            "المرجع: " + shortRef.ifBlank { "صورة مرفقة" },
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (ref.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(ref))
                                                    copiedRef = pl.optString("id")
                                                },
                                                modifier = Modifier.size(48.dp),
                                            ) {
                                                Icon(
                                                    if (copiedRef == pl.optString("id")) Icons.Default.Check else Icons.Default.ContentCopy,
                                                    contentDescription = if (copiedRef == pl.optString("id")) "تم النسخ" else "نسخ المرجع",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (st == "pledged") {
                                Text("لم يرسل المانح إثبات التحويل بعد", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            pl.str("proof_text").takeIf { it.isNotBlank() }?.let {
                                Text("الإثبات: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (st == "pledged") {
                                    Button(
                                        onClick = { onConfirm(pl.optString("id")) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("تأكيد الاستلام")
                                    }
                                }
                                if (st == "pledged" || st == "received") {
                                    FilledTonalButton(
                                        onClick = { onDeliver(pl) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Default.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("إثبات التسليم")
                                    }
                                }
                                if (pl.optBoolean("has_transfer_image")) {
                                    OutlinedButton(
                                        onClick = { onProof(pl.optString("id"), "transfer") },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Default.ImageIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("صورة الحوالة")
                                    }
                                }
                                if (pl.optBoolean("has_image")) {
                                    OutlinedButton(
                                        onClick = { onProof(pl.optString("id"), "delivery") },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Default.ImageIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("صورة التسليم")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onThread(pl.optString("id"), pl.optString("donor_name") + " · " + pl.optString("period")) },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("المحادثة")
                                }
                                if (st == "pledged" || st == "received") {
                                    TextButton(
                                        onClick = { onCancel(pl.optString("id")) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("إلغاء")
                                    }
                                }
                                if (group.size > 1) {
                                    TextButton(
                                        onClick = { expandedPledgeGroup = if (isGroupExpanded) null else groupKey },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Icon(
                                            if (isGroupExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (isGroupExpanded) "إخفاء الفترات" else "تفاصيل الفترات (${group.size})")
                                    }
                                }
                            }
                            if (isGroupExpanded && group.size > 1) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                group.forEach { sub ->
                                    val subStatus = sub.optString("status")
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            sub.optString("period") + " · " + pledgeStatusLabel(subStatus),
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (subStatus == "pledged") {
                                            TextButton(onClick = { onConfirm(sub.optString("id")) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("استلام") }
                                        }
                                        if (subStatus == "pledged" || subStatus == "received") {
                                            TextButton(onClick = { onDeliver(sub) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("تسليم") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تعديل", maxLines = 1)
                    }
                    OutlinedButton(onClick = onToggle, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                        Icon(if (open) Icons.Default.Lock else Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (open) "إغلاق" else "إعادة فتح", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistChipLike(text: String, full: Boolean) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (full) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(
            1.dp,
            if (full) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.primary,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (full) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = if (full) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = if (full) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SupportCardEditor(initial: JSONObject?, halaqas: List<JSONObject>, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    var kind by remember { mutableStateOf(initial?.optString("kind")?.ifBlank { null } ?: "hospitality") }
    var title by remember { mutableStateOf(initial?.optString("title").orEmpty()) }
    var description by remember { mutableStateOf(initial?.str("description").orEmpty()) }
    var amount by remember { mutableStateOf(initial?.str("amount_text").orEmpty()) }
    var recurrence by remember { mutableStateOf(initial?.optString("recurrence")?.ifBlank { null } ?: "once") }
    var periodsText by remember {
        mutableStateOf(initial?.optJSONArray("periods")?.objs()?.joinToString("\n") { it.optString("period") }.orEmpty())
    }
    var slots by remember { mutableStateOf((initial?.optInt("slots", 1) ?: 1).toString()) }
    var beneficiaries by remember { mutableStateOf(initial?.optInt("beneficiaries", -1)?.takeIf { it >= 0 }?.toString().orEmpty()) }
    var halaqaId by remember { mutableStateOf(initial?.str("halaqa_id").orEmpty()) }
    var amountNum by remember { mutableStateOf(initial?.optDouble("amount", Double.NaN)?.takeIf { !it.isNaN() }?.let { if (it == Math.rint(it)) it.toLong().toString() else it.toString() }.orEmpty()) }
    var currency by remember { mutableStateOf(initial?.optString("currency")?.takeIf { it.isNotBlank() && it != "null" } ?: "ILS") }
    var useDefault by remember { mutableStateOf(initial?.optBoolean("uses_default_payment", true) ?: true) }
    val pay = remember { PaymentForm(if (initial?.optBoolean("uses_default_payment", true) == false) initial?.optJSONObject("pay") else null) }
    HalaqatiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "بطاقة دعم جديدة" else "تعديل البطاقة") },
        text = {
            Column(Modifier.verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("النوع", style = MaterialTheme.typography.labelMedium)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SUPPORT_KINDS.forEach { (k, l) -> ProFilterChip(kind == k, { kind = k }, l, showCheckIcon = false) }
                }
                OutlinedTextField(title, { title = it }, label = { Text("العنوان") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(description, { description = it }, label = { Text("الوصف (اختياري)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedTextField(amount, { amount = it }, label = { Text("وصف العطاء (مثال: بسكويت وعصير)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(amountNum, { amountNum = it.filter { ch -> ch.isDigit() || ch == '.' }.take(9) }, label = { Text("المبلغ المطلوب لكل فترة") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CURRENCIES.forEach { (k, l) -> ProFilterChip(currency == k, { currency = k }, l, showCheckIcon = false) }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("استخدام الحساب الافتراضي", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Switch(checked = useDefault, onCheckedChange = { useDefault = it })
                }
                if (!useDefault) PaymentFormFields(pay)
                Text("التكرار", style = MaterialTheme.typography.labelMedium)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    RECURRENCES.forEach { (r, l) ->
                        ProFilterChip(recurrence == r, { recurrence = r; if (initial == null || periodsText.isBlank()) periodsText = defaultPeriods(r) }, l, showCheckIcon = false)
                    }
                }
                if (recurrence != "once") OutlinedTextField(periodsText, { periodsText = it }, label = { Text("الفترات (كل فترة في سطر)") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(slots, { slots = it.filter(Char::isDigit).take(2) }, label = { Text("كفلاء لكل فترة") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(beneficiaries, { beneficiaries = it.filter(Char::isDigit).take(4) }, label = { Text("عدد المستفيدين") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Text("الحلقة", style = MaterialTheme.typography.labelMedium)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ProFilterChip(halaqaId.isBlank(), { halaqaId = "" }, "كل الحلقات", showCheckIcon = false)
                    halaqas.forEach { h -> ProFilterChip(halaqaId == h.optString("id"), { halaqaId = h.optString("id") }, h.optString("name"), showCheckIcon = false) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.trim().length >= 2, onClick = {
                val periods = if (recurrence == "once") JSONArray() else JSONArray(periodsText.lines().map { it.trim() }.filter { it.isNotEmpty() })
                onSave(
                    JSONObject().put("amount", amountNum.trim()).put("currency", currency).also { j -> if (!useDefault) pay.putInto(j) }
                        .put("kind", kind).put("title", title.trim()).put("description", description.trim()).put("amount_text", amount.trim())
                        .put("recurrence", recurrence).put("periods", periods).put("slots", slots.toIntOrNull()?.coerceIn(1, 50) ?: 1)
                        .put("beneficiaries", beneficiaries.ifBlank { "" }).put("halaqa_id", halaqaId)
                        .put("status", initial?.optString("status")?.ifBlank { null } ?: "open")
                        .also { j -> initial?.optString("id")?.takeIf { it.isNotBlank() }?.let { j.put("id", it) } },
                )
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier = this.then(Modifier.verticalScroll(rememberScrollState()))

@Composable
internal fun DeliverDialog(pledge: JSONObject, onDismiss: () -> Unit, onSubmit: (String, String?, String) -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var thanks by remember { mutableStateOf("") }
    var image by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) image = DocumentImageEncoder.uriJpeg(context, uri, maxDimension = 1024, quality = 70)
    }
    HalaqatiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إثبات التسليم") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${pledge.optString("donor_name")} · ${pledge.optString("period")}", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(text, { text = it }, label = { Text("إفادة مكتوبة (مثال: سُلّمت الضيافة للطلاب)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedButton(onClick = { picker.launch("image/*") }) { Text(if (image == null) "إرفاق صورة" else "تغيير الصورة") }
                if (image != null) Text("أُرفقت صورة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(thanks, { thanks = it }, label = { Text("رسالة شكر للمانح (اختياري)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        confirmButton = { TextButton(enabled = text.trim().length >= 3 || image != null, onClick = { onSubmit(text.trim(), image, thanks.trim()) }) { Text("تسجيل التسليم") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun HalaqaAssignDialog(donorName: String, halaqas: List<JSONObject>, initial: Set<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    HalaqatiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حلقات $donorName") },
        text = {
            Column(Modifier.verticalScrollCompat(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("إن لم تحدّد شيئًا يرى المانح كل الحلقات.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                halaqas.forEach { h ->
                    val id = h.optString("id")
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = id in selected, onCheckedChange = { on -> selected = if (on) selected + id else selected - id })
                        Text(h.optString("name"))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected.toList()) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

@Composable
private fun ProofDialog(pledgeId: String, kind: String, onDismiss: () -> Unit) {
    var bitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(pledgeId) {
        val data = com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.supportProof(pledgeId, kind) } }.getOrNull()
        val bmp = data?.let {
            runCatching {
                val bytes = Base64.decode(it.substringAfter(','), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
        if (bmp == null) failed = true else bitmap = bmp
    }
    HalaqatiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("صورة الإثبات") },
        text = {
            when {
                bitmap != null -> Image(bitmap!!, contentDescription = "صورة إثبات التسليم", modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                failed -> Text("تعذر تحميل الصورة")
                else -> LoadingSkeleton(rows = 2)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } },
    )
}

/** Donor side: my pledges (with the delivery proof) and the open support cards I can pledge to. */
@Composable
internal fun DonorSupportTab(refreshTick: Int) {
    val scope = rememberCoroutineScope()
    var cards by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var mine by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var pledgeFor by remember { mutableStateOf<JSONObject?>(null) }
    var proofFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    var transferFor by remember { mutableStateOf<String?>(null) }
    var threadFor by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun reload(force: Boolean = false) {
        scope.launch {
            loading = true
            com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.supportCards(force) to AppGraph.repo.myPledges(force) } }
                .onSuccess { (c, m) -> cards = c; mine = m }
                .onFailure { message = it.message ?: "تعذر التحميل"; isError = true }
            loading = false
        }
    }
    LaunchedEffect(refreshTick) { reload(refreshTick > 0) }

    LazyColumn(
        state = rememberLazyListState(), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = com.mohammedsamir.halaqati.ui.components.FabClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        message?.let { item { StateNotice(it, if (isError) "danger" else "success") } }
        if (loading && cards.isEmpty() && mine.isEmpty()) item { LoadingSkeleton(rows = 3) }
        if (mine.isNotEmpty()) {
            item { Text("كفالاتي", style = MaterialTheme.typography.titleLarge) }
            items(mine.size) { i ->
                val p = mine[i]
                val st = p.optString("status")
                val submitted = p.str("transfer_submitted_at").isNotBlank()
                val step = when { st == "delivered" -> 4; st == "received" -> 3; submitted -> 2; else -> 1 }
                Surface(
                    Modifier.fillMaxWidth().halaqatiEnter(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (st == "delivered") HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GradientIcon(
                                icon = if (st == "delivered") Icons.Default.TaskAlt else Icons.Default.Favorite,
                                pair = if (st == "delivered") HalaqatiGradients.Emerald else HalaqatiGradients.Gold,
                                tile = 40.dp,
                                glyph = 20.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(p.optString("title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(p.optString("period"), p.amountOrNull()).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        LinearProgressIndicator(
                            drawStopIndicator = {}, progress = { step / 4f },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                            trackColor = MaterialTheme.colorScheme.surfaceVariant, color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            listOf("تعهّدت", "أرسلت الإثبات", "استلمنا الدعم", "وصل إلى مستحقيه").mapIndexed { idx, t -> if (idx + 1 <= step) "✓ $t" else t }.joinToString("  ·  "),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (st != "delivered") PaymentInfoCard(p.optJSONObject("pay"), p.amountOrNull())
                        if (submitted) Text("إثبات التحويل: " + p.str("transfer_ref").ifBlank { "صورة مرفقة" }, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.primary)
                        p.optInt("beneficiaries", -1).takeIf { it >= 0 && st == "delivered" }?.let { Text("استفاد منها $it طالبًا", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")) }
                        p.str("proof_text").takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp)) }
                        p.str("thanks_text").takeIf { it.isNotBlank() }?.let {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = HalaqatiDesignColors.GoldSoft,
                                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    GradientIcon(
                                        icon = Icons.Default.MailOutline,
                                        pair = HalaqatiGradients.Gold,
                                        tile = 34.dp,
                                        glyph = 18.dp,
                                    )
                                    Text(
                                        it,
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (st == "pledged" || st == "received") {
                                Button(onClick = { transferFor = p.optString("id") }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                                    Text(if (submitted) "تحديث الإثبات" else "أرسل إثبات التحويل")
                                }
                            }
                            if (p.optBoolean("has_image")) {
                                OutlinedButton(onClick = { proofFor = p.optString("id") to "delivery" }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                                    Icon(Icons.Default.ImageIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("صورة التسليم")
                                }
                            }
                            OutlinedButton(onClick = { threadFor = p.optString("id") to p.optString("title") }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Default.Forum, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("المحادثة")
                            }
                            if (st == "delivered") {
                                OutlinedButton(onClick = { cards.firstOrNull { it.optString("id") == p.optString("card_id") }?.let { pledgeFor = it } }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                                    Text("كفّل مرة أخرى")
                                }
                            }
                            if (st == "pledged") {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.supportCancel(p.optString("id")) } }
                                                .onSuccess { message = "أُلغيت الكفالة"; isError = false; reload(true) }
                                                .onFailure { message = it.message; isError = true }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("إلغاء الكفالة")
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Text("فرص الدعم", style = MaterialTheme.typography.titleLarge) }
        if (!loading && cards.isEmpty()) item { EmptyState("لا توجد بطاقات دعم مفتوحة الآن. سيصلك إشعار عند نشر بطاقة جديدة.") }
        items(cards.size) { i ->
            val c = cards[i]
            val periods = c.optJSONArray("periods")?.objs().orEmpty()
            val anyFree = periods.any { it.optInt("taken") < c.optInt("slots", 1) && it.str("mine").isBlank() }
            Surface(
                Modifier.fillMaxWidth().halaqatiEnter(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .nourHeroFill(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(HalaqatiGradients.Gold.brush())
                                        .border(1.5.dp, HalaqatiDesignColors.AntiqueGold, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.hq_tile_heart),
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp),
                                        contentScale = ContentScale.Fit,
                                    )
                                }
                                Text(
                                    kindLabel(c.optString("kind")) + " · " + recurrenceLabel(c.optString("recurrence")),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HalaqatiDesignColors.GoldCtaBg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                c.optString("title"),
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .nourPattern(PatternLevel.Subtle, MaterialTheme.colorScheme.primary)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.42f).height(8.dp).align(Alignment.CenterHorizontally),
                        )
                        c.str("description").takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp))
                        }
                        val meta = listOfNotNull(c.amountOrNull(), c.str("amount_text").takeIf { it.isNotBlank() }, c.optInt("beneficiaries", -1).takeIf { it >= 0 }?.let { "$it طالبًا مستفيدًا" }, c.str("halaqa_name").takeIf { it.isNotBlank() }).joinToString(" · ")
                        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            periods.forEach { p ->
                                val taken = p.optInt("taken") >= c.optInt("slots", 1)
                                AssistChipLike(p.optString("period") + if (p.str("mine").isNotBlank()) " ✓ كفالتك" else if (taken) " · مكتملة" else "", taken)
                            }
                        }
                        val covered = periods.count { it.optInt("taken") >= c.optInt("slots", 1) }
                        if (periods.isNotEmpty()) {
                            LinearProgressIndicator(drawStopIndicator = {}, progress = { covered.toFloat() / periods.size }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)), trackColor = MaterialTheme.colorScheme.surfaceVariant, color = MaterialTheme.colorScheme.primary)
                            Text("غُطّيت $covered من ${periods.size} فترات", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            enabled = anyFree,
                            onClick = { pledgeFor = c },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(if (anyFree) Icons.Default.Favorite else Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (anyFree) "أتكفّل" else "اكتملت الكفالات")
                        }
                    }
                }
            }
        }
    }

    pledgeFor?.let { c ->
        val periods = c.optJSONArray("periods")?.objs().orEmpty().filter { it.optInt("taken") < c.optInt("slots", 1) && it.str("mine").isBlank() }
        var chosen by remember(c) { mutableStateOf(if (periods.size == 1) setOf(periods.first().optString("period")) else emptySet()) }
        var anonymous by remember(c) { mutableStateOf(false) }
        HalaqatiAlertDialog(
            onDismissRequest = { pledgeFor = null },
            title = { Text("التكفّل: ${c.optString("title")}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("اختر الفترات التي تتكفّل بها. التحويل يتم خارج التطبيق وسيؤكد المدير الاستلام.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    periods.forEach { p ->
                        val name = p.optString("period")
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = name in chosen, onCheckedChange = { on -> chosen = if (on) chosen + name else chosen - name })
                            Text(name)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("أتكفّل دون ذكر اسمي", Modifier.weight(1f))
                        Switch(checked = anonymous, onCheckedChange = { anonymous = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = chosen.isNotEmpty(), onClick = {
                    val list = chosen.toList(); val anon = anonymous; val id = c.optString("id")
                    pledgeFor = null
                    scope.launch {
                        com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.supportPledge(id, list, anon) } }
                            .onSuccess { n -> message = if (n > 0) "جزاك الله خيرًا، سُجّلت كفالتك. حوّل المبلغ ثم أرسل إثبات التحويل من «كفالاتي»" else "تعذّر التسجيل (قد تكون الفترة اكتملت)"; isError = n == 0; reload(true) }
                            .onFailure { message = it.message ?: "تعذر التسجيل"; isError = true }
                    }
                }) { Text("تأكيد التكفّل") }
            },
            dismissButton = { TextButton(onClick = { pledgeFor = null }) { Text("إلغاء") } },
        )
    }
    proofFor?.let { ProofDialog(it.first, it.second) { proofFor = null } }
    threadFor?.let { t -> ThreadSheet("pledge", t.first, t.second, onDismiss = { threadFor = null }) }
    transferFor?.let { id ->
        TransferDialog(onDismiss = { transferFor = null }, onSubmit = { ref, image ->
            transferFor = null
            scope.launch {
                com.mohammedsamir.halaqati.ui.runCatchingCancellable { withContext(Dispatchers.IO) { AppGraph.repo.submitTransfer(id, ref, image) } }
                    .onSuccess { ok -> message = if (ok) "وصل إثبات التحويل إلى المدير، جزاك الله خيرًا" else "تعذّر إرسال الإثبات"; isError = !ok; reload(true) }
                    .onFailure { message = it.message ?: "تعذّر الإرسال"; isError = true }
            }
        })
    }
}

/** RC86: one compact donor row (about 72dp) instead of a tall card: a gradient badge with the initial and a girih lattice, the name, the contact and what the donor sees. */
@Composable
private fun DonorRow(d: JSONObject, sees: String, index: Int, onAssign: () -> Unit) {
    val pairs = listOf(HalaqatiGradients.Emerald, HalaqatiGradients.Blue, HalaqatiGradients.Violet, HalaqatiGradients.Teal, HalaqatiGradients.Rose, HalaqatiGradients.Orange, HalaqatiGradients.Gold)
    val name = d.optString("name").ifBlank { "مانح" }
    val pair = pairs[(name.hashCode().let { if (it < 0) -it else it } + index) % pairs.size]
    Surface(
        Modifier.fillMaxWidth().clickable { onAssign() }, shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface, border = cardHairline(),
    ) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(62.dp).fillMaxHeight().background(pair.brush()).nourPattern(PatternLevel.Tile),
                contentAlignment = Alignment.Center,
            ) { Text(name.trim().take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(d.str("email").ifBlank { d.str("phone") }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Visibility, null, Modifier.size(14.dp), tint = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"))
                    Text(sees, style = MaterialTheme.typography.labelMedium, color = com.mohammedsamir.halaqati.ui.theme.textAccent("primary"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            IconButton(onClick = onAssign, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Tune, contentDescription = "تحديد الحلقات") }
        }
    }
}
