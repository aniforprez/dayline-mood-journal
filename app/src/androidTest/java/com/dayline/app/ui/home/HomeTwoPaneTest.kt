package com.dayline.app.ui.home

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.window.core.layout.WindowSizeClass
import com.dayline.app.data.CheckinChoice
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.common.LocalAnimationsEnabled
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.navigation.AppLayout
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * Home in a wide window (a phone on its side, 800 x 360): the date header and week strip in a fixed left pane, the
 * day pager and its timeline on the right. The layout is built from the forced size here, because the adaptive
 * library reports the real window's height.
 */
class HomeTwoPaneTest {
    @get:Rule
    val rule = createComposeRule()

    private val monday = LocalDate.of(2026, 11, 23)
    private val tuesday = monday.plusDays(1)
    private val today = monday.plusDays(2)

    private val landscape = DpSize(800.dp, 360.dp)
    private val portrait = DpSize(411.dp, 900.dp)

    private fun entry(
        id: Long,
        date: LocalDate,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
    ) = DayItem.EntryItem(EntryEntity(id, date, time, text, Instant.EPOCH, Instant.EPOCH), null)

    private var days: Map<LocalDate, List<DayItem>> =
        mapOf(
            tuesday to listOf(entry(2, tuesday, "Tuesday lunch")),
            today to listOf(entry(1, today, "Morning walk")),
        )

    private var selected by mutableStateOf(today)
    private val selections = mutableListOf<LocalDate>()

    private fun state(): HomeUi {
        val week = (0..6L).map { monday.plusDays(it) }
        return HomeUi(
            week =
                week.map { date ->
                    DayOverview(date, days[date].orEmpty().size, null, isExplicit = false, isFuture = date > today)
                },
            items = days[selected].orEmpty(),
            todayDate = today,
            loaded = true,
            selectedDate = selected,
            itemsByDate = week.filter { it <= today }.associateWith { days[it].orEmpty() },
        )
    }

    private var forcedDensity = 1f

    private fun layoutFor(size: DpSize) =
        AppLayout(WindowSizeClass(size.width.value.toInt(), size.height.value.toInt()))

    private fun show(size: DpSize = landscape) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    // A forced size scales the density, so pixels are converted with the density the screen sees.
                    forcedDensity = LocalDensity.current.density
                    CompositionLocalProvider(LocalAppLayout provides layoutFor(size)) {
                        HomeContent(
                            state = state(),
                            confirmations = emptyFlow(),
                            pendingDeletions = emptyList(),
                            onSelectDay = {
                                selections += it
                                selected = it
                            },
                            onCheckIn = {},
                            onUndo = {},
                            actions = TimelineActions(),
                            onUndoDelete = {},
                            onDismissDelete = {},
                            onSearch = {},
                            modifier = Modifier.size(size),
                        )
                    }
                }
            }
        }
    }

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun headerText(text: String) = rule.onNodeWithText(text, useUnmergedTree = true)

    @Test
    fun bothPanesAreShownSideBySideAndTheHeaderAndStripFitTheSide() {
        show()
        rule.onNodeWithTag("homeSidePane").assertIsDisplayed()
        rule.onNodeWithTag("homeDay").assertIsDisplayed()
        val side = bounds(rule.onNodeWithTag("homeSidePane"))
        val day = bounds(rule.onNodeWithTag("homeDay"))
        val strip = bounds(rule.onNodeWithTag("weekStrip"))
        val header = bounds(headerText("Wednesday"))
        val density = forcedDensity
        assertTrue("side pane is on the left: $side, $day", side.right <= day.left + 1f)
        assertTrue("side pane at most 360 dp wide: $side", side.width <= 360f * density + 1f)
        assertTrue("the timeline pane gets the rest: $day", day.width >= 360f * density)
        assertEquals("both panes use the full height", side.height, day.height, 1f)
        assertTrue(
            "header inside the side pane: $header in $side",
            header.left >= side.left && header.right <= side.right,
        )
        assertTrue("strip inside the side pane: $strip in $side", strip.left >= side.left && strip.right <= side.right)
        assertTrue("header above the strip", header.bottom <= strip.top)
        assertTrue("strip is shown whole: $strip in $side", strip.bottom <= side.bottom && header.top >= side.top)
        rule.onNodeWithText("Morning walk").assertIsDisplayed()
        assertTrue("the entry is in the right pane", bounds(rule.onNodeWithText("Morning walk")).left >= day.left)
    }

    @Test
    fun aLongPressOnADayInTheSidePaneOpensTheDayMoodDrawer() {
        show()
        rule.onAllNodesWithTag("weekDay")[1].performTouchInput { longClick() }
        rule.onNodeWithTag("quickMoodSheet").assertIsDisplayed()
        val locale =
            androidx.test.platform.app.InstrumentationRegistry
                .getInstrumentation()
                .targetContext.resources.configuration.locales[0]
        rule.onNodeWithText(dayMoodTitle(java.time.LocalDate.of(2026, 11, 24), locale)).assertIsDisplayed()
        assertTrue("a long press must not select the day", selections.isEmpty())
    }

    @Test
    fun theHeaderStaysPutWhileTheTimelineScrolls() {
        days =
            mapOf(
                today to
                    (1L..30L).map {
                        entry(
                            it,
                            today,
                            "Entry number $it",
                            LocalTime.of(0, 0).plusMinutes(it * 20),
                        )
                    },
            )
        show()
        rule.waitForIdle()
        val before = bounds(headerText("Wednesday"))
        val stripBefore = bounds(rule.onNodeWithTag("weekStrip"))
        rule.onNodeWithTag("homeList").performScrollToIndex(0)
        rule.waitForIdle()
        rule.onNodeWithText("Entry number 1").assertIsDisplayed()
        rule.onNodeWithTag("homeList").performScrollToIndex(25)
        rule.waitForIdle()
        rule.onNodeWithText("Entry number 1").assertIsNotDisplayed()
        headerText("Wednesday").assertIsDisplayed()
        assertEquals(before, bounds(headerText("Wednesday")))
        assertEquals(stripBefore, bounds(rule.onNodeWithTag("weekStrip")))
        assertTrue(
            "the timeline fills the height",
            bounds(rule.onNodeWithTag("homeList")).height >= 340f * forcedDensity,
        )
    }

    private fun swipeDay(right: Boolean) {
        rule.onNodeWithTag("homeDay").performTouchInput { if (right) swipeRight() else swipeLeft() }
        rule.waitForIdle()
    }

    @Test
    fun aSwipeInTheRightPaneChangesTheDayAndTheLeftHeaderAndStripFollow() {
        show()
        headerText("Wednesday").assertIsDisplayed()
        swipeDay(right = true)
        assertEquals(listOf(tuesday), selections)
        headerText("24").assertIsDisplayed()
        headerText("Tuesday").assertIsDisplayed()
        val side = bounds(rule.onNodeWithTag("homeSidePane"))
        assertTrue("the header is still in the left pane", bounds(headerText("Tuesday")).right <= side.right)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[1].assertIsSelected()
        // No swipe past today.
        swipeDay(right = false)
        swipeDay(right = false)
        assertEquals(listOf(tuesday, today), selections)
    }

    @Test
    fun aStripTapSelectsTheDayAndTheNowPromptIsOnTodayOnly() {
        show()
        rule.onNodeWithText("How are you feeling now?").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[1].performClick()
        rule.waitForIdle()
        assertEquals(listOf(tuesday), selections)
        rule.onNodeWithText("Tuesday lunch").assertIsDisplayed()
        rule.onNodeWithText("How are you feeling now?").assertDoesNotExist()
        headerText("Tuesday").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Nothing on this day").assertIsDisplayed()
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("How are you feeling now?").assertIsDisplayed()
    }

    @Test
    fun theDayAreaKeepsItsLabelAndPreviousAndNextDayActions() {
        show()
        val node = rule.onNodeWithTag("homeDay").fetchSemanticsNode()
        val label = node.config[SemanticsProperties.ContentDescription].single()
        assertTrue("timeline label names the day: $label", label.contains("November 25"))
        val actions = node.config[SemanticsActions.CustomActions]
        assertEquals(listOf("Previous day"), actions.map(CustomAccessibilityAction::label))
        rule.runOnUiThread { actions.single().action() }
        rule.waitForIdle()
        assertEquals(listOf(tuesday), selections)
        headerText("Tuesday").assertIsDisplayed()
    }

    @Test
    fun aPortraitPhoneHasNoSidePane() {
        show(portrait)
        rule.onNodeWithTag("homeSidePane").assertDoesNotExist()
        rule.onNodeWithTag("homeDay").assertIsDisplayed()
        val strip = bounds(rule.onNodeWithTag("weekStrip"))
        assertTrue("the strip spans the width: $strip", strip.width >= 400f * forcedDensity)
    }
}

