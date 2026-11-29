package com.schedulezero.app.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.schedulezero.app.MainActivity
import com.schedulezero.app.R
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.Dir
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.InboxMessage
import java.time.LocalDate

object Notifications {
    const val CHANNEL_SHIFT = "shift_reminders"
    const val CHANNEL_WEEKLY = "weekly_prompt"
    const val CHANNEL_CARPOOL = "carpool"
    const val EXTRA_OPEN = "open"
    const val CHANNEL_BREAK = "break"
    const val BREAK_ID = 3
    private const val WEEKLY_ID = 1

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SHIFT, "Shift reminders", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Reminders before work you've queued" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CARPOOL, "Carpools", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Ride requests, offers and answers" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_BREAK, "Breaks", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "When your break is almost over" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WEEKLY, "Weekly schedule prompt", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Sunday nudge to enter next week's schedule" }
        )
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun shiftId(date: LocalDate) = 1000 + (date.toEpochDay() % 100_000).toInt()

    private fun messageId(id: String) = 500_000 + (id.hashCode() and 0x3FFFFF)

    /**
     * A carpool request, offer, answer or cancellation. Only "Mark as read" on the notification:
     * confirming or denying always happens in the app. Tapping opens the inbox.
     */
    fun showMessage(context: Context, msg: InboxMessage) {
        if (!hasPermission(context)) return
        val code = messageId(msg.id)
        val open = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN, "inbox"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val read = PendingIntent.getBroadcast(
            context, code,
            Intent(context, InboxReceiver::class.java)
                .setAction(InboxReceiver.ACTION_MARK_READ)
                .putExtra(InboxReceiver.EXTRA_ID, msg.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_CARPOOL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(msg.title)
            .setContentText(msg.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Mark as read", read)
            .build()
        post(context, code, n)
    }

    fun cancelMessage(context: Context, id: String) = cancel(context, messageId(id))

    fun cancelAllMessages(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.activeNotifications.filter { it.notification.channelId == CHANNEL_CARPOOL }.forEach { nm.cancel(it.id) }
    }

    fun showShiftReminder(context: Context, data: AppData, date: LocalDate) {
        if (!hasPermission(context)) return
        val plan = data.workPlan(date) ?: return
        val use24 = data.settings.use24h
        val leave = data.leaveTime(date) ?: return
        val start = Fmt.workMinutes(plan.start, use24)

        val snooze = PendingIntent.getBroadcast(
            context, shiftId(date),
            Intent(context, ReminderReceiver::class.java)
                .setAction(ReminderScheduler.ACTION_SNOOZE)
                .putExtra(ReminderScheduler.EXTRA_DATE, date.toEpochDay()),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val n = NotificationCompat.Builder(context, CHANNEL_SHIFT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Work at $start")
            .setContentText("Leave by ${Fmt.time(leave, use24)} · ${Fmt.shift(plan, use24)}")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Leave by ${Fmt.time(leave, use24)} (${data.settings.commuteMinutes} min drive).\n" +
                        "Shift: ${Fmt.shift(plan, use24)} · ${Fmt.duration(plan.lengthMinutes.toLong())}" +
                        (if (data.settings.carpoolInReminders) data.rideSummary(date, Dir.TO)?.let { "\nCarpool: $it" } ?: "" else "")
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .addAction(0, "Snooze 15 min", snooze)
            .build()
        post(context, shiftId(date), n)
    }

    fun showWeeklyPrompt(context: Context) {
        if (!hasPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_WEEKLY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Next week's schedule isn't in yet")
            .setContentText("Tap to enter your hours for Monday – Sunday.")
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        post(context, WEEKLY_ID, n)
    }

    /** stage 1: 5 minutes left, stage 2: 1 minute left. */
    fun showBreak(context: Context, stage: Int) {
        if (!hasPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_BREAK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (stage >= 2) "Time to clock in." else "Get ready to clock back in…")
            .setContentText(if (stage >= 2) "Your break is ending." else "5 minutes of break left.")
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        post(context, BREAK_ID, n)
    }

    fun showTest(context: Context) {
        if (!hasPermission(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_SHIFT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Test reminder")
            .setContentText("This is what a shift reminder will look like.")
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .build()
        post(context, 2, n)
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    @Suppress("MissingPermission")
    private fun post(context: Context, id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}
