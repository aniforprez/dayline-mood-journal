package com.dayline.app.ui.navigation

import androidx.window.core.layout.WindowSizeClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLayoutTest {
    private fun layout(
        widthDp: Int,
        heightDp: Int,
    ) = AppLayout(WindowSizeClass(minWidthDp = widthDp, minHeightDp = heightDp))

    @Test
    fun theShortEditorNeedsAShortAndAtLeastMediumWideWindow() {
        assertTrue(layout(800, 360).shortEditor)
        assertTrue(layout(600, 479).shortEditor)
        assertFalse(layout(599, 360).shortEditor)
        assertFalse(layout(411, 400).shortEditor)
        assertFalse(layout(800, 480).shortEditor)
        assertFalse(AppLayout.Portrait.shortEditor)
    }

    @Test
    fun aPortraitPhoneIsNotWide() {
        assertFalse(layout(411, 914).wide)
        assertFalse(layout(360, 640).wide)
        assertFalse(AppLayout.Portrait.wide)
    }

    @Test
    fun aMediumOrWiderWindowIsWide() {
        assertTrue(layout(600, 900).wide)
        assertTrue(layout(840, 900).wide)
        assertTrue(layout(1280, 800).wide)
    }

    @Test
    fun aCompactHeightIsWideWhateverTheWidth() {
        assertTrue(layout(800, 360).wide)
        assertTrue(layout(500, 479).wide)
    }

    @Test
    fun theBoundariesAre600WideAnd480High() {
        assertFalse(layout(599, 480).wide)
        assertTrue(layout(600, 480).wide)
        assertTrue(layout(599, 479).wide)
        assertTrue(layout(599, 480).heightCompact.not())
    }

    @Test
    fun theRawClassesAreAvailable() {
        val phoneOnItsSide = layout(800, 360)
        assertTrue(phoneOnItsSide.widthAtLeastMedium)
        assertTrue(phoneOnItsSide.heightCompact)
        assertFalse(layout(411, 914).widthAtLeastMedium)
    }
}
