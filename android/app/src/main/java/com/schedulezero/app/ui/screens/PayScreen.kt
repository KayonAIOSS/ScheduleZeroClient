package com.schedulezero.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.schedulezero.app.ui.theme.AppCard as Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.Prefs
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.weekStart
import com.schedulezero.app.sync.SyncManager
import java.time.LocalDateTime
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.schedulezero.app.ui.theme.AppButton as Button
import com.schedulezero.app.ui.theme.AppTonalButton as FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.launch

/** "18,50" and "18.50" both mean 18.5. Empty or nonsense = no rate. */
fun parseRate(text: String): Double? =
    text.trim().replace(',', '.').filter { it.isDigit() || it == '.' }.toDoubleOrNull()?.takeIf { it > 0 && it < 10_000 }

/** Hours worked lately and what that pays, from the schedule and the hourly rate. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayScreen(data: AppData, now: LocalDateTime, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val rate = data.prefs.hourlyRate
    val thisWeek = now.toLocalDate().weekStart()
    fun money(minutes: Long) = rate?.let { Fmt.money(it * minutes / 60.0) } ?: "—"
    fun net(minutes: Long) = rate?.let { "${Fmt.money(data.prefs.afterTax(it * minutes / 60.0))} ${data.prefs.taxLabel}" } ?: ""
    val workedSoFar = data.minutesWorked(thisWeek.atStartOfDay(), now)
    val scheduled = data.weekMinutes(thisWeek).toLong()
    val recent = (1L..8L).map { thisWeek.minusWeeks(it) }.filter { data.hasAnyEntry(it) }
    val last4 = (1L..4L).map { thisWeek.minusWeeks(it) }
    val last4Minutes = last4.sumOf { data.weekMinutes(it).toLong() }
    val nextWeek = thisWeek.plusWeeks(1)

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = { Text("Pay") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { WeekCard(data, thisWeek) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("THIS WEEK · ${Fmt.weekRange(thisWeek)}", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Big("Worked so far", Fmt.hours(workedSoFar.toInt()), money(workedSoFar), Modifier.weight(1f), net(workedSoFar))
                            Big("Scheduled", Fmt.hours(scheduled.toInt()), money(scheduled), Modifier.weight(1f), net(scheduled))
                        }
                        if (rate == null) {
                            Text("Add your hourly pay below to see pay estimates.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                        }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("LAST 4 WEEKS", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Big("Total", Fmt.hours(last4Minutes.toInt()), money(last4Minutes), Modifier.weight(1f))
                            Big("Per week", Fmt.hours((last4Minutes / 4).toInt()), money(last4Minutes / 4), Modifier.weight(1f))
                        }
                    }
                }
            }
            if (data.hasAnyEntry(nextWeek)) {
                item {
                    val m = data.weekMinutes(nextWeek).toLong()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Next week (${Fmt.weekRange(nextWeek)})", modifier = Modifier.weight(1f))
                        Text("${Fmt.hours(m.toInt())} · ${money(m)}", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (recent.isNotEmpty()) {
                item { SectionTitle("Recent weeks") }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                        Column {
                            recent.forEachIndexed { i, w ->
                                if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                                val m = data.weekMinutes(w).toLong()
                                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(Fmt.weekRange(w))
                                        Text("${data.weekShiftCount(w)} shifts", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(Fmt.hours(m.toInt()), fontWeight = FontWeight.SemiBold)
                                        if (rate != null) Text(money(m), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { SectionTitle("Hourly pay") }
            item {
                var text by rememberSaveable { mutableStateOf(rate?.let { "%.2f".format(it) } ?: "") }
                OutlinedTextField(
                    value = text,
                    onValueChange = { t ->
                        text = t.filter { it.isDigit() || it == '.' || it == ',' }.take(9)
                        val v = parseRate(text)
                        if (v != data.prefs.hourlyRate) SyncManager.updatePrefs { it.copy(hourlyRate = v) }
                    },
                    label = { Text("Hourly pay (optional)") },
                    prefix = { Text("$") },
                    supportingText = { Text("Saved to your account. 18,50 and 18.50 both work.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                var text by rememberSaveable { mutableStateOf(data.prefs.taxRate?.let { if (it % 1.0 == 0.0) it.toInt().toString() else "%.1f".format(it) } ?: "") }
                OutlinedTextField(
                    value = text,
                    onValueChange = { t ->
                        text = t.filter { it.isDigit() || it == '.' || it == ',' }.take(5)
                        val v = text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..70.0 }?.let { Math.round(it * 10) / 10.0 }
                        if (v != data.prefs.taxRate) SyncManager.updatePrefs { it.copy(taxRate = v) }
                    },
                    label = { Text("Tax, roughly (optional)") },
                    suffix = { Text("%") },
                    placeholder = { Text("${Prefs.DEFAULT_TAX.toInt()}") },
                    supportingText = { Text("For the after-tax estimate. Your pay stub shows the real share (taxes ÷ gross). Empty means about ${Prefs.DEFAULT_TAX.toInt()}%.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { SectionTitle("Debts") }
            item { Debts(data) }
        }
    }
}

/** One week at a time: hours, gross pay and a simple after-tax estimate (a flat percentage). */
@Composable
private fun WeekCard(data: AppData, thisWeek: java.time.LocalDate) {
    val cs = MaterialTheme.colorScheme
    var off by rememberSaveable { mutableStateOf(0) }
    val w = thisWeek.plusWeeks(off.toLong())
    val minutes = data.weekMinutes(w).toLong()
    val gross = data.prefs.hourlyRate?.let { Fmt.money(it * minutes / 60.0) } ?: "Add your rate"
    val rel = when (off) {
        0 -> "This week"
        1 -> "Next week"
        -1 -> "Last week"
        else -> if (off > 1) "In $off weeks" else "${-off} weeks ago"
    }
    Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { off-- }, enabled = off > -8) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous week") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(rel, style = MaterialTheme.typography.titleLarge)
                    Text(Fmt.weekRange(w), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                IconButton(onClick = { off++ }, enabled = off < 8) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next week") }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Fmt.hours(minutes.toInt()), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("hours", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(gross, fontSize = if (data.prefs.hourlyRate != null) 22.sp else 18.sp, fontWeight = FontWeight.Bold)
                    Text("gross pay", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(data.prefs.hourlyRate?.let { Fmt.money(data.prefs.afterTax(it * minutes / 60.0)) } ?: "—", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(data.prefs.taxLabel, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            if (off != 0) TextButton(onClick = { off = 0 }, modifier = Modifier.fillMaxWidth()) { Text("Back to this week") }
        }
    }
}

/** Who owes whom. People with accounts see the same debt and either can mark it paid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Debts(data: AppData) {
    val cs = MaterialTheme.colorScheme
    val me = data.me?.id ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    fun send(o: org.json.JSONObject, after: () -> Unit = {}) {
        scope.launch {
            error = SyncManager.saveDebt(o)
            if (error == null) after()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Totals per person, unpaid only (positive = they owe me).
        val totals = data.debts.filter { it.paid == 0L }.groupBy { it.otherName(me) }
            .mapValues { (_, l) -> l.sumOf { if (it.iOwe(me)) -it.amount else it.amount } }.filterValues { kotlin.math.abs(it) >= 0.005 }
        if (totals.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    totals.forEach { (n, t) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(n, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(
                                if (t > 0) "owes you ${Fmt.money(t)}" else "you owe ${Fmt.money(-t)}",
                                fontWeight = FontWeight.SemiBold, color = if (t > 0) cs.primary else cs.error,
                            )
                        }
                    }
                }
            }
        }
        if (data.debts.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column {
                    data.debts.forEachIndexed { i, d ->
                        if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                        val paid = d.paid != 0L
                        val who = d.otherName(me)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).alpha(if (paid) 0.55f else 1f)) {
                                Text(
                                    (if (d.iOwe(me)) "You owe $who" else "$who owes you") + " · " + Fmt.money(d.amount),
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (paid) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                                )
                                Text(
                                    (if (paid) "Paid" else "Not paid yet") + if (d.note.isNotEmpty()) " · ${d.note}" else "",
                                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                )
                            }
                            if (paid) TextButton(onClick = { send(org.json.JSONObject().put("id", d.id).put("paid", 0)) }) { Text("Not paid") }
                            else FilledTonalButton(onClick = { send(org.json.JSONObject().put("id", d.id).put("paid", System.currentTimeMillis())) }) { Text("Paid") }
                            if (d.by == me) TextButton(onClick = { send(org.json.JSONObject().put("id", d.id).put("deleted", System.currentTimeMillis())) }) { Text("Delete") }
                        }
                    }
                }
            }
        }
        var adding by rememberSaveable { mutableStateOf(false) }
        if (!adding) {
            if (data.debts.isEmpty()) {
                Text("Keep track of money between you and others: gas money, lunch, a loan.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            FilledTonalButton(onClick = { adding = true }) { Text("Add a debt") }
        } else {
            val others = data.otherPeople()
            var with by rememberSaveable { mutableStateOf(others.firstOrNull()?.id ?: "") }
            var name by rememberSaveable { mutableStateOf("") }
            var dir by rememberSaveable { mutableStateOf("owed") }
            var amount by rememberSaveable { mutableStateOf("") }
            var note by rememberSaveable { mutableStateOf("") }
            Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("New debt", style = MaterialTheme.typography.titleMedium)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { p ->
                            FilterChip(selected = with == p.id, onClick = { with = p.id }, label = { Text(p.displayName) },
                                leadingIcon = { com.schedulezero.app.ui.components.PersonDot(p, 10.dp) })
                        }
                        FilterChip(selected = with.isEmpty(), onClick = { with = "" }, label = { Text("Someone else") })
                    }
                    if (with.isEmpty()) {
                        OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, label = { Text("Name (only you see this one)") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("owed" to "They owe me", "owe" to "I owe them").forEachIndexed { i, (v, l) ->
                            SegmentedButton(selected = dir == v, onClick = { dir = v }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                        }
                    }
                    OutlinedTextField(value = amount, onValueChange = { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(9) },
                        label = { Text("Amount") }, prefix = { Text("$") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = note, onValueChange = { note = it.take(140) }, label = { Text("Note (optional)") },
                        placeholder = { Text("e.g. gas Friday") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { adding = false; error = null }) { Text("Cancel") }
                        Button(onClick = {
                            val a = parseRate(amount)
                            when {
                                a == null -> error = "Enter an amount, like 12.50."
                                with.isEmpty() && name.isBlank() -> error = "Who is it with?"
                                else -> send(
                                    org.json.JSONObject().put("with", with).put("name", name.trim()).put("dir", dir).put("amount", a).put("note", note.trim()),
                                ) { adding = false; amount = ""; note = ""; name = "" }
                            }
                        }) { Text("Add") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Big(label: String, value: String, pay: String, modifier: Modifier, net: String = "") {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
        Text(pay, style = MaterialTheme.typography.bodyMedium, color = cs.primary)
        if (net.isNotEmpty()) Text(net, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}
