package com.schedulezero.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Notifications
import com.schedulezero.app.ui.theme.AppButton as Button
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.schedulezero.app.ui.theme.AppTonalButton as FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.schedulezero.app.ui.theme.AppOutlinedButton as OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.data.weekStart
import com.schedulezero.app.data.Dir
import com.schedulezero.app.ui.components.CarButton
import com.schedulezero.app.ui.components.CarIcon
import com.schedulezero.app.ui.components.DayCard
import com.schedulezero.app.ui.components.InboxIcon
import com.schedulezero.app.ui.components.LocalCarpool
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import com.schedulezero.app.ui.components.LocalCompare
import com.schedulezero.app.ui.components.PersonDot
import com.schedulezero.app.ui.components.SyncStatusText
import com.schedulezero.app.ui.components.InfoBanner
import com.schedulezero.app.ui.components.SectionHeader
import com.schedulezero.app.ui.components.WeekStrip
import java.time.DayOfWeek
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import com.schedulezero.app.ui.components.ClockDialog
import com.schedulezero.app.ui.components.WorkClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.schedulezero.app.sync.SyncManager
import com.schedulezero.app.ui.components.BreakPanel
import com.schedulezero.app.ui.components.BreakStartDialog
import com.schedulezero.app.ui.components.PayIcon
import com.schedulezero.app.ui.components.CameraIcon
import com.schedulezero.app.ui.components.ClockIcon
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    data: AppData,
    now: LocalDateTime,
    repo: ScheduleRepository,
    onOpenWeek: (LocalDate) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenPay: () -> Unit,
    onScan: (LocalDate) -> Unit,
    onEditDay: (LocalDate) -> Unit,
    onToggleReminder: (LocalDate, Boolean) -> Unit,
) {
    var askBreak by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    var clocking by rememberSaveable { mutableStateOf<String?>(null) } // "in:<epochDay>" / "out:<epochDay>"
    // "Change of plans" for this epoch day, and the shift a "not going in" replaced ("day:start:end").
    var plansFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var undo by rememberSaveable { mutableStateOf<String?>(null) }
    plansFor?.let { epoch ->
        val day = LocalDate.ofEpochDay(epoch)
        val undoPlan = undo?.split(':')?.takeIf { it[0].toLong() == epoch }?.let { com.schedulezero.app.data.DayPlan.Work(it[1].toInt(), it[2].toInt()) }
        PlansDialog(
            data, day, LocalDateTime.now(), undoPlan,
            onOff = { sick ->
                data.workPlan(day)?.let { undo = "$epoch:${it.start}:${it.end}" }
                repo.setPlan(day, com.schedulezero.app.data.DayPlan.Off)
                notice = if (sick) "Feel better! Today is now a day off, so it's left out of your hours and pay."
                else "Today is now a day off, so it's left out of your hours and pay."
                plansFor = null
            },
            onUndo = {
                undoPlan?.let { repo.setPlan(day, it) }
                undo = null
                notice = null
                plansFor = null
            },
            onClock = { isIn -> clocking = (if (isIn) "in:" else "out:") + epoch; plansFor = null },
            onEdit = { plansFor = null; onEditDay(day) },
            onDismiss = { plansFor = null },
        )
    }
    if (askBreak) BreakStartDialog(data.settings.use24h, repo, onNotice = { notice = it }) { askBreak = false }
    clocking?.let { c ->
        val day = LocalDate.ofEpochDay(c.substringAfter(':').toLong())
        val isIn = c.startsWith("in")
        val plan = data.workPlan(day)
        val nowT = LocalDateTime.now()
        ClockDialog(
            title = if (isIn) "Clocked in at (early or late)" else "Clocked out at (early or late)",
            initial = nowT.hour * 60 + nowT.minute,
            use24h = data.settings.use24h,
            allowed = { WorkClock.ok(it) },
            rangeHint = "Shifts run between 5 AM and 2 AM.",
            confirmLabel = if (isIn) "Clock in" else "Clock out",
            onConfirm = { m ->
                val w = WorkClock.toWork(m)
                if (plan != null) {
                    val (st, en) = if (isIn) w to plan.end else plan.start to w
                    if (en > st) repo.setPlan(day, com.schedulezero.app.data.DayPlan.Work(st, en))
                    else notice = if (isIn) "That's after your shift ends." else "That's before your shift starts."
                }
                clocking = null
            },
            onDismiss = { clocking = null },
        )
    }
    val active = data.activeWorkDate(now)
    val today = now.toLocalDate()
    val thisWeek = active.weekStart()
    val nextWeek = thisWeek.plusWeeks(1)
    val lastWeek = thisWeek.minusWeeks(1)
    val openCarpool = LocalCarpool.current

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            data.me?.let { PersonDot(it, 14.dp); Spacer(Modifier.width(10.dp)) }
                            Text(greeting(now), style = MaterialTheme.typography.titleLarge)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                Fmt.fullDate(today) + " · ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SyncStatusText(onClick = onOpenSettings)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenInbox) {
                        BadgedBox(badge = { if (data.unreadCount > 0) Badge { Text(data.unreadCount.coerceAtMost(99).toString()) } }) {
                            Icon(InboxIcon, "Inbox")
                        }
                    }
                    IconButton(onClick = onOpenPay) { Icon(PayIcon, "Pay") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, "Settings") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "hero") {
                TodayHero(
                    data, active, now, onEdit = { onEditDay(active) }, onToggleReminder = onToggleReminder, onBreak = { askBreak = true },
                    onClock = { isIn -> clocking = (if (isIn) "in:" else "out:") + active.toEpochDay() },
                    onEditDay = onEditDay,
                    onPlans = { plansFor = active.toEpochDay() },
                )
            }
            notice?.let { n ->
                item(key = "notice") {
                    InfoBanner(title = "Heads up", body = n) { Button(onClick = { notice = null }) { Text("OK") } }
                }
            }
            data.breakState?.let { b -> item(key = "break") { BreakPanel(b, repo) } }

            if (data.me?.hasPassword == false) {
                item(key = "no-password") {
                    InfoBanner(
                        title = "User with no password",
                        body = "Please reset your password so you can sign in on your other devices.",
                    ) { Button(onClick = { SyncManager.refreshAuthState() }) { Text("Set password") } }
                }
            }

            val waiting = data.carpoolsAwaitingMe()
            if (waiting > 0) {
                item(key = "carpool-waiting") {
                    InfoBanner(
                        title = if (waiting == 1) "A carpool needs your answer" else "Carpools need your answer",
                        body = "Someone asked for or offered a ride. Answer yes or no in the inbox.",
                    ) { Button(onClick = onOpenInbox) { Text("Open inbox") } }
                }
            }
            carpoolSuggestions(data, active, now).forEach { s ->
                item(key = "suggest-${s.key}") {
                    InfoBanner(title = s.title, body = s.body) {
                        Button(onClick = { openCarpool(s.date) }) { Text("Plan carpool") }
                        TextButton(onClick = { repo.dismissSuggestion(s.key) }) { Text("Not now") }
                    }
                }
            }

            if (!data.hasAnyEntry(thisWeek)) {
                item(key = "empty-week") {
                    InfoBanner(
                        title = "This week's schedule isn't in yet",
                        body = "Weeks reset Sunday at 11:59 PM so old hours never carry over. Add this week's times to get started.",
                    ) {
                        Button(onClick = { onOpenWeek(thisWeek) }) { Text("Enter week") }
                        if (data.hasAnyEntry(lastWeek)) {
                            OutlinedButton(onClick = { repo.copyWeek(lastWeek, thisWeek) }) { Text("Copy last week") }
                        }
                        Spacer(Modifier.weight(1f))
                        ScanButton { onScan(thisWeek) }
                    }
                }
            } else if (nextWeekDue(now) && !data.hasAnyEntry(nextWeek)) {
                item(key = "next-week") {
                    InfoBanner(
                        title = "Got next week's hours?",
                        body = "Enter them any time — they'll load automatically when the week rolls over at Sunday 11:59 PM.",
                    ) {
                        Button(onClick = { onOpenWeek(nextWeek) }) { Text("Add next week") }
                        Spacer(Modifier.weight(1f))
                        ScanButton { onScan(nextWeek) }
                    }
                }
            }

            item(key = "week") { WeekSummary(data, thisWeek, today, { onOpenPay() }, onEditDay) }

            item(key = "upcoming-header") { SectionHeader("Coming up") }
            val upcoming = (1L..7L).map { active.plusDays(it) }
            items(upcoming, key = { it.toEpochDay() }) { d ->
                DayCard(
                    date = d,
                    data = data,
                    now = now,
                    label = when (d) {
                        today.plusDays(1) -> "Tomorrow"
                        today -> "Today"
                        else -> null
                    },
                    highlight = false,
                    onClick = { onEditDay(d) },
                    onToggleReminder = { onToggleReminder(d, it) },
                )
            }
            item(key = "footer") {
                TextButton(onClick = { onOpenWeek(nextWeek) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Plan next week →")
                }
            }
        }
    }
}

