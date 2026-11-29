package com.schedulezero.app.ui.screens

import com.schedulezero.app.ui.theme.Themes
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.data.Settings
import com.schedulezero.app.notify.Notifications
import com.schedulezero.app.notify.ReminderScheduler
import com.schedulezero.app.sync.SyncManager
import com.schedulezero.app.ui.components.PersonDot
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    data: AppData,
    now: LocalDateTime,
    repo: ScheduleRepository,
    onBack: () -> Unit,
    requestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val s = data.settings

    // Re-check system permissions whenever we come back from system settings.
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeTick++
        onPauseOrDispose { }
    }
    val hasNotif = remember(resumeTick) { Notifications.hasPermission(context) }
    val hasExact = remember(resumeTick) { ReminderScheduler.canScheduleExact(context) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }

    val queued = (0L..21L).map { now.toLocalDate().minusDays(1).plusDays(it) }
        .filter { d -> data.reminderEnabled(d) && data.reminderTime(d)?.isAfter(now) == true }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AccountGroup(data, onSignOut = { confirmSignOut = true }) }

            item {
                Group("Appearance") {
                    ThemePicker(Themes.find(s.theme, s.darkMode).id) { SyncManager.setTheme(it) }
                    Divider()
                    ToggleRow("24-hour clock", "Show 16:00 instead of 4:00 PM", s.use24h) { v ->
                        repo.updateSettings { it.copy(use24h = v) }
                    }
                }
            }

            item {
                Group("Reminders") {
                    ToggleRow(
                        "Remind me before every shift",
                        "Off by default. When off, tap the bell on a day to queue a one-off reminder.",
                        s.defaultReminders,
                    ) { v ->
                        if (v) requestNotificationPermission()
                        repo.updateSettings { it.copy(defaultReminders = v) }
                    }
                    Divider()
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Remind me", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(
                                "${Fmt.lead(s.reminderLeadMinutes)} before work",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.primary,
                            )
                        }
                        val stepsCount = (Settings.LEAD_MAX - Settings.LEAD_MIN) / Settings.LEAD_STEP - 1
                        Slider(
                            value = s.reminderLeadMinutes.toFloat(),
                            onValueChange = { f ->
                                val v = ((f / Settings.LEAD_STEP).roundToInt() * Settings.LEAD_STEP)
                                    .coerceIn(Settings.LEAD_MIN, Settings.LEAD_MAX)
                                if (v != s.reminderLeadMinutes) repo.updateSettings { it.copy(reminderLeadMinutes = v) }
                            },
                            valueRange = Settings.LEAD_MIN.toFloat()..Settings.LEAD_MAX.toFloat(),
                            steps = stepsCount,
                        )
                        Text(
                            "15 minutes to 3 hours, in 15-minute steps. Applies to every reminder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    if (!hasNotif || !hasExact) Divider()
                    if (!hasNotif) {
                        ActionRow(
                            "Notifications are blocked",
                            "Reminders can't appear until you allow them.",
                            "Allow",
                        ) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) requestNotificationPermission()
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                            )
                        }
                    }
                    if (!hasExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        ActionRow(
                            "Precise timing is off",
                            "Reminders may arrive a few minutes late.",
                            "Fix",
                        ) {
                            context.startActivity(
                                Intent(
                                    AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:${context.packageName}"),
                                )
                            )
                        }
                    }
                    Divider()
                    ActionRow("Test notification", "See what a reminder looks like.", "Send") {
                        requestNotificationPermission()
                        Notifications.showTest(context)
                    }
                }
            }

            item {
                Group("Queued reminders") {
                    if (queued.isEmpty()) {
                        Text(
                            "None queued. Tap the bell on any work day to add one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    queued.forEachIndexed { i, d ->
                        if (i > 0) Divider()
                        Row(
                            Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${Fmt.dayName(d)}, ${Fmt.monthDay(d)}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Alert at ${Fmt.time(data.reminderTime(d)!!, s.use24h)} · shift ${Fmt.shift(data.workPlan(d)!!, s.use24h)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { repo.setReminder(d, false) }) {
                                Icon(Icons.Filled.Close, "Remove reminder", tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Group("Weekly check-in") {
                    ToggleRow(
                        "Sunday reminder to enter hours",
                        "Only fires if that week is still empty.",
                        s.weeklyPrompt,
                    ) { v ->
                        if (v) requestNotificationPermission()
                        repo.updateSettings { it.copy(weeklyPrompt = v) }
                    }
                    if (s.weeklyPrompt) {
                        Divider()
                        StepperRow(
                            "Sunday at",
                            Fmt.time(LocalTime.of(s.weeklyPromptMinutes / 60, s.weeklyPromptMinutes % 60), s.use24h),
                            canDec = s.weeklyPromptMinutes > 6 * 60,
                            canInc = s.weeklyPromptMinutes < 23 * 60 + 45,
                            onDec = { repo.updateSettings { it.copy(weeklyPromptMinutes = it.weeklyPromptMinutes - 15) } },
                            onInc = { repo.updateSettings { it.copy(weeklyPromptMinutes = it.weeklyPromptMinutes + 15) } },
                        )
                    }
                }
            }

            item {
                Group("Carpool") {
                    ToggleRow(
                        "Carpool notifications",
                        "Requests, offers and answers. Confirm or deny is always done in the app.",
                        s.carpoolNotifications,
                    ) { v ->
                        if (v) requestNotificationPermission()
                        repo.updateSettings { it.copy(carpoolNotifications = v) }
                    }
                    Divider()
                    ToggleRow(
                        "Suggest carpools",
                        "Ask \"carpool?\" when someone starts or ends work when you do.",
                        s.suggestCarpools,
                    ) { v -> repo.updateSettings { it.copy(suggestCarpools = v) } }
                    Divider()
                    val windows = Settings.CARPOOL_WINDOWS
                    val wi = windows.indexOf(s.carpoolWindow).coerceAtLeast(0)
                    StepperRow(
                        "Counts as the same time",
                        if (s.carpoolWindow == 0) "Same time" else "Within ${s.carpoolWindow} min",
                        canDec = wi > 0,
                        canInc = wi < windows.size - 1,
                        onDec = { repo.updateSettings { it.copy(carpoolWindow = windows[(wi - 1).coerceAtLeast(0)]) } },
                        onInc = { repo.updateSettings { it.copy(carpoolWindow = windows[(wi + 1).coerceAtMost(windows.size - 1)]) } },
                    )
                    Divider()
                    ToggleRow(
                        "Carpool in shift reminders",
                        "Shift reminders say who's driving.",
                        s.carpoolInReminders,
                    ) { v -> repo.updateSettings { it.copy(carpoolInReminders = v) } }
                }
            }

            item {
                Group("Commute & pay") {
                    StepperRow(
                        "Drive time",
                        "${s.commuteMinutes} min",
                        canDec = s.commuteMinutes > 5,
                        canInc = s.commuteMinutes < 120,
                        onDec = { repo.updateSettings { it.copy(commuteMinutes = it.commuteMinutes - 5) } },
                        onInc = { repo.updateSettings { it.copy(commuteMinutes = it.commuteMinutes + 5) } },
                    )
                    Divider()
                    var rateText by rememberSaveable { mutableStateOf(s.hourlyRate?.let { "%.2f".format(it) } ?: "") }
                    OutlinedTextField(
                        value = rateText,
                        onValueChange = { t ->
                            val clean = t.filter { it.isDigit() || it == '.' }.take(8)
                            rateText = clean
                            val v = clean.toDoubleOrNull()?.takeIf { it > 0 }
                            repo.updateSettings { it.copy(hourlyRate = v) }
                        },
                        label = { Text("Hourly pay (optional)") },
                        prefix = { Text("$") },
                        supportingText = { Text("Shows estimated weekly pay. Leave blank to hide.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
            }

            item {
                Group("Data") {
                    ActionRow("Clear all my schedules", "Removes every day you've entered, on all your devices.", "Clear") {
                        confirmClear = true
                    }
                }
            }

            item {
                Text(
                    "ScheduleZero ${remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Switch person?") },
            text = {
                Text(
                    "This device will forget ${data.me?.displayName ?: "you"}. Your schedule stays on the server" +
                        (if (SyncManager.status.value.pending) ", but edits that haven't synced yet will be lost." else ".")
                )
            },
            confirmButton = { TextButton(onClick = { confirmSignOut = false; SyncManager.signOut() }) { Text("Switch") } },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear everything?") },
            text = { Text("Every day you've entered is removed here and on the server (so on all your devices too). Other people's schedules and your settings are kept.") },
            confirmButton = {
                TextButton(onClick = { repo.clearAllSchedules(); confirmClear = false }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = cs.primary,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp),
        )
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
private fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, action: String, onClick: () -> Unit) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = onClick) { Text(action) }
    }
}

@Composable
private fun StepperRow(
    title: String,
    value: String,
    canDec: Boolean,
    canInc: Boolean,
    onDec: () -> Unit,
    onInc: () -> Unit,
) {
    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onDec, enabled = canDec) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Decrease") }
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        IconButton(onClick = onInc, enabled = canInc) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Increase") }
    }
}

@Composable
private fun AccountGroup(data: AppData, onSignOut: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val status by SyncManager.status.collectAsStateWithLifecycle()
    val me = data.me ?: return
    Group("Account & sync") {
        if (status.networkBlocked) {
            ActionRow(
                "Network access is off",
                "Android is blocking this app from the internet, so it can't sync. Turn on Network in App info > Permissions.",
                "Open",
            ) {
                context.startActivity(
                    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                )
            }
            Divider()
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PersonDot(me, 28.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(me.displayName, style = MaterialTheme.typography.titleMedium)
                val ago = status.lastSync?.let {
                    val mins = (System.currentTimeMillis() - it) / 60_000
                    if (mins < 1) "just now" else Fmt.duration(mins) + " ago"
                }
                val where = if (status.usingBackup) "backup server" else "main server"
                Text(
                    when {
                        status.networkBlocked -> "No network access"
                        status.auth is SyncManager.Auth.NeedsPassword -> "Not signed in. Tap Sign in."
                        status.connection == SyncManager.Connection.Online -> "Connected to $where" + (ago?.let { " · synced $it" } ?: "")
                        status.connection == SyncManager.Connection.Connecting -> "Connecting…"
                        status.pending -> "Offline. Your changes will upload when connected."
                        else -> "Offline" + (ago?.let { " · last synced $it" } ?: "")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = {
                SyncManager.refreshAuthState()
                SyncManager.launchSyncOnce()
            }) { Text(if (status.auth is SyncManager.Auth.NeedsPassword) "Sign in" else "Sync now") }
        }
        Divider()
        var primary by rememberSaveable(status.primary) { mutableStateOf(status.primary) }
        var secondary by rememberSaveable(status.secondary) { mutableStateOf(status.secondary) }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            OutlinedTextField(
                value = primary,
                onValueChange = { primary = it },
                label = { Text("Main server") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = secondary,
                onValueChange = { secondary = it },
                label = { Text("Backup server") },
                supportingText = { Text("Used automatically when the main server can't be reached.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { SyncManager.swapServers() }) { Text("Swap main and backup") }
                Spacer(Modifier.weight(1f))
                val dirty = primary.trim().trimEnd('/') != status.primary || secondary.trim().trimEnd('/') != status.secondary
                TextButton(onClick = { SyncManager.setServers(primary, secondary) }, enabled = dirty) { Text("Save") }
            }
            val isDefault = status.primary == SyncManager.DEFAULT_PRIMARY && status.secondary == SyncManager.DEFAULT_SECONDARY
            TextButton(onClick = { SyncManager.resetServers() }, enabled = !isDefault) { Text("Reset both to defaults") }
        }
        Divider()
        ActionRow("Switch person", "Sign this device in as someone else.", "Switch") { onSignOut() }
    }
}


/** Theme swatches. The choice is saved on this phone and on your account, so it follows you. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ThemePicker(selected: String, onPick: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(16.dp)) {
        Text("Theme", style = MaterialTheme.typography.titleMedium)
        Text("Saved to your account, so it's the same on every device.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Themes.all.forEach { t ->
                val on = t.id == selected
                Column(
                    Modifier
                        .width(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(if (on) 2.dp else 1.dp, if (on) cs.primary else cs.outlineVariant, RoundedCornerShape(14.dp))
                        .clickable { onPick(t.id) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(t.bg).border(1.dp, t.outlineV, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(t.primary))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(t.name, style = MaterialTheme.typography.labelSmall, color = if (on) cs.primary else cs.onSurface)
                }
            }
        }
    }
}
