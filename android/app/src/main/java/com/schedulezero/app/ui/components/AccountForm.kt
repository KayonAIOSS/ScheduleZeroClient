package com.schedulezero.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import com.schedulezero.app.ui.theme.AppSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.schedulezero.app.data.Person
import kotlin.math.abs
import kotlin.math.roundToInt

/** Colour helpers shared by the account form (same maths as the web app's `features.rs`). */
object Hsv {
    /** h 0..360, s and v 0..100 -> "#RRGGBB". */
    fun hex(h: Float, s: Float, v: Float): String {
        val ss = s.coerceIn(0f, 100f) / 100f
        val vv = v.coerceIn(0f, 100f) / 100f
        val c = vv * ss
        val hp = (((h % 360f) + 360f) % 360f) / 60f
        val x = c * (1 - abs(hp % 2f - 1))
        val (r, g, b) = when (hp.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = vv - c
        fun to(u: Float) = ((u + m) * 255f).roundToInt().coerceIn(0, 255)
        return "#%02X%02X%02X".format(to(r), to(g), to(b))
    }

    /** "#RRGGBB" -> (h, s, v) with s, v 0..100. */
    fun of(hex: String): Triple<Float, Float, Float> {
        val c = Person.parseHex(hex) ?: return Triple(0f, 100f, 100f)
        val r = c.red; val g = c.green; val b = c.blue
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0) it + 360f else it }
        return Triple(h, if (max == 0f) 0f else d / max * 100f, max * 100f)
    }

    fun color(hex: String): Color = Person.parseHex(hex) ?: Color.Gray
}

/** What the account form holds while it's open. */
@Stable
class AccountFormState(name: String = "", color: String? = null, accent: String? = null) {
    var name by mutableStateOf(name)
    var hue by mutableFloatStateOf(0f)
    var sat by mutableFloatStateOf(100f)
    var accentCustom by mutableStateOf(false)
    var accHue by mutableFloatStateOf(0f)
    var accSat by mutableFloatStateOf(100f)
    var accVal by mutableFloatStateOf(100f)
    var tab by mutableIntStateOf(0)
    var password by mutableStateOf("")
    var password2 by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)

    init {
        if (color != null) {
            val (h, s, _) = Hsv.of(color); hue = h; sat = s
        } else {
            hue = HUES.random().toFloat()
        }
        if (accent != null && color != null && !accent.equals(color, ignoreCase = true)) {
            val (h, s, v) = Hsv.of(accent); accentCustom = true; accHue = h; accSat = s; accVal = v
        }
    }

    /** Always fully bright (at least one of red, green, blue at 255), as the server requires. */
    val color: String get() = Hsv.hex(hue, sat, 100f)
    val accent: String get() = if (accentCustom) Hsv.hex(accHue, accSat, accVal) else color

    companion object {
        val HUES = listOf(0, 30, 50, 70, 100, 140, 180, 200, 220, 260, 285, 320)
    }
}

/** The double circle: the main colour with the accent as a smaller circle in the middle. */
@Composable
fun ColorDot(color: Color, accent: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        if (accent != color) Box(Modifier.size(size * 0.44f).clip(CircleShape).background(accent))
    }
}

@Composable
private fun Swatch(hex: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(34.dp)
            .then(if (on) Modifier.border(3.dp, cs.primary, CircleShape).padding(5.dp) else Modifier)
            .clip(CircleShape)
            .background(Hsv.color(hex))
            .border(1.dp, cs.outlineVariant, CircleShape)
            .clickable(onClick = onClick),
    )
}

@Composable
private fun LabeledSlider(label: String, value: Float, max: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value = value, onValueChange = onChange, valueRange = 0f..max)
    }
}

/** Name, colour / accent tabs and (when creating) the password. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AccountFormFields(f: AccountFormState, withPassword: Boolean) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ColorDot(Hsv.color(f.color), Hsv.color(f.accent), 72.dp)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = f.name,
            onValueChange = { f.name = it.take(24); f.error = null },
            label = { Text("Name") },
            placeholder = { Text("What people call you") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Colour", "Accent").forEachIndexed { i, label ->
                SegmentedButton(selected = f.tab == i, onClick = { f.tab = i }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (f.tab == 0) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in listOf(100, 65, 35)) for (h in AccountFormState.HUES) {
                    Swatch(Hsv.hex(h.toFloat(), s.toFloat(), 100f), abs(f.hue - h) < 0.5f && abs(f.sat - s) < 0.5f) { f.hue = h.toFloat(); f.sat = s.toFloat() }
                }
                Swatch("#FFFFFF", f.sat < 0.5f) { f.sat = 0f }
            }
            Spacer(Modifier.height(8.dp))
            LabeledSlider("Hue", f.hue, 359f) { f.hue = it }
            LabeledSlider("Strength (all the way left = white)", f.sat, 100f) { f.sat = it }
            Text("Your colour is always fully bright: ${f.color}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Same as my colour", style = MaterialTheme.typography.titleSmall)
                    Text("Turn off to pick a different centre colour.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Switch(checked = !f.accentCustom, onCheckedChange = { f.accentCustom = !it })
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((s, v) in listOf(100 to 100, 100 to 55)) for (h in AccountFormState.HUES) {
                    val hex = Hsv.hex(h.toFloat(), s.toFloat(), v.toFloat())
                    Swatch(hex, f.accentCustom && f.accent == hex) { f.accentCustom = true; f.accHue = h.toFloat(); f.accSat = s.toFloat(); f.accVal = v.toFloat() }
                }
                for (v in listOf(100, 75, 45, 20, 0)) {
                    val hex = Hsv.hex(0f, 0f, v.toFloat())
                    Swatch(hex, f.accentCustom && f.accent == hex) { f.accentCustom = true; f.accSat = 0f; f.accVal = v.toFloat() }
                }
            }
            Spacer(Modifier.height(8.dp))
            LabeledSlider("Hue", f.accHue, 359f) { f.accentCustom = true; f.accHue = it }
            LabeledSlider("Strength", f.accSat, 100f) { f.accentCustom = true; f.accSat = it }
            LabeledSlider("Brightness (all the way left = black)", f.accVal, 100f) { f.accentCustom = true; f.accVal = it }
        }
        if (withPassword) {
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = f.password, onValueChange = { f.password = it; f.error = null }, label = { Text("Password") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = f.password2, onValueChange = { f.password2 = it; f.error = null }, label = { Text("Confirm password") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("At least 4 characters. Stored only as a secure hash.") },
            )
        }
        f.error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = cs.error, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
