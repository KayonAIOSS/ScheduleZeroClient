package com.schedulezero.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * App themes: a base (Midnight, Dark gray, Light gray, White, Navy, Paper) × an accent colour × a
 * style (Material You, iOS, Liquid Glass, Windows, Expressive, Classic, Outlined). Colours are worked out from the base and accent with
 * the same recipe as the web app's `src/themes.rs`; keep the two the same. The choice is saved as
 * "base:accent:style" in the account's preferences, so it follows the person.
 */
class Base(val id: String, val name: String, val dark: Boolean, val tint: Double, val surfaces: List<String>)

class Accent(val id: String, val name: String, val onDark: String, val onLight: String)

class Style(val id: String, val name: String, val blurb: String)

data class AppTheme(
    val base: Base,
    val accent: Accent,
    val style: Style,
    val primary: Color,
    val onPrimary: Color,
    val primaryC: Color,
    val onPrimaryC: Color,
    val secondary: Color,
    val secondaryC: Color,
    val onSecondaryC: Color,
    val bg: Color,
    val onBg: Color,
    val scLow: Color,
    val sc: Color,
    val scHigh: Color,
    val scHighest: Color,
    val onSurfaceV: Color,
    val outline: Color,
    val outlineV: Color,
    val error: Color,
) {
    val dark: Boolean get() = base.dark
    val spec: String get() = "${base.id}:${accent.id}:${style.id}"
}

object Themes {
    val bases = listOf(
        Base("midnight", "Midnight", true, 0.05, listOf("#000000", "#FFFFFF", "#08080A", "#0E0E12", "#16161C", "#1E1E26", "#B9B3C6", "#4A4A57", "#26262F", "#FF6E7F")),
        Base("darkgray", "Dark gray", true, 0.03, listOf("#1C1C1E", "#FFFFFF", "#202022", "#2C2C2E", "#3A3A3C", "#48484A", "#AEAEB2", "#636366", "#3A3A3C", "#FF6E7F")),
        Base("lightgray", "Light gray", false, 0.02, listOf("#F2F2F7", "#0B0B0F", "#E9E9EE", "#FFFFFF", "#E5E5EA", "#D8D8DE", "#6C6C70", "#AEAEB2", "#D1D1D6", "#C62839")),
        Base("white", "White", false, 0.0, listOf("#FFFFFF", "#111111", "#F7F7F9", "#FFFFFF", "#F0F0F3", "#E6E6EA", "#5F6368", "#BDBDC2", "#E3E3E8", "#C62839")),
        Base("navy", "Navy", true, 0.04, listOf("#0A1020", "#FFFFFF", "#0E1628", "#131C31", "#1A2440", "#222D4D", "#A9B4CC", "#4A5675", "#25304D", "#FF6E7F")),
        Base("paper", "Paper", false, 0.03, listOf("#F5EFE3", "#1E1A14", "#EDE6D8", "#FBF7EF", "#E8E0D0", "#DDD3C0", "#6B6255", "#B3A893", "#DCD2BF", "#B3261E")),
    )

    val accents = listOf(
        Accent("purple", "Purple", "#B388FF", "#6E4FC4"),
        Accent("blue", "Blue", "#82B1FF", "#1565C0"),
        Accent("cyan", "Cyan", "#4DD0E1", "#00838F"),
        Accent("green", "Green", "#7BD88F", "#1B8A4B"),
        Accent("yellow", "Yellow", "#FFD54F", "#9A7A00"),
        Accent("orange", "Orange", "#FFAB66", "#C2410C"),
        Accent("red", "Red", "#FF6B6B", "#C62828"),
        Accent("pink", "Pink", "#FF80AB", "#C2185B"),
        Accent("mono", "Mono", "#E0E0E0", "#3A3A3C"),
    )

