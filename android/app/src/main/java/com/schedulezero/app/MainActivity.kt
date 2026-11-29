package com.schedulezero.app

import com.schedulezero.app.ui.theme.appBackground

import android.Manifest
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.data.weekStart
import com.schedulezero.app.notify.Notifications
import com.schedulezero.app.ui.components.CompareSheet
import com.schedulezero.app.ui.components.DayEditorSheet
import com.schedulezero.app.ui.components.LocalCompare
import com.schedulezero.app.ui.components.CarpoolSheet
import com.schedulezero.app.ui.components.LocalCarpool
import com.schedulezero.app.ui.screens.InboxScreen
import com.schedulezero.app.ui.screens.PasswordScreen
import com.schedulezero.app.ui.screens.PersonPickerScreen
import com.schedulezero.app.ui.screens.CreateAccountScreen
import com.schedulezero.app.ui.screens.PayScreen
import com.schedulezero.app.sync.SyncManager
import androidx.compose.runtime.CompositionLocalProvider
import com.schedulezero.app.ui.components.rememberNow
import com.schedulezero.app.ui.screens.HomeScreen
import com.schedulezero.app.ui.screens.SettingsScreen
import com.schedulezero.app.ui.screens.WeekScreen
import com.schedulezero.app.ui.theme.ScheduleZeroTheme
import com.schedulezero.app.ui.theme.Themes
import java.time.LocalDate

/** Set when a carpool notification was tapped: the app root opens the inbox. */
internal val openInboxRequest = kotlinx.coroutines.flow.MutableStateFlow(0)

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra(Notifications.EXTRA_OPEN) == "inbox") openInboxRequest.value++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getStringExtra(Notifications.EXTRA_OPEN) == "inbox") openInboxRequest.value++
        val repo = ScheduleRepository.get(this)
        setContent {
            val data by repo.state.collectAsStateWithLifecycle()
            val theme = Themes.parse(data.prefs.theme, data.settings.darkMode)
            val dark = theme.dark
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            ScheduleZeroTheme(theme) {
                AppRoot(repo)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        SyncManager.start()
        SyncManager.wakeUp()
    }

    override fun onStop() {
        SyncManager.stop()
        super.onStop()
    }
}

/** Routes: "home", "settings", "week:<epochDay>". */
@Composable
private fun AppRoot(repo: ScheduleRepository) {
    val context = LocalContext.current
    val data by repo.state.collectAsStateWithLifecycle()
    val now = rememberNow()

    var stack by rememberSaveable { mutableStateOf(listOf("home")) }
    var editingEpoch by rememberSaveable { mutableStateOf<Long?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val requestNotif: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.hasPermission(context)) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val toggleReminder: (LocalDate, Boolean) -> Unit = { date, on ->
        if (on) requestNotif()
        repo.setReminder(date, on)
    }
    val push: (String) -> Unit = { stack = stack + it }
    val pop: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) }
    val editDay: (LocalDate) -> Unit = { editingEpoch = it.toEpochDay() }

    BackHandler(enabled = stack.size > 1) { pop() }

    // ---- account gate: pick a dot, then password (unless they chose to stay offline) ----
    val sync by SyncManager.status.collectAsStateWithLifecycle()
    val me = data.me
    var creating by rememberSaveable { mutableStateOf(false) }
    if (me == null) {
        if (creating) CreateAccountScreen(onBack = { creating = false })
        else PersonPickerScreen(onChosen = { SyncManager.choosePerson(it) }, onCreate = { creating = true })
        return
    }
    if (creating) LaunchedEffect(Unit) { creating = false }
    val auth = sync.auth
    if (auth is SyncManager.Auth.NeedsPassword && !sync.passwordSkipped) {
        PasswordScreen(
            person = me,
            hasPassword = auth.hasPassword,
            isBackup = auth.isBackup,
            onSwitchPerson = { SyncManager.signOut() },
            onSkip = { SyncManager.skipPassword() },
        )
        return
    }

    var comparingEpoch by rememberSaveable { mutableStateOf<Long?>(null) }
    var carpoolEpoch by rememberSaveable { mutableStateOf<Long?>(null) }
    var scanEpoch by rememberSaveable { mutableStateOf<Long?>(null) }

    val inboxRequest by openInboxRequest.collectAsStateWithLifecycle()
    LaunchedEffect(inboxRequest) {
        if (inboxRequest > 0 && stack.last() != "inbox") stack = stack + "inbox"
    }

    CompositionLocalProvider(
        LocalCompare provides { d: LocalDate -> comparingEpoch = d.toEpochDay() },
        LocalCarpool provides { d: LocalDate -> carpoolEpoch = d.toEpochDay() },
    ) {
    Box(Modifier.fillMaxSize().appBackground()) {
        AnimatedContent(
            targetState = stack.last(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { route ->
            when {
                route == "inbox" -> InboxScreen(
                    data = data,
                    onBack = pop,
                    onOpen = { m ->
                        if (m.read == 0L) SyncManager.markRead(listOf(m.id))
                        data.carpools.firstOrNull { it.id == m.carpool }?.let { carpoolEpoch = it.day.toEpochDay() }
                    },
                )

                route == "pay" -> PayScreen(data = data, now = now, onBack = pop)

                route == "settings" -> SettingsScreen(
                    data = data,
                    now = now,
                    repo = repo,
                    onBack = pop,
                    requestNotificationPermission = requestNotif,
                )

                route.startsWith("week:") -> WeekScreen(
                    initialWeek = LocalDate.ofEpochDay(route.removePrefix("week:").toLong()),
                    data = data,
                    now = now,
                    repo = repo,
                    onBack = pop,
                    onEditDay = editDay,
                    onToggleReminder = toggleReminder,
                )

                else -> HomeScreen(
                    data = data,
                    now = now,
                    repo = repo,
                    onOpenWeek = { push("week:${it.weekStart().toEpochDay()}") },
                    onOpenSettings = { push("settings") },
                    onOpenInbox = { push("inbox") },
                    onOpenPay = { push("pay") },
                    onScan = { scanEpoch = it.toEpochDay() },
                    onEditDay = editDay,
                    onToggleReminder = toggleReminder,
                )
            }
        }
    }

    }

    carpoolEpoch?.let { epoch ->
        CarpoolSheet(
            date = LocalDate.ofEpochDay(epoch),
            data = data,
            onDismiss = { carpoolEpoch = null },
            onNavigate = { carpoolEpoch = it.toEpochDay() },
        )
    }

    scanEpoch?.let { epoch ->
        com.schedulezero.app.ui.components.ScanSheet(LocalDate.ofEpochDay(epoch), data, repo, onDismiss = { scanEpoch = null })
    }

    comparingEpoch?.let { epoch ->
        CompareSheet(
            date = LocalDate.ofEpochDay(epoch),
            data = data,
            onDismiss = { comparingEpoch = null },
            onNavigate = { comparingEpoch = it.toEpochDay() },
        )
    }

    editingEpoch?.let { epoch ->
        val date = LocalDate.ofEpochDay(epoch)
        DayEditorSheet(
            date = date,
            data = data,
            onDismiss = { editingEpoch = null },
            onSave = { plan, reminder ->
                repo.setPlan(date, plan)
                val remindAt = repo.current.reminderTime(date)
                if (plan is DayPlan.Work && remindAt != null && remindAt.isAfter(java.time.LocalDateTime.now())) {
                    if (reminder != repo.current.reminderEnabled(date)) toggleReminder(date, reminder)
                }
            },
            onNavigate = { editingEpoch = it.toEpochDay() },
        )
    }
}
