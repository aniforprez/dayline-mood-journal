package com.dayline.app.ui.calendar

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * The real Calendar (real view model, real database) swiped on a paused clock, frame by frame: after a swipe is let
 * go, each frame shows the dragged day, the incoming day, or both while they slide, and the dragged day never comes
 * back once the incoming one is in place.
 */
class CalendarSwipeFlashTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private val days =
        listOf(
            LocalDate.of(2026, 10, 30),
            LocalDate.of(2026, 10, 31),
            LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 11, 2),
            LocalDate.of(2026, 11, 10),
            LocalDate.of(2026, 11, 11),
            LocalDate.of(2026, 11, 12),
        )
    private lateinit var db: AppDatabase
    private lateinit var viewModel: CalendarViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repo = JournalRepository(db)
        runBlocking { days.forEach { repo.addEntry(it, LocalTime.of(9, 0), note(it)) } }
        viewModel = CalendarViewModel(repo, clock, firstDayOfWeek = DayOfWeek.MONDAY)
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                Surface {
                    CalendarRoute(
                        onOpenDay = {},
                        onOpenEntry = {},
                        onNewEntry = {},
                        onSelectedChange = {},
                        modifier = Modifier.size(360.dp, 640.dp),
                        firstDay = DayOfWeek.MONDAY,
                        viewModel = viewModel,
                    )
                }
            }
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun note(date: LocalDate) = "note $date"

    /** The days whose entry is on screen right now. */
    private fun visibleDays(): Set<LocalDate> {
        val width = 360 * rule.density.density
        return days
            .filter { day ->
                rule.onAllNodesWithText(note(day)).fetchSemanticsNodes().any {
                    it.boundsInRoot.left < width && it.boundsInRoot.right > 0f
                }
            }.toSet()
    }

    private fun showAndWait(day: LocalDate) {
        rule.runOnUiThread { viewModel.showDay(day) }
        rule.waitUntil(
            LOAD_TIMEOUT_MILLIS,
        ) { rule.onAllNodesWithTag("calendarList").fetchSemanticsNodes().isNotEmpty() }
        repeat(4) { rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() } }
        rule.waitUntil(LOAD_TIMEOUT_MILLIS) { day in visibleDays() }
    }

    /** Drags [from] sideways past the threshold, lets go, and returns what each of the next frames showed. */
    private fun swipeFrames(
        from: LocalDate,
        left: Boolean,
    ): List<Set<LocalDate>> {
        showAndWait(from)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("selectedDayBlock").performTouchInput { if (left) swipeLeft() else swipeRight() }
        val frames = mutableListOf<Set<LocalDate>>()
        repeat(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            // Let the database's answers (on its own threads) reach the main thread between frames.
            runBlocking { delay(FRAME_WAIT_MILLIS) }
            rule.runOnIdle { }
            frames += visibleDays()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return frames
    }

    private fun assertNoFlash(
        frames: List<Set<LocalDate>>,
        from: LocalDate,
        to: LocalDate,
    ) {
        val arrived = frames.indexOfFirst { it == setOf(to) }
        val selected = (viewModel.state.value.body as? CalendarBody.Month)?.selected
        assertTrue("the new day never arrived (selected $selected): ${frames.distinct()}", arrived >= 0)
        frames.forEachIndexed { i, shown ->
            assertTrue("frame $i is blank: $frames", shown.isNotEmpty())
            assertTrue("frame $i shows another day: $shown in $frames", shown.all { it == from || it == to })
            if (i >= arrived) assertEquals("the old day is back at frame $i: $frames", setOf(to), shown)
        }
    }

    @Test
    fun swipingToTheNextDayNeverShowsTheOldDayAgain() {
        val from = LocalDate.of(2026, 11, 10)
        assertNoFlash(swipeFrames(from, left = true), from, from.plusDays(1))
    }

    @Test
    fun swipingToThePreviousDayNeverShowsTheOldDayAgain() {
        val from = LocalDate.of(2026, 11, 11)
        assertNoFlash(swipeFrames(from, left = false), from, from.minusDays(1))
    }

    @Test
    fun swipingBackOverTheStartOfTheMonthNeverShowsTheOldDayAgain() {
        val from = LocalDate.of(2026, 11, 1)
        assertNoFlash(swipeFrames(from, left = false), from, from.minusDays(1))
    }

    @Test
    fun swipingForwardOverTheEndOfTheMonthNeverShowsTheOldDayAgain() {
        val from = LocalDate.of(2026, 10, 31)
        assertNoFlash(swipeFrames(from, left = true), from, from.plusDays(1))
    }

    private companion object {
        const val LOAD_TIMEOUT_MILLIS = 5_000L
        const val FRAMES = 45
        const val FRAME_WAIT_MILLIS = 5L
    }
}
