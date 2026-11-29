package com.schedulezero.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.sync.SyncManager
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Work times run 12:00 PM to 2:00 AM the next morning (720..1560 minutes of the work day). */
object WorkClock {
    fun toClock(work: Int): Int = work % 1440
    fun toWork(clock: Int): Int = if (clock < 720) clock + 1440 else clock
    fun ok(clock: Int): Boolean = toWork(clock) in 720..1560
}

/**
 * The app's own time picker. Left: an Android-style round dial (pick the hour, then the minutes).
 * Right: iPhone-style scroll wheels. The switch at the bottom changes between them, keeps the same
 * time, and is remembered on the account.
 *
 * [initial] and the result are minutes after midnight (0..1439).
 */
@Composable
fun ClockDialog(
    title: String,
    initial: Int,
    use24h: Boolean,
    allowed: (Int) -> Boolean = { true },
    rangeHint: String? = null,
    confirmLabel: String = "OK",
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val repo = ScheduleRepository.get(LocalContext.current)
    val data by repo.state.collectAsStateWithLifecycle()
    val wheels = data.prefs.clockStyle == "ios"
    var hour by remember { mutableIntStateOf((initial / 60) % 24) }
    var minute by remember { mutableIntStateOf(initial % 60) }
    var minutesPhase by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val value = hour * 60 + minute
    val ok = allowed(value)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .clip(MaterialTheme.shapes.extraLarge)
                .background(LocalSheetBg.current ?: cs.surfaceContainerHigh)
                .padding(20.dp)
                .width(320.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            Readout(hour, minute, use24h, minutesPhase, showPhase = !wheels,
                onPhase = { minutesPhase = it },
                onAmPm = { pm -> hour = (hour % 12) + if (pm) 12 else 0 })
            Spacer(Modifier.height(14.dp))
            if (wheels) {
                Wheels(hour, minute, use24h, allowed, onHour = { hour = it }, onMinute = { minute = it })
            } else {
                Dial(
                    hour, minute, use24h, minutesPhase, allowed,
                    onHour = { hour = it },
                    onHourDone = { minutesPhase = true },
                    onMinute = { minute = it },
                )
            }
            if (!ok && rangeHint != null) {
                Spacer(Modifier.height(8.dp))
                Text(rangeHint, color = cs.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Dial", style = MaterialTheme.typography.labelLarge, color = if (!wheels) cs.primary else cs.onSurfaceVariant)
                Switch(checked = wheels, onCheckedChange = { on ->
                    SyncManager.updatePrefs { it.copy(clockStyle = if (on) "ios" else "android") }
                })
                Text("Wheels", style = MaterialTheme.typography.labelLarge, color = if (wheels) cs.primary else cs.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = { onConfirm(value) }, enabled = ok) { Text(confirmLabel) }
            }
        }
    }
}

/** Overrides the dialog background (none by default). */
val LocalSheetBg = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.Color?> { null }

private fun hourLabel(h: Int, use24: Boolean): String = if (use24) "%02d".format(h) else (if (h % 12 == 0) 12 else h % 12).toString()

