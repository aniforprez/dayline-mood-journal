package com.dayline.app.ui.mood

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendPointsTest {
    @Test
    fun theHighestLevelIsAtTheTopAndTheLowestAtTheBottom() {
        val runs = trendPoints(listOf(5, 1, 3), width = 20f, height = 40f)
        // y grows downwards on screen: level 5 is y = 0, level 1 is y = height, level 3 is in the middle.
        assertEquals(listOf(listOf(Offset(0f, 0f), Offset(10f, 40f), Offset(20f, 20f))), runs)
    }

    @Test
    fun aRisingMoodGoesUpTheScreen() {
        val points = trendPoints(listOf(2, 4), width = 10f, height = 40f).single()
        assertTrue("2 -> 4 must move up: $points", points[1].y < points[0].y)
    }

    @Test
    fun xIsTheIndexOverTheLastIndexSoDaysSitOnTheirOwnPlace() {
        val points = trendPoints(List(5) { 3 }, width = 40f, height = 40f).single()
        assertEquals(listOf(0f, 10f, 20f, 30f, 40f), points.map { it.x })
    }

    @Test
    fun aGapBreaksTheLineAndKeepsTheDaysAfterItInPlace() {
        val runs = trendPoints(listOf(1, 5, null, 3), width = 30f, height = 40f)
        // Two runs, never one joined across the gap; the day after the gap is at index 3, not 2.
        assertEquals(
            listOf(
                listOf(Offset(0f, 40f), Offset(10f, 0f)),
                listOf(Offset(30f, 20f)),
            ),
            runs,
        )
    }

    @Test
    fun aSingleDayInTheMonthIsCentered() {
        assertEquals(listOf(listOf(Offset(15f, 0f))), trendPoints(listOf(5), width = 30f, height = 40f))
    }

    @Test
    fun aTapIsMappedToTheNearestDayAndStaysInRange() {
        // Five days over 40: the days sit at 0, 10, 20, 30 and 40.
        assertEquals(0, trendIndexAt(3f, count = 5, width = 40f))
        assertEquals(1, trendIndexAt(6f, count = 5, width = 40f))
        assertEquals(4, trendIndexAt(39f, count = 5, width = 40f))
        assertEquals(0, trendIndexAt(-8f, count = 5, width = 40f))
        assertEquals(4, trendIndexAt(90f, count = 5, width = 40f))
        assertEquals(0, trendIndexAt(5f, count = 1, width = 40f))
    }

    @Test
    fun aLabelIsCenteredUnderItsDayButNeverHangsPastThePlot() {
        // Plot 100 wide with 4 of dot radius around it: the canvas spans -4..104.
        assertEquals(40f, trendLabelX(centerX = 50f, labelWidth = 20f, plotWidth = 100f, radius = 4f), 0.001f)
        // The first and the last label are pulled in to the canvas edges.
        assertEquals(-4f, trendLabelX(centerX = 0f, labelWidth = 20f, plotWidth = 100f, radius = 4f), 0.001f)
        assertEquals(84f, trendLabelX(centerX = 100f, labelWidth = 20f, plotWidth = 100f, radius = 4f), 0.001f)
    }

    @Test
    fun noMoodAtAllHasNoPoints() {
        assertTrue(trendPoints(List(30) { null }, width = 30f, height = 40f).isEmpty())
    }
}
