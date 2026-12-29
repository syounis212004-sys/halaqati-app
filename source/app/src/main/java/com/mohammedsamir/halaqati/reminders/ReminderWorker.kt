package com.mohammedsamir.halaqati.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mohammedsamir.halaqati.push.NotificationHelper
import com.mohammedsamir.halaqati.ui.screens.ContributionQuotes

/** Shows the reminder (when it is still on and the person is signed in) and schedules the next one. */
class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val r = ReminderPrefs.load(ctx)
        val role = ReminderPrefs.role(ctx)
        val fallback = ReminderTexts.forRole(role)
        val target = inputData.getLong(ReminderScheduler.KEY_TARGET, 0L)
        val late = if (target > 0) System.currentTimeMillis() - target else 0L
        if (r.enabled && fallback != null && late <= ReminderScheduler.MAX_LATE_MS) {
            val content = ReminderTexts.forReminder(role = role, focus = ReminderPrefs.focus(ctx))
            if (content != null) {
                NotificationHelper.showReminder(
                    context = ctx,
                    title = content.first,
                    body = content.second,
                )
            }
        }
        ReminderScheduler.apply(ctx, fromWorker = true)
        return Result.success()
    }
}

/** Fixed texts and rotating offline quotes per role/focus, kept in the app (they never come from the server). */
object ReminderTexts {
    fun forRole(role: String): Pair<String, String>? = when (role.uppercase()) {
        "GUARDIAN" -> "تكفّل بحلقة أبنائك" to "ساهم بكفالة أو دعم لحلقة أبنائك. افتح صفحة المساهمة."
        "TEACHER", "SUPERVISOR", "ADMIN" -> "أنشئ مسابقة لحلقتك" to "حفّز طلابك بمسابقة جديدة. افتح صفحة المساهمة."
        else -> null
    }

    fun forReminder(role: String, focus: String): Pair<String, String>? {
        val fallback = forRole(role) ?: return null
        val quote = runCatching { ContributionQuotes.forReminder(focus = focus) }.getOrNull()
        val body = quote
            ?.takeIf { it.text.isNotBlank() && it.source.isNotBlank() }
            ?.let { "${it.text} — (${it.source})" }
            ?: return fallback
        val title = when (focus) {
            "charity" -> "تذكير بالصدقة والكفالة"
            "contests" -> "تذكير بالمسابقات"
            else -> "تذكير بالخير والمساهمة"
        }
        return title to body
    }
}
