package com.schedulezero.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.schedulezero.app.ui.theme.AppButton as Button
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.schedulezero.app.ui.theme.AppTonalButton as FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.schedulezero.app.ui.theme.AppOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.Carpool
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Dir
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.Person
import com.schedulezero.app.sync.SyncManager
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Opens the carpool sheet for a day. Provided by the app root. */
val LocalCarpool = compositionLocalOf<(LocalDate) -> Unit> { {} }

private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
    .build()

val CarIcon: ImageVector by lazy {
    icon(
        "car",
        "M18.92 6.01C18.72 5.42 18.16 5 17.5 5h-11c-.66 0-1.21.42-1.42 1.01L3 12v8c0 .55.45 1 1 1h1c.55 0 1-.45 1-1v-1h12v1c0 .55.45 1 1 1h1c.55 0 1-.45 1-1v-8l-2.08-5.99zM6.5 16a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3zm11 0a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3zM5 11l1.5-4.5h11L19 11H5z",
    )
}

val InboxIcon: ImageVector by lazy {
    icon(
        "inbox",
        "M19 3H4.99c-1.11 0-1.98.89-1.98 2L3 19c0 1.1.88 2 1.99 2H19c1.1 0 2-.9 2-2V5c0-1.11-.9-2-2-2zm0 12h-4c0 1.66-1.35 3-3 3s-3-1.34-3-3H4.99V5H19v10z",
    )
}

val PayIcon: ImageVector by lazy {
    icon(
        "pay",
        "M11.8 10.9c-2.27-.59-3-1.2-3-2.15 0-1.09 1.01-1.85 2.7-1.85 1.78 0 2.44.85 2.5 2.1h2.21c-.07-1.72-1.12-3.3-3.21-3.81V3h-3v2.16c-1.94.42-3.5 1.68-3.5 3.61 0 2.31 1.91 3.46 4.7 4.13 2.5.6 3 1.48 3 2.41 0 .69-.49 1.79-2.7 1.79-2.06 0-2.87-.92-2.98-2.1h-2.2c.12 2.19 1.76 3.42 3.68 3.83V21h3v-2.15c1.95-.37 3.5-1.5 3.5-3.55 0-2.84-2.43-3.81-4.7-4.4z",
    )
}

val ClockIcon: ImageVector by lazy {
    icon(
        "clock",
        "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67z",
    )
}

val CameraIcon: ImageVector by lazy {
    icon(
        "camera",
        "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM9 2 7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z",
    )
}

/**
 * Carpool button for a day: always there, highlighted when someone starts or ends near you, filled
 * when a carpool is set up.
 */
@Composable
fun CarButton(date: LocalDate, data: AppData, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val open = LocalCarpool.current
    val active = data.hasActiveCarpool(date, Dir.TO) || data.hasActiveCarpool(date, Dir.FROM)
    val matched = data.carpoolMatches(date, Dir.TO).isNotEmpty() || data.carpoolMatches(date, Dir.FROM).isNotEmpty()
    IconButton(
        onClick = { open(date) },
        modifier = modifier,
        colors = when {
            active -> IconButtonDefaults.iconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary)
            matched -> IconButtonDefaults.iconButtonColors(containerColor = cs.primary.copy(alpha = 0.16f), contentColor = cs.primary)
            else -> IconButtonDefaults.iconButtonColors(contentColor = cs.onSurfaceVariant.copy(alpha = 0.6f))
        },
    ) { Icon(CarIcon, "Carpool") }
}

private fun names(people: List<Person>): String = when (people.size) {
    0 -> ""
    1 -> people[0].displayName
    else -> people.dropLast(1).joinToString(", ") { it.displayName } + " and " + people.last().displayName
}

