package com.dayline.app.widget

import android.os.Build
import com.dayline.app.ui.settings.ColorTheme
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

    @Test
    fun materialYouFallsBackToTheDaylinePaletteBelowApi31() {
        assertFalse(usesDynamicColors(ColorTheme.WALLPAPER, Build.VERSION_CODES.R))
    }
}
