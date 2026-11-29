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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.data.weekStart
import com.schedulezero.app.ui.components.DayCard
import com.schedulezero.app.ui.components.SectionHeader
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

private const val MAX_WEEKS_BACK = 8L
private const val MAX_WEEKS_AHEAD = 8L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekScreen(
    initialWeek: LocalDate,
    data: AppData,
    now: LocalDateTime,
    repo: ScheduleRepository,
    onBack: () -> Unit,
    onEditDay: (LocalDate) -> Unit,
    onToggleReminder: (LocalDate, Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val activeDate = data.activeWorkDate(now)
    val currentWeek = activeDate.weekStart()
    var weekEpoch by rememberSaveable { mutableLongStateOf(initialWeek.toEpochDay()) }
    val week = LocalDate.ofEpochDay(weekEpoch)
    val prevWeek = week.minusWeeks(1)
    val offset = ChronoUnit.WEEKS.between(currentWeek, week)

    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) } // "copy" | "clear"

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text("Week schedule") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Copy previous week") },
                            enabled = data.hasAnyEntry(prevWeek),
                            onClick = {
                                menuOpen = false
                                if (data.hasAnyEntry(week)) confirm = "copy" else repo.copyWeek(prevWeek, week)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Mark unset days as off") },
                            enabled = data.weekDays(week).any { it !in data.plans },
                            onClick = {
                                menuOpen = false
                                data.weekDays(week).filter { it !in data.plans }.forEach { repo.setPlan(it, DayPlan.Off) }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Clear this week") },
                            enabled = data.hasAnyEntry(week),
                            onClick = { menuOpen = false; confirm = "clear" },
                        )
                    }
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
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "nav") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { weekEpoch = prevWeek.toEpochDay() },
                        enabled = offset > -MAX_WEEKS_BACK,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous week") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(relativeWeek(offset), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                        Text(Fmt.weekRange(week), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                    IconButton(
                        onClick = { weekEpoch = week.plusWeeks(1).toEpochDay() },
                        enabled = offset < MAX_WEEKS_AHEAD,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next week") }
                }
                if (offset != 0L) {
                    TextButton(
                        onClick = { weekEpoch = currentWeek.toEpochDay() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Jump to this week") }
                }
            }

            item(key = "summary") { WeekStats(data, week) }

            if (!data.hasAnyEntry(week)) {
                item(key = "empty") {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = cs.primaryContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "Nothing entered for this week",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onPrimaryContainer,
                            )
                            Text(
                                "Tap a day below to add hours, then use \"Save & next\" to move through the week.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onEditDay(week) }) { Text("Start with Monday") }
                                if (data.hasAnyEntry(prevWeek)) {
                                    OutlinedButton(onClick = { repo.copyWeek(prevWeek, week) }) { Text("Copy previous") }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "days-header") { SectionHeader("Monday – Sunday") }
            items(data.weekDays(week), key = { it.toEpochDay() }) { d ->
                DayCard(
                    date = d,
                    data = data,
                    now = now,
                    label = if (d == activeDate) "${Fmt.dayName(d)} · Today" else null,
                    highlight = d == activeDate,
                    onClick = { onEditDay(d) },
                    onToggleReminder = { onToggleReminder(d, it) },
                )
            }

            item(key = "help") {
                Text(
                    "Weeks run Monday to Sunday and reset at Sunday 11:59 PM, so last week's hours are never " +
                        "reused by accident. You can enter next week any time before then and it'll load on its own. " +
                        "Shifts that end after midnight (up to 2 AM) count toward the day they started.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp, start = 8.dp, end = 8.dp),
                )
            }
        }
    }

    when (confirm) {
        "copy" -> AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Replace this week?") },
            text = { Text("This week already has entries. Copying will overwrite them with ${Fmt.weekRange(prevWeek)}.") },
            confirmButton = {
                TextButton(onClick = { repo.copyWeek(prevWeek, week); confirm = null }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
        "clear" -> AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Clear this week?") },
            text = { Text("Removes every entry and queued reminder for ${Fmt.weekRange(week)}.") },
            confirmButton = {
                TextButton(onClick = { repo.clearWeek(week); confirm = null }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

private fun relativeWeek(offset: Long) = when (offset) {
    0L -> "This week"
    1L -> "Next week"
    -1L -> "Last week"
    in 2L..Long.MAX_VALUE -> "In $offset weeks"
    else -> "${-offset} weeks ago"
}

@Composable
private fun WeekStats(data: AppData, week: LocalDate) {
    val cs = MaterialTheme.colorScheme
    val days = data.weekDays(week)
    val minutes = data.weekMinutes(week)
    val shifts = data.weekShiftCount(week)
    val off = days.count { data.plans[it] == DayPlan.Off }
    val unset = days.count { it !in data.plans }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(vertical = 14.dp)) {
            Stat(Fmt.hours(minutes), "hours", Modifier.weight(1f))
            Stat("$shifts", "shifts", Modifier.weight(1f))
            Stat("$off", "off", Modifier.weight(1f))
            Stat("$unset", "not set", Modifier.weight(1f))
        }
        data.settings.hourlyRate?.let { rate ->
            Text(
                "Estimated pay ≈ ${Fmt.money(rate * minutes / 60.0)} before tax",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
