package com.schedulezero.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

// Dark: pitch black + purple highlights + white text.
private val DarkColors = darkColorScheme(
    primary = Color(0xFFB388FF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF2A1748),
    onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFFD0BCFF),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF231B30),
    onSecondaryContainer = Color(0xFFEADDFF),
    tertiary = Color(0xFFFF8AB3),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF15121B),
    onSurfaceVariant = Color(0xFFB9B3C6),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF09080C),
    surfaceContainer = Color(0xFF0E0C13),
    surfaceContainerHigh = Color(0xFF15121B),
    surfaceContainerHighest = Color(0xFF1C1824),
    outline = Color(0xFF4A4257),
    outlineVariant = Color(0xFF2A2433),
    error = Color(0xFFFF6E7F),
)

// Light: purple swapped for cyan / light blue.
private val LightColors = lightColorScheme(
    primary = Color(0xFF0091BE),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCF2FF),
    onPrimaryContainer = Color(0xFF00313F),
    secondary = Color(0xFF00A6C8),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDF6FC),
    onSecondaryContainer = Color(0xFF00313F),
    tertiary = Color(0xFFD2486F),
    background = Color(0xFFF6FBFD),
    onBackground = Color(0xFF0E1A1F),
    surface = Color(0xFFF6FBFD),
    onSurface = Color(0xFF0E1A1F),
    surfaceVariant = Color(0xFFE3EEF2),
    onSurfaceVariant = Color(0xFF4B5E66),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F7FA),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE9F3F7),
    surfaceContainerHighest = Color(0xFFDDEBF0),
    outline = Color(0xFF8AA0A8),
    outlineVariant = Color(0xFFCFDDE2),
    error = Color(0xFFC62839),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp),
    )
}

/** The look chosen in Settings (Material You, iOS, Liquid Glass, Windows). */
val LocalAppStyle = androidx.compose.runtime.staticCompositionLocalOf { "material" }

/** The real background colour (for Liquid Glass the colour scheme's background is see-through). */
val LocalAppBg = androidx.compose.runtime.staticCompositionLocalOf { Color.Black }

/** Whether the theme is a dark one. */
val LocalAppDark = androidx.compose.runtime.staticCompositionLocalOf { true }

private fun typographyFor(style: String): Typography = when (style) {
    // Expressive: heavier, tighter headings.
    "expressive" -> AppTypography.let { t ->
        t.copy(
            displayMedium = t.displayMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.5).sp),
            headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.Bold),
            titleLarge = t.titleLarge.copy(fontWeight = FontWeight.Bold),
            titleMedium = t.titleMedium.copy(fontWeight = FontWeight.Bold),
            labelLarge = t.labelLarge.copy(fontWeight = FontWeight.Bold),
        )
    }
    // Classic: Material 2's wide-spaced button and caption text.
    "classic" -> AppTypography.let { t ->
        t.copy(labelLarge = t.labelLarge.copy(letterSpacing = 1.25.sp, fontWeight = FontWeight.SemiBold), displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Normal))
    }
    // iOS: plainer weights, slightly tighter letters.
    "ios" -> AppTypography.let { t ->
        t.copy(
            displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
            titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
            labelSmall = t.labelSmall.copy(letterSpacing = 0.2.sp),
        )
    }
    "fluent" -> AppTypography.let { t -> t.copy(labelSmall = t.labelSmall.copy(letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)) }
    else -> AppTypography
}

private fun AppTheme.colorScheme(): androidx.compose.material3.ColorScheme {
    // Liquid Glass: see-through panels over a glow (drawn by [AppBackground]).
    val glass = style.id == "glass"
    // Expressive tints its panels with the accent.
    val tinted = style.id == "expressive"
    fun panel(c: Color) = when {
        glass -> c.copy(alpha = 0.55f)
        tinted -> androidx.compose.ui.graphics.lerp(c, primary, if (dark) 0.10f else 0.07f)
        else -> c
    }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = onPrimary, primaryContainer = primaryC, onPrimaryContainer = onPrimaryC,
        secondary = secondary, onSecondary = onPrimary, secondaryContainer = secondaryC, onSecondaryContainer = onSecondaryC,
        tertiary = secondary, background = if (glass) Color.Transparent else bg, onBackground = onBg,
        surface = if (glass) Color.Transparent else bg, onSurface = onBg,
        surfaceVariant = panel(scHigh), onSurfaceVariant = onSurfaceV, surfaceContainerLowest = if (dark) bg else sc,
        surfaceContainerLow = panel(scLow), surfaceContainer = panel(sc), surfaceContainerHigh = panel(scHigh),
        surfaceContainerHighest = panel(scHighest), outline = outline, outlineVariant = outlineV, error = error,
    )
}

private fun shapesFor(style: String): Shapes = when (style) {
    "ios" -> Shapes(RoundedCornerShape(8.dp), RoundedCornerShape(10.dp), RoundedCornerShape(12.dp), RoundedCornerShape(16.dp), RoundedCornerShape(22.dp))
    "fluent" -> Shapes(RoundedCornerShape(2.dp), RoundedCornerShape(4.dp), RoundedCornerShape(6.dp), RoundedCornerShape(8.dp), RoundedCornerShape(10.dp))
    "glass" -> Shapes(RoundedCornerShape(10.dp), RoundedCornerShape(16.dp), RoundedCornerShape(22.dp), RoundedCornerShape(28.dp), RoundedCornerShape(34.dp))
    "expressive" -> Shapes(RoundedCornerShape(12.dp), RoundedCornerShape(18.dp), RoundedCornerShape(24.dp), RoundedCornerShape(32.dp), RoundedCornerShape(40.dp))
    "classic" -> Shapes(RoundedCornerShape(2.dp), RoundedCornerShape(4.dp), RoundedCornerShape(4.dp), RoundedCornerShape(6.dp), RoundedCornerShape(8.dp))
    "outline" -> Shapes(RoundedCornerShape(6.dp), RoundedCornerShape(10.dp), RoundedCornerShape(14.dp), RoundedCornerShape(18.dp), RoundedCornerShape(24.dp))
    else -> Shapes()
}

@Composable
fun ScheduleZeroTheme(theme: AppTheme, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalAppStyle provides theme.style.id, LocalAppBg provides theme.bg, LocalAppDark provides theme.dark) {
        MaterialTheme(colorScheme = theme.colorScheme(), typography = typographyFor(theme.style.id), shapes = shapesFor(theme.style.id), content = content)
    }
}

/** The screen background: plain, or for Liquid Glass a soft glow of the accent behind the panels. */
@Composable
fun Modifier.appBackground(): Modifier {
    val cs = MaterialTheme.colorScheme
    val bg = LocalAppBg.current
    return if (LocalAppStyle.current == "glass") {
        this.background(bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.35f), Color.Transparent), center = Offset(size.width * 0.15f, size.height * 0.1f), radius = size.maxDimension * 0.6f))
            drawRect(Brush.radialGradient(listOf(cs.secondary.copy(alpha = 0.25f), Color.Transparent), center = Offset(size.width * 0.9f, size.height * 0.4f), radius = size.maxDimension * 0.5f))
            drawRect(Brush.radialGradient(listOf(cs.primary.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.4f, size.height), radius = size.maxDimension * 0.6f))
        }
    } else this.background(bg)
}
