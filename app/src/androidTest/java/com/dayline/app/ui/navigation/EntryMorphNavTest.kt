package com.dayline.app.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.common.LocalEntryMorph
import com.dayline.app.ui.common.Motion
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.day.timelineItems
import com.dayline.app.ui.editor.EditorSession
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.editor.SavedEntry
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import android.graphics.Color as AndroidColor

/**
 * The save morph with the real timeline cards on the screen under the drawer: it runs only for a card that is
 * composed and visible (or arrives within the wait, for a new entry), and otherwise the drawer just slides away.
 */
class EntryMorphNavTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 11, 23)
    private val otherDay = LocalDate.of(2026, 11, 20)
    private lateinit var navController: NavHostController
    private val morphs = mutableListOf<Long>()
    private var homeItems by mutableStateOf<List<DayItem>>(emptyList())
    private var dayItems by mutableStateOf<List<DayItem>>(emptyList())
    private var calendarItems by mutableStateOf<List<DayItem>>(emptyList())
    private var calendarShown by mutableStateOf(false)
    private var saveAs = SavedEntry(42, today)
    private var sourceColor = Color.White

    private fun card(
        id: Long,
        date: LocalDate,
    ): DayItem =
        DayItem.EntryItem(
            EntryEntity(id, date, LocalTime.of(8, 0).plusMinutes(id), "Entry number $id", Instant.EPOCH, Instant.EPOCH),
            null,
        )

    private fun start(animations: Boolean = true) {
        val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
        rule.setContent {
            navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                CompositionLocalProvider(LocalAnimationsEnabled provides { animations }) {
                    NavGraph(
                        navController = navController,
                        clock = clock,
                        onEntryMorph = { morphs += it },
                        home = { _, onOpenEntry, _ ->
                            Column {
                                Button(onClick = { onOpenEntry(42) }) { Text("open entry") }
                                Button(onClick = { onOpenEntry(NEW_ID) }) { Text("open other entry") }
                                Cards(homeItems, "homeCards")
                            }
                        },
                        calendar = { onOpenDay, onOpenEntry, _, onSelectedChange ->
                            Column {
                                Button(
                                    onClick = {
                                        calendarShown = true
                                        onSelectedChange(otherDay)
                                    },
                                ) { Text("select day") }
                                Button(onClick = { onOpenEntry(7) }) { Text("calendar open entry") }
                                Button(onClick = { onOpenDay(otherDay) }) { Text("calendar open day") }
                                Cards(if (calendarShown) calendarItems else emptyList(), "calendarCards")
                            }
                        },
                        day = { date, _, onOpenEntry, _ ->
                            Column {
                                Text("day $date")
                                Button(onClick = { onOpenEntry(42) }) { Text("open entry on day") }
                                Cards(dayItems, "dayCards")
                            }
                        },
                        editor = { session -> FakeEditor(session) },
                    )
                }
            }
        }
    }

    /** An editor that reports what the real one reports about its text container, and saves on a button. */
    @Composable
    private fun FakeEditor(session: EditorSession) {
        val scope = rememberCoroutineScope()
        val morph = LocalEntryMorph.current
        SideEffect {
            morph?.sourceBounds = Rect(SOURCE_LEFT, SOURCE_TOP, SOURCE_RIGHT, SOURCE_BOTTOM)
            morph?.sourceText = "Entry text"
            morph?.sourceTime = "8:00 AM"
            morph?.sourceColor = sourceColor
        }
        LaunchedEffect(session.closeRequests) {
            session.closeRequests.collect { session.onClose() }
        }
        Column {
            Text(if (session.target is EditorTarget.New) "editor new" else "editor entry")
            Button(
                onClick = {
                    scope.launch {
                        session.onSaved(saveAs)
                        session.onClose()
                    }
                },
            ) { Text("save entry") }
        }
    }

    @Suppress("UnstableCollections") // A test list of a few cards.
    @Composable
    private fun Cards(
        items: List<DayItem>,
        tag: String,
    ) {
        val timeFormat = rememberTimeFormatter()
        LazyColumn(Modifier.height(CARDS_HEIGHT).testTag(tag)) {
            timelineItems(items, timeFormat, TimelineActions(), moodColors = false)
        }
    }

    private fun save(entry: SavedEntry) {
        saveAs = entry
        rule.onNodeWithText("save entry").performClick()
    }

    private fun assertDrawerClosed() {
        rule.waitForIdle()
        rule.onNodeWithText("save entry").assertDoesNotExist()
    }

    @Test
    fun aVisibleCardOnHomeMorphsWhenItsEntryIsSaved() {
        homeItems = listOf(card(42, today))
        start()
        rule.onNodeWithText("open entry").performClick()
        save(SavedEntry(42, today))
        assertDrawerClosed()
        assertEquals(listOf(42L), morphs)
    }

    @Test
    fun theFlownCardStartsAtTheTextContainerAndLandsOnTheRealCardWithinOnePixel() {
        homeItems = listOf(card(42, today))
        start()
        rule.onNodeWithText("open entry").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        saveAs = SavedEntry(42, today)
        rule.onNodeWithText("save entry").performClick()

        stepUntil { rule.onAllNodesWithTag("morphCard").fetchSemanticsNodes().isNotEmpty() }
        val first = bounds("morphCard")
        assertEquals(SOURCE_LEFT, first.left, START_TOLERANCE_PX)
        assertEquals(SOURCE_TOP, first.top, START_TOLERANCE_PX)

        var last = first
        var frames = 0
        while (rule.onAllNodesWithTag("morphCard").fetchSemanticsNodes().isNotEmpty()) {
            last = bounds("morphCard")
            rule.mainClock.advanceTimeByFrame()
            check(frames++ < MAX_FRAMES) { "the flight never ended" }
        }
        val card = bounds("entryCard")
        assertEquals(card.left, last.left, 1f)
        assertEquals(card.top, last.top, 1f)
        assertEquals(card.width, last.width, 1f)
        assertEquals(card.height, last.height, 1f)
        // 300 to 450 ms, at 16 ms a frame.
        assertTrue("the flight took $frames frames", frames * FRAME_MILLIS in FLIGHT_MIN..FLIGHT_MAX)
    }

    @Test
    fun theEntryLiftsOffOnTopOfTheSheetAndTravelsToItsCardWithoutAJump() {
        homeItems = listOf(card(42, today))
        sourceColor = LIFT_OFF_COLOR
        start()
        rule.onNodeWithText("open entry").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        saveAs = SavedEntry(42, today)
        rule.onNodeWithText("save entry").performClick()
        stepUntil { rule.onAllNodesWithTag("morphCard").fetchSemanticsNodes().isNotEmpty() }
        rule.mainClock.advanceTimeByFrame()
        Thread.sleep(SCREEN_SETTLE_MILLIS)

        // On the screen as it is shown (all windows), the sheet still up: where the text container was, the box is
        // seen, in its own colour, not the sheet.
        assertTrue("the sheet is still up", rule.onAllNodesWithText("save entry").fetchSemanticsNodes().isNotEmpty())
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val pixel =
            shot.getPixel(((SOURCE_LEFT + SOURCE_RIGHT) / 2).toInt(), ((SOURCE_TOP + SOURCE_BOTTOM) / 2).toInt())
        val magenta =
            AndroidColor.red(pixel) > COLOR_HIGH &&
                AndroidColor.green(pixel) < COLOR_LOW &&
                AndroidColor.blue(pixel) > COLOR_HIGH
        assertTrue("the box is drawn above the sheet: ${Integer.toHexString(pixel)}", magenta)

        // Then it keeps going to the card, whichever window the sheet is in by then: never back, never a jump.
        val tops = mutableListOf<Float>()
        var frames = 0
        while (rule.onAllNodesWithTag("morphCard").fetchSemanticsNodes().isNotEmpty()) {
            tops += bounds("morphCard").top
            rule.mainClock.advanceTimeByFrame()
            check(frames++ < MAX_FRAMES) { "the flight never ended" }
        }
        rule.mainClock.autoAdvance = true
        val distance = tops.first() - tops.last()
        assertTrue("it travels up to the card: $tops", distance > 0f)
        assertTrue("it never goes back: $tops", tops.zipWithNext().all { (a, b) -> b <= a + 1f })
        assertTrue(
            "no jump: $tops",
            tops.zipWithNext().all { (a, b) -> a - b <= distance * MAX_STEP_SHARE + 1f },
        )
        rule.onNodeWithText("save entry").assertDoesNotExist()
    }

    @Test
    fun aCardScrolledOutOfTheListIsNotThereToMorphSoTheDrawerSlides() {
        homeItems = (1L..FILLER_ENTRIES).map { card(it + FILLER_BASE, today) } + card(42, today)
        start()
        rule.onNodeWithText("open entry").performClick()
        save(SavedEntry(42, today))
        assertDrawerClosed()
        assertEquals(emptyList<Long>(), morphs)
    }

    @Test
    fun aNewEntrysCardThatArrivesWithinTheWaitMorphs() {
        start()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        save(SavedEntry(NEW_ID, today, created = true))
        rule.mainClock.advanceTimeBy(CARD_ARRIVES_AFTER_MILLIS)
        rule.runOnUiThread { homeItems = listOf(card(NEW_ID, today)) }
        rule.mainClock.advanceTimeBy(Motion.CARD_WAIT_MILLIS)
        rule.mainClock.autoAdvance = true
        assertDrawerClosed()
        assertEquals(listOf(NEW_ID), morphs)
    }

    @Test
    fun aNewEntrysCardThatNeverArrivesGivesUpAfterTheWaitAndTheDrawerSlides() {
        start()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        save(SavedEntry(NEW_ID, today, created = true))
        rule.mainClock.advanceTimeBy(Motion.CARD_WAIT_MILLIS * 2)
        rule.mainClock.autoAdvance = true
        assertDrawerClosed()
        assertEquals(emptyList<Long>(), morphs)
    }

    @Test
    fun anEntryOnAnotherDayIsNotWaitedForAndNeverMorphsOnHome() {
        homeItems = listOf(card(42, today))
        start()
        rule.onNodeWithText("open entry").performClick()
        save(SavedEntry(42, otherDay))
        assertDrawerClosed()
        assertEquals(emptyList<Long>(), morphs)
    }

    @Test
    fun onADayOnlyThatDaysVisibleCardMorphs() {
        dayItems = listOf(card(42, otherDay))
        start()
        navigateToDay()
        rule.onNodeWithText("open entry on day").performClick()
        save(SavedEntry(99, otherDay))
        assertDrawerClosed()
        assertEquals(emptyList<Long>(), morphs)
        rule.onNodeWithText("open entry on day").performClick()
        save(SavedEntry(42, otherDay))
        assertDrawerClosed()
        assertEquals(listOf(42L), morphs)
    }

    @Test
    fun onTheCalendarTheSelectedDaysVisibleCardMorphsAndAnUnselectedOneDoesNot() {
        calendarItems = listOf(card(7, otherDay))
        start()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("calendar open entry").performClick()
        save(SavedEntry(7, otherDay))
        assertDrawerClosed()
        // No day selected on the Calendar: its list shows nothing, so nothing morphs.
        assertEquals(emptyList<Long>(), morphs)
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithText("calendar open entry").performClick()
        save(SavedEntry(7, otherDay))
        assertDrawerClosed()
        assertEquals(listOf(7L), morphs)
    }

    @Test
    fun withAnimationsOffNothingMorphsAndTheEndStateIsTheSame() {
        homeItems = listOf(card(42, today))
        start(animations = false)
        rule.onNodeWithText("open entry").performClick()
        save(SavedEntry(42, today))
        assertDrawerClosed()
        assertEquals(emptyList<Long>(), morphs)
        assertEquals(Routes.HOME, rule.runOnIdle { navController.currentBackStackEntry?.destination?.route })
        rule.onNodeWithText("Entry number 42").assertExists()
    }

    private fun stepUntil(done: () -> Boolean) {
        var frames = 0
        while (!done()) {
            check(frames++ < MAX_FRAMES) { "gave up waiting" }
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(REAL_PAUSE_MILLIS)
        }
    }

    /** On the screen: the flying box and the card are in two windows, whose roots are not at the same place. */
    private fun bounds(tag: String): Rect {
        val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
        return Rect(node.positionOnScreen, Size(node.size.width.toFloat(), node.size.height.toFloat()))
    }

    private fun navigateToDay() {
        rule.runOnUiThread { navController.navigate(Routes.day(otherDay)) }
        rule.waitForIdle()
    }

    private companion object {
        val CARDS_HEIGHT = 300.dp
        const val NEW_ID = 77L
        const val FILLER_ENTRIES = 40L
        const val FILLER_BASE = 100L
        const val CARD_ARRIVES_AFTER_MILLIS = 100L
        const val SOURCE_LEFT = 40f
        const val SOURCE_TOP = 900f
        const val SOURCE_RIGHT = 1040f
        const val SOURCE_BOTTOM = 1400f
        const val START_TOLERANCE_PX = 8f
        const val MAX_FRAMES = 600
        const val REAL_PAUSE_MILLIS = 5L
        const val FRAME_MILLIS = 16L
        const val FLIGHT_MIN = 300L
        const val FLIGHT_MAX = 450L + 3 * FRAME_MILLIS
        const val SCREEN_SETTLE_MILLIS = 300L
        val LIFT_OFF_COLOR = Color(0xFFFF00FF)
        const val COLOR_HIGH = 200
        const val COLOR_LOW = 80
        const val MAX_STEP_SHARE = 0.2f
    }
}
