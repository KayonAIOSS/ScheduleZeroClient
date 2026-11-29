package com.schedulezero.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.schedulezero.app.notify.ReminderScheduler
import com.schedulezero.app.sync.SyncClock
import com.schedulezero.app.sync.SyncManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.LocalDate

/**
 * Single source of truth on the device. Schedules are keyed by calendar date, so each week
 * (Mon–Sun) is independent: when Sunday 11:59 PM passes, the new week starts empty unless you
 * already entered it ahead of time.
 *
 * Sync bookkeeping: every day you edit gets an `updated` timestamp and is marked dirty until the
 * server has accepted it, so edits made offline upload automatically later.
 */
class ScheduleRepository private constructor(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("schedulezero", Context.MODE_PRIVATE)

    private val lock = Any()
    private val updatedAt = mutableMapOf<LocalDate, Long>()
    private val dirty = mutableSetOf<LocalDate>()
    /** Messages marked read here that the server hasn't confirmed yet (offline). */
    private val pendingRead = mutableSetOf<String>()

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppData> = _state.asStateFlow()

    val current: AppData get() = _state.value

    // ---- local edits (these sync) -----------------------------------------------------------

    fun setPlan(date: LocalDate, plan: DayPlan?) = editSchedule {
        it.copy(plans = if (plan == null) it.plans - date else it.plans + (date to plan))
    }

    /** Copies every day of [fromWeek] onto [toWeek], replacing whatever was there. */
    fun copyWeek(fromWeek: LocalDate, toWeek: LocalDate) = editSchedule { data ->
        var plans = data.plans
        for (i in 0L until 7L) {
            val src = data.plans[fromWeek.plusDays(i)]
            val dst = toWeek.plusDays(i)
            plans = if (src == null) plans - dst else plans + (dst to src)
        }
        data.copy(plans = plans)
    }

    fun markUnsetOff(weekStart: LocalDate) = editSchedule { data ->
        data.copy(plans = data.plans + data.weekDays(weekStart).filter { it !in data.plans }.associateWith { DayPlan.Off })
    }

    fun clearWeek(weekStart: LocalDate) = editSchedule { data ->
        val days = data.weekDays(weekStart).toSet()
        data.copy(plans = data.plans - days, reminderOverrides = data.reminderOverrides - days)
    }

    fun clearAllSchedules() = editSchedule { it.copy(plans = emptyMap(), reminderOverrides = emptyMap()) }

    // ---- device-only changes (never synced) -------------------------------------------------

    fun setReminder(date: LocalDate, enabled: Boolean) = mutate {
        val overrides = if (enabled == it.settings.defaultReminders) {
            it.reminderOverrides - date
        } else {
            it.reminderOverrides + (date to enabled)
        }
        it.copy(reminderOverrides = overrides)
    }

    fun updateSettings(transform: (Settings) -> Settings) = mutate { it.copy(settings = transform(it.settings)) }

    // ---- account ----------------------------------------------------------------------------

    /**
     * Sets who this device belongs to. Switching to a different person wipes the local copy (their
     * schedule comes from the server). The very first sign-in keeps what was entered before sync
     * existed and uploads it.
     */
    fun setMe(person: Person) {
        synchronized(lock) {
            val old = _state.value
            if (old.me == person) return
            if (old.me == null) {
                val now = SyncClock.now()
                old.plans.keys.forEach { updatedAt[it] = now; dirty += it }
                pendingRead.clear()
                commit(old.copy(me = person, others = old.others - person, inbox = emptyList()))
            } else {
                updatedAt.clear(); dirty.clear()
                pendingRead.clear()
                commit(old.copy(me = person, plans = emptyMap(), reminderOverrides = emptyMap(), others = emptyMap(), inbox = emptyList()))
            }
        }
    }

    fun signOut() = synchronized(lock) {
        updatedAt.clear(); dirty.clear(); pendingRead.clear()
        commit(_state.value.copy(me = null, plans = emptyMap(), reminderOverrides = emptyMap(), others = emptyMap(), inbox = emptyList(), carpools = emptyList(), debts = emptyList(), breakState = null))
    }

    // ---- sync hooks -------------------------------------------------------------------------

    fun pendingUploads(): Map<LocalDate, SyncedDay> = synchronized(lock) {
        val plans = _state.value.plans
        dirty.associateWith { SyncedDay(plans[it], updatedAt[it] ?: SyncClock.now()) }
    }

    fun hasPendingUploads(): Boolean = synchronized(lock) { dirty.isNotEmpty() }

    /** Clears dirty flags for days the server accepted, unless they were edited again meanwhile. */
    fun markUploaded(sent: Map<LocalDate, SyncedDay>) = synchronized(lock) {
        sent.forEach { (d, day) -> if (updatedAt[d] == day.updated) dirty -= d }
        saveMeta()
    }

    /**
     * Applies the server's copy of everyone. Per day, the most recent edit wins, from whichever
     * device made it: a remote edit newer than ours replaces ours even if ours hasn't uploaded yet
     * (the server would reject ours anyway), and an older remote copy never replaces ours.
     */
    fun applyServer(people: Map<Person, Map<LocalDate, SyncedDay>>) = synchronized(lock) {
        val data = _state.value
        val me = data.me ?: return@synchronized
        var plans = data.plans
        people[me]?.forEach { (d, remote) ->
            val local = updatedAt[d]
            if (local == null || remote.updated > local) {
                plans = if (remote.plan == null) plans - d else plans + (d to remote.plan)
                updatedAt[d] = remote.updated
                dirty -= d
            }
        }
        val others = people.filterKeys { it != me }.mapValues { (_, days) ->
            days.mapNotNull { (d, s) -> s.plan?.let { d to it } }.toMap()
        }
        val next = data.copy(plans = plans, others = if (others.isEmpty()) data.others else data.others + others)
        if (next != data) commit(next) else saveMeta()
    }

    // ---- carpools & inbox ---------------------------------------------------------------------

    /** The server's carpools and my inbox. Messages read here but not yet confirmed stay read. */
    fun applyServerExtras(carpools: List<Carpool>?, inbox: List<InboxMessage>?) = synchronized(lock) {
        var data = _state.value
        if (carpools != null) data = data.copy(carpools = carpools)
        if (inbox != null) {
            val merged = inbox.map { m ->
                when {
                    m.read != 0L -> { pendingRead -= m.id; m }
                    m.id in pendingRead -> m.copy(read = 1)
                    else -> m
                }
            }.sortedByDescending { it.created }
            data = data.copy(inbox = merged)
        }
        if (data != _state.value) commit(data) else saveMeta()
    }

    /** Adds or replaces one carpool (from an action's response) so the screen updates at once. */
    fun upsertCarpool(c: Carpool) = mutate { d ->
        d.copy(carpools = if (d.carpools.any { it.id == c.id }) d.carpools.map { if (it.id == c.id) c else it } else d.carpools + c)
    }

    /** Marks messages read here right away (all when [ids] is null); [pendingRead] lists them until sent. */
    fun markReadLocal(ids: Collection<String>?, now: Long) = synchronized(lock) {
        val data = _state.value
        val inbox = data.inbox.map { m ->
            if (m.read == 0L && (ids == null || m.id in ids)) { pendingRead += m.id; m.copy(read = now) } else m
        }
        commit(data.copy(inbox = inbox))
    }

    fun pendingRead(): List<String> = synchronized(lock) { pendingRead.toList() }

    fun readUploaded(ids: Collection<String>) = synchronized(lock) {
        pendingRead -= ids.toSet()
        saveMeta()
    }

    // ---- accounts, preferences, breaks -----------------------------------------------------------

    /** Changes my account's settings here at once; [SyncManager] sends them. */
    fun updatePrefs(transform: (Prefs) -> Prefs) = mutate {
        val next = transform(it.prefs)
        if (next == it.prefs) it else it.copy(prefs = next.copy(updated = SyncClock.now()), prefsPending = true)
    }

    /** The server accepted prefs stamped [updated]; unless they changed again since, nothing is pending. */
    fun prefsUploaded(updated: Long) = mutate { if (it.prefs.updated == updated) it.copy(prefsPending = false) else it }

    /** Accounts and my preferences from the server. Prefs: the most recent change wins. */
    fun applyServerAccount(users: List<User>?, prefs: Prefs?) = mutate { d ->
        var next = d
        if (users != null) next = next.copy(users = users)
        if (prefs != null && prefs.updated > d.prefs.updated) next = next.copy(prefs = prefs, prefsPending = false)
        next
    }

    fun setBreak(b: BreakState?) = mutate { it.copy(breakState = b) }

    fun setDebts(list: List<Debt>) = mutate { it.copy(debts = list) }

    /** Removes inbox messages here at once (dismissed for good). */
    fun removeMessages(ids: Collection<String>) = mutate { d -> d.copy(inbox = d.inbox.filter { it.id !in ids }) }

    fun dismissSuggestion(key: String) = mutate { it.copy(dismissedSuggestions = it.dismissedSuggestions + key) }

    // ---- internals --------------------------------------------------------------------------

    private fun editSchedule(transform: (AppData) -> AppData) {
        synchronized(lock) {
            val old = _state.value
            val new = transform(old)
            val now = SyncClock.now()
            (old.plans.keys + new.plans.keys).filter { old.plans[it] != new.plans[it] }.forEach {
                updatedAt[it] = now
                dirty += it
            }
            commit(new)
        }
        SyncManager.pushSoon()
    }

    private fun mutate(transform: (AppData) -> AppData) = synchronized(lock) { commit(transform(_state.value)) }

    private fun commit(data: AppData) {
        People.set(data.users, data.prefs.nicknames)
        _state.value = data
        save(data)
        ReminderScheduler.syncAll(context, data)
    }

    // ---- persistence ------------------------------------------------------------------------

    private fun encodePlan(plan: DayPlan): String = when (plan) {
        is DayPlan.Work -> "${plan.start}:${plan.end}"
        DayPlan.Off -> "off"
    }

    private fun decodePlan(raw: String): DayPlan? {
        if (raw == "off") return DayPlan.Off
        val p = raw.split(':')
        val s = p.getOrNull(0)?.toIntOrNull() ?: return null
        val e = p.getOrNull(1)?.toIntOrNull() ?: return null
        return if (e > s) DayPlan.Work(s, e) else null
    }

    private fun load(): AppData {
        val cutoff = LocalDate.now().weekStart().minusWeeks(KEEP_WEEKS)

        val plans = prefs.getStringSet(KEY_PLANS, emptySet()).orEmpty().mapNotNull { raw ->
            val date = raw.substringBefore(':').toLongOrNull()?.let(LocalDate::ofEpochDay) ?: return@mapNotNull null
            val plan = decodePlan(raw.substringAfter(':')) ?: return@mapNotNull null
            date to plan
        }.filter { !it.first.isBefore(cutoff) }.toMap()

        val overrides = prefs.getStringSet(KEY_OVERRIDES, emptySet()).orEmpty().mapNotNull { raw ->
            val parts = raw.split(':')
            val date = parts.getOrNull(0)?.toLongOrNull()?.let(LocalDate::ofEpochDay) ?: return@mapNotNull null
            date to (parts.getOrNull(1) == "1")
        }.filter { !it.first.isBefore(cutoff) }.toMap()

        prefs.getStringSet(KEY_META, emptySet()).orEmpty().forEach { raw ->
            val d = raw.substringBefore(':').toLongOrNull()?.let(LocalDate::ofEpochDay) ?: return@forEach
            val u = raw.substringAfter(':').toLongOrNull() ?: return@forEach
            if (!d.isBefore(cutoff)) updatedAt[d] = u
        }
        prefs.getStringSet(KEY_DIRTY, emptySet()).orEmpty().forEach { raw ->
            raw.toLongOrNull()?.let(LocalDate::ofEpochDay)?.let { dirty += it }
        }

        val others = mutableMapOf<Person, Map<LocalDate, DayPlan>>()
        runCatching {
            val o = JSONObject(prefs.getString(KEY_OTHERS, "{}") ?: "{}")
            o.keys().forEach { pid ->
                val person = Person.fromId(pid) ?: return@forEach
                val days = o.getJSONObject(pid)
                others[person] = days.keys().asSequence().mapNotNull { k ->
                    val d = k.toLongOrNull()?.let(LocalDate::ofEpochDay) ?: return@mapNotNull null
                    decodePlan(days.getString(k))?.let { d to it }
                }.filter { !it.first.isBefore(cutoff) }.toMap()
            }
        }

        prefs.getStringSet(KEY_PENDING_READ, emptySet()).orEmpty().forEach { pendingRead += it }
        val carpools = runCatching { CarpoolJson.parseCarpools(org.json.JSONArray(prefs.getString(KEY_CARPOOLS, "[]") ?: "[]")) }
            .getOrDefault(emptyList()).filter { !it.day.isBefore(cutoff) }
        val inbox = runCatching { CarpoolJson.parseInbox(org.json.JSONArray(prefs.getString(KEY_INBOX, "[]") ?: "[]")) }
            .getOrDefault(emptyList())

        val d = Settings()
        val settings = Settings(
            darkMode = prefs.getBoolean("darkMode", d.darkMode),
            use24h = prefs.getBoolean("use24h", d.use24h),
            defaultReminders = prefs.getBoolean("defaultReminders", d.defaultReminders),
            reminderLeadMinutes = prefs.getInt("reminderLead", d.reminderLeadMinutes),
            commuteMinutes = prefs.getInt("commute", d.commuteMinutes),
            weeklyPrompt = prefs.getBoolean("weeklyPrompt", d.weeklyPrompt),
            weeklyPromptMinutes = prefs.getInt("weeklyPromptMinutes", d.weeklyPromptMinutes),
            carpoolNotifications = prefs.getBoolean("carpoolNotifications", d.carpoolNotifications),
            suggestCarpools = prefs.getBoolean("suggestCarpools", d.suggestCarpools),
            carpoolWindow = prefs.getInt("carpoolWindow", d.carpoolWindow),
            carpoolInReminders = prefs.getBoolean("carpoolInReminders", d.carpoolInReminders),
        )
        val users = runCatching { AccountJson.parseUsers(org.json.JSONArray(prefs.getString(KEY_USERS, "[]") ?: "[]")) }
            .getOrDefault(emptyList())
        val saved = prefs.getString(KEY_PREFS, null)
        // Before 1.5 the theme and pay rate were phone settings: carry them over to the account.
        val accountPrefs = saved?.let { runCatching { AccountJson.parsePrefs(JSONObject(it)) }.getOrNull() } ?: Prefs(
            updated = prefs.getLong("themeUpdated", 0),
            theme = prefs.getString("theme", "") ?: "",
            hourlyRate = prefs.getString("hourlyRate", null)?.toDoubleOrNull(),
        )
        val pendingPrefs = if (saved == null) prefs.getString("hourlyRate", null) != null || prefs.getBoolean("themePending", false)
        else prefs.getBoolean(KEY_PREFS_PENDING, false)
        val breakState = prefs.getString(KEY_BREAK, null)?.split(':')?.let { p ->
            val a = p.getOrNull(0)?.toLongOrNull(); val b = p.getOrNull(1)?.toLongOrNull()
            if (a != null && b != null) BreakState(a, b, p.getOrNull(2)?.toIntOrNull() ?: 0) else null
        }
        val debts = runCatching { AccountJson.parseDebts(org.json.JSONArray(prefs.getString(KEY_DEBTS, "[]") ?: "[]")) }.getOrDefault(emptyList())
        People.set(users, accountPrefs.nicknames)
        return AppData(
            plans, overrides, settings, Person.fromId(prefs.getString(KEY_ME, null)), others,
            carpools = carpools, inbox = inbox,
            dismissedSuggestions = prefs.getStringSet(KEY_DISMISSED, emptySet()).orEmpty().toSet(),
            users = users, prefs = accountPrefs, prefsPending = pendingPrefs, breakState = breakState, debts = debts,
        )
    }

    private fun saveMeta() {
        prefs.edit {
            putStringSet(KEY_META, updatedAt.map { (d, u) -> "${d.toEpochDay()}:$u" }.toSet())
            putStringSet(KEY_DIRTY, dirty.map { it.toEpochDay().toString() }.toSet())
            putStringSet(KEY_PENDING_READ, pendingRead.toSet())
        }
    }

    private fun save(data: AppData) {
        prefs.edit {
            putStringSet(KEY_PLANS, data.plans.map { (date, plan) -> "${date.toEpochDay()}:${encodePlan(plan)}" }.toSet())
            putStringSet(KEY_OVERRIDES, data.reminderOverrides.map { (date, on) ->
                "${date.toEpochDay()}:${if (on) 1 else 0}"
            }.toSet())
            putStringSet(KEY_META, updatedAt.map { (d, u) -> "${d.toEpochDay()}:$u" }.toSet())
            putStringSet(KEY_DIRTY, dirty.map { it.toEpochDay().toString() }.toSet())
            putString(KEY_ME, data.me?.id)
            putString(KEY_OTHERS, JSONObject().apply {
                data.others.forEach { (p, days) ->
                    put(p.id, JSONObject().apply { days.forEach { (d, plan) -> put(d.toEpochDay().toString(), encodePlan(plan)) } })
                }
            }.toString())
            val s = data.settings
            putBoolean("darkMode", s.darkMode)
            putBoolean("use24h", s.use24h)
            putBoolean("defaultReminders", s.defaultReminders)
            putInt("reminderLead", s.reminderLeadMinutes)
            putInt("commute", s.commuteMinutes)
            putBoolean("weeklyPrompt", s.weeklyPrompt)
            putInt("weeklyPromptMinutes", s.weeklyPromptMinutes)
            putBoolean("carpoolNotifications", s.carpoolNotifications)
            putBoolean("suggestCarpools", s.suggestCarpools)
            putInt("carpoolWindow", s.carpoolWindow)
            putBoolean("carpoolInReminders", s.carpoolInReminders)
            putString(KEY_USERS, AccountJson.usersToJson(data.users).toString())
            putString(KEY_PREFS, AccountJson.prefsToJson(data.prefs).toString())
            putBoolean(KEY_PREFS_PENDING, data.prefsPending)
            putString(KEY_BREAK, data.breakState?.let { "${it.start}:${it.end}:${it.stage}" })
            putString(KEY_DEBTS, AccountJson.debtsToJson(data.debts).toString())
            putString(KEY_CARPOOLS, CarpoolJson.carpoolsToJson(data.carpools).toString())
            putString(KEY_INBOX, CarpoolJson.inboxToJson(data.inbox).toString())
            putStringSet(KEY_DISMISSED, data.dismissedSuggestions)
            putStringSet(KEY_PENDING_READ, pendingRead.toSet())
        }
    }

    companion object {
        private const val KEY_PLANS = "plans"
        private const val KEY_OVERRIDES = "reminderOverrides"
        private const val KEY_META = "planUpdated"
        private const val KEY_DIRTY = "planDirty"
        private const val KEY_ME = "me"
        private const val KEY_OTHERS = "others"
        private const val KEY_CARPOOLS = "carpools"
        private const val KEY_INBOX = "inbox"
        private const val KEY_DISMISSED = "dismissedSuggestions"
        private const val KEY_PENDING_READ = "pendingRead"
        private const val KEY_USERS = "users"
        private const val KEY_PREFS = "accountPrefs"
        private const val KEY_PREFS_PENDING = "accountPrefsPending"
        private const val KEY_BREAK = "break"
        private const val KEY_DEBTS = "debts"
        private const val KEEP_WEEKS = 12L

        @Volatile
        private var instance: ScheduleRepository? = null

        fun get(context: Context): ScheduleRepository =
            instance ?: synchronized(this) {
                instance ?: ScheduleRepository(context.applicationContext).also { instance = it }
            }
    }

}
