package com.dayline.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode

private val DaylineLight =
    lightColorScheme(
        primary = Teal40,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFCFE8EB),
        onPrimaryContainer = Color(0xFF0C2F33),
        secondary = Sand40,
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFF5E3C8),
        onSecondaryContainer = Color(0xFF2E2006),
        tertiary = Slate40,
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDCE6EE),
        onTertiaryContainer = Color(0xFF1A252D),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFF9DEDC),
        onErrorContainer = Color(0xFF410E0B),
        background = Color(0xFFFAF8F3),
        onBackground = Color(0xFF1C1B18),
        surface = Color(0xFFFAF8F3),
        onSurface = Color(0xFF1C1B18),
        surfaceVariant = Color(0xFFE3E7E6),
        onSurfaceVariant = Color(0xFF41484A),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF6F3EC),
        surfaceContainer = Color(0xFFF1EEE6),
        surfaceContainerHigh = Color(0xFFEBE8E0),
        surfaceContainerHighest = Color(0xFFE5E2DA),
        outline = Color(0xFF6B7274),
        outlineVariant = Color(0xFFC1C8CA),
        inverseSurface = Color(0xFF31302D),
        inverseOnSurface = Color(0xFFF3F0EA),
        inversePrimary = Teal80,
    )

private val DaylineDark =
    darkColorScheme(
        primary = Teal80,
        onPrimary = Color(0xFF0C2F33),
        primaryContainer = Color(0xFF174349),
        onPrimaryContainer = Color(0xFFCFE8EB),
        secondary = Sand80,
        onSecondary = Color(0xFF2E2006),
        secondaryContainer = Color(0xFF5A4220),
        onSecondaryContainer = Color(0xFFF5E3C8),
        tertiary = Slate80,
        onTertiary = Color(0xFF1A252D),
        tertiaryContainer = Color(0xFF384650),
        onTertiaryContainer = Color(0xFFDCE6EE),
        error = Color(0xFFF2B8B5),
        onError = Color(0xFF601410),
        errorContainer = Color(0xFF8C1D18),
        onErrorContainer = Color(0xFFF9DEDC),
        background = Color(0xFF121311),
        onBackground = Color(0xFFE5E2DC),
        surface = Color(0xFF121311),
        onSurface = Color(0xFFE5E2DC),
        surfaceVariant = Color(0xFF41484A),
        onSurfaceVariant = Color(0xFFC1C8CA),
        surfaceContainerLowest = Color(0xFF0D0E0C),
        surfaceContainerLow = Color(0xFF1A1B19),
        surfaceContainer = Color(0xFF1E1F1D),
        surfaceContainerHigh = Color(0xFF292A27),
        surfaceContainerHighest = Color(0xFF343531),
        outline = Color(0xFF8B9294),
        outlineVariant = Color(0xFF41484A),
        inverseSurface = Color(0xFFE5E2DC),
        inverseOnSurface = Color(0xFF31302D),
        inversePrimary = Teal40,
    )

/** Whether to use the dark scheme for [mode], given the system's setting. */
fun isDarkTheme(
    mode: ThemeMode,
    systemDark: Boolean,
): Boolean =
    when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

/** The theme actually applied: WALLPAPER needs Material You (API 31+), otherwise it becomes DAYLINE. */
fun effectiveColorTheme(
    theme: ColorTheme,
    sdkInt: Int,
): ColorTheme = if (theme == ColorTheme.WALLPAPER && sdkInt < Build.VERSION_CODES.S) ColorTheme.DAYLINE else theme

/** The static scheme for [theme]. WALLPAPER's static scheme is the Dayline one; it is only a fallback there. */
fun colorSchemeFor(
    theme: ColorTheme,
    dark: Boolean,
): ColorScheme =
    when (theme) {
        ColorTheme.WALLPAPER -> if (dark) DaylineDark else DaylineLight
        ColorTheme.DAYLINE -> if (dark) DaylineDark else DaylineLight
    }

@Composable
fun DaylineTheme(
    themeMode: ThemeMode,
    colorTheme: ColorTheme,
    content: @Composable () -> Unit,
) {
    val dark = isDarkTheme(themeMode, isSystemInDarkTheme())
    val effective = effectiveColorTheme(colorTheme, Build.VERSION.SDK_INT)
    val context = LocalContext.current
    val scheme =
        when (effective) {
            // The SDK check is redundant with effectiveColorTheme but lets lint see the API 31 guard.
            ColorTheme.WALLPAPER ->
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    colorSchemeFor(ColorTheme.DAYLINE, dark)
                } else if (dark) {
                    dynamicDarkColorScheme(context)
                } else {
                    dynamicLightColorScheme(context)
                }
            ColorTheme.DAYLINE -> colorSchemeFor(effective, dark)
        }
    MaterialTheme(
        colorScheme = scheme,
        typography = DaylineTypography,
        content = content,
    )
}
