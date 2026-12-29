package com.mohammedsamir.halaqati.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.ContestStatus
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.EmptyState
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradients
import com.mohammedsamir.halaqati.ui.components.LoadingSkeleton
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.SegmentedTabs
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.runCatchingCancellable
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * "المساهمة": unified contribution hub for ALL roles.
 *  - Tab 0 ("تبرّع وكفالة"): guardians keep full sponsorship flow ([SponsorSupport]);
 *    all other roles see the association's approved default account, governance note, and shareable open support cards.
 *  - Tab 1 ("المسابقات"): read-only contests for guardians; contest creation shortcut for staff.
 *  - Tab 2 ("التذكير"): local rotating authentic reminder panel.
 */
@Composable
fun ContributeScreen(profile: Profile, pending: Int, onRefresh: () -> Unit, navigate: (String) -> Unit) {
    var tick by rememberSaveable { mutableIntStateOf(0) }
    val guardian = profile.role == UserRole.GUARDIAN
    val tabs = listOf("تبرّع وكفالة", "المسابقات", "التذكير")
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val dailyQuote = remember { ContributionQuotes.daily() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            title = "المساهمة",
            kicker = "أهلًا بك، " + profile.fullName.trim().substringBefore(' '),
            onRefresh = { tick++; onRefresh() },
            pending = pending,
        )
        SegmentedTabs(
            options = tabs,
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        DailyInspirationCard(
            quote = dailyQuote,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Box(Modifier.weight(1f)) {
            when {
                tab == 0 && guardian -> SponsorSupport(profile, tick, showRewards = false)
                tab == 0 -> StaffDonationTab(tick = tick)
                tab == 1 && guardian -> ReadOnlyContestsScreen(embedded = true, reloadTick = tick)
                tab == 1 -> StaffContributeTab(role = profile.role, tick = tick, navigate = navigate)
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { ReminderPanel(role = profile.role.name) }
                }
            }
        }
    }
}

