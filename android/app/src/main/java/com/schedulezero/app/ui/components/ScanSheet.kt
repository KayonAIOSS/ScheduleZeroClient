package com.schedulezero.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import android.media.ExifInterface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AssistChip
import com.schedulezero.app.ui.theme.AppButton as Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.schedulezero.app.ui.theme.AppOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.AppData
import com.schedulezero.app.data.DayPlan
import com.schedulezero.app.data.Fmt
import com.schedulezero.app.data.ScheduleRepository
import com.schedulezero.app.data.WorkTime
import com.schedulezero.app.sync.SyncManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

/** One day read from the photo, as the person checks it. mode: 0 work, 1 off, 2 not set. */
private data class ScanDay(val date: LocalDate, val text: String, val mode: Int, val start: Int, val end: Int, val keep: Boolean)

/**
 * Experimental: read a photo of the paper schedule. Type your name as printed, take or pick a
 * photo, then check each day before it's saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanSheet(week: LocalDate, data: AppData, repo: ScheduleRepository, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val use24 = data.settings.use24h
    var name by remember { mutableStateOf(data.prefs.scheduleName) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val days = remember { mutableStateListOf<ScanDay>() }
    var picking by remember { mutableStateOf<Pair<Int, Boolean>?>(null) } // (row, isStart)

    fun send(uri: Uri?) {
        if (uri == null) return
        if (name.isBlank()) { error = "Enter your name as it's printed on the schedule."; return }
        busy = true; error = null
        if (name.trim() != data.prefs.scheduleName) SyncManager.updatePrefs { it.copy(scheduleName = name.trim()) }
        scope.launch {
            val image = withContext(Dispatchers.IO) { runCatching { jpegBase64(context, uri) }.getOrNull() }
            if (image == null) { busy = false; error = "That photo couldn't be opened."; return@launch }
            val r = SyncManager.readSchedulePhoto(image, name.trim(), week)
            busy = false
            val err = r.optString("error")
            if (err.isNotEmpty()) { error = err; return@launch }
            val o = r.optJSONObject("days")
            if (o == null || o.length() == 0) { error = "Nothing found for that name."; return@launch }
            days.clear()
            o.keys().asSequence().sorted().forEach { k ->
                val d = runCatching { LocalDate.parse(k) }.getOrNull() ?: return@forEach
                val x = o.getJSONObject(k)
                val (mode, s, e) = when (x.optString("type")) {
                    "work" -> Triple(0, x.optInt("start", WorkTime.DEFAULT_START), x.optInt("end", WorkTime.DEFAULT_START + WorkTime.DEFAULT_LENGTH))
                    "off" -> Triple(1, WorkTime.DEFAULT_START, WorkTime.DEFAULT_START + WorkTime.DEFAULT_LENGTH)
                    else -> Triple(2, WorkTime.DEFAULT_START, WorkTime.DEFAULT_START + WorkTime.DEFAULT_LENGTH)
                }
                days += ScanDay(d, x.optString("text"), mode, s, e, keep = mode != 2)
            }
        }
    }

    val photoFile = remember { File(context.cacheDir, "scan/schedule.jpg").apply { parentFile?.mkdirs() } }
    val photoUri = remember { FileProvider.getUriForFile(context, context.packageName + ".files", photoFile) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) send(photoUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { send(it) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = cs.surfaceContainer) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Scan schedule · week of ${Fmt.monthDay(week)}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(
                    "BETA", style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer,
                    modifier = Modifier.background(cs.primaryContainer, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (days.isEmpty()) {
                Text(
                    "Take a photo of the paper schedule (straight on, sharp, the whole week visible). It finds your row and the dates, then you check everything before it's saved.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(40); error = null },
                    label = { Text("Your name as printed on the schedule") }, placeholder = { Text("e.g. Smith, K") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                error?.let { Text(it, color = cs.error, modifier = Modifier.padding(top = 8.dp)) }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Text("Reading…")
                    } else {
                        OutlinedButton(onClick = { gallery.launch("image/*") }) { Text("Pick photo") }
                        Button(onClick = { camera.launch(photoUri) }) {
                            Icon(CameraIcon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Take photo")
                        }
                    }
                }
            } else {
                Text("Check each day. Unticked days are left as they are.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                days.forEachIndexed { i, d ->
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .background(cs.surfaceContainerHigh.copy(alpha = if (d.keep) 1f else 0.5f), RoundedCornerShape(14.dp)).padding(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = d.keep, onCheckedChange = { days[i] = d.copy(keep = it) })
                            Column(Modifier.weight(1f)) {
                                Text("${Fmt.dayName(d.date)}, ${Fmt.monthDay(d.date)}", style = MaterialTheme.typography.titleSmall)
                                Text("Read: “${d.text.ifEmpty { "nothing" }}”", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            listOf("Work", "Off", "Not set").forEachIndexed { m, label ->
                                SegmentedButton(selected = d.mode == m, onClick = { days[i] = d.copy(mode = m, keep = true) }, shape = SegmentedButtonDefaults.itemShape(m, 3)) { Text(label) }
                            }
                        }
                        if (d.mode == 0) {
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                AssistChip(onClick = { picking = i to true }, label = { Text(Fmt.workMinutes(d.start, use24)) })
                                Text("–")
                                AssistChip(onClick = { picking = i to false }, label = { Text(Fmt.workMinutes(d.end, use24)) })
                            }
                        }
                    }
                }
                error?.let { Text(it, color = cs.error, modifier = Modifier.padding(top = 8.dp)) }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { days.clear() }) { Text("Try another photo") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = {
                        days.filter { it.keep }.forEach { d ->
                            repo.setPlan(d.date, when (d.mode) { 0 -> DayPlan.Work(d.start, d.end); 1 -> DayPlan.Off; else -> null })
                        }
                        onDismiss()
                    }) { Text("Save week") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    picking?.let { (i, isStart) ->
        val d = days.getOrNull(i) ?: return@let
        ClockDialog(
            title = if (isStart) "Start time" else "End time",
            initial = WorkClock.toClock(if (isStart) d.start else d.end),
            use24h = use24,
            allowed = { WorkClock.ok(it) && if (isStart) WorkClock.toWork(it) < WorkTime.MAX else WorkClock.toWork(it) > d.start },
            rangeHint = if (isStart) "Shifts start between 5 AM and 2 AM." else "The end has to be after the start, by 2 AM at the latest.",
            onConfirm = { c ->
                val w = WorkClock.toWork(c)
                days[i] = if (isStart) d.copy(start = w, end = maxOf(d.end, w + 15).coerceAtMost(WorkTime.MAX)) else d.copy(end = w)
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

/** The photo, upright, at most 2000 px on its long side, as base64 JPEG. */
private fun jpegBase64(context: Context, uri: Uri): String {
    val r = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2000) sample *= 2
    var bmp = r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        ?: error("unreadable")
    val rotation = runCatching {
        r.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    }.getOrDefault(0)
    val scale = minOf(1f, 2000f / maxOf(bmp.width, bmp.height))
    if (rotation != 0 || scale < 1f) {
        val m = Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }
    // White behind transparent pictures (screenshots), like the web app.
    val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
    Canvas(flat).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
    val out = ByteArrayOutputStream()
    flat.compress(Bitmap.CompressFormat.JPEG, 90, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}