/** Hours for next week come out Saturday afternoon: don't ask before then. */
private fun nextWeekDue(now: LocalDateTime) =
    (now.dayOfWeek == DayOfWeek.SATURDAY && now.hour >= 12) || now.dayOfWeek == DayOfWeek.SUNDAY

/** The photo import: smaller than the main buttons, on the right of the "add hours" panels. */
@Composable
private fun ScanButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(CameraIcon, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Scan (beta)", style = MaterialTheme.typography.labelMedium)
    }
}

private fun greeting(now: LocalDateTime) = when (now.hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Late night"
}

private fun minutesUntil(from: LocalDateTime, to: LocalDateTime): Long {
    val secs = Duration.between(from, to).seconds
    return (secs + 59) / 60
}

@Composable
private fun TodayHero(
    data: AppData,
    date: LocalDate,
    now: LocalDateTime,
    onEdit: () -> Unit,
    onToggleReminder: (LocalDate, Boolean) -> Unit,
    onBreak: () -> Unit,
    onClock: (Boolean) -> Unit,
    onEditDay: (LocalDate) -> Unit,
    onPlans: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val use24 = data.settings.use24h
    val plan = data.plans[date]
    // Once the shift is over and you're home: no carpool or who else is working, just tomorrow.
    val done = plan is DayPlan.Work && !now.isBefore(data.homeTime(date)!!)
    val isCarryOver = date != now.toLocalDate()

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .background(
                    Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.16f), cs.surfaceContainer))
                )
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isCarryOver) "TONIGHT · ${Fmt.dayName(date).uppercase()}'S SHIFT" else "TODAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.primary,
                    modifier = Modifier.weight(1f),
                )
                if (!done) CarButton(date, data, Modifier.size(36.dp))
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Edit, "Edit today", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }

            when (plan) {
                null -> {
                    Text("No schedule yet", style = MaterialTheme.typography.headlineMedium, color = cs.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Add today's hours to see when to leave.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onEdit) { Text("Add today's hours") }
                }

                DayPlan.Off -> {
                    Text("Day off", style = MaterialTheme.typography.displayMedium, color = cs.onSurface)
                    Spacer(Modifier.height(6.dp))
                    val next = (1L..14L).map { date.plusDays(it) }.firstOrNull { data.workPlan(it) != null }
                    Text(
                        next?.let {
                            "Next shift: ${Fmt.dayName(it)} at ${Fmt.workMinutes(data.workPlan(it)!!.start, use24)}"
                        } ?: "Nothing scheduled. Enjoy it.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurfaceVariant,
                    )
                }

                is DayPlan.Work -> if (done) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { WorkHero(data, date, plan, now, use24, onToggleReminder, onBreak, onClock) }
                        Spacer(Modifier.width(12.dp))
                        TomorrowPreview(data, date.plusDays(1), use24) { onEditDay(date.plusDays(1)) }
                    }
                } else WorkHero(data, date, plan, now, use24, onToggleReminder, onBreak, onClock)
            }
            val rides = if (done) emptyList() else Dir.entries.mapNotNull { d -> data.rideSummary(date, d)?.let { "${d.title}: $it" } }
            if (rides.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().background(cs.primaryContainer, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(CarIcon, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(rides.joinToString(" · "), color = cs.onPrimaryContainer, fontWeight = FontWeight.SemiBold)
                }
            }
            // Sick, called off, or working on a day off: one button for whatever changed.
            if (!done && plan != null) {
                Spacer(Modifier.height(14.dp))
                FilledTonalButton(onClick = onPlans, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Edit, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Change of plans")
                }
            }
            if (!done) AlsoWorking(data, date)
        }
    }
}

