package com.schedulezero.app.sync

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.schedulezero.app.data.Person
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.notify.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Keeps this device and the servers in step.
 *
 * - Two servers: primary and backup. The app always tries the primary first and falls back to the
 *   backup when the primary can't be reached. The servers sync with each other on their own.
 * - While the app is open: a long-poll gets other devices' changes within a second or two.
 * - After every local edit: the changed days upload immediately.
 * - Offline? Nothing is shown as an error. Edits stay queued; WorkManager uploads them once there's
 *   a network, and a periodic background sync keeps reminders right.
 * - Passwords and logins sync between the servers; the app still keeps a token per server.
 */
object SyncManager {
    /**
     * Built-in server addresses come from `local.properties` (sz.primary / sz.secondary) at build
     * time and are not in the source code. Empty = the person types them in Settings.
     */
    val DEFAULT_PRIMARY: String = com.schedulezero.app.BuildConfig.SZ_PRIMARY
    val DEFAULT_SECONDARY: String = com.schedulezero.app.BuildConfig.SZ_SECONDARY
    private const val LONG_POLL_SECONDS = 25
    private const val TAG = "SZSync"

    enum class Connection { Offline, Connecting, Online }

    sealed interface Auth {
        data object NoPerson : Auth
        /** Haven't been able to ask a server yet (offline). The app still works locally. */
        data object Unknown : Auth
        data object SignedIn : Auth
        /** Need a password for [server]: create one ([hasPassword] false) or enter the existing one. */
        data class NeedsPassword(val hasPassword: Boolean, val server: String, val isBackup: Boolean) : Auth
    }

    data class Status(
        /** The server has no accounts yet: the app shows setup. */
        val setupNeeded: Boolean = false,
        val connection: Connection = Connection.Offline,
        val auth: Auth = Auth.NoPerson,
        val lastSync: Long? = null,
        val primary: String = DEFAULT_PRIMARY,
        val secondary: String = DEFAULT_SECONDARY,
        /** Server currently in use (null when offline). */
        val activeServer: String? = null,
        val pending: Boolean = false,
        /** Android has network access switched off for this app. */
        val networkBlocked: Boolean = false,
        /** User tapped "Use offline for now" on the password screen. */
        val passwordSkipped: Boolean = false,
    ) {
        val usingBackup: Boolean get() = activeServer != null && activeServer == secondary
    }

    sealed interface PasswordResult {
        data object Ok : PasswordResult
        data object Wrong : PasswordResult
        data object TooShort : PasswordResult
        data object AlreadySet : PasswordResult
        data object NotSet : PasswordResult
        data object Unreachable : PasswordResult
    }

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val repo get() = ScheduleRepository.get(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pushLock = Mutex()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var liveJob: Job? = null

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    val primaryUrl: String get() = prefs.getString("server", null) ?: DEFAULT_PRIMARY
    val secondaryUrl: String get() = prefs.getString("server2", null) ?: DEFAULT_SECONDARY

    private fun servers(): List<String> = listOf(primaryUrl, secondaryUrl).filter { it.isNotBlank() }.distinct()

    private fun tokenFor(url: String): String? = prefs.getString("token@$url", null)
    private fun setToken(url: String, token: String?) = prefs.edit { putString("token@$url", token) }
    private fun revFor(url: String): Long = prefs.getLong("rev@$url", -1)
    private fun setRev(url: String, rev: Long) = prefs.edit { putLong("rev@$url", rev) }

    private fun clearAllTokens() = prefs.edit {
        prefs.all.keys.filter { it.startsWith("token@") || it.startsWith("rev@") || it == "token" || it == "rev" }
            .forEach { remove(it) }
    }

    private val deviceId: String
        get() = prefs.getString("deviceId", null) ?: UUID.randomUUID().toString().also {
            prefs.edit { putString("deviceId", it) }
        }

    private fun api(url: String) = SyncApi(url, deviceId, "${Build.MANUFACTURER} ${Build.MODEL}".trim())

    fun hasNetworkPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        prefs = app.getSharedPreferences("schedulezero_sync", Context.MODE_PRIVATE)
        SyncClock.init(prefs)
        // Built-in addresses changed with this build: servers still on the old built-in ones move to
        // the new ones (addresses someone typed in themselves stay). Before 1.5 there was no record
        // of the old built-ins, so those phones take the new ones once.
        val lastP = prefs.getString("builtinPrimary", null)
        val lastS = prefs.getString("builtinSecondary", null)
        if (lastP != DEFAULT_PRIMARY || lastS != DEFAULT_SECONDARY) {
            prefs.edit {
                val curP = prefs.getString("server", null)
                val curS = prefs.getString("server2", null)
                if (DEFAULT_PRIMARY.isNotEmpty() && (curP == null || lastP == null || curP == lastP)) {
                    curP?.let { old -> prefs.getString("token@$old", null)?.let { if (old != DEFAULT_PRIMARY) putString("token@$DEFAULT_PRIMARY", it) } }
                    putString("server", DEFAULT_PRIMARY)
                }
                if (DEFAULT_SECONDARY.isNotEmpty() && (curS == null || lastS == null || curS == lastS)) putString("server2", DEFAULT_SECONDARY)
                putString("builtinPrimary", DEFAULT_PRIMARY)
                putString("builtinSecondary", DEFAULT_SECONDARY)
            }
        }
        // v1 kept a single token for the primary server.
        prefs.getString("token", null)?.let { old ->
            prefs.edit { putString("token@$primaryUrl", old); remove("token"); remove("rev") }
        }
        _status.value = Status(
            auth = when {
                repo.current.me == null -> Auth.NoPerson
                servers().any { tokenFor(it) != null } -> Auth.SignedIn
                else -> Auth.Unknown
            },
            primary = primaryUrl,
            secondary = secondaryUrl,
            pending = repo.hasPendingUploads(),
            networkBlocked = !hasNetworkPermission(),
        )
        schedulePeriodic()
        registerNetworkCallback()
    }

