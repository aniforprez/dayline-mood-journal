package com.dayline.app.ui.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.center
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The one-pane Month's layout: a drag moves the day under the top part without measuring the day again, and at rest
 * the day is exactly as tall as what is visible, so its list scrolls to its last row.
 */
class CollapsingTopLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val collapse = TopCollapse()
    private var dayMeasures = 0
    private var dayHeight = 0
    private lateinit var scope: CoroutineScope

    private val density get() = rule.density.density
    private val total get() = (640 * density).toInt()

    private fun show(
        minRest: Int = 0,
        topHeight: Dp = 300.dp,
        rows: Int = 0,
    ) {
        rule.setContent {
            scope = rememberCoroutineScope()
            collapse.scope = scope
            Box(Modifier.size(360.dp, 640.dp)) {
                CollapsingTopLayout(
                    collapse = collapse,
                    minRest = minRest,
                    modifier = Modifier.fillMaxSize().nestedScroll(collapse.connection).trackPointers(collapse),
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
                        ) {
                            if (rows > 0) {
                                LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                                    items(rows) { Box(Modifier.fillMaxWidth().height(ROW_HEIGHT).testTag("row$it")) }
                                }
                            }
                        }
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

    private fun dragBy(dy: Float) {
        rule.runOnUiThread { collapse.dragBy(dy) }
        rule.waitForIdle()
    }

    @Test
    fun aDragFrameMovesTheDayWithoutMeasuringItAgain() {
        show()
        val before = dayTop()
        val full = collapse.height.toFloat()
        // The first frame of the drag switches the day to the full height, once.
        dragBy(-full / DRAG_FRAMES)
        val measuresAfterStart = dayMeasures
        repeat(DRAG_FRAMES - 1) { dragBy(-full / DRAG_FRAMES) }
        assertTrue("the top part is away: ${collapse.offset} of $full", collapse.offset >= full - 0.5f)
        assertEquals("the day moved up by the top part's height", before - full, dayTop(), 1f)
        assertEquals("the day was measured again during the drag", measuresAfterStart, dayMeasures)
    }

    @Test
    fun atRestTheDayIsMeasuredAtWhatIsVisible() {
        show()
        assertFalse(collapse.moving)
        assertEquals((total - 300 * density).toDouble(), dayHeight.toDouble(), 1.0)
    }

    @Test
    fun whileTheTopPartMovesTheDayIsMeasuredAtTheFullHeight() {
        show()
        dragBy(-(40 * density))
        assertTrue(collapse.moving)
        assertEquals(total, dayHeight)
    }

    @Test
    fun afterTheSettleTheDayIsMeasuredAtWhatIsVisibleAgain() {
        show()
        // Dragged a little, then let go: it settles back to fully shown.
        dragBy(-(40 * density))
        rule.runOnUiThread { scope.launch { collapse.settle() } }
        rule.waitForIdle()
        assertFalse(collapse.moving)
        assertEquals(0f, collapse.offset, 0.5f)
        assertEquals((total - 300 * density).toDouble(), dayHeight.toDouble(), 1.0)
    }

    @Test
    fun theDayKeepsItsRoomWhenTheTopPartIsTallerThanTheScreenAllows() {
        val minRest = (200 * density).toInt()
        show(minRest, topHeight = 600.dp)
        assertEquals("the day starts no lower than the least room allows", (total - minRest).toFloat(), dayTop(), 1f)
        assertEquals(minRest, dayHeight)
    }

    @Test
    fun withTheTopPartShownADayTallerThanWhatIsVisibleScrollsToItsLastRow() {
        // 12 rows of 40dp: more than the 340dp the top part leaves, less than the 640dp of the whole area.
        show(rows = 12)
        rule.onNodeWithTag("list").performScrollToNode(hasTestTag("row11"))
        rule.onNodeWithTag("row11").assertIsDisplayed()
    }

    @Test
    fun aScrollThroughNestedScrollWithNoFlingSettlesByItselfAfterAMoment() {
        show(rows = 12)
        // A mouse wheel, the keyboard or a screen reader's scroll action: scroll events and no fling.
        rule.runOnUiThread {
            collapse.connection.onPreScroll(
                Offset(0f, -(100 * density)),
                NestedScrollSource.UserInput,
            )
        }
        assertTrue(collapse.moving)
        rule.waitUntil(SETTLE_WAIT_MILLIS) { !collapse.moving }
        rule.waitForIdle()
        val full = collapse.height.toFloat()
        assertTrue("fully open or shut: ${collapse.offset} of $full", collapse.offset == 0f || collapse.offset == full)
        val shown = if (collapse.offset == 0f) full else 0f
        assertEquals((total - shown).toDouble(), dayHeight.toDouble(), 1.0)
    }

    @Test
    fun aFingerThatRestsMidScrollKeepsTheTopPartWhereItIsAndItSettlesAfterTheRelease() {
        show(rows = 12)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("list").performTouchInput {
            down(center)
            moveBy(Offset(0f, -60 * density), delayMillis = 50)
        }
        rule.mainClock.advanceTimeBy(100)
        assertTrue("the finger moved the top part", collapse.moving)
        val held = collapse.offset
        assertTrue("part way: $held of ${collapse.height}", held > 0f && held < collapse.height)
        // The finger rests for far longer than the quiet settle.
        rule.mainClock.advanceTimeBy(300)
        assertTrue("it settled under a resting finger", collapse.moving)
        assertEquals(held, collapse.offset, 0f)
        rule.onNodeWithTag("list").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(600)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertFalse(collapse.moving)
        val full = collapse.height.toFloat()
        assertTrue("fully open or shut: ${collapse.offset} of $full", collapse.offset == 0f || collapse.offset == full)
    }

    @Test
    fun afterADragAndItsSettleTheListStillScrollsToItsLastRow() {
        show(rows = 12)
        dragBy(-(40 * density))
        rule.runOnUiThread { scope.launch { collapse.settle() } }
        rule.waitForIdle()
        assertFalse(collapse.moving)
        rule.onNodeWithTag("list").performScrollToNode(hasTestTag("row11"))
        rule.onNodeWithTag("row11").assertIsDisplayed()
    }

    private companion object {
        const val SETTLE_WAIT_MILLIS = 5_000L
        const val DRAG_FRAMES = 6
        val ROW_HEIGHT = 40.dp
    }
}
