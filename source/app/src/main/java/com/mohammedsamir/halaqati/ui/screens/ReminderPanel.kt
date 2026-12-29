@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mohammedsamir.halaqati.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.push.NotificationHelper
import com.mohammedsamir.halaqati.reminders.Reminder
import com.mohammedsamir.halaqati.reminders.ReminderPrefs
import com.mohammedsamir.halaqati.reminders.ReminderScheduler
import com.mohammedsamir.halaqati.reminders.ReminderTexts
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradientIconMedallion
import com.mohammedsamir.halaqati.ui.components.HalaqatiGradients
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.ProFilterChip
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.components.nourPattern
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiPressSpring
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion
import com.mohammedsamir.halaqati.ui.theme.calmContentSize
import java.time.DayOfWeek
import java.time.ZonedDateTime

/** Arabic week order, Saturday first. */
internal val reminderWeek = listOf(
    DayOfWeek.SATURDAY to "السبت", DayOfWeek.SUNDAY to "الأحد", DayOfWeek.MONDAY to "الاثنين", DayOfWeek.TUESDAY to "الثلاثاء",
    DayOfWeek.WEDNESDAY to "الأربعاء", DayOfWeek.THURSDAY to "الخميس", DayOfWeek.FRIDAY to "الجمعة",
)

private val reminderFocusOptions = listOf(
    "all" to "الكل",
    "charity" to "تذكير بالصدقة والكفالة",
    "contests" to "تذكير بالمسابقات",
)

internal fun dayName(d: DayOfWeek) = reminderWeek.first { it.first == d }.second

/** 18:05 -> "٦:٠٥ م". */
internal fun timeLabel(hour: Int, minute: Int): String {
    val h12 = if (hour % 12 == 0) 12 else hour % 12
    return "${digits(h12)}:${digits("%02d".format(minute))} ${if (hour < 12) "ص" else "م"}"
}

private fun reminderFocusTitle(focus: String): String = when (focus) {
    "charity" -> "تذكير بالصدقة والكفالة"
    "contests" -> "تذكير بالمسابقات"
    else -> "تذكير بالخير والمساهمة"
}

/**
 * The reminder switch, focus, days and time. Everything is kept on this device ([ReminderPrefs] and the same
 * `halaqati_reminders` SharedPreferences for focus) and scheduled on it ([ReminderScheduler]); nothing is read
 * from the server. Turning it on asks for the notification permission (Android 13+) with an explanation first.
 */
