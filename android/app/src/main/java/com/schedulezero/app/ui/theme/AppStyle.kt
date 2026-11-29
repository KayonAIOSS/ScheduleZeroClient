package com.schedulezero.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/*
 * The look of the chosen style (Settings > Theme > Style) on the app's building blocks. Screens use
 * these through import aliases (`import ...theme.AppCard as Card`), so every card, button and
 * switch follows the style without each screen knowing about styles:
 *
 * - Material You: as Compose draws it.
 * - iOS: flat grouped cards (no outlines), rounded-rectangle buttons, green switches.
 * - Liquid Glass: see-through panels with a bright rim, over the glow from [appBackground].
 * - Windows: small corners, thin lines.
 * - Expressive: Material 3 Expressive: big soft shapes, tinted panels, bold type.
 * - Classic: Material 2 (older Android): small corners, raised cards with shadows.
 * - Outlined: no fills, just lines.
 *
 * Same idea as the web app's `html[data-style=...]` rules in style.css.
 */

private val Green = Color(0xFF34C759)
private val Blue = Color(0xFF0A84FF)

@Composable
private fun cardShape(given: Shape): Shape = when (LocalAppStyle.current) {
    "material" -> given
    "ios" -> RoundedCornerShape(14.dp)
    "glass" -> RoundedCornerShape(26.dp)
    "fluent" -> RoundedCornerShape(8.dp)
    "expressive" -> RoundedCornerShape(30.dp)
    "classic" -> RoundedCornerShape(4.dp)
    "outline" -> RoundedCornerShape(16.dp)
    else -> given
}

/** A card in the chosen style. Same parameters as Material's Card. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val style = LocalAppStyle.current
    val dark = LocalAppDark.current
    val given = colors.containerColor
    // Plain panels (any surface container) take the style's look; tinted, coloured cards (a break
    // timer, a matching carpool) keep their colour so they still stand out.
    val plain = given == cs.surfaceContainer || given == cs.surfaceContainerHigh || given == cs.surfaceContainerHighest ||
        given == cs.surfaceContainerLow || given == cs.surfaceVariant
    val quietBorder = border != null && (border.brush as? androidx.compose.ui.graphics.SolidColor)?.value == cs.outlineVariant
    val (container, line) = when (style) {
        "ios" -> (if (plain) cs.surfaceContainer else given) to (if (quietBorder) null else border)
        "glass" -> (if (given.alpha > 0.6f) given.copy(alpha = 0.5f) else given) to
            (border ?: BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.28f else 0.7f), Color.White.copy(alpha = 0.06f)))))
        "expressive" -> (if (plain) cs.surfaceContainerHigh else given) to (if (quietBorder) null else border)
        "classic" -> (if (plain) (if (dark) cs.surfaceContainerHigh else cs.surfaceContainerLowest) else given) to (if (quietBorder) null else border)
        "outline" -> (if (plain) Color.Transparent else given) to (if (quietBorder || border == null) BorderStroke(1.5.dp, cs.outline) else border)
        "fluent" -> given to (border ?: BorderStroke(1.dp, cs.outlineVariant))
        else -> given to border
    }
    val c = CardDefaults.cardColors(containerColor = container, contentColor = colors.contentColor)
    val elevation = if (style == "classic") CardDefaults.cardElevation(defaultElevation = 3.dp, pressedElevation = 8.dp) else CardDefaults.cardElevation()
    val s = cardShape(shape)
    if (onClick != null) {
        androidx.compose.material3.Card(onClick = onClick, modifier = modifier, enabled = enabled, shape = s, colors = c, elevation = elevation, border = line, content = content)
    } else {
        androidx.compose.material3.Card(modifier = modifier, shape = s, colors = c, elevation = elevation, border = line, content = content)
    }
}

@Composable
private fun buttonShape(): Shape = when (LocalAppStyle.current) {
    "ios" -> RoundedCornerShape(12.dp)
    "fluent" -> RoundedCornerShape(4.dp)
    "classic" -> RoundedCornerShape(4.dp)
    "outline" -> RoundedCornerShape(10.dp)
    else -> ButtonDefaults.shape
}

@Composable
private fun buttonPadding(): PaddingValues =
    if (LocalAppStyle.current == "expressive") PaddingValues(horizontal = 26.dp, vertical = 12.dp) else ButtonDefaults.ContentPadding

/** Filled button in the chosen style. */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val style = LocalAppStyle.current
    val cs = MaterialTheme.colorScheme
    if (style == "outline" && colors == null) {
        androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape = buttonShape(),
            border = BorderStroke(1.5.dp, if (enabled) cs.primary else cs.outlineVariant), contentPadding = buttonPadding(), content = content)
        return
    }
    androidx.compose.material3.Button(
        onClick, modifier, enabled, shape = buttonShape(), colors = colors ?: ButtonDefaults.buttonColors(),
        elevation = if (style == "classic") ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 6.dp) else ButtonDefaults.buttonElevation(),
        contentPadding = buttonPadding(), content = content,
    )
}

/** Tonal button in the chosen style. */
@Composable
fun AppTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    when (LocalAppStyle.current) {
        "outline" -> androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape = buttonShape(),
            border = BorderStroke(1.dp, cs.outline), contentPadding = buttonPadding(), content = content)
        "glass" -> androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = cs.secondaryContainer.copy(alpha = 0.55f)),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)), content = content)
        else -> androidx.compose.material3.FilledTonalButton(onClick, modifier, enabled, shape = buttonShape(), contentPadding = buttonPadding(), content = content)
    }
}

/** Outlined button in the chosen style. */
@Composable
fun AppOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, shape = buttonShape(), contentPadding = buttonPadding(), content = content)
}

/** An on/off switch. iOS and Liquid Glass get the iPhone's green switch; the rest stay Material. */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val style = LocalAppStyle.current
    val cs = MaterialTheme.colorScheme
    val colors = when (style) {
        "ios", "glass" -> SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = Green, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White, uncheckedTrackColor = cs.surfaceContainerHighest, uncheckedBorderColor = Color.Transparent,
        )
        "fluent", "classic" -> SwitchDefaults.colors(checkedBorderColor = cs.primary, uncheckedBorderColor = cs.outline)
        else -> SwitchDefaults.colors()
    }
    androidx.compose.material3.Switch(checked, onCheckedChange, modifier, enabled = enabled, colors = colors)
}

/**
 * A switch between two choices (not off/on), coloured like Messages: green one way, blue the other.
 * Used for the clock's Dial / Wheels choice.
 */
@Composable
fun DuoSwitch(right: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.Switch(
        checked = right, onCheckedChange = onChange, modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White, checkedTrackColor = Blue, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White, uncheckedTrackColor = Green, uncheckedBorderColor = Color.Transparent,
        ),
        thumbContent = {},
    )
}
