package com.dayline.app.ui.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.dayline.app.ui.mood.MoodLevels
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
            (outlinePairs(scheme) + moodDotPairs(scheme, dark) + facePairs()).forEach { (name, fg, bg) ->
                val ratio = contrast(fg, bg)
                assertTrue("dark=$dark $name contrast $ratio < 3.0", ratio >= 3.0)
            }
        }
    }

    @Test
    fun theDaylinePaletteIsTheApprovedOne() {
        fun c(hex: Long) = Color(0xFF000000 or hex)
        val light = colorSchemeFor(ColorTheme.DAYLINE, dark = false)
        assertEquals(c(0x2F5D62), light.primary)
        assertEquals(c(0xD3E6E4), light.primaryContainer)
        assertEquals(c(0x0F3236), light.onPrimaryContainer)
        assertEquals(c(0x7A5C2E), light.secondary)
        assertEquals(c(0xF1DEBE), light.secondaryContainer)
        assertEquals(c(0xA0661F), light.tertiary)
        assertEquals(c(0xF6DDB8), light.tertiaryContainer)
        assertEquals(c(0xF7F3EA), light.background)
        assertEquals(c(0xF7F3EA), light.surface)
        assertEquals(c(0xFFFFFF), light.surfaceContainerLowest)
        assertEquals(c(0xFBF8F1), light.surfaceContainerLow)
        assertEquals(c(0xFFFCF6), light.surfaceContainer)
        assertEquals(c(0xF1EBDF), light.surfaceContainerHigh)
        assertEquals(c(0xEAE3D5), light.surfaceContainerHighest)
        assertEquals(c(0x1F1E1A), light.onSurface)
        assertEquals(c(0x6E6A60), light.onSurfaceVariant)
        assertEquals(c(0x8A8476), light.outline)
        assertEquals(c(0xDCD4C3), light.outlineVariant)

        val dark = colorSchemeFor(ColorTheme.DAYLINE, dark = true)
        assertEquals(c(0xA7D3D8), dark.primary)
        assertEquals(c(0x0C2F33), dark.onPrimary)
        assertEquals(c(0x1F4549), dark.primaryContainer)
        assertEquals(c(0xCFE8EB), dark.onPrimaryContainer)
        assertEquals(c(0xD9B884), dark.secondary)
        assertEquals(c(0x4E3E22), dark.secondaryContainer)
        assertEquals(c(0xF0B46A), dark.tertiary)
        assertEquals(c(0x5A3E17), dark.tertiaryContainer)
        assertEquals(c(0x121817), dark.background)
        assertEquals(c(0x121817), dark.surface)
        assertEquals(c(0x0D1211), dark.surfaceContainerLowest)
        assertEquals(c(0x161D1C), dark.surfaceContainerLow)
        assertEquals(c(0x1C2423), dark.surfaceContainer)
        assertEquals(c(0x222B2A), dark.surfaceContainerHigh)
        assertEquals(c(0x2A3433), dark.surfaceContainerHighest)
        assertEquals(c(0xECE7DC), dark.onSurface)
        assertEquals(c(0xA2ABA8), dark.onSurfaceVariant)
        assertEquals(c(0x7C8784), dark.outline)
        assertEquals(c(0x34403E), dark.outlineVariant)
    }

    /** Each face's features on its disc, as a graphic: 3:1. The faces are the same in light and dark. */
    private fun facePairs() =
        (1..5).map { level ->
            val face = MoodLevels.of(level)!!.face
            Triple("face$level features/disc", face.features, face.disc)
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
            Triple("inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface),
            Triple("primary/background", s.primary, s.background),
            // The new containers and surfaces of the Dayline palette.
            Triple("onSurfaceVariant/surfaceContainerHigh", s.onSurfaceVariant, s.surfaceContainerHigh),
            Triple("onSurfaceVariant/surfaceContainerLow", s.onSurfaceVariant, s.surfaceContainerLow),
            Triple("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer),
            Triple("onPrimaryContainer/surfaceContainer", s.onPrimaryContainer, s.surfaceContainer),
            Triple("secondary/background", s.secondary, s.background),
            Triple("onSurface/primaryContainer", s.onSurface, s.primaryContainer),
            Triple("onSurface/secondaryContainer", s.onSurface, s.secondaryContainer),
            Triple("onSurface/tertiaryContainer", s.onSurface, s.tertiaryContainer),
        )

    // Text on a mood's soft tint: an entry's text and its muted time on a card, a caption in the Day mood row.
    private fun moodTextPairs(
        s: ColorScheme,
        dark: Boolean,
    ) = (1..5).flatMap { level ->
        val soft = moodPaletteFor(dark).of(level).soft
        listOf(
            Triple("onSurface/mood$level soft", s.onSurface, soft),
            // The Dayline onSurfaceVariant alone is about 4:1 on the light tints, so times and captions on a tint
            // use mutedOnMoodTint.
            Triple("mutedOnMoodTint/mood$level soft", mutedOnMoodTint(s), soft),
        )
    } + Triple("onSurfaceVariant/surfaceContainer", s.onSurfaceVariant, s.surfaceContainer)

    // A mood's strong colour is a dot on the page.
    private fun moodDotPairs(
        s: ColorScheme,
        dark: Boolean,
    ) = (1..5).map { Triple("mood$it strong/background", moodPaletteFor(dark).of(it).strong, s.background) }

    // Non-text UI boundaries only need 3:1.
    // surfaceContainerHighest only fills graphics (the mix bar track, the calendar and year heat base): no text sits
    // on it, and the approved onSurfaceVariant reaches 4.2:1 on it, so the pair is checked as a graphic.
    private fun outlinePairs(s: ColorScheme) =
        listOf(
            Triple("outline/background", s.outline, s.background),
            // The amber accent is a graphic (a mark or a stripe), never body text: 3:1 is its bar.
            Triple("tertiary/background", s.tertiary, s.background),
            Triple("onSurfaceVariant/surfaceContainerHighest", s.onSurfaceVariant, s.surfaceContainerHighest),
        )

    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }
}
