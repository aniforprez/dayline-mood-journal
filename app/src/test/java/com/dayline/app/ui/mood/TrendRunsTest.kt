package com.dayline.app.ui.mood

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendRunsTest {
    @Test
    fun gapsSplitTheLevelsIntoRuns() {
        val runs = trendRuns(listOf(1, 2, null, 3, null, null, 4, 5))
        assertEquals(listOf(listOf(1, 2), listOf(3), listOf(4, 5)), runs.map { it.levels })
        // Each run knows where it starts, so a point sits on its own day.
        assertEquals(listOf(0, 3, 6), runs.map { it.startIndex })
    }

    @Test
    fun aMonthWithNoMoodHasNoRuns() {
        assertTrue(trendRuns(List(30) { null }).isEmpty())
        assertTrue(trendRuns(emptyList()).isEmpty())
    }

    @Test
    fun aFullMonthIsOneRun() {
        val runs = trendRuns(List(30) { 3 })
        assertEquals(1, runs.size)
        assertEquals(30, runs.single().levels.size)
    }

    @Test
    fun leadingAndTrailingGapsAreDropped() {
        val runs = trendRuns(listOf(null, 4, null))
        assertEquals(listOf(listOf(4)), runs.map { it.levels })
        assertEquals(1, runs.single().startIndex)
    }
}