    // ---- public actions ---------------------------------------------------------------------

    fun start() {
        _status.update { it.copy(networkBlocked = !hasNetworkPermission()) }
        if (liveJob?.isActive == true) return
        liveJob = scope.launch { liveLoop() }
    }

    fun stop() {
        liveJob?.cancel()
        liveJob = null
        _status.update { it.copy(connection = Connection.Offline, activeServer = null) }
    }

    fun wakeUp() {
        wake.trySend(Unit)
    }

    /** Called by the repository after local edits. */
    fun pushSoon() {
        if (!::app.isInitialized) return
        _status.update { it.copy(pending = true) }
        scope.launch {
            val ok = servers().any { url -> tokenFor(url)?.let { pushTo(url, it) } == true }
            if (!ok && servers().any { tokenFor(it) != null }) enqueueOneTime()
        }
    }

    fun choosePerson(person: Person) {
        if (repo.current.me != person) clearAllTokens()
        repo.setMe(person)
        _status.update { it.copy(auth = Auth.Unknown, passwordSkipped = false) }
        wakeUp()
    }

    /** Ask the servers again (e.g. after "Sync now") and show the password screen if needed. */
    fun refreshAuthState() {
        _status.update { it.copy(networkBlocked = !hasNetworkPermission(), passwordSkipped = false) }
        wakeUp()
    }

    fun skipPassword() = _status.update { it.copy(passwordSkipped = true) }

    suspend fun submitPassword(password: String, setup: Boolean): PasswordResult = withContext(Dispatchers.IO) {
        val me = repo.current.me ?: return@withContext PasswordResult.Unreachable
        val target = (status.value.auth as? Auth.NeedsPassword)?.server ?: primaryUrl
        try {
            setToken(target, api(target).authenticate(me, password, setup))
            _status.update { it.copy(auth = Auth.SignedIn, connection = Connection.Online, activeServer = target) }
            wakeUp()
            // Sign in to the other server too while we have the password, so failover is seamless.
            // In the background: an unreachable backup must not hold up loading the schedule.
            scope.launch {
                servers().filter { it != target && tokenFor(it) == null }.forEach { other ->
                    // Log in only. Passwords sync between servers, so a password created here
                    // would count as a newer one and sign everyone out.
                    runCatching {
                        if (api(other).authStatus(me)) setToken(other, api(other).authenticate(me, password, setup = false))
                    }.onFailure { Log.d(TAG, "backup sign-in skipped ($other): $it") }
                }
            }
            PasswordResult.Ok
        } catch (e: HttpError) {
            when (e.code) {
                401 -> PasswordResult.Wrong
                400 -> PasswordResult.TooShort
                409 -> { setNeedsPassword(true, target); PasswordResult.AlreadySet }
                404 -> { setNeedsPassword(false, target); PasswordResult.NotSet }
                else -> PasswordResult.Unreachable
            }
        } catch (e: Exception) {
            PasswordResult.Unreachable
        }
    }

