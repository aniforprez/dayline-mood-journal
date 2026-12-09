package com.dayline.app.ui.calendar

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * The real Calendar swiped to a day it has never shown, on a paused clock, frame by frame: the month grid (every
 * cell with its entry count), the one selected cell, the stats and the header never vanish or show a value that is
 * not the shown month's, whatever the data's loading does between the frames.
 */
class CalendarSwipeGridTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)

    /** Entries (and a check-in on each) on several days of two months, some with more than one. */
    private val entriesPerDay =
        mapOf(
            LocalDate.of(2026, 10, 29) to 1,
            LocalDate.of(2026, 10, 30) to 2,
            LocalDate.of(2026, 10, 31) to 1,
            LocalDate.of(2026, 11, 1) to 3,
            LocalDate.of(2026, 11, 2) to 1,
            LocalDate.of(2026, 11, 10) to 1,
            LocalDate.of(2026, 11, 11) to 2,
            LocalDate.of(2026, 11, 12) to 1,
            LocalDate.of(2026, 11, 14) to 1,
            LONG_DAY to 14,
        )
    private val queryDelayMillis = AtomicLong(0)
    private lateinit var db: AppDatabase
    private lateinit var viewModel: CalendarViewModel

    /** What the screen shows of the month: the header, each cell's description, the selected cells, the stats. */
    private data class Frame(
        val label: String?,
        val cells: Map<String, String>,
        val selected: List<String>,
        val stats: List<String?>,
        /** Where the header, the stats and the grid sit: nothing in the list above the day moves. */
        val tops: List<Float?>,
        /** The days whose heading is on screen: never none, the section is never blank. */
        val headings: Int,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val queries = Executors.newSingleThreadExecutor()
        db =
            Room
                .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                // A phone's database answers a few frames late, not at once.
                .setQueryExecutor { task ->
                    queries.execute {
                        Thread.sleep(queryDelayMillis.get())
                        task.run()
                    }
                }.build()
        val repo = JournalRepository(db)
        runBlocking {
            entriesPerDay.forEach { (date, count) ->
                repeat(count) { repo.addEntry(date, LocalTime.of(9 + it, 0), "note $date $it") }
                repo.addCheckin(date, LocalTime.of(20, 0), level = 4)
            }
        }
        queryDelayMillis.set(QUERY_DELAY_MILLIS)
        viewModel = CalendarViewModel(repo, clock, firstDayOfWeek = DayOfWeek.MONDAY)
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                Surface {
                    CalendarRoute(
                        onOpenDay = {},
                        onOpenEntry = {},
                        onNewEntry = {},
                        onSelectedChange = {},
                        modifier = Modifier.size(360.dp, 840.dp),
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

    private fun tagged(prefix: String) =
        SemanticsMatcher("tag $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true }

    private fun snapshot(): Frame {
        val cells =
            rule
                .onAllNodes(tagged("calendarDay_"))
                .fetchSemanticsNodes()
                .associateBy { it.config[SemanticsProperties.TestTag].removePrefix("calendarDay_") }

        fun text(tag: String) =
            rule
                .onAllNodes(tagged(tag))
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.let { it.getOrNull(SemanticsProperties.Text)?.joinToString { t -> t.text } }
        return Frame(
            label = text("periodLabel"),
            cells = cells.mapValues { it.value.config[SemanticsProperties.ContentDescription].joinToString() },
            selected = cells.filterValues { it.config.getOrNull(SemanticsProperties.Selected) == true }.keys.sorted(),
            stats =
                listOf("stat_first", "stat_second").map { tag ->
                    rule
                        .onAllNodes(tagged(tag))
                        .fetchSemanticsNodes()
                        .firstOrNull()
                        ?.config
                        ?.getOrNull(SemanticsProperties.ContentDescription)
                        ?.joinToString()
                },
            tops =
                listOf("periodLabel", "stat_first", "calendarGrid").map { tag ->
                    rule
                        .onAllNodes(tagged(tag))
                        .fetchSemanticsNodes()
                        .firstOrNull()
                        ?.boundsInRoot
                        ?.top
                },
            headings =
                rule.onAllNodes(tagged("selectedDate")).fetchSemanticsNodes().count {
                    it.boundsInRoot.left < 360 * rule.density.density && it.boundsInRoot.right > 0f
                },
        )
    }

    private fun settleOn(day: LocalDate): Frame {
        rule.runOnUiThread { viewModel.showDay(day) }
        rule.waitUntil(LOAD_TIMEOUT_MILLIS) { snapshot().selected == listOf(day.toString()) }
        rule.waitForIdle()
        return snapshot()
    }

    private fun assertNoFlicker(
        from: LocalDate,
        left: Boolean,
    ) {
        val before = settleOn(from)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("selectedDayBlock").performTouchInput { if (left) swipeLeft() else swipeRight() }
        val frames = mutableListOf<Frame>()
        repeat(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            // Let the database's answers (on its own threads) reach the main thread between frames.
            runBlocking { delay(FRAME_WAIT_MILLIS) }
            rule.runOnIdle { }
            frames += snapshot()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val after = snapshot()
        val to = from.plusDays(if (left) 1 else -1)
        assertEquals("the swipe arrived", listOf(to.toString()), after.selected)
        assertTrue("the grid has a month of cells: ${before.cells.size}", before.cells.size >= 28)
        // The settled months are the truth: what each of them shows, once loaded, is the whole of it.
        val truth = listOf(before, after).associateBy { it.label }
        frames.forEachIndexed { i, frame ->
            val month = truth[frame.label]
            assertTrue("frame $i: no header or another month's: ${frame.label} (not ${truth.keys})", month != null)
            assertEquals("frame $i: the grid's cells", month!!.cells, frame.cells)
            assertTrue("frame $i: the day section is blank", frame.headings > 0)
            assertEquals("frame $i: the stats", month.stats, frame.stats)
            assertEquals("frame $i: header, stats and grid stay where they are", before.tops, frame.tops)
            assertEquals(
                "frame $i: one selected day, the one before the swipe lands and the new one after",
                1,
                frame.selected.size,
            )
            assertTrue(
                "frame $i: the selected day ${frame.selected} is neither $from nor $to",
                frame.selected.single() in setOf(from.toString(), to.toString()),
            )
        }
    }

    /**
     * With the list scrolled a little, swiping between a long day and a short one: until the swipe has landed, the
     * header, stats and grid do not move a pixel (the pager's height is not the tallest visible page's).
     */
    private fun assertGridStaysPutWhileSwiping(
        from: LocalDate,
        left: Boolean,
    ) {
        settleOn(from)
        rule.onNodeWithTag("calendarList").performTouchInput { swipeUp(startY = centerY, endY = centerY - 150f) }
        rule.waitForIdle()
        val baseline = snapshot().tops
        assertTrue("the list is scrolled: $baseline", baseline[2] != null)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("selectedDayBlock").performTouchInput { if (left) swipeLeft() else swipeRight() }
        val frames = mutableListOf<Frame>()
        repeat(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runBlocking { delay(FRAME_WAIT_MILLIS) }
            rule.runOnIdle { }
            frames += snapshot()
        }
        rule.mainClock.autoAdvance = true
        val before = frames.filter { it.selected == listOf(from.toString()) }
        assertTrue("some frames are before the swipe lands", before.isNotEmpty())
        before.forEachIndexed { i, frame -> assertEquals("frame $i: the grid moved", baseline, frame.tops) }
    }

    @Test
    fun aShortDayAfterReadingFarDownALongOneShowsItsStart() {
        settleOn(LONG_DAY)
        // Read down the long day until its heading has scrolled away under the top of the list.
        repeat(3) { rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() } }
        rule.waitForIdle()
        val listTop =
            rule
                .onNodeWithTag("calendarList")
                .fetchSemanticsNode()
                .boundsInRoot.top
        // Unclipped: boundsInRoot stops at the list's edge.
        val heading =
            rule
                .onNodeWithTag("selectedDate")
                .fetchSemanticsNode()
                .positionInRoot.y
        assertTrue("the long day's heading is scrolled away: $heading < $listTop", heading < listTop)
        rule.onNodeWithTag("selectedDayBlock").performTouchInput { swipeRight() }
        rule.waitUntil(LOAD_TIMEOUT_MILLIS) { snapshot().selected == listOf(LONG_DAY.minusDays(1).toString()) }
        rule.waitForIdle()
        val shown =
            rule
                .onAllNodes(tagged("selectedDate"))
                .fetchSemanticsNodes()
                // The page on screen: the pager keeps its neighbours composed beside it.
                .minBy { kotlin.math.abs(it.positionInRoot.x) }
                .positionInRoot.y
        assertTrue("the short day's heading is on screen: $shown >= $listTop", shown >= listTop)
    }

    @Test
    fun afterReadingFarDownALongDayTheNextDayStartsAtTheTopOfTheDayArea() {
        settleOn(LONG_DAY)
        repeat(3) { rule.onNodeWithTag("calendarList").performTouchInput { swipeUp() } }
        rule.waitForIdle()
        val readingTop =
            rule
                .onNodeWithTag("selectedDayBlock")
                .fetchSemanticsNode()
                .positionInRoot.y
        rule.onNodeWithTag("selectedDayBlock").performTouchInput { swipeRight() }
        rule.waitUntil(LOAD_TIMEOUT_MILLIS) { snapshot().selected == listOf(LONG_DAY.minusDays(1).toString()) }
        rule.waitForIdle()
        val blockTop =
            rule
                .onNodeWithTag("selectedDayBlock")
                .fetchSemanticsNode()
                .positionInRoot.y
        assertEquals("the top part stays as collapsed as it was", readingTop, blockTop, 0.5f)
        val heading =
            rule
                .onAllNodes(tagged("selectedDate"))
                .fetchSemanticsNodes()
                .minBy { kotlin.math.abs(it.positionInRoot.x) }
        val headingTop = heading.positionInRoot.y
        // The heading's own top padding is Spacing.Sm.
        val slack = 12 * rule.density.density
        assertTrue(
            "the heading $headingTop is at the top of the day area $blockTop",
            abs(headingTop - blockTop) < slack,
        )
        val scroll =
            rule
                .onAllNodes(tagged("calendarList"))
                .fetchSemanticsNodes()
                .minBy { kotlin.math.abs(it.positionInRoot.x) }
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
        assertEquals("the new day is not scrolled", 0f, scroll, 0.5f)
    }

    @Test
    fun swipingFromALongDayToAShortOneLeavesTheScrolledListWhereItIs() =
        assertGridStaysPutWhileSwiping(LONG_DAY, left = false)

    @Test
    fun swipingFromAShortDayToALongOneLeavesTheScrolledListWhereItIs() =
        assertGridStaysPutWhileSwiping(LONG_DAY.minusDays(1), left = true)

    @Test
    fun swipingBackOverTheStartOfTheMonthNeverBreaksTheGridHeaderOrStats() =
        assertNoFlicker(LocalDate.of(2026, 11, 1), left = false)

    @Test
    fun swipingForwardOverTheEndOfTheMonthNeverBreaksTheGridHeaderOrStats() =
        assertNoFlicker(LocalDate.of(2026, 10, 31), left = true)

    @Test
    fun swipingToTheNextDayOfTheMonthNeverBreaksTheGridHeaderOrStats() =
        assertNoFlicker(LocalDate.of(2026, 11, 10), left = true)

    @Test
    fun swipingToThePreviousDayOfTheMonthNeverBreaksTheGridHeaderOrStats() =
        assertNoFlicker(LocalDate.of(2026, 11, 11), left = false)

    private companion object {
        /** A day taller than the screen, beside a day of one entry. */
        val LONG_DAY: LocalDate = LocalDate.of(2026, 11, 15)
        const val LOAD_TIMEOUT_MILLIS = 5_000L
        const val FRAMES = 90
        const val FRAME_WAIT_MILLIS = 5L
        const val QUERY_DELAY_MILLIS = 120L
    }
}
