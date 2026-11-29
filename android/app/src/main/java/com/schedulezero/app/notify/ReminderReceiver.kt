package com.schedulezero.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.data.weekStart
import java.time.LocalDate
import java.time.LocalDateTime

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = ScheduleRepository.get(context)
        val data = repo.current
        val date = intent.getLongExtra(ReminderScheduler.EXTRA_DATE, Long.MIN_VALUE)
            .takeIf { it != Long.MIN_VALUE }?.let(LocalDate::ofEpochDay)

        when (intent.action) {
            ReminderScheduler.ACTION_REMINDER -> {
                // Validate against current data in case the schedule changed after queuing.
                val end = date?.let { data.shiftEnd(it) }
                if (date != null && end != null && data.reminderEnabled(date) &&
                    LocalDateTime.now().isBefore(end)
                ) {
                    Notifications.showShiftReminder(context, data, date)
                }
            }

            ReminderScheduler.ACTION_SNOOZE -> {
                if (date != null) {
                    Notifications.cancel(context, Notifications.shiftId(date))
                    ReminderScheduler.snooze(context, date, 15)
                }
            }

            ReminderScheduler.ACTION_BREAK -> {
                val b = data.breakState
                if (b != null && System.currentTimeMillis() < b.end + 60_000) {
                    Notifications.showBreak(context, intent.getIntExtra(ReminderScheduler.EXTRA_STAGE, 1))
                }
            }

            ReminderScheduler.ACTION_WEEKLY -> {
                if (!data.hasAnyEntry(LocalDate.now().plusDays(1).weekStart())) Notifications.showWeeklyPrompt(context)
            }
        }
        ReminderScheduler.syncAll(context, data)
    }
}

/** Alarms are wiped on reboot / clock changes, so rebuild them. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ReminderScheduler.syncAll(context, ScheduleRepository.get(context).current)
    }
}