    fun signOut() {
        clearAllTokens()
        repo.signOut()
        _status.update { it.copy(auth = Auth.NoPerson, pending = false, activeServer = null) }
    }

    fun setServers(primary: String, secondary: String) {
        fun clean(u: String, def: String): String {
            val c = u.trim().trimEnd('/')
            if (c.isEmpty()) return def
            return if (c.startsWith("http://") || c.startsWith("https://")) c else "http://$c"
        }
        val p = clean(primary, DEFAULT_PRIMARY)
        val s = secondary.trim().trimEnd('/').let { if (it.isEmpty()) "" else clean(it, DEFAULT_SECONDARY) }
        prefs.edit {
            putString("server", p)
            putString("server2", s)
        }
        _status.update {
            it.copy(
                primary = p, secondary = s, activeServer = null, connection = Connection.Connecting,
                auth = if (repo.current.me == null) Auth.NoPerson else Auth.Unknown,
            )
        }
        // Drop any long-poll still waiting on the old server and reconnect right away.
        if (liveJob?.isActive == true) {
            liveJob?.cancel()
            liveJob = scope.launch { liveLoop() }
        } else {
            wakeUp()
        }
    }

    /** Swap primary and backup (tokens are kept per server, so no new sign-in is needed). */
    fun swapServers() = setServers(secondaryUrl, primaryUrl)

    /** Both servers back to the built-in addresses. */
    fun resetServers() = setServers(DEFAULT_PRIMARY, DEFAULT_SECONDARY)

    // ---- carpools & inbox -------------------------------------------------------------------

    /**
     * Runs a carpool action on the first server that answers (main first). Returns null on success,
     * or a message to show. Server refusals ("can't answer this carpool") aren't retried elsewhere.
     */
    suspend fun carpoolAction(body: org.json.JSONObject): String? = withContext(Dispatchers.IO) {
        var error = "You're offline. Carpools need a connection, so try again when you're back online."
        for (url in servers()) {
            val t = tokenFor(url) ?: continue
            try {
                api(url).carpool(t, body)?.let { repo.upsertCarpool(it) }
                wakeUp()
                return@withContext null
            } catch (e: HttpError) {
                if (e.code == 401) { setToken(url, null); continue }
                val msg = runCatching { org.json.JSONObject(e.message?.substringAfter(": ") ?: "").optString("error") }.getOrNull()
                return@withContext "The server said no: ${msg?.ifEmpty { null } ?: "try again"}."
            } catch (e: Exception) {
                Log.d(TAG, "carpool: $url unreachable: $e")
            }
        }
        error
    }

    /** Marks messages read at once on this phone; sent to the server now or on the next sync. */
    fun markRead(ids: List<String>?) {
        repo.markReadLocal(ids, SyncClock.now())
        ids?.forEach { Notifications.cancelMessage(app, it) } ?: Notifications.cancelAllMessages(app)
        scope.launch {
            for (url in servers()) {
                val t = tokenFor(url) ?: continue
                if (flushReads(url, t)) break
            }
        }
    }

    /** Changes my account's settings (theme, nicknames, pay rate...): here at once, on the server now or on the next sync. */
    fun updatePrefs(transform: (com.schedulezero.app.data.Prefs) -> com.schedulezero.app.data.Prefs) {
        repo.updatePrefs(transform)
        scope.launch {
            for (url in servers()) {
                val t = tokenFor(url) ?: continue
                if (flushPrefs(url, t)) break
            }
        }
    }

    fun setTheme(spec: String) = updatePrefs { it.copy(theme = spec) }

