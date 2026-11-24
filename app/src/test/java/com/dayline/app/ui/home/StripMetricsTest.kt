package com.dayline.app.ui.home

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class StripMetricsTest {
    private val densities = listOf(1.0f, 1.5f, 1.75f, 2.0f, 2.25f, 2.625f, 2.75f, 3.0f, 3.5f, 4.0f)

    private fun px(
        dp: Float,
        density: Float,
    ) = (dp * density).roundToInt()

    @Test
    fun at360dpSevenCellsAndPaddingFitWithoutScrollingAtEveryDensity() {
        for (d in densities) {
            val width = px(360f, d)
            val m = stripMetrics(width, 7, Density(d))
            val cellPx = (m.cellWidth.value * d).roundToInt()
            val padPx = (m.padding.value * d).roundToInt()
            assertTrue("density $d: content ${7 * cellPx + 2 * padPx} > $width", 7 * cellPx + 2 * padPx <= width)
            assertTrue("density $d: cell ${m.cellWidth}", m.cellWidth.value >= 48f - 0.01f)
            assertEquals("density $d padding", 12f, m.padding.value, 0.5f)
        }
    }

    @Test
    fun below360dpCellsStayAtTheMinimumAndTheFullPaddingKeepsAndTheStripScrolls() {
        for (d in densities) {
            val width = px(320f, d)
            val m = stripMetrics(width, 7, Density(d))
            val cellPx = (m.cellWidth.value * d).roundToInt()
            val padPx = (m.padding.value * d).roundToInt()
            assertTrue("density $d: should overflow", 7 * cellPx + 2 * padPx > width)
            assertTrue("density $d: cell ${m.cellWidth}", m.cellWidth.value >= 48f - 0.01f)
            assertEquals("density $d padding", 12f, m.padding.value, 0.5f)
        }
    }

    @Test
    fun widerScreensShareTheSpaceBetweenThePaddings() {
        val d = 2.625f
        val width = px(412f, d)
        val m = stripMetrics(width, 7, Density(d))
        assertEquals((412f - 24f) / 7f, m.cellWidth.value, 0.5f)
        assertEquals(12f, m.padding.value, 0.5f)
    }
}
