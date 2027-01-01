@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens


import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.items
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.theme.cardHairline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** RC46: hand-off from the awards page to the certificate studio (one tap per winner). */
object AwardCertificateBus {
    data class Request(val month: String, val studentId: String, val categoryId: String?, val rank: Int)

    @Volatile
    var pending: Request? = null
}

internal fun JSONArray.awardObjects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

internal fun awardNum(v: Double): String =
    if (!v.isFinite()) "—" else if (v == Math.rint(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)

internal fun medalLabel(rank: Int) = when (rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> "$rank" }

internal fun medalColor(rank: Int): Color = when (rank) {
    1 -> Color(0xFFC9A227)
    2 -> Color(0xFF8E9AAF)
    3 -> Color(0xFFB87333)
    else -> Color(0xFF6B7280)
}

@Composable
internal fun AwardRankMedallion(rank: Int, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (rank) {
        1 -> HalaqatiDesignColors.GoldCtaBg to HalaqatiDesignColors.GoldCtaInk
        2 -> Color(0xFFD5DCE4) to HalaqatiDesignColors.GoldCtaInk
        3 -> Color(0xFFD49A6A) to HalaqatiDesignColors.GoldCtaInk
        else -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    Surface(
        modifier = modifier.size(36.dp),
        shape = CircleShape,
        color = bg,
        contentColor = fg,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
        }
    }
}

internal fun awardMonthLabel(month: String): String {
    val parts = month.take(7).split("-")
    val names = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return month
    return "${names.getOrNull(m - 1) ?: month} ${parts[0]}"
}

internal fun awardPayloadMatches(payload: JSONObject, month: String, scope: String): Boolean =
    payload.optString("month").take(7) == month && payload.optString("scope") == scope

@Composable
fun AwardsScreen(profile: Profile, pending: Int, onRefresh: () -> Unit, navigate: (String) -> Unit = {}, onBack: (() -> Unit)? = null) {
    var months by remember(profile.id) { mutableStateOf<List<JSONObject>>(emptyList()) }
    var month by rememberSaveable(profile.id) { mutableStateOf<String?>(null) }
    var scopeKind by rememberSaveable(profile.id) { mutableStateOf("halaqa") }
    var tab by rememberSaveable(profile.id) { mutableIntStateOf(0) }
    var revision by remember(profile.id) { mutableIntStateOf(0) }
    var data by remember(profile.id, month, scopeKind, revision) { mutableStateOf<JSONObject?>(null) }
    var loadingMonths by remember(profile.id, revision) { mutableStateOf(true) }
    var loadingData by remember(profile.id, month, scopeKind, revision) { mutableStateOf(month != null) }
    val loading = loadingMonths || loadingData
    val busy = false
    var message by remember(profile.id) { mutableStateOf<String?>(null) }
    var isError by remember(profile.id) { mutableStateOf(false) }

    fun loadMonths(pick: String? = null) {
        if (pick != null) month = pick
        revision++
    }
    fun loadMonth() { revision++ }

    // Key the effects and the payload by account, month, scope and refresh request.
    // A late result from another selection must never become the visible result.
    LaunchedEffect(profile.id, revision) {
        loadingMonths = true
        com.mohammedsamir.halaqati.ui.runCatchingCancellable {
            withContext(Dispatchers.IO) { AppGraph.repo.awardMonths() }
        }.onSuccess { list ->
            months = list.filter { it.optString("status") == "approved" }
            month = month?.takeIf { m -> months.any { it.optString("month").take(7) == m } }
                ?: months.firstOrNull()?.optString("month")?.take(7)
        }.onFailure {
            message = it.message ?: "تعذر تحميل الأشهر"
            isError = true
        }
        loadingMonths = false
    }
    LaunchedEffect(profile.id, month, scopeKind, revision) {
        val selectedMonth = month ?: run { loadingData = false; return@LaunchedEffect }
        val selectedScope = scopeKind
        loadingData = true
        com.mohammedsamir.halaqati.ui.runCatchingCancellable {
            withContext(Dispatchers.IO) { AppGraph.repo.adminAwards("$selectedMonth-01", selectedScope) }
        }.onSuccess { payload ->
            if (awardPayloadMatches(payload, selectedMonth, selectedScope) && payload.optString("status") == "approved") {
                data = payload
            } else {
                data = null
                message = "لا توجد نتيجة تاريخية معتمدة لهذا الاختيار"
                isError = true
            }
        }.onFailure {
            message = it.message ?: "تعذر تحميل التكريم"
            isError = true
            data = null
        }
        loadingData = false
    }

    val status = data?.optString("status").orEmpty().ifBlank {
        months.firstOrNull { it.optString("month").take(7) == month }?.optString("status").orEmpty()
    }
    val isDraft = false
    val groups = data?.optJSONArray("groups")?.awardObjects().orEmpty()
    val tathbit = data?.optJSONArray("tathbit")?.awardObjects().orEmpty()
    val isDark = MaterialTheme.colorScheme.background.luminance() < .5f

    Column(Modifier.fillMaxSize()) {
        AppTopBar(title = "أرشيف التكريم", onBack = onBack, onRefresh = { loadMonths(); onRefresh() }, pending = pending)
        LazyColumn(
            state = androidx.compose.foundation.lazy.rememberLazyListState(),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            message?.let { item { StateNotice(it, if (isError) "danger" else "success") } }
            item { StateNotice("النتائج المعتمدة سابقًا للعرض فقط. الحساب الجديد من شاشة التكريم الشهري.", "info") }
            item {
                SegmentedTabs(listOf("الملخص", "الترتيب", "الأهلية", "الإعدادات"), tab, { tab = it })
            }
            if (months.isNotEmpty()) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(months) { row ->
                        val key = row.optString("month").take(7)
                        val tag = if (row.optString("status") == "approved") "معتمد" else "مسودة"
                        ProFilterChip(month == key, { if (!busy) month = key }, "${awardMonthLabel(key)} · $tag")
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProFilterChip(scopeKind == "halaqa", { if (!busy) scopeKind = "halaqa" }, "كل حلقة على حدة")
                    ProFilterChip(scopeKind == "category", { if (!busy) scopeKind = "category" }, "الفئة عبر كل الحلقات")
                }
            }
            if (status == "approved") item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) MaterialTheme.colorScheme.tertiaryContainer else HalaqatiDesignColors.GoldSoft,
                    contentColor = if (isDark) MaterialTheme.colorScheme.onTertiaryContainer else HalaqatiDesignColors.Gold,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("معتمد · ظاهر للمانح", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (loading) item { LoadingSkeleton(rows = 3) }
            if (!loading && month == null) item {
                EmptyState("لا يوجد تكريم سابق معتمد في الأرشيف.")
            }
            if (!loading && month != null && data == null) item {
                StateNotice("لا تتوفر نتائج مؤكدة لهذا الاختيار. أعد التحميل عند توفر الاتصال.", "warning")
            }
            when (tab) {
                0 -> if (!loading && data != null) {
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            border = cardHairline(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.hq_tile_trophy),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Text("ملخص الحفظ والسرد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ArchiveMetricTile("سجلات النطاق", groups.sumOf { it.optInt("students") }.toString(), Modifier.weight(1f))
                                    ArchiveMetricTile("المراكز الظاهرة", groups.sumOf { it.optJSONArray("winners")?.length() ?: 0 }.toString(), Modifier.weight(1f), highlight = true)
                                }
                                ArchiveMetricTile("المجموعات دون مراكز", groups.count { (it.optJSONArray("winners")?.length() ?: 0) == 0 }.toString(), Modifier.fillMaxWidth())
                                TextButton(onClick = { tab = 1 }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                                    Text("عرض الترتيب")
                                }
                            }
                        }
                    }
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            border = cardHairline(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("مسار التثبيت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${tathbit.size} سجلًا بلغ حد الإنجاز الحالي (90٪)",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                )
                                Text(
                                    "هذا عرض لبيانات التثبيت الحالية، وليس ترتيبًا مستقلًا معتمدًا.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { tab = 1 }, modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget)) {
                                    Text("عرض النتائج")
                                }
                            }
                        }
                    }
                }
                1 -> if (!loading && data != null) {
                    val rankedGroups = groups.filter { (it.optJSONArray("winners")?.length() ?: 0) > 0 }
                    if (rankedGroups.isEmpty()) item { EmptyState("لا توجد مراكز مسجلة للحفظ والسرد في هذا النطاق.") }
                    items(rankedGroups) { g ->
                        AwardGroupCard(g, isDraft, status == "approved", month, navigate, onExclude = {})
                    }
                    if (tathbit.isNotEmpty()) {
                        item { Text("إنجاز مسار التثبيت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                        items(tathbit) { row ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(row.optString("name"), fontWeight = FontWeight.SemiBold)
                                        Text(row.optString("halaqa_name"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        "${awardNum(row.optDouble("pct"))}٪",
                                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
                2 -> if (!loading && data != null) {
                    item {
                        Text("مراجعة الأهلية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("يعرض الخادم الحالي أقرب سجل غير مصنف في كل مجموعة فقط؛ القائمة الكاملة تحتاج تطوير محرك التكريم.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(groups) { g ->
                        Card(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            border = cardHairline(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(awardGroupTitle(g), fontWeight = FontWeight.Bold)
                                val miss = g.optJSONObject("best_miss")
                                if (miss != null) {
                                    Text(miss.optString("name"), style = MaterialTheme.typography.bodyMedium)
                                    Text(miss.optString("reason").ifBlank { "سبب عدم التصنيف غير متاح" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    Text("لا يوجد سجل غير مصنف متاح في هذه المجموعة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                3 -> item {
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        border = cardHairline(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("معايير الحساب الحالية", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("الدرجة من ١٠٠", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                            Text("حفظ ٤٠ · سرد ٣٠ · حضور ١٠ · سلوك ١٠ · جودة التسميع ١٠.")
                            Text("الشروط الحالية: حفظ أكثر من ٩٠٪، سرد ١٠٠٪، غياب بلا عذر لا يزيد على جلستين.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("عند التساوي: الصفحات ثم الجودة ثم السلوك ثم الحضور.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            StateNotice("هذه المعايير للعرض فقط. التخصيص يحتاج إصدار محرك الحساب الجديد.", "info")
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun ArchiveMetricTile(label: String, value: String, modifier: Modifier = Modifier, highlight: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < .5f
    val bg = when {
        highlight && isDark -> cs.tertiaryContainer
        highlight -> HalaqatiDesignColors.GoldSoft
        else -> cs.surfaceContainerHigh
    }
    val fg = when {
        highlight && isDark -> cs.onTertiaryContainer
        highlight -> HalaqatiDesignColors.Gold
        else -> cs.onSurface
    }
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = bg, contentColor = fg) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlight) fg else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun awardGroupTitle(g: JSONObject): String =
    listOf(g.optString("halaqa_name").takeIf { it.isNotBlank() && it != "null" }, g.optString("category_name")).filterNotNull().joinToString(" · ")

@Composable
private fun AwardGroupCard(
    g: JSONObject, isDraft: Boolean, approved: Boolean, month: String?,
    navigate: (String) -> Unit, onExclude: (JSONObject) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val winners = g.optJSONArray("winners")?.awardObjects().orEmpty()
    val title = awardGroupTitle(g)
    Card(
        Modifier.fillMaxWidth(),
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
                        text = title,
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
                            text = "${g.optInt("students")} طالبًا",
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
                if (winners.isEmpty()) {
                    val miss = g.optJSONObject("best_miss")
                    StateNotice("لا شهادة لهذه المجموعة: لم يستوفِ أي طالب الشروط." + (miss?.let { " أقرب طالب: ${it.optString("name")} (${awardNum(it.optDouble("score"))}) — ${it.optString("reason")}" } ?: ""), "warning")
                }
                winners.forEach { w ->
                    val rank = w.optInt("rank")
                    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AwardRankMedallion(rank)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(w.optString("name"), fontWeight = FontWeight.Bold, color = cs.onSurface)
                                    Text(
                                        "المركز $rank · ${awardNum(w.optDouble("pages"))} صفحة",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "${awardNum(w.optDouble("score"))} / 100",
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = cs.primary,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                "حفظ ${awardNum(w.optDouble("hifz_pct"))}٪ · سرد ${awardNum(w.optDouble("sard_pct").coerceAtMost(100.0))}٪ · حضور ${awardNum(w.optDouble("attendance_pct").coerceAtMost(100.0))}٪ · سلوك ${awardNum(w.optDouble("behavior").coerceAtMost(100.0))}٪ · جودة ${awardNum(w.optDouble("quality").coerceAtMost(100.0))}٪",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = cs.onSurfaceVariant,
                            )
                            // Do not grant sharing consent from the admin UI; owner consent needs a server contract.
                            if (isDraft || (approved && rank == 1 && month != null)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (isDraft) TextButton(
                                        onClick = { onExclude(w) },
                                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) { Text("استبعاد") }
                                    if (approved && rank == 1 && month != null) TextButton(
                                        onClick = {
                                            AwardCertificateBus.pending = AwardCertificateBus.Request(
                                                month, w.optString("student_id"), g.optString("category_id").takeIf { it.isNotBlank() && it != "null" }, rank,
                                            )
                                            navigate("certificates")
                                        },
                                        modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                                    ) { Text("إصدار شهادة") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