    private fun flushPrefs(url: String, token: String): Boolean {
        val d = repo.current
        if (!d.prefsPending) return true
        return try {
            api(url).setPrefs(token, d.prefs)
            repo.prefsUploaded(d.prefs.updated)
            true
        } catch (e: Exception) {
            false
        }
    }

    // ---- accounts -----------------------------------------------------------------------------

    /** Fetches the account list (for the "who's this?" screen) from the first server that answers. */
    suspend fun loadUsers(): Boolean = withContext(Dispatchers.IO) {
        for (url in servers()) {
            try {
                val (users, setup) = api(url).users()
                repo.applyServerAccount(users, null)
                _status.update { it.copy(setupNeeded = setup) }
                return@withContext true
            } catch (e: Exception) {
                Log.d(TAG, "users: $url unreachable: $e")
            }
        }
        false
    }

    /** The server's reason from an error body ({"error": "..."}). */
    private fun reason(e: HttpError): String? =
        runCatching { org.json.JSONObject(e.message?.substringAfter(": ") ?: "").optString("error") }.getOrNull()?.ifEmpty { null }

    /** Creates an account with its password and signs this phone in as it. Returns null or an error to show. */
    suspend fun createAccount(name: String, color: String, accent: String, password: String, resetPhrase: String? = null): String? = withContext(Dispatchers.IO) {
        for (url in servers()) {
            try {
                val (id, token) = api(url).createUser(name, color, accent, password, resetPhrase)
                clearAllTokens()
                repo.setMe(Person(id))
                setToken(url, token)
                runCatching { repo.applyServerAccount(api(url).users().first, null) }
                _status.update { it.copy(setupNeeded = false, auth = Auth.SignedIn, connection = Connection.Online, activeServer = url, passwordSkipped = false) }
                wakeUp()
                return@withContext null
            } catch (e: HttpError) {
                return@withContext reason(e) ?: "The server said no. Try again."
            } catch (e: Exception) {
                Log.d(TAG, "create account: $url unreachable: $e")
            }
        }
        "Can't reach a server. Accounts are made online, so try again when you're connected."
    }

    /** Runs [call] with a token on the first server that answers. Server refusals come back as Err text. */
    private suspend fun <T> withServer(call: (SyncApi, String) -> T): Result<T> = withContext(Dispatchers.IO) {
        var err: String = "Can't reach the server right now."
        for (url in servers()) {
            val t = tokenFor(url) ?: continue
            try {
                return@withContext Result.success(call(api(url), t))
            } catch (e: HttpError) {
                if (e.code == 401) { setToken(url, null); continue }
                return@withContext Result.failure(Exception(reason(e) ?: "The server said no. Try again."))
            } catch (e: Exception) {
                Log.d(TAG, "$url unreachable: $e")
            }
        }
        Result.failure(Exception(err))
    }

    /** The reset password, for the owner to read. */
    suspend fun resetPhrase(): Result<String> = withServer { a, t -> a.resetPhrase(t) }

    /** Deletes all data on every server; this phone starts over at setup. Returns null or an error. */
    suspend fun resetAll(phrase: String): String? {
        val r = withServer { a, t -> a.resetAll(t, phrase) }
        if (r.isFailure) return r.exceptionOrNull()?.message
        withContext(Dispatchers.Main) { signOut() }
        loadUsers()
        return null
    }

    /** Removes read messages for good (here at once, on the server now). */
    fun dismissMessages(ids: List<String>) {
        repo.removeMessages(ids)
        ids.forEach { Notifications.cancelMessage(app, it) }
        scope.launch { withServer { a, t -> a.dismiss(t, ids) } }
    }

    /** Adds or changes a debt. Returns null or an error to show. */
    suspend fun saveDebt(debt: org.json.JSONObject): String? {
        val r = withServer { a, t -> a.saveDebt(t, debt) }
        r.getOrNull()?.let { d -> repo.setDebts(listOf(d) + repo.current.debts.filter { it.id != d.id }) }
        if (r.isSuccess && debt.optLong("deleted", 0) != 0L) repo.setDebts(repo.current.debts.filter { it.id != debt.optString("id") })
        if (r.isSuccess) wakeUp()
        return r.exceptionOrNull()?.message
    }