@Composable
private fun Readout(
    hour: Int, minute: Int, use24: Boolean, minutesPhase: Boolean, showPhase: Boolean,
    onPhase: (Boolean) -> Unit, onAmPm: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    @Composable
    fun part(text: String, on: Boolean, click: () -> Unit) {
        Text(
            text,
            fontSize = 44.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (on) cs.onPrimaryContainer else cs.onSurface,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (on) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                .clickable(enabled = showPhase, onClick = click)
                .padding(horizontal = 10.dp, vertical = 2.dp),
        )
    }
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        part(hourLabel(hour, use24), showPhase && !minutesPhase) { onPhase(false) }
        Text(":", fontSize = 44.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
        part("%02d".format(minute), showPhase && minutesPhase) { onPhase(true) }
        if (!use24) {
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(false to "AM", true to "PM").forEach { (pm, label) ->
                    val on = (hour >= 12) == pm
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) cs.primaryContainer else cs.surfaceContainerHighest)
                            .clickable { onAmPm(pm) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** Round dial. 12-hour: one ring. 24-hour: 12 and 1–11 outside, 00 and 13–23 inside. Minutes in fives. */
@Composable
private fun Dial(
    hour: Int, minute: Int, use24: Boolean, minutesPhase: Boolean, allowed: (Int) -> Boolean,
    onHour: (Int) -> Unit, onHourDone: () -> Unit, onMinute: (Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val sizeDp = 260.dp
    val sizePx = with(density) { sizeDp.toPx() }
    val outerR = sizePx / 2 - with(density) { 26.dp.toPx() }
    val innerR = outerR - with(density) { 40.dp.toPx() }

    // (value, label, ring) for the current phase. Ring 0 = outer.
    val items: List<Triple<Int, String, Int>> = if (minutesPhase) {
        (0 until 12).map { Triple(it * 5, "%02d".format(it * 5), 0) }
    } else if (use24) {
        (0 until 12).map { i -> Triple(if (i == 0) 12 else i, if (i == 0) "12" else i.toString(), 0) } +
            (0 until 12).map { i -> Triple(if (i == 0) 0 else i + 12, if (i == 0) "00" else (i + 12).toString(), 1) }
    } else {
        // 12-hour: the position picks the hour, AM/PM stays as chosen.
        val pm = hour >= 12
        (0 until 12).map { i -> Triple((if (i == 0) 0 else i) + if (pm) 12 else 0, (if (i == 0) 12 else i).toString(), 0) }
    }
    fun pos(index: Int, ring: Int): Offset {
        val a = index / 12.0 * 2 * PI - PI / 2
        val r = if (ring == 0) outerR else innerR
        return Offset(sizePx / 2 + (r * cos(a)).toFloat(), sizePx / 2 + (r * sin(a)).toFloat())
    }
    fun enabled(v: Int) = if (minutesPhase) allowed(hour * 60 + v) else (0..59).any { allowed(v * 60 + it) }
    val selected = if (minutesPhase) minute else hour

    fun pick(p: Offset, done: Boolean) {
        val dx = p.x - sizePx / 2
        val dy = p.y - sizePx / 2
        if (minutesPhase) {
            // Any minute: the labels are every 5, but the hand can point between them.
            val m = (((atan2(dy, dx) + PI / 2) / (2 * PI) * 60).roundToInt() % 60 + 60) % 60
            if (allowed(hour * 60 + m)) onMinute(m)
            return
        }
        val idx = (((atan2(dy, dx) + PI / 2) / (2 * PI) * 12).roundToInt() % 12 + 12) % 12
        val ring = if (use24 && !minutesPhase && hypot(dx, dy) < (outerR + innerR) / 2) 1 else 0
        val item = items.filter { it.third == ring }.getOrNull(idx) ?: return
        if (!enabled(item.first)) return
        if (minutesPhase) onMinute(item.first) else {
            onHour(item.first)
            if (done) onHourDone()
        }
    }

    Box(
        Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(cs.surfaceContainerHighest)
            .pointerInput(minutesPhase, use24, hour) {
                detectTapGestures { pick(it, true) }
            }
            .pointerInput(minutesPhase, use24, hour) {
                detectDragGestures(onDragEnd = { if (!minutesPhase) onHourDone() }) { change, _ -> pick(change.position, false) }
            },
    ) {
        val sel = if (minutesPhase) Triple(minute, "", 0) else items.firstOrNull { it.first == selected }
        if (sel != null) {
            val ringItems = items.filter { it.third == sel.third }
            val p = if (minutesPhase) {
                val a = minute / 60.0 * 2 * PI - PI / 2
                Offset(sizePx / 2 + (outerR * cos(a)).toFloat(), sizePx / 2 + (outerR * sin(a)).toFloat())
            } else pos(ringItems.indexOf(sel), sel.third)
            Canvas(Modifier.size(sizeDp)) {
                drawLine(cs.primary, Offset(size.width / 2, size.height / 2), p, strokeWidth = 2.dp.toPx())
                drawCircle(cs.primary, 4.dp.toPx(), Offset(size.width / 2, size.height / 2))
                drawCircle(cs.primary, 20.dp.toPx(), p)
            }
        }
        for (ring in 0..1) {
            val ringItems = items.filter { it.third == ring }
            ringItems.forEachIndexed { i, (v, label, _) ->
                val p = pos(i, ring)
                val on = v == selected
                val half = with(density) { 19.dp.toPx() }
                Box(
                    Modifier
                        .offset { IntOffset((p.x - half).roundToInt(), (p.y - half).roundToInt()) }
                        .size(38.dp)
                        .alpha(if (enabled(v)) 1f else 0.25f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = if (ring == 0) 15.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (on) cs.onPrimary else if (ring == 0) cs.onSurface else cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** iPhone-style wheels: hours, minutes (fives) and AM/PM. Whatever sits in the middle band is picked. */
@Composable
private fun Wheels(hour: Int, minute: Int, use24: Boolean, allowed: (Int) -> Boolean, onHour: (Int) -> Unit, onMinute: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val hours = if (use24) (0..23).toList() else (0..11).toList() // 12-hour: 12,1..11 (+ AM/PM wheel)
    val pm = hour >= 12
    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(cs.surfaceContainerHighest))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Wheel(
                labels = hours.map { if (use24) "%02d".format(it) else (if (it == 0) 12 else it).toString() },
                selected = hours.indexOf(if (use24) hour else hour % 12),
                enabled = { i -> val h = if (use24) hours[i] else hours[i] + if (pm) 12 else 0; (0..59).any { allowed(h * 60 + it) } },
            ) { i -> onHour(if (use24) hours[i] else hours[i] + if (pm) 12 else 0) }
            Text(":", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
            Wheel(
                labels = (0..59).map { "%02d".format(it) },
                selected = minute,
                enabled = { i -> allowed(hour * 60 + i) },
            ) { i -> onMinute(i) }
            if (!use24) {
                Wheel(labels = listOf("AM", "PM"), selected = if (pm) 1 else 0, enabled = { true }) { i ->
                    onHour(hour % 12 + if (i == 1) 12 else 0)
                }
            }
        }
    }
}

@Composable
private fun Wheel(labels: List<String>, selected: Int, enabled: (Int) -> Boolean, onPick: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selected.coerceAtLeast(0))
    val itemPx = with(LocalDensity.current) { 40.dp.toPx() }
    // Follow outside changes (e.g. AM/PM picked on the readout).
    LaunchedEffect(selected) {
        val centre = state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0
        if (!state.isScrollInProgress && centre != selected && selected >= 0) state.animateScrollToItem(selected)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { moving ->
            if (!moving) {
                val centre = (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > itemPx / 2) 1 else 0)
                    .coerceIn(0, labels.lastIndex)
                if (centre != selected) onPick(centre)
            }
        }
    }
    LazyColumn(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(vertical = 80.dp),
        modifier = Modifier.width(64.dp).height(200.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(labels) { i, label ->
            Box(Modifier.height(40.dp).fillMaxWidth().alpha(if (enabled(i)) 1f else 0.3f), contentAlignment = Alignment.Center) {
                Text(
                    label,
                    fontSize = 22.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (i == selected) cs.onSurface else cs.onSurfaceVariant,
                )
            }
        }
    }
}
