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

val DarkNexrifyColors = NexrifyColors(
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

val LightNexrifyColors = NexrifyColors(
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

object NexrifyAppTheme {
    val colors: NexrifyColors
        @Composable
        get() = LocalNexrifyColors.current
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
    content: @Composable () -> Unit
) {
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
    val nexrifyColors = if (isDark) DarkNexrifyColors else LightNexrifyColors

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

    CompositionLocalProvider(LocalNexrifyColors provides nexrifyColors) {
        MaterialTheme(
            colorScheme = resolvedColorScheme,
            typography = Typography,
            content = content
        )
    }
}
