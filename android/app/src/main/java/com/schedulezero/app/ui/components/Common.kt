package com.schedulezero.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Notifications
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Fmt
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime

/** Current time, refreshed every few seconds so countdowns stay live. */
@Composable
fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            now = LocalDateTime.now()
        }
    }
    return now
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
fun ReminderIcon(enabled: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            if (enabled) Icons.Filled.Notifications else Icons.Outlined.Notifications,
            contentDescription = if (enabled) "Cancel reminder" else "Queue reminder",
            tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun DayCard(
    date: LocalDate,
    data: AppData,
    now: LocalDateTime,
    label: String?,
    highlight: Boolean,
    onClick: () -> Unit,
    onToggleReminder: (Boolean) -> Unit,
) {
    val plan = data.plans[date]
    val use24 = data.settings.use24h
    val cs = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        border = BorderStroke(1.dp, if (highlight) cs.primary else cs.outlineVariant),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            DateBadge(date, plan)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    label ?: Fmt.dayName(date),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
                when (plan) {
                    is DayPlan.Work -> {
                        Text(Fmt.shift(plan, use24), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                        val leave = data.leaveTime(date)!!
                        Text(
                            "Leave ${Fmt.time(leave, use24)} · ${Fmt.hours(plan.lengthMinutes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    DayPlan.Off -> Text("Day off", style = MaterialTheme.typography.bodyLarge, color = cs.secondary)
                    null -> Text(
                        "Not entered · tap to add",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
                val rides = com.schedulezero.app.data.Dir.entries.mapNotNull { d -> data.rideSummary(date, d)?.let { "${d.title}: $it" } }
                if (rides.isNotEmpty()) {
                    Text(rides.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = cs.primary)
                }
            }
            OthersDots(date, data)
            CarButton(date, data)
            val remindAt = data.reminderTime(date)
            if (plan is DayPlan.Work && remindAt != null && remindAt.isAfter(now)) {
                ReminderIcon(data.reminderEnabled(date)) { onToggleReminder(!data.reminderEnabled(date)) }
            }
        }
    }
}

@Composable
private fun DateBadge(date: LocalDate, plan: DayPlan?) {
    val cs = MaterialTheme.colorScheme
    val bg = when (plan) {
        is DayPlan.Work -> cs.primaryContainer
        DayPlan.Off -> cs.secondaryContainer
        null -> cs.surfaceContainerHighest
    }
    val fg = when (plan) {
        is DayPlan.Work -> cs.onPrimaryContainer
        DayPlan.Off -> cs.onSecondaryContainer
        null -> cs.onSurfaceVariant
    }
    Column(
        Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(Fmt.dayShort(date).uppercase(), style = MaterialTheme.typography.labelSmall, color = fg)
        Text(
            date.dayOfMonth.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
    }
}

/** Seven-dot overview of a week; tap a day to edit it. */
@Composable
fun WeekStrip(weekStart: LocalDate, data: AppData, today: LocalDate, onDayClick: (LocalDate) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        data.weekDays(weekStart).forEach { d ->
            val plan = data.plans[d]
            val isToday = d == today
            Column(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onDayClick(d) }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    Fmt.dayShort(d).take(1),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) cs.primary else cs.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            when (plan) {
                                is DayPlan.Work -> cs.primary
                                DayPlan.Off -> cs.secondaryContainer
                                null -> cs.surfaceContainerHighest
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when (plan) {
                            is DayPlan.Work -> Fmt.hours(plan.lengthMinutes)
                            DayPlan.Off -> "off"
                            null -> "–"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                        color = when (plan) {
                            is DayPlan.Work -> cs.onPrimary
                            DayPlan.Off -> cs.onSecondaryContainer
                            null -> cs.onSurfaceVariant
                        },
                    )
                }
                Spacer(Modifier.size(4.dp))
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (isToday) cs.primary else androidx.compose.ui.graphics.Color.Transparent)
                )
            }
        }
    }
}

@Composable
fun InfoBanner(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
            Spacer(Modifier.size(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer.copy(alpha = 0.85f))
            Spacer(Modifier.size(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
        }
    }
}
