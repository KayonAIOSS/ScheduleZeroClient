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

private fun AppTheme.colorScheme() = if (dark) {
    darkColorScheme(
        primary = primary, onPrimary = onPrimary, primaryContainer = primaryC, onPrimaryContainer = onPrimaryC,
        secondary = secondary, onSecondary = onPrimary, secondaryContainer = secondaryC, onSecondaryContainer = onSecondaryC,
        tertiary = secondary, background = bg, onBackground = onBg, surface = bg, onSurface = onBg,
        surfaceVariant = scHigh, onSurfaceVariant = onSurfaceV, surfaceContainerLowest = bg, surfaceContainerLow = scLow,
        surfaceContainer = sc, surfaceContainerHigh = scHigh, surfaceContainerHighest = scHighest,
        outline = outline, outlineVariant = outlineV, error = error,
    )
} else {
    lightColorScheme(
        primary = primary, onPrimary = onPrimary, primaryContainer = primaryC, onPrimaryContainer = onPrimaryC,
        secondary = secondary, onSecondary = onPrimary, secondaryContainer = secondaryC, onSecondaryContainer = onSecondaryC,
        tertiary = secondary, background = bg, onBackground = onBg, surface = bg, onSurface = onBg,
        surfaceVariant = scHigh, onSurfaceVariant = onSurfaceV, surfaceContainerLowest = sc, surfaceContainerLow = scLow,
        surfaceContainer = sc, surfaceContainerHigh = scHigh, surfaceContainerHighest = scHighest,
        outline = outline, outlineVariant = outlineV, error = error,
    )
}

@Composable
fun ScheduleZeroTheme(theme: AppTheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = theme.colorScheme(), typography = AppTypography, content = content)
}

@Composable
fun ScheduleZeroTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}
