package com.mohammedsamir.halaqati.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.data.AppGraph
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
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
import kotlinx.coroutines.Dispatchers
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

private data class StudentHomeSummary(
    val studentName: String? = null,
    val photoPath: String? = null,
    val halaqaName: String? = null,
    val isTathbit: Boolean = false,
    val rankNo: Int? = null,
    val totalStudents: Int? = null,
    val hifzPages: Double? = null,
    val reviewPages: Double? = null,
    val sardPages: Double? = null,
    val tathbitPages: Double? = null,
    val presentSessions: Int? = null,
    val totalSessions: Int? = null,
)

private fun formatPages(value: Double?): String {
    if (value == null || value.isNaN()) return "—"
    return if (value % 1.0 == 0.0) String.format(Locale.US, "%.0f", value)
    else String.format(Locale.US, "%.1f", value)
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

@Composable
fun StudentHomeScreen(
    profile: Profile,
    pending: Int,
    onRefresh: () -> Unit,
    navigate: (String) -> Unit,
) {
    val greeting = remember { RolePhrases.greeting(LocalTime.now().hour) }
    val phrase = remember { RolePhrases.forRole("student", LocalDate.now().toEpochDay()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var summary by remember(profile.id) {
        mutableStateOf(
            StudentHomeSummary(
                studentName = profile.fullName.trim().ifBlank { null },
                photoPath = profile.avatarPath.takeIf { it.isNotBlank() && it != "null" },
            ),
        )
    }

    LaunchedEffect(profile.id, refreshTick) {
        val loaded = withContext(Dispatchers.IO) {
            val online = runCatchingCancellable { AppGraph.repo.online() }.getOrDefault(false)
            val student = runCatchingCancellable {
                AppGraph.repo.guardianChildren(
                    forceRefresh = online && refreshTick > 0,
                    requireFresh = false,
                ).firstOrNull { it.status == "active" }
            }.getOrNull()

            if (student == null) {
                return@withContext StudentHomeSummary(
                    studentName = profile.fullName.trim().ifBlank { null },
                    photoPath = profile.avatarPath.takeIf { it.isNotBlank() && it != "null" },
                )
            }

            val overview = runCatchingCancellable {
                AppGraph.repo.guardianChildOverview(student.id)
            }.getOrNull()

            val studentJson = overview?.optJSONObject("student")
            val monthJson = overview?.optJSONObject("month")
            val isTathbit = student.track == "tathbit"
            val trackKey = if (isTathbit) "tathbit" else "hifz"
            val now = LocalDate.now()
            val board = runCatchingCancellable {
                AppGraph.repo.guardianCompetition(
                    studentId = student.id,
                    track = trackKey,
                    scope = "halaqa",
                    from = YearMonth.now().atDay(1).toString(),
                    to = now.toString(),
                )
            }.getOrNull()
            val (rankNo, totalStudents) = parseStudentRank(board, student.id)

            StudentHomeSummary(
                studentName = student.fullName.trim().ifBlank { profile.fullName.trim().ifBlank { null } },
                photoPath = studentJson?.nonBlankString("photo_path")
                    ?: student.photoPath?.takeIf { it.isNotBlank() && it != "null" }
                    ?: profile.avatarPath.takeIf { it.isNotBlank() && it != "null" },
                halaqaName = studentJson?.nonBlankString("halaqa_name"),
                isTathbit = isTathbit,
                rankNo = rankNo,
                totalStudents = totalStudents,
                hifzPages = monthJson?.optNonNegativeDouble("hifz"),
                reviewPages = monthJson?.optNonNegativeDouble("review"),
                sardPages = monthJson?.optNonNegativeDouble("sard"),
                tathbitPages = monthJson?.optNonNegativeDouble("tathbit"),
                presentSessions = monthJson?.optNonNegativeInt("present"),
                totalSessions = monthJson?.optNonNegativeInt("sessions"),
            )
        }
        summary = loaded
    }

    val displayName = summary.studentName ?: profile.fullName.trim().ifBlank { "طالب القرآن" }
    val trackLabel = if (summary.isTathbit) "مسار التثبيت" else "مسار الحفظ العام"
    val rankValue = when {
        summary.rankNo != null && summary.totalStudents != null -> "#${summary.rankNo}/${summary.totalStudents}"
        summary.rankNo != null -> "#${summary.rankNo}"
        else -> "—"
    }
    val totalSess = summary.totalSessions
    val presentSess = summary.presentSessions
    val attendanceValue = when {
        presentSess != null && totalSess != null && totalSess > 0 -> "$presentSess/$totalSess"
        presentSess != null -> "$presentSess"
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
                        StudentAvatar(
                            photoPath = summary.photoPath,
                            name = displayName,
                            size = 56.dp,
                        )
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
                            val metaLine = buildString {
                                summary.halaqaName?.let {
                                    append(it)
                                    append(" · ")
                                }
                                append(trackLabel)
                            }
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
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

            // Live stats tiles (tabular numerals, single-line labels).
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StudentStatTile(
                        label = "الترتيب",
                        value = rankValue,
                        accent = HalaqatiDesignColors.AntiqueGold,
                        modifier = Modifier.weight(1f),
                    )
                    StudentStatTile(
                        label = "الحضور",
                        value = attendanceValue,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (summary.isTathbit) {
                    StudentStatTile(
                        label = "التثبيت",
                        value = formatPages(summary.tathbitPages),
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StudentStatTile(
                            label = "الحفظ",
                            value = formatPages(summary.hifzPages),
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        StudentStatTile(
                            label = "المراجعة",
                            value = formatPages(summary.reviewPages),
                            accent = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f),
                        )
                        StudentStatTile(
                            label = "السرد",
                            value = formatPages(summary.sardPages),
                            accent = HalaqatiDesignColors.AntiqueGold,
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

@Composable
private fun StudentStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.heightIn(min = 68.dp),
        shape = RoundedCornerShape(HalaqatiUiTokens.RadiusCard),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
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
