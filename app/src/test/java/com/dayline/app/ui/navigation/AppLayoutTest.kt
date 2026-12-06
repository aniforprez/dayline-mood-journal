package com.dayline.app.ui.navigation

import androidx.compose.ui.unit.IntRect
import androidx.window.core.layout.WindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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

    @Test
    fun aRoomyWindowIsAtLeastMediumWideAndNotShort() {
        assertTrue(layout(840, 900).roomy)
        assertTrue(layout(1280, 800).roomy)
        assertTrue(layout(840, 700).roomy)
        assertTrue(layout(800, 1280).roomy)
        assertFalse(layout(800, 360).roomy)
        assertFalse(layout(411, 914).roomy)
        assertFalse(AppLayout.Portrait.roomy)
    }

    private val book = AppFold(IntRect(1100, 0, 1130, 1840), vertical = true)
    private val tabletop = AppFold(IntRect(0, 900, 2208, 940), vertical = false)

    @Test
    fun noFoldChangesNothing() {
        val classes = WindowSizeClass(840, 700)
        val layout = appLayoutFor(classes, null, density = 2.625f)
        assertEquals(AppLayout(classes), layout)
        assertNull(layout.bookFold)
        assertNull(layout.tabletopFold)
    }

    @Test
    fun aBookKeepsTheWindowsSizeClassesAndExposesTheFold() {
        val classes = WindowSizeClass(840, 700)
        val layout = appLayoutFor(classes, book, density = 2.625f)
        assertEquals(classes, layout.sizeClass)
        assertEquals(book.bounds, layout.bookFold)
        assertNull(layout.tabletopFold)
    }

    @Test
    fun aTabletopCountsOnlyTheHalfAboveTheFold() {
        val layout = appLayoutFor(WindowSizeClass(840, 700), tabletop, density = 2.625f)
        assertEquals(tabletop.bounds, layout.tabletopFold)
        assertNull(layout.bookFold)
        // 900 px at 2.625 px per dp is 342 dp: a short window, so the short layouts apply.
        assertEquals(342, layout.sizeClass.minHeightDp)
        assertTrue(layout.heightCompact)
        assertTrue(layout.shortEditor)
        assertFalse(layout.roomy)
    }

    @Test
    fun layoutsWithDifferentFoldsAreNotEqual() {
        val classes = WindowSizeClass(840, 700)
        assertNotEquals(AppLayout(classes), AppLayout(classes, book))
        assertNotEquals(AppLayout(classes, book), AppLayout(classes, tabletop))
        assertEquals(AppLayout(classes, book), AppLayout(classes, book.copy()))
    }
}
