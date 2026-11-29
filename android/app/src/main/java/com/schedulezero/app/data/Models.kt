package com.schedulezero.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/**
 * Work times are stored as minutes after midnight of the *work day*.
 * 300 = 5:00 AM, 720 = 12:00 PM, 1440 = 12:00 AM (next calendar day), 1560 = 2:00 AM (next calendar day).
 * A shift that ends after midnight still belongs to the day it started on.
 */
object WorkTime {
    /** 5:00 AM. Shifts run from 5 AM to 2 AM the next morning. */
    const val MIN = 5 * 60
    const val MAX = 26 * 60
    const val STEP = 15
    const val DEFAULT_START = 16 * 60
    const val DEFAULT_LENGTH = 8 * 60

    val options: List<Int> = (MIN..MAX step STEP).toList()

    fun isNextDay(minutes: Int) = minutes >= 24 * 60
}

sealed interface DayPlan {
    data class Work(val start: Int, val end: Int) : DayPlan {
        val lengthMinutes: Int get() = end - start
    }

    data object Off : DayPlan
}

data class Settings(
    val darkMode: Boolean = true,
    val use24h: Boolean = false,
    val defaultReminders: Boolean = false,
    val reminderLeadMinutes: Int = 60,
    val commuteMinutes: Int = 30,
    val weeklyPrompt: Boolean = false,
    /** Minutes after midnight on Sunday for the "enter your schedule" prompt. */
    val weeklyPromptMinutes: Int = 10 * 60,
    /** Notify about carpool requests, offers and answers. */
    val carpoolNotifications: Boolean = true,
    /** Ask "carpool?" when someone starts or ends work at about the same time as you. */
    val suggestCarpools: Boolean = true,
    /** How close start/end times must be to count as a carpool match, in minutes (0 = same time). */
    val carpoolWindow: Int = 0,
    /** Shift reminders mention who you're riding with. */
    val carpoolInReminders: Boolean = true,
) {
    companion object {
        const val LEAD_MIN = 15
        const val LEAD_MAX = 180
        const val LEAD_STEP = 15
        val CARPOOL_WINDOWS = listOf(0, 15, 30, 60)
    }
}

/**
 * Settings that follow the account (kept on the server, the most recent change wins as a whole):
 * theme, my nicknames for other people, pay rate, clock style and my name as printed on schedules.
 */
data class Prefs(
    /** When these were last changed (server clock). */
    val updated: Long = 0,
    /** "base:accent:style", see ui/theme/Themes.kt. Empty = default. */
    val theme: String = "",
    /** account id -> what I call them */
    val nicknames: Map<String, String> = emptyMap(),
    val hourlyRate: Double? = null,
    /** Rough share of pay taken by tax, in percent (null = [DEFAULT_TAX]). */
    val taxRate: Double? = null,
    /** "android" (round dial) or "ios" (scroll wheels). */
    val clockStyle: String = "android",
    /** My name as printed on the paper schedule, for the photo import. */
    val scheduleName: String = "",
) {
    val tax: Double get() = taxRate ?: DEFAULT_TAX
    /** Pay after the tax guess. */
    fun afterTax(gross: Double): Double = gross * (1 - tax / 100)
    val taxLabel: String get() = if (tax % 1.0 == 0.0) "after ${tax.toInt()}% tax" else "after ${"%.1f".format(tax)}% tax"

    companion object {
        /** A rough figure for a part-time paycheck (federal, state and payroll taxes together). */
        const val DEFAULT_TAX = 15.0
    }
}

/**
 * A break: 30 minutes from [start]. [stage] only goes up (0 green, 1 yellow, 2 red), so extending
 * the break never turns it back to an earlier colour.
 */
data class BreakState(val start: Long, val end: Long, val stage: Int = 0) {
    fun stageAt(now: Long): Int {
        val left = end - now
        val byTime = when {
            left <= 60_000 -> 2
            left <= 5 * 60_000 -> 1
            else -> 0
        }
        return maxOf(stage, byTime)
    }

    companion object {
        const val LENGTH_MS = 30 * 60_000L
    }
}

/** To work, or home from work. The two are independent carpools. */
enum class Dir(val id: String, val words: String, val title: String) {
    TO("to", "to work", "To work"),
    FROM("from", "home from work", "Home from work");

