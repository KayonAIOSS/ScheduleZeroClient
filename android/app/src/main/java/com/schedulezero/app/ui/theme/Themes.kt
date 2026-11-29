package com.schedulezero.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * App themes. Generated from one list together with the web app's `src/themes.rs`: keep the two the
 * same (same ids, names and colours). The theme follows the account through the server.
 */
data class AppTheme(
    val id: String,
    val name: String,
    val dark: Boolean,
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
)

object Themes {
    val all: List<AppTheme> = listOf(
        AppTheme("midnight", "Midnight", true, Color(0xFFB388FF), Color(0xFF000000), Color(0xFF2A1748), Color(0xFFEADDFF), Color(0xFFD0BCFF), Color(0xFF231B30), Color(0xFFEADDFF), Color(0xFF000000), Color(0xFFFFFFFF), Color(0xFF09080C), Color(0xFF0E0C13), Color(0xFF15121B), Color(0xFF1C1824), Color(0xFFB9B3C6), Color(0xFF4A4257), Color(0xFF2A2433), Color(0xFFFF6E7F)),
        AppTheme("daylight", "Daylight", false, Color(0xFF0091BE), Color(0xFFFFFFFF), Color(0xFFCCF2FF), Color(0xFF00313F), Color(0xFF00A6C8), Color(0xFFDDF6FC), Color(0xFF00313F), Color(0xFFF6FBFD), Color(0xFF0E1A1F), Color(0xFFF0F7FA), Color(0xFFFFFFFF), Color(0xFFE9F3F7), Color(0xFFDDEBF0), Color(0xFF4B5E66), Color(0xFF8AA0A8), Color(0xFFCFDDE2), Color(0xFFC62839)),
        AppTheme("forest", "Forest", true, Color(0xFF7BD88F), Color(0xFF00210B), Color(0xFF173D22), Color(0xFFC8F5D2), Color(0xFFA8D5B2), Color(0xFF1A2A1E), Color(0xFFD3EFD9), Color(0xFF050806), Color(0xFFF1F7F2), Color(0xFF0A0F0B), Color(0xFF0F1610), Color(0xFF151E17), Color(0xFF1B261D), Color(0xFFAFC2B3), Color(0xFF435346), Color(0xFF253028), Color(0xFFFF6E7F)),
        AppTheme("ocean", "Ocean", true, Color(0xFF5CC8FF), Color(0xFF002233), Color(0xFF0F3247), Color(0xFFCDEBFF), Color(0xFF9FD0EC), Color(0xFF152634), Color(0xFFD3ECFA), Color(0xFF03070B), Color(0xFFEFF6FB), Color(0xFF080D12), Color(0xFF0C141B), Color(0xFF121C25), Color(0xFF18242F), Color(0xFFA9BCCB), Color(0xFF3F5162), Color(0xFF22303C), Color(0xFFFF6E7F)),
        AppTheme("sunset", "Sunset", true, Color(0xFFFF9E6B), Color(0xFF331100), Color(0xFF4A2214), Color(0xFFFFDCCB), Color(0xFFFFB3C7), Color(0xFF3A1A24), Color(0xFFFFD9E2), Color(0xFF0A0605), Color(0xFFFBF2EE), Color(0xFF100A09), Color(0xFF17100E), Color(0xFF1F1613), Color(0xFF281C18), Color(0xFFC9B3AA), Color(0xFF5A463F), Color(0xFF33261F), Color(0xFFFF6E7F)),
        AppTheme("amber", "Amber", true, Color(0xFFFFC857), Color(0xFF2B1D00), Color(0xFF433210), Color(0xFFFFE8B3), Color(0xFFE6C98A), Color(0xFF2E2614), Color(0xFFF4E3BF), Color(0xFF080705), Color(0xFFF8F4EC), Color(0xFF0E0C08), Color(0xFF15120C), Color(0xFF1D1912), Color(0xFF252016), Color(0xFFC7BCA5), Color(0xFF57503E), Color(0xFF312B1F), Color(0xFFFF6E7F)),
        AppTheme("crimson", "Crimson", true, Color(0xFFFF6B6B), Color(0xFF330000), Color(0xFF4A1414), Color(0xFFFFDAD6), Color(0xFFFFB4A9), Color(0xFF3A1716), Color(0xFFFFDAD6), Color(0xFF070404), Color(0xFFFAF1F0), Color(0xFF0E0808), Color(0xFF150D0C), Color(0xFF1D1312), Color(0xFF261918), Color(0xFFC8B0AD), Color(0xFF5B4341), Color(0xFF342422), Color(0xFFFFB4AB)),
        AppTheme("mono", "Mono", true, Color(0xFFE0E0E0), Color(0xFF000000), Color(0xFF333333), Color(0xFFF2F2F2), Color(0xFFBDBDBD), Color(0xFF262626), Color(0xFFEEEEEE), Color(0xFF000000), Color(0xFFFFFFFF), Color(0xFF0A0A0A), Color(0xFF111111), Color(0xFF191919), Color(0xFF212121), Color(0xFFB3B3B3), Color(0xFF4D4D4D), Color(0xFF2B2B2B), Color(0xFFFF6E7F)),
        AppTheme("lavender", "Lavender", false, Color(0xFF6E4FC4), Color(0xFFFFFFFF), Color(0xFFE8DEFF), Color(0xFF23005C), Color(0xFF8B73D6), Color(0xFFEFE9FC), Color(0xFF23005C), Color(0xFFFBF8FF), Color(0xFF1C1A23), Color(0xFFF4F0FC), Color(0xFFFFFFFF), Color(0xFFEDE7F8), Color(0xFFE3DCF2), Color(0xFF5B5568), Color(0xFF968FA6), Color(0xFFDCD5E8), Color(0xFFBA1A1A)),
        AppTheme("rose", "Rose", false, Color(0xFFC2185B), Color(0xFFFFFFFF), Color(0xFFFFD9E4), Color(0xFF3E0017), Color(0xFFD35C88), Color(0xFFFCE4EC), Color(0xFF3E0017), Color(0xFFFFF8F9), Color(0xFF231418), Color(0xFFFFF0F3), Color(0xFFFFFFFF), Color(0xFFFBE7EC), Color(0xFFF5DCE3), Color(0xFF6E5157), Color(0xFFA88A91), Color(0xFFEBD3D9), Color(0xFFB3261E)),
        AppTheme("mint", "Mint", false, Color(0xFF1B8A4B), Color(0xFFFFFFFF), Color(0xFFC8F2D6), Color(0xFF00210E), Color(0xFF3FA36A), Color(0xFFE3F6EA), Color(0xFF00210E), Color(0xFFF6FBF7), Color(0xFF111C15), Color(0xFFEEF7F1), Color(0xFFFFFFFF), Color(0xFFE6F2EA), Color(0xFFD9EBDF), Color(0xFF4E6355), Color(0xFF8AA393), Color(0xFFD0E2D6), Color(0xFFBA1A1A)),
        AppTheme("slate", "Slate", false, Color(0xFF3F5F86), Color(0xFFFFFFFF), Color(0xFFD6E3F7), Color(0xFF0B1D33), Color(0xFF5D7799), Color(0xFFE6EDF6), Color(0xFF0B1D33), Color(0xFFF7F9FC), Color(0xFF161C24), Color(0xFFEFF3F8), Color(0xFFFFFFFF), Color(0xFFE7ECF3), Color(0xFFDCE3EC), Color(0xFF56606E), Color(0xFF8D98A6), Color(0xFFD2DAE4), Color(0xFFBA1A1A)),
    )

    /** The theme with this id, or Midnight/Daylight from the old dark-mode switch. */
    fun find(id: String, darkFallback: Boolean): AppTheme = all.firstOrNull { it.id == id } ?: if (darkFallback) all[0] else all[1]
}
