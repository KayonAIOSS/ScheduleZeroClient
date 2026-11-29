package com.schedulezero.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import com.schedulezero.app.ui.theme.AppTonalButton as FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedulezero.app.data.BreakState
import com.schedulezero.app.data.ScheduleRepository
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.ZoneId

object Breaks {
    private val GREEN = Color(0xFF2E9E4F)
    private val YELLOW = Color(0xFFE0A800)
    private val RED = Color(0xFFE53935)

    fun color(stage: Int) = when (stage) {
        0 -> GREEN
        1 -> YELLOW
        else -> RED
    }

    /**
     * Starts a 30-minute break at [clockMinutes] (minutes after midnight) today. A time more than
     * an hour ahead means it started before midnight (yesterday).
     */
    fun start(repo: ScheduleRepository, clockMinutes: Int): Boolean {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atStartOfDay().plusMinutes(clockMinutes.toLong())
        if (at.isAfter(now.plusHours(1))) at = at.minusDays(1)
        val start = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Put in after the fact: the 30 minutes are already up, so you're most likely back at work.
        if (start + BreakState.LENGTH_MS <= System.currentTimeMillis()) return false
        val b = BreakState(start, start + BreakState.LENGTH_MS)
        repo.setBreak(b.copy(stage = b.stageAt(System.currentTimeMillis())))
        return true
    }

    const val ALREADY_OVER = "That break is already over (30 minutes have passed), so you've probably clocked back in. No timer started."
}

/** The running break: green, then yellow under 5 minutes, then red at 1 minute. */
@Composable
fun BreakPanel(b: BreakState, repo: ScheduleRepository, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(b) {
        while (true) {
            now = System.currentTimeMillis()
            val stage = b.stageAt(now)
            if (stage != b.stage) repo.setBreak(b.copy(stage = stage)) // remembered, so it never goes back
            delay(1000 - now % 1000)
        }
    }
    val stage = b.stageAt(now)
    val tone by animateColorAsState(Breaks.color(stage), label = "break")
    val left = b.end - now
    val clock = if (left > 0) {
        val secs = (left + 999) / 1000
        "%d:%02d".format(secs / 60, secs % 60)
    } else {
        val over = -left / 1000
        "+%d:%02d".format(over / 60, over % 60)
    }
    val msg = when (stage) {
        0 -> "On break"
        1 -> "Get ready to clock back in…"
        else -> "Time to clock in."
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = tone.copy(alpha = 0.2f).compositeOver(cs.surfaceContainer.copy(alpha = 1f))),
        border = BorderStroke(2.dp, tone),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("BREAK", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text(clock, fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
            Text(msg, style = MaterialTheme.typography.titleMedium, color = if (stage >= 2) tone else cs.onSurface)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { ((now - b.start).toFloat() / (b.end - b.start).coerceAtLeast(1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = tone,
                trackColor = cs.surfaceContainerHighest,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { repo.setBreak(b.copy(end = b.end + 60_000, stage = b.stageAt(System.currentTimeMillis()))) }) {
                    Text("Extend 1 min")
                }
                TextButton(onClick = { repo.setBreak(null) }) { Text("End break") }
            }
        }
    }
}

/** The ask before a break: when did it start? (now unless changed). */
@Composable
fun BreakStartDialog(use24h: Boolean, repo: ScheduleRepository, onNotice: (String) -> Unit = {}, onDone: () -> Unit) {
    val now = remember { LocalDateTime.now() }
    ClockDialog(
        title = "Start a 30-minute break at",
        initial = now.hour * 60 + now.minute,
        use24h = use24h,
        confirmLabel = "Start break",
        onConfirm = { if (!Breaks.start(repo, it)) onNotice(Breaks.ALREADY_OVER); onDone() },
        onDismiss = onDone,
    )
}