    companion object {
        fun parse(s: String?): Dir? = entries.firstOrNull { it.id == s }
    }
}

/** A ride request ("can someone drive me?") or offer ("I can drive you"), as the server keeps it. */
data class Carpool(
    val id: String,
    val from: Person,
    /** "request" or "offer" */
    val kind: String,
    val day: LocalDate,
    val dir: Dir,
    val to: List<Person>,
    val note: String = "",
    val created: Long = 0,
    val cancelled: Long = 0,
    /** person -> "yes" / "no" */
    val answers: Map<Person, String> = emptyMap(),
) {
    val isRequest: Boolean get() = kind == "request"
    fun involves(p: Person) = from == p || p in to

    /** Who drives whom, for confirmed answers: (driver, rider). */
    fun rides(): List<Pair<Person, Person>> =
        if (cancelled > 0) emptyList()
        else to.filter { answers[it] == "yes" }.map { if (isRequest) it to from else from to it }
}

/** One inbox message (carpool request, offer, answer or cancellation). */
data class InboxMessage(
    val id: String,
    val from: Person?,
    val kind: String,
    val carpool: String,
    val title: String,
    val body: String,
    val created: Long,
    val read: Long,
)

data class AppData(
    val plans: Map<LocalDate, DayPlan> = emptyMap(),
    /** Per-day reminder choice. Missing = follow [Settings.defaultReminders]. */
    val reminderOverrides: Map<LocalDate, Boolean> = emptyMap(),
    val settings: Settings = Settings(),
    /** Who this device is signed in as (null until chosen). */
    val me: Person? = null,
    /** Everyone else's schedules, as last received from the server. */
    val others: Map<Person, Map<LocalDate, DayPlan>> = emptyMap(),
    /** Everyone's carpools, as last received from the server. */
    val carpools: List<Carpool> = emptyList(),
    /** This person's messages, newest first. */
    val inbox: List<InboxMessage> = emptyList(),
    /** "Carpool?" suggestions this phone said "Not now" to ("<epochDay>:<to|from>"). */
    val dismissedSuggestions: Set<String> = emptySet(),
    /** Everyone's accounts, as last received from the server. */
    val users: List<User> = emptyList(),
    /** My account's settings. */
    val prefs: Prefs = Prefs(),
    /** [prefs] changed here and not sent to the server yet. */
    val prefsPending: Boolean = false,
    /** A break running now (this device only). */
    val breakState: BreakState? = null,
    /** Debts I'm in, as last received from the server. */
    val debts: List<Debt> = emptyList(),
) {
    /** This device's account is the server's main account (may reset all data). */
    val isOwner: Boolean get() = me != null && users.any { it.id == me.id && it.owner }

    /** The first day of [weekStart]'s week with nothing entered (or Monday). */
    fun firstUnsetDay(weekStart: LocalDate): LocalDate = weekDays(weekStart).firstOrNull { it !in plans } ?: weekStart

    /** Everyone except me, oldest account first. */
    fun otherPeople(): List<Person> = Person.all().filter { it != me }

    /** Carpools I started that are still open (not cancelled, today or later). At most 3 allowed. */
    fun myOpenCarpools(today: LocalDate): List<Carpool> =
        carpools.filter { it.from == me && it.cancelled == 0L && !it.day.isBefore(today) }

    /** I already asked or offered for this day and direction (only one each). */
    fun myCarpoolOn(date: LocalDate, dir: Dir): Carpool? =
        carpools.firstOrNull { it.from == me && it.cancelled == 0L && it.day == date && it.dir == dir }

    /** Minutes of my shifts between [from] and [to] (parts of shifts count). */
    fun minutesWorked(from: LocalDateTime, to: LocalDateTime): Long {
        if (!to.isAfter(from)) return 0
        var total = 0L
        var d = from.toLocalDate().minusDays(1)
        while (!d.isAfter(to.toLocalDate())) {
            val s = shiftStart(d)
            val e = shiftEnd(d)
            if (s != null && e != null) {
                val a = if (s.isAfter(from)) s else from
                val b = if (e.isBefore(to)) e else to
                if (b.isAfter(a)) total += java.time.Duration.between(a, b).toMinutes()
            }
            d = d.plusDays(1)
        }
        return total
    }

    /** Other people whose start (to work) or end (home) is within the carpool window of mine. */
    fun carpoolMatches(date: LocalDate, dir: Dir): List<Person> {
        val mine = workPlan(date) ?: return emptyList()
        val myTime = if (dir == Dir.TO) mine.start else mine.end
        return otherPeople().filter { p ->
            if (p == me) return@filter false
            val theirs = others[p]?.get(date) as? DayPlan.Work ?: return@filter false
            kotlin.math.abs((if (dir == Dir.TO) theirs.start else theirs.end) - myTime) <= settings.carpoolWindow
        }
    }

    /** Carpools on this day and direction that involve me, newest first. */
    fun carpoolsFor(date: LocalDate, dir: Dir): List<Carpool> {
        val me = me ?: return emptyList()
        return carpools.filter { it.day == date && it.dir == dir && it.involves(me) }.sortedByDescending { it.created }
    }

    fun hasActiveCarpool(date: LocalDate, dir: Dir) = carpoolsFor(date, dir).any { it.cancelled == 0L }

    /** "Samuel drives you", "You drive Autism", for confirmed carpools on this day/direction. */
    fun rideSummary(date: LocalDate, dir: Dir): String? {
        val me = me ?: return null
        val parts = carpoolsFor(date, dir).flatMap { it.rides() }.mapNotNull { (driver, rider) ->
            when (me) {
                driver -> "You drive ${rider.displayName}"
                rider -> "${driver.displayName} drives you"
                else -> null
            }
        }.distinct()
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    fun carpoolsAwaitingMe(): Int {
        val me = me ?: return 0
        return carpools.count { it.cancelled == 0L && me in it.to && it.answers[me] == null }
    }

    val unreadCount: Int get() = inbox.count { it.read == 0L }

    /** Other people working on [date], in fixed order. */
    fun othersWorking(date: LocalDate): List<Person> =
        otherPeople().filter { others[it]?.get(date) is DayPlan.Work }

    fun planFor(person: Person, date: LocalDate): DayPlan? =
        if (person == me) plans[date] else others[person]?.get(date)

    fun reminderEnabled(date: LocalDate): Boolean =
        reminderOverrides[date] ?: settings.defaultReminders

    fun workPlan(date: LocalDate): DayPlan.Work? = plans[date] as? DayPlan.Work

    fun shiftStart(date: LocalDate): LocalDateTime? =
        workPlan(date)?.let { date.atStartOfDay().plusMinutes(it.start.toLong()) }

    fun shiftEnd(date: LocalDate): LocalDateTime? =
        workPlan(date)?.let { date.atStartOfDay().plusMinutes(it.end.toLong()) }

    fun leaveTime(date: LocalDate): LocalDateTime? =
        shiftStart(date)?.minusMinutes(settings.commuteMinutes.toLong())

    fun homeTime(date: LocalDate): LocalDateTime? =
        shiftEnd(date)?.plusMinutes(settings.commuteMinutes.toLong())

    fun reminderTime(date: LocalDate): LocalDateTime? =
        shiftStart(date)?.minusMinutes(settings.reminderLeadMinutes.toLong())

    fun weekDays(weekStart: LocalDate): List<LocalDate> = (0L until 7L).map { weekStart.plusDays(it) }

    fun hasAnyEntry(weekStart: LocalDate): Boolean = weekDays(weekStart).any { plans.containsKey(it) }

    fun weekMinutes(weekStart: LocalDate): Int =
        weekDays(weekStart).sumOf { workPlan(it)?.lengthMinutes ?: 0 }

    fun weekShiftCount(weekStart: LocalDate): Int = weekDays(weekStart).count { workPlan(it) != null }

    /**
     * The work day that "now" belongs to. Right after midnight, if yesterday's shift is still
     * running (or you're still driving home from it) it is still yesterday's work day.
     */
    fun activeWorkDate(now: LocalDateTime): LocalDate {
        val today = now.toLocalDate()
        val yesterday = today.minusDays(1)
        val home = homeTime(yesterday)
        return if (home != null && now.isBefore(home)) yesterday else today
    }

    /** Most frequently used shifts, for one-tap entry. */
    fun recentShifts(limit: Int = 4): List<DayPlan.Work> =
        plans.values.filterIsInstance<DayPlan.Work>()
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(limit).map { it.key }
}

/** Weeks run Monday through Sunday. */
fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