private data class Compose(val dir: Dir, val kind: String, val to: List<Person>, val note: String = "")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarpoolSheet(date: LocalDate, data: AppData, onDismiss: () -> Unit, onNavigate: (LocalDate) -> Unit) {
    val scope = rememberCoroutineScope()
    var compose by remember(date) { mutableStateOf<Compose?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember(date) { mutableStateOf<String?>(null) }
    val cs = MaterialTheme.colorScheme

    fun run(body: JSONObject, after: () -> Unit = {}) {
        busy = true
        error = null
        scope.launch {
            val e = SyncManager.carpoolAction(body)
            busy = false
            error = e
            if (e == null) after()
        }
    }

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
                IconButton(onClick = { onNavigate(date.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Fmt.dayName(date), style = MaterialTheme.typography.headlineMedium)
                    Text("${Fmt.monthDay(date)} · carpool", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                IconButton(onClick = { onNavigate(date.plusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day") }
            }
            error?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = cs.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Dir.entries.forEach { dir ->
                Spacer(Modifier.height(16.dp))
                DirectionCard(
                    date, dir, data, busy,
                    compose = compose?.takeIf { it.dir == dir },
                    onCompose = { kind ->
                        val matches = data.carpoolMatches(date, dir)
                        compose = Compose(dir, kind, matches.ifEmpty { data.otherPeople() })
                        error = null
                    },
                    onComposeChange = { compose = it },
                    onSend = { c ->
                        if (c.to.isEmpty()) { error = "Pick at least one person."; return@DirectionCard }
                        run(
                            JSONObject().put("action", "create").put("kind", c.kind).put("day", date.toString())
                                .put("dir", c.dir.id).put("to", JSONArray(c.to.map { it.id })).put("note", c.note.trim()),
                        ) { compose = null }
                    },
                    onAnswer = { id, yes -> run(JSONObject().put("action", "respond").put("id", id).put("answer", if (yes) "yes" else "no")) },
                    onCancel = { id -> run(JSONObject().put("action", "cancel").put("id", id)) },
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "To work and home are separate: carpooling one way doesn't mean the other. People get a notification and confirm or deny in the app.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Row { Spacer(Modifier.weight(1f)); TextButton(onClick = onDismiss) { Text("Done") } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectionCard(
    date: LocalDate,
    dir: Dir,
    data: AppData,
    busy: Boolean,
    compose: Compose?,
    onCompose: (String) -> Unit,
    onComposeChange: (Compose?) -> Unit,
    onSend: (Compose) -> Unit,
    onAnswer: (String, Boolean) -> Unit,
    onCancel: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val me = data.me ?: return
    val use24 = data.settings.use24h
    val matches = data.carpoolMatches(date, dir)
    fun pick(plan: DayPlan?): Int? = (plan as? DayPlan.Work)?.let { if (dir == Dir.TO) it.start else it.end }
    val verb = if (dir == Dir.TO) "start" else "finish"
    val mine = pick(data.plans[date])

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (matches.isNotEmpty()) cs.primary.copy(alpha = 0.08f) else cs.surfaceContainerLow),
        border = BorderStroke(1.dp, if (matches.isNotEmpty()) cs.primary else cs.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CarIcon, null, tint = cs.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(dir.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (matches.isNotEmpty()) {
                    Text(
                        "Good match",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onPrimary,
                        modifier = Modifier.background(cs.primary, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                mine?.let { "You $verb at ${Fmt.workMinutes(it, use24)}" } ?: "You're not working this day",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            data.otherPeople().forEach { p ->
                val theirs = pick(data.planFor(p, date))
                val close = p in matches
                val text = when {
                    theirs == null -> "not working"
                    mine == null -> "${verb}s ${Fmt.workMinutes(theirs, use24)}"
                    else -> {
                        val diff = kotlin.math.abs(theirs - mine)
                        "${verb}s ${Fmt.workMinutes(theirs, use24)} · " + if (diff == 0) "same time" else "${Fmt.duration(diff.toLong())} apart"
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (close) cs.primary.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PersonDot(p, 10.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(p.displayName, modifier = Modifier.weight(1f), fontWeight = if (close) FontWeight.SemiBold else FontWeight.Normal)
                    Text(text, style = MaterialTheme.typography.bodySmall, color = if (close) cs.onSurface else cs.onSurfaceVariant)
                }
            }

            data.carpoolsFor(date, dir).forEach { c -> CarpoolCard(c, me, busy, onAnswer, onCancel) }

            if (compose != null) {
                Spacer(Modifier.height(10.dp))
                Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            if (compose.kind == "request") "Ask for a ride ${dir.words}" else "Offer a ride ${dir.words}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text("Send to:", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            data.otherPeople().forEach { p ->
                                FilterChip(
                                    selected = p in compose.to,
                                    onClick = { onComposeChange(compose.copy(to = if (p in compose.to) compose.to - p else data.otherPeople().filter { it in compose.to || it == p })) },
                                    label = { Text(p.displayName) },
                                    leadingIcon = { PersonDot(p, 10.dp) },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = compose.note,
                            onValueChange = { onComposeChange(compose.copy(note = it.take(140))) },
                            label = { Text("Note (optional)") },
                            placeholder = { Text("e.g. I can leave 10 min early") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { onComposeChange(null) }) { Text("Cancel") }
                            Button(onClick = { onSend(compose) }, enabled = !busy && compose.to.isNotEmpty()) { Text(if (busy) "Sending…" else "Send") }
                        }
                    }
                }
            } else {
                // Limits (the server enforces them too): one ask-or-offer per day and direction,
                // and at most 3 open at once.
                val already = data.myCarpoolOn(date, dir) != null
                val open = data.myOpenCarpools(LocalDate.now()).size
                val full = open >= 3
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onCompose("request") }, enabled = !busy && !already && !full) { Text("Ask for a ride") }
                    FilledTonalButton(onClick = { onCompose("offer") }, enabled = !busy && !already && !full) { Text("Offer a ride") }
                }
                if (already || full) {
                    Text(
                        if (already) "You already asked or offered ${dir.words} this day. Cancel it to send a different one."
                        else "You have 3 open carpools, the most at once. Cancel one or wait for it to pass.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarpoolCard(c: Carpool, me: Person, busy: Boolean, onAnswer: (String, Boolean) -> Unit, onCancel: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val mine = c.from == me
    val headline = when {
        mine && c.isRequest -> "You asked ${names(c.to)} for a ride"
        mine -> "You offered ${names(c.to)} a ride"
        c.isRequest -> "${c.from.displayName} asked for a ride"
        else -> "${c.from.displayName} offered you a ride"
    }
    Spacer(Modifier.height(10.dp))
    Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh.copy(alpha = if (c.cancelled > 0) 0.5f else 1f))) {
        Column(Modifier.padding(14.dp)) {
            Text(headline, style = MaterialTheme.typography.titleMedium)
            if (c.note.isNotBlank()) Text("“${c.note}”", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                c.to.forEach { p ->
                    val (text, bg, fg) = when (c.answers[p]) {
                        "yes" -> Triple("confirmed", cs.primaryContainer, cs.onPrimaryContainer)
                        "no" -> Triple("denied", cs.surfaceContainerHighest, cs.error)
                        else -> Triple("waiting", cs.surfaceContainerHighest, cs.onSurfaceVariant)
                    }
                    Row(
                        Modifier.background(bg, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PersonDot(p, 8.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("${if (p == me) "You" else p.displayName} · $text", style = MaterialTheme.typography.bodySmall, color = fg)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                when {
                    c.cancelled > 0 -> Text("Cancelled", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    mine -> TextButton(onClick = { onCancel(c.id) }, enabled = !busy) { Text("Cancel carpool") }
                    me in c.to -> when (c.answers[me]) {
                        null -> {
                            OutlinedButton(onClick = { onAnswer(c.id, false) }, enabled = !busy) { Text("Deny") }
                            Button(onClick = { onAnswer(c.id, true) }, enabled = !busy) { Text("Confirm") }
                        }
                        "yes" -> TextButton(onClick = { onAnswer(c.id, false) }, enabled = !busy) { Text("Change to deny") }
                        else -> TextButton(onClick = { onAnswer(c.id, true) }, enabled = !busy) { Text("Change to confirm") }
                    }
                }
            }
        }
    }
}
