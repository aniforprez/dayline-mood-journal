package com.dayline.app.ui.calendar

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settle of the Calendar's collapsing top part against a finger that comes back during it. */
class TopCollapseTest {
    private val clock = BroadcastFrameClock()

    private suspend fun frame(millis: Long) {
        while (!clock.hasAwaiters) yield()
        clock.sendFrame(millis * NANOS_PER_MILLI)
    }

    @Test
    fun aDragDuringTheSettleStopsItInsteadOfFightingTheFinger() =
        runBlocking {
            val collapse = TopCollapse().apply { height = 100 }
            collapse.dragBy(-40f)
            assertEquals(40f, collapse.offset, 0f)
            val settling: Job = launch(clock) { collapse.settle() }

            frame(0)
            frame(75)
            val midway = collapse.offset
            assertTrue("the settle moves it towards fully shown", midway < 40f)

            // The finger is back: it moves the part 10 px up, and the settle must leave it there.
            collapse.dragBy(-10f)
            val dragged = collapse.offset
            assertEquals(midway + 10f, dragged, 0.001f)
            frame(150)
            settling.join()
            assertEquals(dragged, collapse.offset, 0f)
        }

    @Test
    fun aSettleWithNothingInTheWayEndsAtTheNearerEnd() =
        runBlocking {
            val collapse = TopCollapse().apply { height = 100 }
            collapse.dragBy(-70f)
            val settling = launch(clock) { collapse.settle() }
            frame(0)
            frame(200)
            settling.join()
            assertEquals(100f, collapse.offset, 0f)
        }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
