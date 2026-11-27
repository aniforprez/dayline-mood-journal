package com.dayline.app.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    @Test
    fun themeModeResolvesToDarkOrLight() {
        assertFalse(isDarkTheme(ThemeMode.SYSTEM, systemDark = false))
        assertTrue(isDarkTheme(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(isDarkTheme(ThemeMode.LIGHT, systemDark = true))
        assertFalse(isDarkTheme(ThemeMode.LIGHT, systemDark = false))
        assertTrue(isDarkTheme(ThemeMode.DARK, systemDark = false))
        assertTrue(isDarkTheme(ThemeMode.DARK, systemDark = true))
    }

    @Test
    fun wallpaperFallsBackToDaylineBelowApi31() {
        assertEquals(ColorTheme.DAYLINE, effectiveColorTheme(ColorTheme.WALLPAPER, Build.VERSION_CODES.R))
        assertEquals(ColorTheme.WALLPAPER, effectiveColorTheme(ColorTheme.WALLPAPER, Build.VERSION_CODES.S))
        assertEquals(ColorTheme.WALLPAPER, effectiveColorTheme(ColorTheme.WALLPAPER, Build.VERSION_CODES.BAKLAVA))
    }

    @Test
    fun otherThemesAreUnchangedOnEverySdk() {
        ColorTheme.entries.filter { it != ColorTheme.WALLPAPER }.forEach { theme ->
            listOf(Build.VERSION_CODES.O, Build.VERSION_CODES.R, Build.VERSION_CODES.S).forEach { sdk ->
                assertEquals(theme, effectiveColorTheme(theme, sdk))
            }
        }
    }

    @Test
    fun everyColorThemeHasALightAndDarkScheme() {
        ColorTheme.entries.forEach { theme ->
            assertNotEquals(colorSchemeFor(theme, dark = true), colorSchemeFor(theme, dark = false))
        }
    }

    @Test
    fun daylineTextPairsMeetContrast() {
        listOf(false, true).forEach { dark ->
            val scheme = colorSchemeFor(ColorTheme.DAYLINE, dark)
            (textPairs(scheme) + moodTextPairs(scheme, dark)).forEach { (name, fg, bg) ->
                val ratio = contrast(fg, bg)
                assertTrue("dark=$dark $name contrast $ratio < 4.5", ratio >= 4.5)
            }
            (outlinePairs(scheme) + moodDotPairs(scheme, dark)).forEach { (name, fg, bg) ->
                val ratio = contrast(fg, bg)
                assertTrue("dark=$dark $name contrast $ratio < 3.0", ratio >= 3.0)
            }
        }
    }

    private fun textPairs(s: ColorScheme) =
        listOf(
            Triple("onPrimary/primary", s.onPrimary, s.primary),
            Triple("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer),
            Triple("onSecondary/secondary", s.onSecondary, s.secondary),
            Triple("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer),
            Triple("onTertiary/tertiary", s.onTertiary, s.tertiary),
            Triple("onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer),
            Triple("onError/error", s.onError, s.error),
            Triple("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer),
            Triple("onBackground/background", s.onBackground, s.background),
            Triple("onSurface/surface", s.onSurface, s.surface),
            Triple("onSurfaceVariant/surfaceVariant", s.onSurfaceVariant, s.surfaceVariant),
            Triple("onSurfaceVariant/surface", s.onSurfaceVariant, s.surface),
            Triple("onSurface/surfaceContainerLowest", s.onSurface, s.surfaceContainerLowest),
            Triple("onSurface/surfaceContainerLow", s.onSurface, s.surfaceContainerLow),
            Triple("onSurface/surfaceContainer", s.onSurface, s.surfaceContainer),
            Triple("onSurface/surfaceContainerHigh", s.onSurface, s.surfaceContainerHigh),
            Triple("onSurface/surfaceContainerHighest", s.onSurface, s.surfaceContainerHighest),
            Triple("onSurfaceVariant/surfaceContainerHighest", s.onSurfaceVariant, s.surfaceContainerHighest),
            Triple("inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface),
            Triple("primary/background", s.primary, s.background),
        )

    // Text on a mood's soft tint: an entry's text and its muted time on a card, a caption in the Day mood row.
    private fun moodTextPairs(
        s: ColorScheme,
        dark: Boolean,
    ) = (1..5).flatMap { level ->
        val soft = moodPaletteFor(dark).of(level).soft
        listOf(
            Triple("onSurface/mood$level soft", s.onSurface, soft),
            Triple("onSurfaceVariant/mood$level soft", s.onSurfaceVariant, soft),
        )
    } + Triple("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer)

    // A mood's strong colour is a dot on the page.
    private fun moodDotPairs(
        s: ColorScheme,
        dark: Boolean,
    ) = (1..5).map { Triple("mood$it strong/background", moodPaletteFor(dark).of(it).strong, s.background) }

    // Non-text UI boundaries only need 3:1.
    private fun outlinePairs(s: ColorScheme) = listOf(Triple("outline/background", s.outline, s.background))

    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }
}
