package com.schedulezero.app.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

object Fmt {
    private val t12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val t24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val full = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

    fun time(t: LocalTime, use24h: Boolean): String = (if (use24h) t24 else t12).format(t)

    fun time(t: LocalDateTime, use24h: Boolean): String = time(t.toLocalTime(), use24h)

    /** Formats work-day minutes (720..1560). */
    fun workMinutes(minutes: Int, use24h: Boolean): String =
        time(LocalTime.of((minutes / 60) % 24, minutes % 60), use24h)

    /** Very short start label for tight spaces: "4p", "12:30p", "16", "16:30". */
    fun compactHour(minutes: Int, use24h: Boolean): String {
        val h24 = (minutes / 60) % 24
        val m = minutes % 60
        val mm = if (m == 0) "" else ":%02d".format(m)
        if (use24h) return "$h24$mm"
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        return "$h12$mm${if (h24 < 12) "a" else "p"}"
    }

    fun shift(plan: DayPlan.Work, use24h: Boolean): String =
        "${workMinutes(plan.start, use24h)} – ${workMinutes(plan.end, use24h)}"

    fun dayName(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
    fun dayShort(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
    fun monthDay(d: LocalDate): String = monthDay.format(d)
    fun fullDate(d: LocalDate): String = full.format(d)

    fun weekRange(weekStart: LocalDate): String =
        "${monthDay(weekStart)} – ${monthDay(weekStart.plusDays(6))}"

    /** "8h 30m", "45m", "3h". */
    fun duration(totalMinutes: Long): String {
        val m = abs(totalMinutes)
        val h = m / 60
        val r = m % 60
        return when {
            h == 0L -> "${r}m"
            r == 0L -> "${h}h"
            else -> "${h}h ${r}m"
        }
    }

    fun hours(totalMinutes: Int): String {
        val h = totalMinutes / 60.0
        return if (totalMinutes % 60 == 0) "${totalMinutes / 60}h" else String.format(Locale.US, "%.2fh", h).replace("0h", "h")
    }

    fun lead(minutes: Int): String = if (minutes < 60) "$minutes min" else duration(minutes.toLong())

    fun money(amount: Double): String = String.format(Locale.US, "$%,.2f", amount)
}
