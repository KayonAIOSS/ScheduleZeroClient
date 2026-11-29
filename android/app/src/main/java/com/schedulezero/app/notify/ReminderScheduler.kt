package com.schedulezero.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.weekStart
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object ReminderScheduler {
    const val ACTION_REMINDER = "com.schedulezero.app.REMINDER"
    const val ACTION_SNOOZE = "com.schedulezero.app.SNOOZE"
    const val ACTION_WEEKLY = "com.schedulezero.app.WEEKLY"
    const val ACTION_BREAK = "com.schedulezero.app.BREAK"
    const val EXTRA_STAGE = "stage"
    const val EXTRA_DATE = "date"

    private const val WEEKLY_CODE = 1
    private const val SNOOZE_OFFSET = 1_000_000

    /** Re-computes every pending alarm from scratch. Cheap; called after every change. */
    fun syncAll(context: Context, data: AppData) {
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val lastDate = (data.plans.keys + today.plusDays(21)).max()

        var d = today.minusDays(1)
        while (!d.isAfter(lastDate)) {
            val pi = reminderIntent(context, d, d.toEpochDay().toInt())
            val at = data.reminderTime(d)
            if (at != null && data.reminderEnabled(d) && at.isAfter(now)) {
                setAlarm(context, at, pi)
            } else {
                alarmManager(context).cancel(pi)
            }
            d = d.plusDays(1)
        }
        syncWeekly(context, data, now)
        syncBreak(context, data)
    }

    /** Break alerts: 5 minutes left (yellow) and 1 minute left (red). */
    private fun syncBreak(context: Context, data: AppData) {
        val b = data.breakState
        val nowMs = System.currentTimeMillis()
        for (stage in 1..2) {
            val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_BREAK).putExtra(EXTRA_STAGE, stage)
            val pi = PendingIntent.getBroadcast(context, 10 + stage, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val at = b?.let { it.end - if (stage == 1) 5 * 60_000L else 60_000L }
            if (b != null && at != null && at > nowMs && b.stage < stage) {
                setAlarm(context, LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault()), pi)
            } else {
                alarmManager(context).cancel(pi)
            }
        }
    }

    fun snooze(context: Context, date: LocalDate, minutes: Long) {
        val pi = reminderIntent(context, date, date.toEpochDay().toInt() + SNOOZE_OFFSET)
        setAlarm(context, LocalDateTime.now().plusMinutes(minutes), pi)
    }

    private fun syncWeekly(context: Context, data: AppData, now: LocalDateTime) {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_WEEKLY)
        val pi = PendingIntent.getBroadcast(
            context, WEEKLY_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (!data.settings.weeklyPrompt) {
            alarmManager(context).cancel(pi)
            return
        }
        val mins = data.settings.weeklyPromptMinutes.toLong()
        var at = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
            .atStartOfDay().plusMinutes(mins)
        // Skip to next Sunday if this one's prompt time passed or the coming Mon–Sun week is already entered.
        if (!at.isAfter(now) || data.hasAnyEntry(at.toLocalDate().plusDays(1).weekStart())) at = at.plusWeeks(1)
        setAlarm(context, at, pi)
    }

    private fun reminderIntent(context: Context, date: LocalDate, code: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_REMINDER)
            .putExtra(EXTRA_DATE, date.toEpochDay())
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(context).canScheduleExactAlarms()

    private fun setAlarm(context: Context, at: LocalDateTime, pi: PendingIntent) {
        val am = alarmManager(context)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)
}
