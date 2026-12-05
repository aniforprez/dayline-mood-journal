package com.dayline.app.ui.home

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.abs

/** The face tap flies into the timeline: the real view model and database, the clock stepped by hand. */
class FaceFlightTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var viewModel: HomeViewModel
    private var flights: FaceFlights? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = JournalRepository(db)
        runBlocking { repo.saveEntry(null, today, LocalTime.of(8, 0), "Slept well.", CheckinChoice.None) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun show(
        order: TimelineOrder = TimelineOrder.OLDEST_FIRST,
        animations: Boolean = true,
        reportWrite: Boolean = true,
    ) {
        rule.runOnUiThread { viewModel = HomeViewModel(repo, clock, flowOf(order)) }
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides { animations }) {
                    FaceFlightHost(Modifier.size(360.dp, 640.dp)) {
                        flights = LocalFaceFlights.current
                        val state by viewModel.state.collectAsStateWithLifecycle()
                        HomeContent(
                            state = state,
                            confirmations = viewModel.confirmations,
                            pendingDeletions = emptyList(),
                            onSelectDay = {},
                            // As HomeRoute does: the face flies once the check-in is written.
                            onCheckIn = { level ->
                                // With [reportWrite] off the write is never reported: a node that appears before
                                // that report (Room can be first) must still be hidden from its first frame.
                                viewModel.checkIn(level) { id -> if (reportWrite) flights?.checkInAdded(id, level) }
                            },
                            onUndo = {},
                            actions = TimelineActions(),
                            onUndoDelete = {},
                            onDismissDelete = {},
                            onSearch = {},
                        )
                    }
                }
            }
        }
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithTag("timelineEntry").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    /** Steps the paused clock a frame at a time, giving the database its real time, until [done]. */
    private fun stepUntil(done: () -> Boolean) {
        var frames = 0
        while (!done()) {
            check(frames++ < MAX_FRAMES) { "gave up waiting" }
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(REAL_PAUSE_MILLIS)
        }
    }

    private fun flying() = rule.onAllNodesWithTag("flyingFace").fetchSemanticsNodes()

    private val newNodeMatcher = hasTestTag("timelineNode") and hasAnyAncestor(hasTestTag("timelineCheckin"))

    private fun newNode(): SemanticsNodeInteraction = rule.onNode(newNodeMatcher, useUnmergedTree = true)

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun assertWithin(
        expected: Rect,
        actual: Rect,
        pixels: Float,
    ) {
        val message = "expected $expected but was $actual"
        assertTrue(message, abs(expected.left - actual.left) <= pixels && abs(expected.top - actual.top) <= pixels)
        assertTrue(message, abs(expected.width - actual.width) <= pixels)
        assertTrue(message, abs(expected.height - actual.height) <= pixels)
    }

    private fun checkins() = runBlocking { repo.checkinsFor(today).first() }

    /** What every run ends with, animated or not: one check-in row whose node is shown, and no flying face. */
    private fun assertEndState() {
        rule.onAllNodesWithTag("timelineCheckin").assertCountEquals(1)
        newNode().assertExists()
        rule.onAllNodesWithTag("flyingFace").assertCountEquals(0)
        assertEquals(1, checkins().size)
        assertFalse(flights!!.isFlying(checkins().single().id))
        assertFalse(newNode().fetchSemanticsNode().config[NodeHiddenForFlight])
    }

    @Test
    fun theNewNodeIsHiddenFromItsFirstFrameEvenBeforeTheWriteIsReportedAndShowsOnLanding() {
        show(reportWrite = false)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()

        // The first frame in which the new node exists at all.
        stepUntil { rule.onAllNodes(newNodeMatcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val id = checkins().single().id
        assertTrue("hidden on its first frame", newNode().fetchSemanticsNode().config[NodeHiddenForFlight])
        assertTrue(flights!!.isFlying(id))

        // The write is reported late: nothing changes, the face lands and the node shows.
        flights!!.checkInAdded(id, 4)
        stepUntil { flying().isEmpty() && !flights!!.isFlying(id) }
        assertEndState()
    }

    @Test
    fun theFlownFaceStartsOnTheTappedFaceAndLandsOnTheNewNode() {
        show()
        rule.mainClock.autoAdvance = false
        val tapped = bounds(rule.onNodeWithTag("nowFace4", useUnmergedTree = true))
        rule.onNodeWithContentDescription("Check in: Good").performClick()

        stepUntil { flying().isNotEmpty() }
        assertWithin(tapped, bounds(rule.onNodeWithTag("flyingFace")), START_TOLERANCE_PX)
        assertTrue(flights!!.isFlying(checkins().single().id))

        var last = bounds(rule.onNodeWithTag("flyingFace"))
        while (flying().isNotEmpty()) {
            last = bounds(rule.onNodeWithTag("flyingFace"))
            rule.mainClock.advanceTimeByFrame()
        }
        assertWithin(bounds(newNode()), last, LANDING_TOLERANCE_PX)
        assertEndState()
    }

    @Test
    fun theFlownFaceIsTheDrawnFaceOfTheMoodNotText() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        stepUntil { flying().isNotEmpty() }
        val image = rule.onNodeWithTag("flyingFace").captureToImage().toPixelMap()
        val face = MoodLevels.of(4)!!.face
        // 7 of the 24 grid units left of the centre: on the disc, clear of the eyes and the mouth.
        val unit = image.width / FACE_GRID
        val disc = image[(FACE_DISC_PROBE_X * unit).toInt(), image.height / 2]
        val distance =
            abs(face.disc.red - disc.red) + abs(face.disc.green - disc.green) + abs(face.disc.blue - disc.blue)
        assertTrue("the flying face's disc is ${face.disc} but was $disc", distance < FACE_COLOUR_TOLERANCE)
    }

    @Test
    fun theCheckinIsWrittenBeforeTheFlightsFirstFrame() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        stepUntil { flying().isNotEmpty() }
        assertEquals(1, checkins().size)
        assertEquals(4, checkins().single().level)
    }

    @Test
    fun theFlightTakesBetween300And450Milliseconds() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        stepUntil { flying().isNotEmpty() }
        var frames = 0
        while (flying().isNotEmpty()) {
            rule.mainClock.advanceTimeByFrame()
            frames++
        }
        val millis = frames * FRAME_MILLIS
        assertTrue("flight took $millis ms", millis in FLIGHT_MIN_MILLIS..FLIGHT_MAX_MILLIS)
    }

    @Test
    fun aSecondTapMidFlightStartsItsOwnFlightAndNothingBlocksInput() {
        show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        stepUntil { flying().isNotEmpty() }
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        rule.onNodeWithContentDescription("Check in: Low").performClick()
        stepUntil { flying().size == 2 }
        stepUntil { flying().isEmpty() }
        rule.onAllNodesWithTag("timelineCheckin").assertCountEquals(2)
        assertEquals(setOf(2, 4), checkins().map { it.level }.toSet())
    }

    @Test
    fun withNewestFirstTheFaceStillLandsOnTheNode() {
        show(order = TimelineOrder.NEWEST_FIRST)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Great").performClick()
        stepUntil { flying().isNotEmpty() }
        var last = bounds(rule.onNodeWithTag("flyingFace"))
        while (flying().isNotEmpty()) {
            last = bounds(rule.onNodeWithTag("flyingFace"))
            rule.mainClock.advanceTimeByFrame()
        }
        assertWithin(bounds(newNode()), last, LANDING_TOLERANCE_PX)
        assertEndState()
    }

    @Test
    fun withAnimationsOffNoOverlayIsEverComposedAndTheEndStateIsTheSame() {
        show(animations = false)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        stepUntil {
            rule.onAllNodesWithTag("flyingFace").assertCountEquals(0)
            rule.onAllNodesWithTag("timelineCheckin").fetchSemanticsNodes().isNotEmpty()
        }
        // A few more frames: the face must not appear late, either.
        repeat(AFTER_FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            rule.onAllNodesWithTag("flyingFace").assertCountEquals(0)
        }
        assertEndState()
    }

    @Test
    fun aNodeThatNeverAppearsCancelsTheFlightInsteadOfHangingForever() {
        show()
        rule.mainClock.autoAdvance = false
        val controller = flights!!
        // A check-in that is not on the timeline, as if it had scrolled off and was never composed.
        controller.faceTapped(4, Rect(0f, 0f, FACE_PX, FACE_PX))
        controller.checkInAdded(MISSING_ID, 4)
        assertTrue(controller.isFlying(MISSING_ID))
        rule.onAllNodesWithTag("flyingFace").assertCountEquals(0)
        var millis = 0L
        while (controller.isFlying(MISSING_ID) && millis < Motion.NODE_WAIT_MILLIS * 2) {
            rule.mainClock.advanceTimeByFrame()
            millis += FRAME_MILLIS
        }
        assertFalse(controller.isFlying(MISSING_ID))
        rule.onAllNodesWithTag("flyingFace").assertCountEquals(0)
        assertNotNull(flights)
    }

    @Test
    fun nothingIsRecordedForAFaceWhenAnimationsAreOff() {
        show(animations = false)
        val controller = flights!!
        controller.faceTapped(4, Rect(0f, 0f, FACE_PX, FACE_PX))
        controller.checkInAdded(MISSING_ID, 4)
        assertFalse(controller.isFlying(MISSING_ID))
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val MAX_FRAMES = 2_000
        const val REAL_PAUSE_MILLIS = 5L
        const val FRAME_MILLIS = 16L
        const val FLIGHT_MIN_MILLIS = 300L
        const val FLIGHT_MAX_MILLIS = 450L + 3 * FRAME_MILLIS
        const val FACE_GRID = 24f
        const val FACE_DISC_PROBE_X = 5f
        const val FACE_COLOUR_TOLERANCE = 0.06f
        const val START_TOLERANCE_PX = 4f
        const val LANDING_TOLERANCE_PX = 1f
        const val AFTER_FRAMES = 40
        const val MISSING_ID = 9_999L
        const val FACE_PX = 100f
    }
}