    val styles = listOf(
        Style("material", "Material You", "Rounded cards and pill buttons, like Android."),
        Style("ios", "iOS", "Grouped lists and rounded rectangles, like iPhone settings."),
        Style("glass", "Liquid Glass", "See-through frosted panels over a soft glow."),
        Style("fluent", "Windows", "Square-ish corners and crisp lines, like Windows 11."),
        Style("expressive", "Expressive", "Material 3 Expressive: big soft shapes, tinted panels, bold type."),
        Style("classic", "Classic", "Material 2, older Android: small corners and raised cards with shadows."),
        Style("outline", "Outlined", "No fills, just clean lines around everything."),
    )

    private fun rgb(hex: String): DoubleArray {
        val h = hex.removePrefix("#")
        return DoubleArray(3) { h.substring(it * 2, it * 2 + 2).toInt(16).toDouble() }
    }

    private fun hex(c: DoubleArray): String =
        "#" + c.joinToString("") { "%02X".format(it.roundToInt().coerceIn(0, 255)) }

    /** [a] moved [t] of the way towards [b]. */
    fun mix(a: String, b: String, t: Double): String {
        val x = rgb(a)
        val y = rgb(b)
        return hex(DoubleArray(3) { x[it] + (y[it] - x[it]) * t })
    }

    /** Relative luminance (0 black .. 1 white). */
    fun luminance(c: String): Double {
        val v = rgb(c).map { val s = it / 255.0; if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]
    }

    /** Black or white, whichever reads better on [c]. */
    fun ink(c: String): String = if (luminance(c) > 0.4) "#000000" else "#FFFFFF"

    fun color(hex: String): Color = Color(("FF" + hex.removePrefix("#")).toLong(16))

    fun build(base: Base, accent: Accent, style: Style): AppTheme {
        val s = base.surfaces
        val primary = if (base.dark) accent.onDark else accent.onLight
        fun tint(c: String) = mix(c, primary, base.tint)
        val onPrimaryC = if (base.dark) mix(primary, "#FFFFFF", 0.6) else mix(primary, "#000000", 0.55)
        val c = ::color
        return AppTheme(
            base, accent, style,
            primary = c(primary),
            onPrimary = c(ink(primary)),
            primaryC = c(mix(s[0], primary, if (base.dark) 0.28 else 0.18)),
            onPrimaryC = c(onPrimaryC),
            secondary = c(mix(primary, s[1], 0.25)),
            secondaryC = c(mix(s[4], primary, if (base.dark) 0.14 else 0.10)),
            onSecondaryC = c(onPrimaryC),
            bg = c(s[0]),
            onBg = c(s[1]),
            scLow = c(tint(s[2])),
            sc = c(tint(s[3])),
            scHigh = c(tint(s[4])),
            scHighest = c(tint(s[5])),
            onSurfaceV = c(s[6]),
            outline = c(s[7]),
            outlineV = c(tint(s[8])),
            error = c(s[9]),
        )
    }

    /** Themes before bases and accents existed. */
    private val OLD = mapOf(
        "daylight" to ("white" to "cyan"), "forest" to ("midnight" to "green"), "ocean" to ("midnight" to "blue"),
        "sunset" to ("midnight" to "orange"), "amber" to ("midnight" to "yellow"), "crimson" to ("midnight" to "red"),
        "mono" to ("midnight" to "mono"), "lavender" to ("white" to "purple"), "rose" to ("white" to "pink"),
        "mint" to ("white" to "green"), "slate" to ("lightgray" to "blue"),
    )

    /** "base:accent:style" (any part may be missing or unknown) -> a theme. */
    fun parse(spec: String, darkFallback: Boolean): AppTheme {
        val parts = spec.split(':')
        var b = parts.getOrElse(0) { "" }
        var a = parts.getOrElse(1) { "" }
        val st = parts.getOrElse(2) { "" }
        OLD[b]?.let { b = it.first; a = it.second }
        val light = b.isEmpty() && !darkFallback
        val base = bases.firstOrNull { it.id == b } ?: if (light) bases[3] else bases[0]
        val accent = accents.firstOrNull { it.id == a } ?: if (light) accents[2] else accents[0]
        val style = styles.firstOrNull { it.id == st } ?: styles[0]
        return build(base, accent, style)
    }
}