@Composable
private fun DailyInspirationCard(quote: ContributionQuote, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .nourHeroFill(primary = MaterialTheme.colorScheme.primary)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = listOf(HalaqatiGradients.Gold.a, HalaqatiGradients.Gold.b),
                    ringColor = HalaqatiDesignColors.AntiqueGold,
                    iconTint = Color.White,
                    iconVector = Icons.Default.MenuBook,
                    sizeDp = 28.dp,
                    iconSizeDp = 15.dp,
                )
                Text(
                    if (quote.kind == ContributionQuoteKind.QURAN) "آية اليوم في فضل البذل" else "حديث اليوم في فضل الخير",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = HalaqatiDesignColors.GoldCtaBg,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = HalaqatiDesignColors.GoldCtaBg,
                ) {
                    Text(
                        quote.source,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = HalaqatiDesignColors.GoldCtaInk,
                        maxLines = 1,
                    )
                }
            }
            Text(
                quote.text,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = Color.White,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Image(
                painter = painterResource(id = R.drawable.hq_divider_gold),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(0.42f).height(6.dp).align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun StaffDonationTab(tick: Int) {
    val context = LocalContext.current
    val online by AppGraph.connectivity.online.collectAsState()
    var defaults by remember { mutableStateOf<JSONObject?>(null) }
    var cards by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var warning by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tick) {
        loading = true
        val force = tick > 0
        var loadFailed = false
        val loaded = withContext(Dispatchers.IO) {
            val d = runCatchingCancellable { AppGraph.repo.supportDefaults(force) }
                .onFailure { loadFailed = true }
                .getOrNull()
            val c = runCatchingCancellable { AppGraph.repo.supportCards(force) }
                .onFailure { loadFailed = true }
                .getOrDefault(emptyList())
            d to c
        }
        defaults = loaded.first
        cards = loaded.second.filter { it.optString("status") == "open" }
        warning = if (loadFailed && online) "تعذر تحديث كامل بيانات التبرع، يمكنك إعادة المحاولة من زر التحديث." else null
        loading = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        warning?.let { item { StateNotice(it, "warning") } }
        if (loading && defaults == null && cards.isEmpty()) {
            item { LoadingSkeleton(rows = 3) }
        }
        item {
            PaymentInfoCard(pay = defaults, amount = null)
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HalaqatiGradientIconMedallion(
                        gradientColors = listOf(HalaqatiGradients.Gold.a, HalaqatiGradients.Gold.b),
                        ringColor = HalaqatiDesignColors.AntiqueGold,
                        iconTint = Color.White,
                        iconVector = Icons.Default.Policy,
                        sizeDp = 34.dp,
                        iconSizeDp = 18.dp,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "حوكمة الحسابات المعتمدة",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "الحساب المعروض أعلاه هو الحساب الافتراضي المعتمد للجمعية. لاقتراح حساب خاص بحلقتك، نسّق مع مسؤول الجمعية ليتم اعتماده رسميًا قبل نشره.",
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            Text(
                "بطاقات الدعم المفتوحة للمشاركة",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        if (!loading && cards.isEmpty()) {
            item { EmptyState("لا توجد بطاقات دعم مفتوحة حاليًا.") }
        }
        items(cards, key = { it.optString("id").ifBlank { it.optString("title") } }) { card ->
            val title = card.optString("title")
            val desc = card.optString("description").takeIf { it != "null" }.orEmpty()
            val amount = card.amountOrNull()
            val halaqaName = card.optString("halaqa_name").takeIf { it != "null" }.orEmpty()
            val account = card.optJSONObject("pay").payField("account").ifBlank { defaults.payField("account") }
            val provider = card.optJSONObject("pay").payField("provider").ifBlank { defaults.payField("provider") }
            val shareText = buildString {
                append(title)
                if (desc.isNotBlank()) append("\n$desc")
                if (halaqaName.isNotBlank()) append("\nالحلقة: $halaqaName")
                if (amount != null) append("\nالمبلغ: $amount")
                if (account.isNotBlank()) {
                    append("\nحساب التحويل")
                    if (provider.isNotBlank()) append(" ($provider)")
                    append(": $account")
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiGradients.Emerald.a, HalaqatiGradients.Emerald.b),
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconTint = Color.White,
                            iconVector = Icons.Default.VolunteerActivism,
                            sizeDp = 36.dp,
                            iconSizeDp = 18.dp,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            val meta = listOfNotNull(
                                halaqaName.takeIf { it.isNotBlank() },
                                amount,
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(
                                    meta,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    if (desc.isNotBlank()) {
                        Text(
                            desc,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "مشاركة بطاقة الدعم"))
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("مشاركة البطاقة")
                    }
                }
            }
        }
    }
}

@Composable
private fun StaffContributeTab(role: UserRole, tick: Int, navigate: (String) -> Unit) {
    var line by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tick) {
        line = runCatchingCancellable {
            withContext(Dispatchers.IO) {
                if (role == UserRole.ADMIN) {
                    val n = AppGraph.repo.contestsAdmin(false).count { it.status == ContestStatus.PENDING }
                    if (n == 0) "لا توجد مسابقات بانتظار قرارك" else "بانتظار قرارك: $n"
                } else {
                    val mine = AppGraph.repo.contestsMine(false)
                    if (mine.isEmpty()) "لم تُنشئ مسابقة بعد" else "مسابقاتك: ${mine.count { it.status == ContestStatus.APPROVED }} معتمدة، ${mine.count { it.status == ContestStatus.PENDING }} بانتظار المدير"
                }
            }
        }.getOrNull()
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiGradients.Gold.a, HalaqatiGradients.Gold.b),
                            ringColor = HalaqatiDesignColors.AntiqueGold,
                            iconTint = Color.White,
                            iconVector = Icons.Default.EmojiEvents,
                            sizeDp = 42.dp,
                            iconSizeDp = 22.dp,
                        )
                        Text(
                            "أنشئ مسابقة لحلقتك",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        if (role == UserRole.ADMIN) "تُعتمد مسابقتك فورًا وتظهر لمحفّظي الحلقة ومشرفيها وأولياء أمور طلابها وطلابها."
                        else "تصل مسابقتك إلى مدير النظام للاعتماد، ثم تظهر لمحفّظي الحلقة ومشرفيها وأولياء أمور طلابها وطلابها.",
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        line?.let { item { StateNotice(it, "info") } }
        item {
            Button(
                onClick = { navigate("contests") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("فتح المسابقات وإنشاء مسابقة")
            }
        }
    }
}