    /** Changes my name / colour / accent on the server. Returns null or an error to show. */
    suspend fun updateProfile(fields: org.json.JSONObject): String? = withContext(Dispatchers.IO) {
        for (url in servers()) {
            val t = tokenFor(url) ?: continue
            try {
                repo.applyServerAccount(api(url).updateUser(t, fields), null)
                wakeUp()
                return@withContext null
            } catch (e: HttpError) {
                if (e.code == 401) { setToken(url, null); continue }
                return@withContext reason(e) ?: "The server said no. Try again."
            } catch (e: Exception) {
                Log.d(TAG, "profile: $url unreachable: $e")
            }
        }
        "You're offline. Try again when you're connected."
    }

    /** Sends a schedule photo to be read. Returns the server's answer, or an {"error": ...} object. */
    suspend fun readSchedulePhoto(imageBase64: String, name: String, week: java.time.LocalDate): org.json.JSONObject = withContext(Dispatchers.IO) {
        for (url in servers()) {
            val t = tokenFor(url) ?: continue
            try {
                return@withContext api(url).ocr(t, imageBase64, name, week)
            } catch (e: HttpError) {
                if (e.code == 401) { setToken(url, null); continue }
                return@withContext org.json.JSONObject().put("error", reason(e) ?: "The photo couldn't be read.")
            } catch (e: Exception) {
                Log.d(TAG, "ocr: $url unreachable: $e")
            }
        }
        org.json.JSONObject().put("error", "Can't reach a server. Reading photos needs a connection.")
    }