/** "Change of plans": when the day doesn't go the way the schedule says. */
@Composable
private fun PlansDialog(
    data: AppData,
    day: LocalDate,
    now: LocalDateTime,
    undoPlan: DayPlan.Work?,
    onOff: (sick: Boolean) -> Unit,
    onUndo: () -> Unit,
    onClock: (isIn: Boolean) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val use24 = data.settings.use24h
    val plan = data.plans[day]
    @Composable
    fun option(title: String, sub: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change of plans") },
        text = {
            Column {
                Text("Today isn't going the way the schedule says? Pick what's happening.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                if (plan is DayPlan.Work) {
                    option("I'm sick", "Not going in. Today becomes a day off.") { onOff(true) }
                    option("Not going in", "Called off, swapped or skipped. Today becomes a day off.") { onOff(false) }
                    if (now.isBefore(day.atStartOfDay().plusMinutes(plan.start.toLong()))) {
                        option("Going in at a different time", "Instead of ${Fmt.workMinutes(plan.start, use24)}") { onClock(true) }
                    }
                    option("Leaving at a different time", "Sent home early or staying late, instead of ${Fmt.workMinutes(plan.end, use24)}") { onClock(false) }
                    option("Working different hours", "Change today's start and end.") { onEdit() }
                } else {
                    if (undoPlan != null) option("Going in after all", "Back to ${Fmt.workMinutes(undoPlan.start, use24)} – ${Fmt.workMinutes(undoPlan.end, use24)}") { onUndo() }
                    option("Working today", "Picked up a shift or got called in. Add the hours.") { onEdit() }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Just my own hours tomorrow (nobody else's), shown once today's shift is done. */
@Composable
private fun TomorrowPreview(data: AppData, day: LocalDate, use24: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .widthIn(min = 110.dp)
            .background(cs.surfaceContainerHighest, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text("TOMORROW", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        when (val p = data.plans[day]) {
            is DayPlan.Work -> {
                Text(Fmt.workMinutes(p.start, use24), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("– " + Fmt.workMinutes(p.end, use24), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            DayPlan.Off -> Text("Day off", style = MaterialTheme.typography.titleMedium)
            null -> Text("Not set", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}

/** "Also working" strip on the hero card; tap to compare schedules. */
@Composable
private fun AlsoWorking(data: AppData, date: LocalDate) {
    val people = data.othersWorking(date)
    if (people.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val compare = LocalCompare.current
    Spacer(Modifier.height(14.dp))
    Card(
        onClick = { compare(date) },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHighest),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("ALSO WORKING", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            people.forEach { p ->
                val plan = data.others[p]?.get(date) as? DayPlan.Work ?: return@forEach
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PersonDot(p, 12.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(p.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(Fmt.shift(plan, data.settings.use24h), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                }
            }
        }
    }
}

@Composable
private fun WorkHero(
    data: AppData,
    date: LocalDate,
    plan: DayPlan.Work,
    now: LocalDateTime,
    use24: Boolean,
    onToggleReminder: (LocalDate, Boolean) -> Unit,
    onBreak: () -> Unit,
    onClock: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val leave = data.leaveTime(date)!!
    val start = data.shiftStart(date)!!
    val end = data.shiftEnd(date)!!
    val home = data.homeTime(date)!!

    val (label, big, sub) = when {
        now.isBefore(leave) -> Triple(
            "Leave in", Fmt.duration(minutesUntil(now, leave)), "Head out at ${Fmt.time(leave, use24)}",
        )
        now.isBefore(start) -> Triple(
            "Shift starts in", Fmt.duration(minutesUntil(now, start)), "You should be on the road",
        )
        now.isBefore(end) -> Triple(
            "Shift ends in", Fmt.duration(minutesUntil(now, end)), "Off at ${Fmt.time(end, use24)}",
        )
        now.isBefore(home) -> Triple(
            "Home in about", Fmt.duration(minutesUntil(now, home)), "Drive safe",
        )
        else -> Triple("Shift complete", "Done", "Nice work today")
    }

    Text(label, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
    Text(big, style = MaterialTheme.typography.displayMedium, color = cs.onSurface)
    Text(sub, style = MaterialTheme.typography.bodyLarge, color = cs.primary)

    if (!now.isBefore(start) && now.isBefore(end)) {
        Spacer(Modifier.height(12.dp))
        val total = Duration.between(start, end).seconds.toFloat()
        val done = Duration.between(start, now).seconds.toFloat()
        LinearProgressIndicator(
            progress = { (done / total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = cs.primary,
            trackColor = cs.surfaceContainerHighest,
        )
        if (data.breakState == null) {
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onBreak, modifier = Modifier.fillMaxWidth()) {
                Icon(ClockIcon, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Take a break")
            }
        }
    }

    if (!now.isBefore(home)) {
        Text(
            "${Fmt.duration(plan.lengthMinutes.toLong())} shift · ${Fmt.shift(plan, use24)}",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
        )
        return
    }
    Spacer(Modifier.height(18.dp))
    // Start and End can be tapped to clock in or out early (or late).
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TimeTile("Leave", leave, date, use24, Modifier.weight(1f))
        TimeTile("Start", start, date, use24, Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { onClock(true) }, emphasize = true)
        TimeTile("End", end, date, use24, Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { onClock(false) }, emphasize = true)
        TimeTile("Home", home, date, use24, Modifier.weight(1f))
    }

    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${Fmt.duration(plan.lengthMinutes.toLong())} shift · ${data.settings.commuteMinutes} min drive",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        val remindAt = data.reminderTime(date)!!
        if (remindAt.isAfter(now)) {
            val on = data.reminderEnabled(date)
            FilledTonalButton(onClick = { onToggleReminder(date, !on) }) {
                Icon(
                    if (on) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(if (on) "Reminder ${Fmt.time(remindAt, use24)}" else "Remind me")
            }
        }
    }
}

@Composable
private fun TimeTile(
    label: String,
    time: LocalDateTime,
    workDate: LocalDate,
    use24: Boolean,
    modifier: Modifier,
    emphasize: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .background(
                if (emphasize) cs.primaryContainer else cs.surfaceContainerHighest,
                RoundedCornerShape(14.dp),
            )
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (emphasize) cs.onPrimaryContainer else cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        val text = Fmt.time(time, use24)
        Text(
            if (use24) text else text.substringBefore(' '),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (emphasize) cs.onPrimaryContainer else cs.onSurface,
        )
        Text(
            buildString {
                if (!use24) append(text.substringAfter(' '))
                if (time.toLocalDate().isAfter(workDate)) append(if (isEmpty()) "+1 day" else " +1")
            }.ifEmpty { " " },
            style = MaterialTheme.typography.labelSmall,
            color = if (emphasize) cs.onPrimaryContainer else cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun WeekSummary(
    data: AppData,
    weekStart: LocalDate,
    today: LocalDate,
    onOpenWeek: (LocalDate) -> Unit,
    onEditDay: (LocalDate) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val minutes = data.weekMinutes(weekStart)
    val shifts = data.weekShiftCount(weekStart)
    Card(
        onClick = { onOpenWeek(weekStart) },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("THIS WEEK", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                    Text(Fmt.weekRange(weekStart), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${Fmt.hours(minutes)} · $shifts shift${if (shifts == 1) "" else "s"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                    data.prefs.hourlyRate?.let { rate ->
                        Text(
                            "≈ ${Fmt.money(rate * minutes / 60.0)} before tax",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            WeekStrip(weekStart, data, today, onEditDay)
        }
    }
}


private data class CarpoolSuggestion(val key: String, val date: LocalDate, val title: String, val body: String)

/**
 * "Carpool Monday?" for the coming week, when someone starts or ends near you and nothing is set
 * up yet. To work and home are separate suggestions. At most two at a time.
 */
private fun carpoolSuggestions(data: AppData, from: LocalDate, now: LocalDateTime): List<CarpoolSuggestion> {
    if (!data.settings.suggestCarpools) return emptyList()
    val out = mutableListOf<CarpoolSuggestion>()
    for (i in 0L until 7L) {
        val d = from.plusDays(i)
        val plan = data.workPlan(d) ?: continue
        for (dir in Dir.entries) {
            if (out.size >= 2) return out
            val key = "${d.toEpochDay()}:${dir.id}"
            val people = data.carpoolMatches(d, dir)
            val whenAt = d.atStartOfDay().plusMinutes((if (dir == Dir.TO) plan.start else plan.end).toLong())
            if (people.isEmpty() || !whenAt.isAfter(now) || data.hasActiveCarpool(d, dir) || key in data.dismissedSuggestions) continue
            val dayWord = if (d == now.toLocalDate()) "today" else Fmt.dayName(d)
            val verb = if (dir == Dir.TO) "start" else "finish"
            val names = people.joinToString(" and ") { it.displayName }
            out += CarpoolSuggestion(
                key, d,
                "Carpool ${dir.words} $dayWord?",
                "$names also $verb${if (people.size == 1) "s" else ""} around ${Fmt.time(whenAt, data.settings.use24h)} $dayWord. Ask for a ride or offer one?",
            )
        }
    }
    return out
}
