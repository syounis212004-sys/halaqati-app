package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.data.WorkModeHolder
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.SyncState
import com.mohammedsamir.halaqati.ui.components.*
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.nourHeroFill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

internal data class ProgramDay(
    val students: Int,
    val sessions: Int,
    val present: Int,
    val absent: Int,
    val assessed: Int?,
    val followUp: List<Pair<String, String>>,
)

/** Program-only daily metrics. A missing attendance record is never treated as presence or absence. */
@Composable
internal fun ProgramDailyScreen(
    profile: Profile,
    sync: SyncState,
    navigate: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    followUpOnly: Boolean = false,
) {
    val mode by WorkModeHolder.state.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val ids = mode.programIds
    var data by remember(profile.id, ids) { mutableStateOf<ProgramDay?>(null) }
    var error by remember(profile.id, ids) { mutableStateOf(false) }
    LaunchedEffect(profile.id, ids, refresh, sync) {
        if (ids.isEmpty()) return@LaunchedEffect
        error = false
        try {
            data = withContext(Dispatchers.IO) {
                val repo = AppGraph.repo
                val members = ids.flatMap { repo.studentsForHalaqa(it, forceRefresh = refresh > 0) }.filter { it.status == "active" }.distinctBy { it.id }
                val memberIds = members.map { it.id }.toSet()
                val today = LocalDate.now(GazaTime.zone).toString()
                val sessions = repo.sessions(forceRefresh = refresh > 0).filter { it.halaqaId in ids && it.date == today && !it.archived && it.status != "cancelled" }
                val attendance = sessions.flatMap { repo.attendanceForSession(it.id).values }.filter { it.studentId in memberIds }
                val present = attendance.filter { it.status in setOf("present", "late") }.map { it.studentId }.toSet()
                val absent = attendance.filter { it.status == "absent" }.map { it.studentId }.toSet() - present
                val lessons = sessions.filter { it.type == "lesson" }
                val assessed = if (lessons.isEmpty()) emptySet() else runCatching {
                    lessons.flatMap { repo.educationScores(it.id, refresh = refresh > 0).filterValues { it.containsKey("general") }.keys }.toSet().intersect(memberIds)
                }.getOrNull()
                ProgramDay(members.size, sessions.size, present.size, absent.size, assessed?.size,
                    members.filter { it.id in absent }.map { it.id to it.fullName })
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { error = true }
    }
    ProgramDailyContent(
        scopeName = mode.selectedId?.let { mode.nameById[it] } ?: "البرامج المحددة",
        hasScope = ids.isNotEmpty(), data = data, error = error,
        role = profile.role, navigate = { raw ->
            val selected = mode.selectedId
            navigate(if (raw.startsWith("student:") && selected != null) "$raw?activityId=$selected" else raw)
        }, onBack = onBack, onRefresh = { refresh++ },
        followUpOnly = followUpOnly, scopeBar = { WorkScopeBar(profile.role) },
    )
}

/** Same screen used for the real program and the isolated guided exercise. */
@Composable
internal fun ProgramDailyContent(
    scopeName: String,
    hasScope: Boolean,
    data: ProgramDay?,
    error: Boolean,
    role: com.mohammedsamir.halaqati.model.UserRole,
    navigate: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    followUpOnly: Boolean = false,
    scopeBar: @Composable () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        AppTopBar(if (followUpOnly) "متابعة البرامج" else "لوحة البرامج", onBack = onBack, onRefresh = onRefresh)
        scopeBar()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .nourHeroFill(cs.primary)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = scopeName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (followUpOnly) "متابعة غياب اليوم المسجّل" else "ملخص اليوم لبرامج التلاوة والأنشطة",
                                style = MaterialTheme.typography.bodySmall,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (data != null && !followUpOnly) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = HalaqatiDesignColors.GoldCtaBg,
                                contentColor = HalaqatiDesignColors.GoldCtaInk,
                            ) {
                                Text(
                                    text = "${data.students} مشارك",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    Image(
                        painter = painterResource(id = R.drawable.hq_divider_gold),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(0.55f).height(8.dp).align(Alignment.CenterHorizontally),
                    )
                    if (data != null && !followUpOnly) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "جلسات" to data.sessions.toString(),
                                "حضور" to data.present.toString(),
                                "غياب" to data.absent.toString(),
                            ).forEach { (label, value) ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = HalaqatiDesignColors.GoldSoft, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            val day = data
            if (!hasScope) item { EmptyState("لا يوجد برنامج محدد") }
            else if (day == null && !error) item { LoadingSkeleton(rows = 3) }
            if (error) item { StateNotice("تعذر تحديث بيانات البرامج", kind = "warning") }
            if (day != null) {
                if (!followUpOnly) {
                    item { MetricCard("مقيّمون تربويًا اليوم", day.assessed?.toString() ?: "—") }
                    item { Button(onClick = { navigate("session_today") }, modifier = Modifier.fillMaxWidth()) { Text("جلسات اليوم") } }
                    item { HomeShortcuts(showPlans = false, navigate = navigate, showAwards = role == com.mohammedsamir.halaqati.model.UserRole.ADMIN, role = role) }
                }
                item { Text("متابعة الغياب المسجّل", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                if (day.followUp.isEmpty()) item { EmptyState("لا توجد حالات غياب مسجّل اليوم") }
                items(day.followUp, key = { it.first }) { row ->
                    ElevatedCard(onClick = { navigate("student:${row.first}") }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(row.second, fontWeight = FontWeight.SemiBold)
                            Text("غياب مسجّل اليوم", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