    /** Sends "mark as read" taps that happened offline. True when nothing is left to send. */
    private fun flushReads(url: String, token: String): Boolean {
        val ids = repo.pendingRead()
        if (ids.isEmpty()) return true
        return try {
            api(url).markRead(token, ids)
            repo.readUploaded(ids)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Posts a notification for each new unread message (once per message). */
    private fun notifyNewMessages() {
        val data = repo.current
        val seen = prefs.getStringSet("notifiedMessages", null)
        val ids = data.inbox.map { it.id }.toSet()
        if (seen == null) {
            // First sync on this phone: don't replay old history as notifications.
            prefs.edit { putStringSet("notifiedMessages", ids) }
            return
        }
        val fresh = data.inbox.filter { it.read == 0L && it.id !in seen && it.created > System.currentTimeMillis() - 2 * 86_400_000L }
        if (fresh.isNotEmpty() && data.settings.carpoolNotifications) fresh.forEach { Notifications.showMessage(app, it) }
        // Messages that were read elsewhere: clear their notifications here.
        data.inbox.filter { it.read != 0L }.forEach { Notifications.cancelMessage(app, it.id) }
        prefs.edit { putStringSet("notifiedMessages", (seen intersect ids) + fresh.map { it.id }) }
    }

    fun launchSyncOnce() {
        scope.launch { syncOnce() }
    }

    /** One full round trip on the first reachable server. Used by background work. */
    suspend fun syncOnce(): Boolean = withContext(Dispatchers.IO) {
        if (repo.current.me == null || !hasNetworkPermission()) return@withContext false
        for (url in servers()) {
            val t = tokenFor(url) ?: continue
            try {
                pushTo(url, t)
                flushReads(url, t)
                flushPrefs(url, t)
                applyState(url, api(url).state(t, -1, 0))
                return@withContext true
            } catch (e: HttpError) {
                if (e.code == 401) setToken(url, null)
            } catch (e: Exception) {
                Log.d(TAG, "background sync: $url unreachable: $e")
            }
        }
        false
    }

    // ---- internals --------------------------------------------------------------------------

    private suspend fun liveLoop() {
        var backoffMs = 3_000L
        while (currentCoroutineContext().isActive) {
            val me = repo.current.me
            if (me == null) {
                if (hasNetworkPermission()) loadUsers()
                waitForWake(30_000)
                continue
            }
            if (!hasNetworkPermission()) {
                _status.update { it.copy(connection = Connection.Offline, networkBlocked = true, activeServer = null) }
                waitForWake(10_000)
                continue
            }
            _status.update { it.copy(networkBlocked = false) }
            if (_status.value.connection != Connection.Online) _status.update { it.copy(connection = Connection.Connecting) }

            // Primary first, then backup. The first one that answers wins this round.
            var reached = false
            var waitingForPassword = false
            for (url in servers()) {
                val t = tokenFor(url)
                try {
                    if (t == null) {
                        val has = try {
                            api(url).authStatus(me)
                        } catch (e: HttpError) {
                            if (e.code == 400) {
                                // The account is gone (all data was reset): back to "Who's this?".
                                withContext(Dispatchers.Main) { signOut() }
                                loadUsers()
                                reached = true
                                break
                            }
                            throw e
                        }
                        currentCoroutineContext().ensureActive()
                        setNeedsPassword(has, url)
                        reached = true
                        waitingForPassword = true
                        break
                    }
                    pushTo(url, t)
                    flushReads(url, t)
                    flushPrefs(url, t)
                    // Quick check-in first when (re)connecting, so the status turns "Connected" at once.
                    val st = _status.value
                    val settled = st.connection == Connection.Online && st.activeServer == url
                    val state = api(url).state(t, revFor(url), if (settled) LONG_POLL_SECONDS else 0)
                    currentCoroutineContext().ensureActive() // servers were changed while we waited
                    applyState(url, state)
                    reached = true
                    break
                } catch (e: HttpError) {
                    if (e.code == 401) {
                        // Password was reset on that server (file deleted). Ask again next round.
                        setToken(url, null)
                        reached = true
                        break
                    }
                    Log.d(TAG, "$url answered ${e.code}")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Unreachable / no signal / asleep: normal. Try the next server quietly.
                    Log.d(TAG, "$url unreachable: $e")
                }
            }
            if (!reached) {
                _status.update { it.copy(connection = Connection.Offline, activeServer = null) }
                waitForWake(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(60_000L)
            } else {
                backoffMs = 3_000L
                if (waitingForPassword) waitForWake(30_000)
            }
        }
    }

    private fun setNeedsPassword(hasPassword: Boolean, url: String) {
        _status.update {
            it.copy(
                auth = Auth.NeedsPassword(hasPassword, url, isBackup = url != primaryUrl),
                connection = Connection.Online,
                activeServer = url,
            )
        }
    }

    private suspend fun waitForWake(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs) { wake.receive() }
    }

    private fun applyState(url: String, state: SyncApi.State) {
        SyncClock.learn(state.serverTime)
        state.people?.let { repo.applyServer(it) }
        // Accounts, and my preferences: a newer change from another device wins.
        if (state.users != null || state.prefs != null) repo.applyServerAccount(state.users, state.prefs)
        state.debts?.let { repo.setDebts(it) }
        if (state.carpools != null || state.inbox != null) {
            repo.applyServerExtras(state.carpools, state.inbox)
            notifyNewMessages()
        }
        setRev(url, state.rev)
        _status.update {
            it.copy(
                connection = Connection.Online,
                auth = Auth.SignedIn,
                activeServer = url,
                lastSync = System.currentTimeMillis(),
                pending = repo.hasPendingUploads(),
            )
        }
    }

    /** Uploads pending edits to [url]. Returns true if nothing is left to upload. */
    private suspend fun pushTo(url: String, token: String): Boolean = pushLock.withLock {
        val pending = repo.pendingUploads()
        if (pending.isEmpty()) return true
        return try {
            val result = api(url).upload(token, pending)
            SyncClock.learn(result.serverTime)
            // Fewer applied than sent = another device edited some of these days later. Fetch the
            // full state next so those newer edits replace ours on this phone too.
            if (result.applied < pending.size) setRev(url, -1)
            repo.markUploaded(pending)
            _status.update { it.copy(pending = repo.hasPendingUploads()) }
            true
        } catch (e: HttpError) {
            if (e.code == 401) setToken(url, null)
            false
        } catch (e: Exception) {
            false
        }
    }

    private fun schedulePeriodic() {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork("sz-sync", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    private fun enqueueOneTime() {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(5, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork("sz-push", ExistingWorkPolicy.REPLACE, req)
    }

    @SuppressLint("MissingPermission")
    private fun registerNetworkCallback() {
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = wakeUp()
                }
            )
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        SyncManager.init(applicationContext)
        SyncManager.syncOnce()
        // Never report failure: being unreachable is normal and WorkManager will run us again.
        return Result.success()
    }
}