/** FaceFlight with the real view model and database in a 800 x 360 window: the face lands on today's timeline. */
class HomeTwoPaneFaceFlightTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    @org.junit.Before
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

    private fun showWide() {
        lateinit var viewModel: HomeViewModel
        var flights: FaceFlights? = null
        rule.runOnUiThread { viewModel = HomeViewModel(repo, clock, flowOf(TimelineOrder.OLDEST_FIRST)) }
        val size = DpSize(800.dp, 360.dp)
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    CompositionLocalProvider(
                        LocalAnimationsEnabled provides { true },
                        LocalAppLayout provides AppLayout(WindowSizeClass(800, 360)),
                    ) {
                        FaceFlightHost(Modifier.size(size)) {
                            flights = LocalFaceFlights.current
                            val state by viewModel.state.collectAsStateWithLifecycle()
                            HomeContent(
                                state = state,
                                confirmations = viewModel.confirmations,
                                pendingDeletions = emptyList(),
                                onSelectDay = {},
                                onCheckIn = { level ->
                                    viewModel.checkIn(level) { id -> flights?.checkInAdded(id, level) }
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
        }
        rule.waitUntil(TIMEOUT_MILLIS) { rule.onAllNodesWithTag("timelineEntry").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    @Test
    fun theFaceFliesAcrossTheWindowAndLandsOnTheNewNodeInTheRightPane() {
        showWide()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Check in: Good").performClick()

        var frames = 0

        fun flying() = rule.onAllNodesWithTag("flyingFace").fetchSemanticsNodes()
        while (flying().isEmpty()) {
            check(frames++ < MAX_FRAMES) { "no face took off" }
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(REAL_PAUSE_MILLIS)
        }
        var last = flying().single().boundsInRoot
        while (flying().isNotEmpty()) {
            last = flying().single().boundsInRoot
            rule.mainClock.advanceTimeByFrame()
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val node =
            rule
                .onAllNodesWithTag("timelineNode", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .last()
                .boundsInRoot
        assertTrue("landed on the new node: $last vs $node", abs(last.center.x - node.center.x) < LANDING_PX)
        assertTrue("landed on the new node: $last vs $node", abs(last.center.y - node.center.y) < LANDING_PX)
        val day = rule.onNodeWithTag("homeDay").fetchSemanticsNode().boundsInRoot
        assertTrue("the new node is in the right pane: $node in $day", node.left >= day.left && node.right <= day.right)
        assertEquals(1, runBlocking { repo.checkinsFor(today).first() }.size)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val MAX_FRAMES = 600
        const val REAL_PAUSE_MILLIS = 5L
        const val LANDING_PX = 12f
    }
}
