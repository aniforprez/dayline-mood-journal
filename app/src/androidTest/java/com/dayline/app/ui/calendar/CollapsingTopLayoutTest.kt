package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The one-pane Month's layout: a drag moves the day under the top part without measuring the day again. */
class CollapsingTopLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val collapse = TopCollapse()
    private var dayMeasures = 0
    private var dayHeight = 0

    private fun show(
        minRest: Int = 0,
        topHeight: Dp = 300.dp,
    ) {
        rule.setContent {
            Box(Modifier.size(360.dp, 640.dp)) {
                CollapsingTopLayout(
                    collapse = collapse,
                    minRest = minRest,
                    modifier = Modifier.fillMaxSize(),
                    top = { Box(Modifier.fillMaxWidth().height(topHeight).testTag("top")) },
                    day = {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .testTag("day")
                                .layout { measurable, constraints ->
                                    dayMeasures++
                                    val placeable = measurable.measure(constraints)
                                    dayHeight = placeable.height
                                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                                },
                        )
                    },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun dayTop(): Float {
        var y = 0f
        rule
            .onNodeWithTag("day")
            .fetchSemanticsNode()
            .layoutInfo.coordinates
            .let { y = it.positionInRoot().y }
        return y
    }

    @Test
    fun aDragFrameMovesTheDayWithoutMeasuringItAgain() {
        show()
        val before = dayTop()
        val measuresBefore = dayMeasures
        val full = collapse.height.toFloat()
        repeat(DRAG_FRAMES) {
            rule.runOnUiThread { collapse.dragBy(-full / DRAG_FRAMES) }
            rule.waitForIdle()
        }
        assertTrue("the top part is away: ${collapse.offset} of $full", collapse.offset >= full - 0.5f)
        assertEquals("the day moved up by the top part's height", before - full, dayTop(), 1f)
        assertEquals("the day was measured again during the drag", measuresBefore, dayMeasures)
    }

    @Test
    fun theDayIsMeasuredAtTheFullHeightWhateverTheTopPartShows() {
        show()
        assertEquals(
            rule
                .onNodeWithTag("day")
                .fetchSemanticsNode()
                .layoutInfo.height,
            dayHeight,
        )
        assertEquals((640 * rule.density.density).toInt(), dayHeight)
    }

    @Test
    fun theDayKeepsItsRoomWhenTheTopPartIsTallerThanTheScreenAllows() {
        val minRest = (200 * rule.density.density).toInt()
        show(minRest, topHeight = 600.dp)
        val total = (640 * rule.density.density).toInt()
        assertEquals("the day starts no lower than the least room allows", (total - minRest).toFloat(), dayTop(), 1f)
    }

    private companion object {
        const val DRAG_FRAMES = 6
    }
}