@Composable
fun ReminderPanel(role: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val localPrefs = remember(ctx) { ctx.applicationContext.getSharedPreferences("halaqati_reminders", Context.MODE_PRIVATE) }
    var r by remember { mutableStateOf(ReminderPrefs.load(ctx)) }
    var focus by remember(localPrefs) {
        mutableStateOf(
            localPrefs.getString("focus", "all")
                ?.takeIf { it in setOf("all", "charity", "contests") }
                ?: "all",
        )
    }
    var showTime by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    fun permissionMissing() = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    var missing by remember { mutableStateOf(permissionMissing()) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                missing = permissionMissing()
                if (!missing) refused = false
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    fun commit(n: Reminder) {
        r = n
        ReminderPrefs.save(ctx, n)
        ReminderScheduler.apply(ctx)
    }

    fun commitFocus(nextFocus: String) {
        focus = nextFocus
        localPrefs.edit().putString("focus", nextFocus).apply()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        missing = permissionMissing()
        refused = !ok
        if (ok) commit(r.copy(enabled = true))
    }

    val next = ReminderScheduler.nextAt(ZonedDateTime.now(), r)
    val quote = remember(focus) { ContributionQuotes.forReminder(focus) }
    val switchScale by animateFloatAsState(
        targetValue = if (r.enabled) 1.04f else 0.96f,
        animationSpec = HalaqatiPressSpring,
        label = "reminder_switch_scale",
    )

    Surface(
        modifier = modifier.fillMaxWidth().calmContentSize(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (r.enabled) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .nourPattern(level = PatternLevel.Subtle, color = MaterialTheme.colorScheme.primary)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HalaqatiGradientIconMedallion(
                    gradientColors = if (r.enabled) {
                        listOf(HalaqatiGradients.Emerald.a, HalaqatiGradients.Emerald.b)
                    } else {
                        listOf(HalaqatiGradients.Slate.a, HalaqatiGradients.Slate.b)
                    },
                    ringColor = if (r.enabled) HalaqatiDesignColors.AntiqueGold else MaterialTheme.colorScheme.outline,
                    iconTint = Color.White,
                    iconVector = Icons.Default.NotificationsActive,
                    sizeDp = 42.dp,
                    iconSizeDp = 22.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "تذكير من التطبيق",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        ReminderTexts.forRole(role)?.second ?: reminderFocusTitle(focus),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = r.enabled,
                    onCheckedChange = { on ->
                        if (on && permissionMissing()) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else commit(r.copy(enabled = on))
                    },
                    modifier = Modifier.graphicsLayer {
                        val s = if (reducedMotion) 1f else switchScale
                        scaleX = s
                        scaleY = s
                    },
                )
            }

            if (r.enabled && missing) {
                StateNotice(
                    if (refused) "الإشعارات مغلقة لهذا التطبيق. فعّلها من إعدادات الهاتف ليصلك التذكير."
                    else "اسمح بالإشعارات ليصلك التذكير في وقته.",
                    "warning",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!refused) {
                        Button(
                            onClick = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("السماح بالإشعارات") }
                    }
                    OutlinedButton(
                        onClick = {
                            ctx.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("إعدادات الهاتف") }
                }
            }

            if (r.enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("موضوع التذكير", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        reminderFocusOptions.forEach { (key, label) ->
                            ProFilterChip(
                                selected = focus == key,
                                onClick = { commitFocus(key) },
                                label = label,
                                showCheckIcon = false,
                            )
                        }
                    }
                }

                // Rotating authentic quote preview tied to the selected reminder focus
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                if (quote.kind == ContributionQuoteKind.QURAN) "معاينة رسالة التذكير · آية كريمة"
                                else "معاينة رسالة التذكير · حديث شريف",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            quote.text,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Image(
                            painter = painterResource(id = R.drawable.hq_divider_gold),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.4f).height(6.dp).align(Alignment.CenterHorizontally),
                        )
                        Text(
                            quote.source,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.End),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أيام التذكير", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        reminderWeek.forEach { (d, name) ->
                            ProFilterChip(
                                selected = d in r.days,
                                onClick = { commit(r.copy(days = if (d in r.days) r.days - d else r.days + d)) },
                                label = name,
                                showCheckIcon = false,
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showTime = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HalaqatiDesignColors.AntiqueGold),
                ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "الساعة ${timeLabel(r.hour, r.minute)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                    )
                }

                Text(
                    when {
                        r.days.isEmpty() -> "اختر يومًا واحدًا على الأقل."
                        next != null -> "التذكير القادم: ${dayName(next.dayOfWeek)} ${timeLabel(next.hour, next.minute)}. الوقت تقريبي وقد يتأخر بضع دقائق."
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                TextButton(
                    onClick = {
                        val title = reminderFocusTitle(focus)
                        val body = "${quote.text} — (${quote.source})"
                        NotificationHelper.showReminder(ctx, title, body)
                    },
                    enabled = !missing,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إرسال تذكير تجريبي الآن")
                }
            } else {
                Text(
                    "التذكير مُطفأ. لن يصلك أي إشعار منه.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showTime) {
        val state = rememberTimePickerState(initialHour = r.hour, initialMinute = r.minute, is24Hour = false)
        HalaqatiAlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("وقت التذكير") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(
                    onClick = {
                        commit(r.copy(hour = state.hour, minute = state.minute))
                        showTime = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("تأكيد") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTime = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("إلغاء") }
            },
        )
    }
}
