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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.AppTopBar
import com.mohammedsamir.halaqati.ui.components.HalaqatiAmbient
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiHeaderStyle
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.dashboard.RolePhrases
import com.mohammedsamir.halaqati.ui.navigation.AppDestination
import com.mohammedsamir.halaqati.ui.navigation.RoleNavigationPolicy
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import java.time.LocalDate
import java.time.LocalTime

private data class StudentQuickAction(
    val destination: AppDestination,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val gradient: List<Color>,
)

@Composable
fun StudentHomeScreen(
    profile: Profile,
    pending: Int,
    onRefresh: () -> Unit,
    navigate: (String) -> Unit,
) {
    val displayName = profile.fullName.trim().ifBlank { "طالب القرآن" }
    val greeting = remember { RolePhrases.greeting(LocalTime.now().hour) }
    val phrase = remember { RolePhrases.forRole("student", LocalDate.now().toEpochDay()) }

    val quickActions = remember {
        listOf(
            StudentQuickAction(
                destination = AppDestination.GuardianProfile,
                title = "ملف الطالب",
                subtitle = "الحفظ والمراجعة",
                icon = Icons.Default.Person,
                gradient = listOf(Color(0xFF0F4C3A), Color(0xFF1A6B52)),
            ),
            StudentQuickAction(
                destination = AppDestination.Mushaf,
                title = "المصحف الشريف",
                subtitle = "تلاوة ومراجعة",
                icon = Icons.Default.MenuBook,
                gradient = listOf(Color(0xFF134E4A), Color(0xFF0F766E)),
            ),
            StudentQuickAction(
                destination = AppDestination.Contests,
                title = "المسابقات",
                subtitle = "التنافس والتميز",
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
            onRefresh = onRefresh,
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
            // Compact emerald + antique-gold student greeting card.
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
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
