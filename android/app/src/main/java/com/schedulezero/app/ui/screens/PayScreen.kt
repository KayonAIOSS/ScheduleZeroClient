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
import androidx.compose.material3.Card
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
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.weekStart
import com.schedulezero.app.sync.SyncManager
import java.time.LocalDateTime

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
            item {
                Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("THIS WEEK · ${Fmt.weekRange(thisWeek)}", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Big("Worked so far", Fmt.hours(workedSoFar.toInt()), money(workedSoFar), Modifier.weight(1f))
                            Big("Scheduled", Fmt.hours(scheduled.toInt()), money(scheduled), Modifier.weight(1f))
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
                    supportingText = { Text("Saved to your account. 18,50 and 18.50 both work. Estimates are before tax.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Big(label: String, value: String, pay: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
        Text(pay, style = MaterialTheme.typography.bodyMedium, color = cs.primary)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
}
