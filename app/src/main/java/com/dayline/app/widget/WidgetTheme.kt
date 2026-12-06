package com.dayline.app.widget

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.glance.GlanceComposable
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.color.ColorProvider
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.colorSchemeFor
import com.dayline.app.ui.theme.effectiveColorTheme
import com.dayline.app.ui.theme.mutedOnMoodTint

/** Whether the widgets take the wallpaper's colours: Material You is picked in Settings and the phone has it. */
internal fun usesDynamicColors(
    colorTheme: ColorTheme,
    sdkInt: Int,
): Boolean = effectiveColorTheme(colorTheme, sdkInt) == ColorTheme.WALLPAPER

/**
 * The roles the mockup uses that Glance's own colour set lacks: the widget surface, the thin lines on it, the
 * highlighted cell of the week strip and the neutral entry pip.
 */
internal class WidgetPalette(
    val surfaceContainer: ColorProvider,
    val outlineVariant: ColorProvider,
    val selected: ColorProvider,
    val pip: ColorProvider,
)

// Glance has no theme slot for these two roles, so they travel as a local, set in one place (WidgetTheme).
@Suppress("CompositionLocalAllowlist")
internal val LocalWidgetPalette =
    staticCompositionLocalOf<WidgetPalette> { error("WidgetTheme is not around this widget") }

/** The widget's own colours, besides [GlanceTheme]'s. */
internal object WidgetColors {
    val surfaceContainer: ColorProvider
        @Composable get() = LocalWidgetPalette.current.surfaceContainer
    val outlineVariant: ColorProvider
        @Composable get() = LocalWidgetPalette.current.outlineVariant
    val selected: ColorProvider
        @Composable get() = LocalWidgetPalette.current.selected
    val pip: ColorProvider
        @Composable get() = LocalWidgetPalette.current.pip
}

private fun schemes(
    context: Context,
    dynamic: Boolean,
): Pair<ColorScheme, ColorScheme> =
    if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicLightColorScheme(context) to dynamicDarkColorScheme(context)
    } else {
        colorSchemeFor(ColorTheme.DAYLINE, dark = false) to colorSchemeFor(ColorTheme.DAYLINE, dark = true)
    }

/**
 * The (day, night) schemes for [themeMode]: the app's own light or dark setting forces one for both, and SYSTEM
 * keeps both so that the system's light/dark picks.
 */
internal fun schemesFor(
    themeMode: ThemeMode,
    light: ColorScheme,
    dark: ColorScheme,
): Pair<ColorScheme, ColorScheme> =
    when (themeMode) {
        ThemeMode.LIGHT -> light to light
        ThemeMode.DARK -> dark to dark
        ThemeMode.SYSTEM -> light to dark
    }

/**
 * The widgets' colours: the Dayline palette, or Material You when [colorTheme] asks for it and the phone has it; light
 * or dark as the app's [themeMode] says, following the system for SYSTEM.
 */
@Composable
@GlanceComposable
internal fun WidgetTheme(
    colorTheme: ColorTheme,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dynamic = usesDynamicColors(colorTheme, Build.VERSION.SDK_INT)
    val (systemLight, systemDark) = schemes(LocalContext.current, dynamic)
    val (light, dark) = schemesFor(themeMode, systemLight, systemDark)
    val palette =
        WidgetPalette(
            surfaceContainer = ColorProvider(day = light.surfaceContainer, night = dark.surfaceContainer),
            outlineVariant = ColorProvider(day = light.outlineVariant, night = dark.outlineVariant),
            selected = ColorProvider(day = light.surfaceContainerHighest, night = dark.surfaceContainerHighest),
            pip = ColorProvider(day = mutedOnMoodTint(light), night = mutedOnMoodTint(dark)),
        )
    CompositionLocalProvider(LocalWidgetPalette provides palette) {
        GlanceTheme(colors = ColorProviders(light = light, dark = dark), content = content)
    }
}
