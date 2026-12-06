package com.dayline.app.widget

import android.os.Build
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.colorSchemeFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetThemeTest {
    @Test
    fun theDaylinePaletteIsNeverDynamic() {
        assertFalse(usesDynamicColors(ColorTheme.DAYLINE, Build.VERSION_CODES.BAKLAVA))
        assertFalse(usesDynamicColors(ColorTheme.DAYLINE, Build.VERSION_CODES.O))
    }

    @Test
    fun materialYouIsDynamicOnApi31AndUp() {
        assertTrue(usesDynamicColors(ColorTheme.WALLPAPER, Build.VERSION_CODES.S))
        assertTrue(usesDynamicColors(ColorTheme.WALLPAPER, Build.VERSION_CODES.BAKLAVA))
    }

    private val light = colorSchemeFor(ColorTheme.DAYLINE, dark = false)
    private val dark = colorSchemeFor(ColorTheme.DAYLINE, dark = true)

    @Test
    fun theLightSettingUsesTheLightSchemeEvenWhenTheSystemIsDark() {
        assertEquals(light to light, schemesFor(ThemeMode.LIGHT, light, dark))
    }

    @Test
    fun theDarkSettingUsesTheDarkSchemeEvenWhenTheSystemIsLight() {
        assertEquals(dark to dark, schemesFor(ThemeMode.DARK, light, dark))
    }

    @Test
    fun theSystemSettingKeepsBothSoTheSystemPicks() {
        assertEquals(light to dark, schemesFor(ThemeMode.SYSTEM, light, dark))
    }

    @Test
    fun materialYouFallsBackToTheDaylinePaletteBelowApi31() {
        assertFalse(usesDynamicColors(ColorTheme.WALLPAPER, Build.VERSION_CODES.R))
    }
}
