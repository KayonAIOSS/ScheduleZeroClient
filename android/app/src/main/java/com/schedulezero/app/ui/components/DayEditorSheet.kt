package com.schedulezero.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import com.schedulezero.app.ui.theme.AppButton as Button
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.schedulezero.app.ui.theme.AppTonalButton as FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import com.schedulezero.app.ui.theme.AppSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.WorkTime
import java.time.LocalDate
import java.time.LocalDateTime

private const val MODE_WORK = 0
private const val MODE_OFF = 1
private const val MODE_UNSET = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayEditorSheet(
    date: LocalDate,
    data: AppData,
    onDismiss: () -> Unit,
    onSave: (plan: DayPlan?, reminder: Boolean) -> Unit,
    onNavigate: (LocalDate) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        key(date) {
            DayEditorContent(date, data, onDismiss, onSave, onNavigate)
        }
    }
}

@Composable
private fun DayEditorContent(
    date: LocalDate,
    data: AppData,
    onDismiss: () -> Unit,
    onSave: (plan: DayPlan?, reminder: Boolean) -> Unit,
    onNavigate: (LocalDate) -> Unit,
) {
    val existing = data.plans[date]
    val suggested = data.recentShifts(1).firstOrNull()
        ?: DayPlan.Work(WorkTime.DEFAULT_START, WorkTime.DEFAULT_START + WorkTime.DEFAULT_LENGTH)
    val initialWork = existing as? DayPlan.Work ?: suggested
    val use24 = data.settings.use24h
    val cs = MaterialTheme.colorScheme

    var mode by rememberSaveable { mutableIntStateOf(if (existing == DayPlan.Off) MODE_OFF else MODE_WORK) }
    var start by rememberSaveable { mutableIntStateOf(initialWork.start) }
    var end by rememberSaveable { mutableIntStateOf(initialWork.end) }
    var reminder by rememberSaveable { mutableStateOf(data.reminderEnabled(date)) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) } // "start" | "end"

    fun setStart(v: Int) {
        val len = (end - start).coerceAtLeast(WorkTime.STEP)
        start = v
        if (end <= start) end = (start + len).coerceAtMost(WorkTime.MAX)
        if (end <= start) start = end - WorkTime.STEP
    }

    fun build(): DayPlan? = when (mode) {
        MODE_WORK -> DayPlan.Work(start, end)
        MODE_OFF -> DayPlan.Off
        else -> null
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        // Header with day navigation so a whole week can be entered quickly.
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onNavigate(date.minusDays(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Fmt.dayName(date), style = MaterialTheme.typography.headlineMedium, color = cs.onSurface)
                Text(Fmt.monthDay(date), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            IconButton(onClick = { onNavigate(date.plusDays(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day")
            }
        }
        Spacer(Modifier.height(16.dp))

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Working", "Day off", "Not set").forEachIndexed { i, label ->
                SegmentedButton(
                    selected = mode == i,
                    onClick = { mode = i },
                    shape = SegmentedButtonDefaults.itemShape(i, 3),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(20.dp))

        when (mode) {
            MODE_WORK -> {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeField("Start", start, use24, Modifier.weight(1f)) { picking = "start" }
                    TimeField("End", end, use24, Modifier.weight(1f)) { picking = "end" }
                }
                Spacer(Modifier.height(10.dp))
                val leave = date.atStartOfDay().plusMinutes((start - data.settings.commuteMinutes).toLong())
                Text(
                    "${Fmt.duration((end - start).toLong())} shift · leave home ${Fmt.time(leave, use24)}" +
                        if (WorkTime.isNextDay(end)) " · ends after midnight (still counts as ${Fmt.dayName(date)})" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )

                val recents = data.recentShifts(4)
                if (recents.isNotEmpty()) {
                    SectionHeader("Quick pick")
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recents.forEach { r ->
                            SuggestionChip(
                                onClick = { start = r.start; end = r.end },
                                label = { Text(Fmt.shift(r, use24)) },
                            )
                        }
                    }
                }

                SectionHeader("Reminder")
                val remindAt = date.atStartOfDay().plusMinutes((start - data.settings.reminderLeadMinutes).toLong())
                val past = !remindAt.isAfter(LocalDateTime.now())
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Remind me before work", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (past) "That time has already passed today."
                                else "${Fmt.lead(data.settings.reminderLeadMinutes)} before · at ${Fmt.time(remindAt, use24)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        Switch(checked = reminder && !past, enabled = !past, onCheckedChange = { reminder = it })
                    }
                }
            }

            MODE_OFF -> Text(
                "Marked as a day off. No reminders will fire.",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )

            else -> Text(
                "No info for this day yet. It will show as \"Not entered\".",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = {
                onSave(build(), reminder)
                onNavigate(date.plusDays(1))
            }) { Text("Save & next") }
            Button(onClick = {
                onSave(build(), reminder)
                onDismiss()
            }) { Text("Save") }
        }
    }

    when (picking) {
        "start" -> ClockDialog(
            title = "Start time",
            initial = WorkClock.toClock(start),
            use24h = use24,
            allowed = { WorkClock.ok(it) && WorkClock.toWork(it) < WorkTime.MAX },
            rangeHint = "Shifts start between 5 AM and 2 AM.",
            onConfirm = { setStart(WorkClock.toWork(it)); picking = null },
            onDismiss = { picking = null },
        )
        "end" -> ClockDialog(
            title = "End time",
            initial = WorkClock.toClock(end),
            use24h = use24,
            allowed = { WorkClock.ok(it) && WorkClock.toWork(it) > start },
            rangeHint = "The end has to be after the start, by 2 AM at the latest.",
            onConfirm = { end = WorkClock.toWork(it); picking = null },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun TimeField(label: String, minutes: Int, use24: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.6f)),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = cs.primary)
            Text(
                Fmt.workMinutes(minutes, use24),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            Text(
                if (WorkTime.isNextDay(minutes)) "next morning" else " ",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

/** Scrollable list of 15-minute slots between noon and 2 AM. */
@Composable
fun TimePickerDialog(
    title: String,
    options: List<Int>,
    selected: Int,
    use24h: Boolean,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (options.indexOf(selected) - 3).coerceAtLeast(0)
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surfaceContainerHigh,
        title = { Text(title) },
        text = {
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = 380.dp)) {
                items(options) { m ->
                    val isSel = m == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSel) cs.primary else cs.surfaceContainerHigh)
                            .clickable { onPick(m) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            Fmt.workMinutes(m, use24h),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSel) cs.onPrimary else cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (WorkTime.isNextDay(m)) {
                            Text(
                                "next day",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSel) cs.onPrimary else cs.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.size(2.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
