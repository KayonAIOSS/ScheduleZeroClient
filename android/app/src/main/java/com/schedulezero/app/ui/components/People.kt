package com.schedulezero.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.Person
import com.schedulezero.app.data.WorkTime
import com.schedulezero.app.data.weekStart
import java.time.LocalDate

/** Opens the "who else is working" comparison for a day. Provided by the app root. */
val LocalCompare = compositionLocalOf<(LocalDate) -> Unit> { {} }

@Composable
fun PersonDot(person: Person, size: Dp = 12.dp, modifier: Modifier = Modifier) {
    ColorDot(person.color, person.accent, size, modifier)
}

/** Dots for the *other* people working that day. Tap to compare. Shows nothing if nobody else works. */
@Composable
fun OthersDots(date: LocalDate, data: AppData, modifier: Modifier = Modifier) {
    val people = data.othersWorking(date)
    if (people.isEmpty()) return
    val compare = LocalCompare.current
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .clickable { compare(date) }
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        people.forEach { PersonDot(it, 14.dp) }
    }
}

private fun planText(plan: DayPlan?, use24: Boolean): String = when (plan) {
    is DayPlan.Work -> Fmt.shift(plan, use24)
    DayPlan.Off -> "Off"
    null -> "Not entered"
}

private fun compactPlan(plan: DayPlan?, use24: Boolean): String = when (plan) {
    is DayPlan.Work -> "${Fmt.compactHour(plan.start, use24)}–${Fmt.compactHour(plan.end, use24)}"
    DayPlan.Off -> "off"
    null -> "–"
}

/** How [other]'s shift relates to yours, in plain words. */
private fun relation(mine: DayPlan?, other: DayPlan?): String? {
    if (other !is DayPlan.Work) return null
    if (mine !is DayPlan.Work) return if (mine == DayPlan.Off) "You're off" else null
    fun diff(a: Int, b: Int, early: String, late: String, same: String) = when {
        a < b -> "${Fmt.duration((b - a).toLong())} $early"
        a > b -> "${Fmt.duration((a - b).toLong())} $late"
        else -> same
    }
    val start = diff(other.start, mine.start, "before you", "after you", "same time as you")
    val end = diff(other.end, mine.end, "before you", "after you", "same time as you")
    val overlap = (minOf(mine.end, other.end) - maxOf(mine.start, other.start)).coerceAtLeast(0)
    return "Starts $start · ends $end · " +
        if (overlap > 0) "together ${Fmt.duration(overlap.toLong())}" else "no overlap"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareSheet(date: LocalDate, data: AppData, onDismiss: () -> Unit, onNavigate: (LocalDate) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val use24 = data.settings.use24h
    val me = data.me
    val order = listOfNotNull(me) + Person.all().filter { it != me }
    val myPlan = data.plans[date]

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surfaceContainer,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onNavigate(date.minusDays(1)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Fmt.dayName(date), style = MaterialTheme.typography.headlineMedium)
                    Text("${Fmt.monthDay(date)} · who's working", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                IconButton(onClick = { onNavigate(date.plusDays(1)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day")
                }
            }
            Spacer(Modifier.height(16.dp))

            // Shared timeline from noon to 2 AM.
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    order.forEach { p ->
                        val plan = data.planFor(p, date)
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PersonDot(p, 12.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (p == me) "${p.displayName} (you)" else p.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    planText(plan, use24),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (plan is DayPlan.Work) cs.onSurface else cs.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            TimelineBar(plan, p)
                            if (p != me) {
                                relation(myPlan, plan)?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val span = (WorkTime.MAX - WorkTime.MIN).toFloat()
                        listOf(360 to "6a", 720 to "12p", 1080 to "6p", 1440 to "12a").forEach { (m, label) ->
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.offset(x = maxWidth * ((m - WorkTime.MIN) / span) - if (m == 360) 0.dp else 10.dp),
                            )
                        }
                        Text(
                            "2a",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }
            }

            SectionHeader("Week of ${Fmt.monthDay(date.weekStart())}")
            WeekTable(date, data, order)
        }
    }
}

@Composable
private fun TimelineBar(plan: DayPlan?, person: Person) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(50))
            .background(cs.surfaceContainerHighest)
    ) {
        if (plan is DayPlan.Work) {
            val span = (WorkTime.MAX - WorkTime.MIN).toFloat()
            val startF = (plan.start - WorkTime.MIN) / span
            val widthF = (plan.end - plan.start) / span
            Box(
                Modifier
                    .offset(x = maxWidth * startF)
                    .width(maxWidth * widthF)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(person.color)
            )
        }
    }
}

@Composable
private fun WeekTable(selected: LocalDate, data: AppData, order: List<Person>) {
    val cs = MaterialTheme.colorScheme
    val use24 = data.settings.use24h
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(44.dp))
                order.forEach { p ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        PersonDot(p, 10.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(if (p == data.me) "You" else p.displayName, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            data.weekDays(selected.weekStart()).forEach { d ->
                val isSel = d == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (isSel) cs.primary.copy(alpha = 0.14f) else cs.surfaceContainerHigh)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        Fmt.dayShort(d),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.width(44.dp),
                    )
                    order.forEach { p ->
                        val plan = data.planFor(p, d)
                        Text(
                            compactPlan(plan, use24),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (plan is DayPlan.Work) cs.onSurface else cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** Big tappable dot used on the "who are you" screen. */
@Composable
fun PersonChoice(person: Person, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ColorDot(
            person.color, person.accent, 76.dp,
            Modifier
                .then(if (selected) Modifier.border(3.dp, cs.onBackground, CircleShape) else Modifier)
                .padding(if (selected) 7.dp else 0.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(person.displayName, style = MaterialTheme.typography.titleMedium, color = cs.onBackground, maxLines = 1)
        if (!person.hasPassword) {
            Text("No password", style = MaterialTheme.typography.labelSmall, color = cs.error)
        }
    }
}

/** One-line sync state, e.g. "Synced", "Offline · will sync", "Sign in to sync". Never alarming. */
@Composable
fun SyncStatusText(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val status by com.schedulezero.app.sync.SyncManager.status.collectAsStateWithLifecycle()
    val (text, color) = when {
        status.networkBlocked -> "No network access" to cs.error
        status.auth is com.schedulezero.app.sync.SyncManager.Auth.NeedsPassword -> "Sign in to sync" to cs.primary
        status.auth == com.schedulezero.app.sync.SyncManager.Auth.NoPerson -> "Not synced" to cs.onSurfaceVariant
        status.connection == com.schedulezero.app.sync.SyncManager.Connection.Online && !status.pending -> (if (status.usingBackup) "Synced (backup)" else "Synced") to cs.onSurfaceVariant
        status.connection == com.schedulezero.app.sync.SyncManager.Connection.Online -> "Syncing…" to cs.onSurfaceVariant
        status.connection == com.schedulezero.app.sync.SyncManager.Connection.Connecting -> "Connecting…" to cs.onSurfaceVariant
        status.pending -> "Offline · will sync" to cs.onSurfaceVariant
        else -> "Offline" to cs.onSurfaceVariant
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.clickable(onClick = onClick),
    )
}
