package id.nexrify.music.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import id.nexrify.music.data.settings.ThemeMode
import id.nexrify.music.data.settings.ThemeStyle

@Immutable
data class NexrifyColors(
    val background: Color,
    val surface: Color,
    val card: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val iconPrimary: Color,
    val isDark: Boolean,
    val accent: Color = textPrimary,
    val accentAlt: Color = accent
)

/** Gaya NORMAL: tampilan asli Nexrify (monokrom, OLED hitam murni). Diambil dari versi ori. */
val DarkNexrifyColors = NexrifyColors(
    background = PureBlack,
    surface = DarkSurface,
    card = DarkCard,
    border = DarkBorder,
    textPrimary = PureWhite,
    textSecondary = SubtleGray,
    textMuted = MutedText,
    iconPrimary = PureWhite,
    isDark = true,
    accent = PureWhite,
    accentAlt = Color(0xFFD4D4D8)
)

val LightNexrifyColors = NexrifyColors(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFAFAFA),
    card = Color(0xFFF4F4F5),
    border = Color(0xFFE4E4E7),
    textPrimary = Color(0xFF09090B),
    textSecondary = Color(0xFF71717A),
    textMuted = Color(0xFFA1A1AA),
    iconPrimary = Color(0xFF09090B),
    isDark = false,
    accent = Color(0xFF09090B),
    accentAlt = Color(0xFF3F3F46)
)

/** Gaya LIQUID_GLASS: palet sejuk dengan aksen biru-ungu, dipakai bersama panel kaca. */
val GlassDarkNexrifyColors = NexrifyColors(
    background = Color(0xFF07080D),
    surface = Color(0xFF10131C),
    card = Color(0xFF181C29),
    border = Color(0x2EFFFFFF),
    textPrimary = Color(0xFFF5F7FF),
    textSecondary = Color(0xFFB4BDD0),
    textMuted = Color(0xFF8590A6),
    iconPrimary = Color(0xFFF5F7FF),
    isDark = true,
    accent = Color(0xFF8FD8FF),
    accentAlt = Color(0xFFA5B4FC)
)

val GlassLightNexrifyColors = NexrifyColors(
    background = Color(0xFFF3F5FA),
    surface = Color(0xFFFFFFFF),
    card = Color(0xFFEBEEF6),
    border = Color(0x24000000),
    textPrimary = Color(0xFF0B1020),
    textSecondary = Color(0xFF4B5568),
    textMuted = Color(0xFF7A8499),
    iconPrimary = Color(0xFF0B1020),
    isDark = false,
    accent = Color(0xFF0A7CC4),
    accentAlt = Color(0xFF5B6CFF)
)

val LocalNexrifyColors = staticCompositionLocalOf { DarkNexrifyColors }

/** Gaya tema aktif. Komponen dan layar membaca ini untuk memilih tata letak/tampilan Normal vs Liquid Glass. */
val LocalThemeStyle = staticCompositionLocalOf { ThemeStyle.NORMAL }

object NexrifyAppTheme {
    val colors: NexrifyColors
        @Composable
        get() = LocalNexrifyColors.current

    val style: ThemeStyle
        @Composable
        get() = LocalThemeStyle.current

    val isGlass: Boolean
        @Composable
        get() = LocalThemeStyle.current == ThemeStyle.LIQUID_GLASS
}

private val DarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    secondary = AccentWhite,
    onSecondary = PureBlack,
    background = PureBlack,
    onBackground = PureWhite,
    surface = DarkSurface,
    onSurface = PureWhite,
    surfaceVariant = DarkCard,
    onSurfaceVariant = MutedText,
    outline = DarkBorder
)

private val LightColorScheme = lightColorScheme(
    primary = PureBlack,
    onPrimary = PureWhite,
    secondary = Color(0xFF27272A),
    onSecondary = PureWhite,
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF09090B),
    surface = Color(0xFFFAFAFA),
    onSurface = Color(0xFF09090B),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF71717A),
    outline = Color(0xFFE4E4E7)
)

@Composable
fun NexrifyTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themeStyle: ThemeStyle = ThemeStyle.NORMAL,
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val nexrifyColors = when (themeStyle) {
        ThemeStyle.NORMAL -> if (isDark) DarkNexrifyColors else LightNexrifyColors
        ThemeStyle.LIQUID_GLASS -> if (isDark) GlassDarkNexrifyColors else GlassLightNexrifyColors
    }

    val resolvedColorScheme = colorScheme.copy(
        primary = nexrifyColors.accent,
        onPrimary = nexrifyColors.background,
        secondary = nexrifyColors.textSecondary,
        onSecondary = nexrifyColors.background,
        background = nexrifyColors.background,
        onBackground = nexrifyColors.textPrimary,
        surface = nexrifyColors.surface,
        onSurface = nexrifyColors.textPrimary,
        surfaceVariant = nexrifyColors.card,
        onSurfaceVariant = nexrifyColors.textSecondary,
        outline = nexrifyColors.border
    )

    CompositionLocalProvider(
        LocalNexrifyColors provides nexrifyColors,
        LocalThemeStyle provides themeStyle
    ) {
        MaterialTheme(
            colorScheme = resolvedColorScheme,
            typography = Typography,
            content = content
        )
    }
}
