package com.dayline.app.ui.common

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** The window that carries a saved entry's flight never takes a touch: the screen below answers it at once. */
class EntryMorphOverlayTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val morph = EntryMorph(animationsEnabled = { true }, destinationShows = { true })
    private lateinit var scope: CoroutineScope
    private var taps = 0

    @Test
    fun aRealTapOnARowBelowReachesItWhileTheEntryIsInTheAir() {
        rule.setContent {
            scope = rememberCoroutineScope()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalEntryMorph provides morph) {
                    Box(Modifier.fillMaxSize()) {
                        Column {
                            Box(Modifier.fillMaxWidth().height(ROW_HEIGHT).entryCard(ENTRY_ID, Color.White))
                            Text(
                                "a row below",
                                Modifier
                                    .fillMaxWidth()
                                    .height(ROW_HEIGHT)
                                    .clickable { taps++ }
                                    .testTag("row"),
                            )
                        }
                        EntryMorphOverlay(morph)
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread {
            morph.sourceBounds = Rect(SOURCE_LEFT, SOURCE_TOP, SOURCE_RIGHT, SOURCE_BOTTOM)
            morph.sourceText = "Entry text"
        }
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { scope.launch { morph.fly(ENTRY_ID, LocalDate.now(), created = false) } }
        var frames = 0
        while (rule.onAllNodesWithTag("morphCard").fetchSemanticsNodes().isEmpty()) {
            check(frames++ < MAX_FRAMES) { "the flight never started" }
            rule.mainClock.advanceTimeByFrame()
        }
        // Half way: the flight's window is up, over the whole screen.
        repeat(MID_FLIGHT_FRAMES) { rule.mainClock.advanceTimeByFrame() }
        Thread.sleep(WINDOW_SETTLE_MILLIS)

        val row = rule.onNodeWithTag("row").fetchSemanticsNode()
        realTap(row.positionOnScreen + Offset(row.size.width / 2f, row.size.height / 2f))

        rule.runOnUiThread { assertTrue("still in the air", morph.flight != null) }
        rule.runOnUiThread { assertEquals("the row took the tap", 1, taps) }
        rule.mainClock.autoAdvance = true
    }

    /** A tap through the system's input dispatch, which picks the window under the finger, as a finger would. */
    private fun realTap(at: Offset) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = SystemClock.uptimeMillis()

        fun event(
            action: Int,
            time: Long,
        ) = MotionEvent.obtain(down, time, action, at.x, at.y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        automation.injectInputEvent(event(MotionEvent.ACTION_DOWN, down), true)
        automation.injectInputEvent(event(MotionEvent.ACTION_UP, down + TAP_MILLIS), true)
        Thread.sleep(WINDOW_SETTLE_MILLIS)
    }

    private companion object {
        const val ENTRY_ID = 1L
        val ROW_HEIGHT = 120.dp
        const val SOURCE_LEFT = 40f
        const val SOURCE_TOP = 1200f
        const val SOURCE_RIGHT = 1040f
        const val SOURCE_BOTTOM = 1600f
        const val MAX_FRAMES = 100
        const val MID_FLIGHT_FRAMES = 10
        const val WINDOW_SETTLE_MILLIS = 300L
        const val TAP_MILLIS = 50L
    }
}
