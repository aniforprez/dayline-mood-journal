package com.dayline.app.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChild
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DeletedItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.moodPaletteFor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

class HomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val moodNames = listOf("Very low", "Low", "Okay", "Good", "Great")

    private fun week(
        counts: List<Int> = List(7) { 0 },
        moods: List<Int?> = List(7) { null },
    ): List<DayOverview> =
        counts.mapIndexed { i, count ->
            DayOverview(today.minusDays(6L - i), count, moods[i], isExplicit = false)
        }

    private fun entry(
        id: Long,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
        mood: Int? = null,
    ) = DayItem.EntryItem(EntryEntity(id, today, time, text, Instant.EPOCH, Instant.EPOCH), mood)

    private fun checkinRow(
        id: Long,
        level: Int,
        time: LocalTime,
    ) = DayItem.MoodCheckinItem(id, level, time, null)

    private fun ui(
        week: List<DayOverview> = week(),
        items: List<DayItem> = emptyList(),
        order: TimelineOrder = TimelineOrder.OLDEST_FIRST,
        loaded: Boolean = true,
    ) = HomeUi(week, items, today, order, loaded)

    /** What the view model holds: tests change it to play a check-in, a new entry, a delete or an Undo. */
    private var liveState by mutableStateOf(ui())

    private fun show(
        state: HomeUi = ui(),
        confirmations: Flow<CheckInConfirmation> = emptyFlow(),
        onSelectDay: (LocalDate) -> Unit = {},
        onCheckIn: (Int) -> Unit = {},
        onUndo: (Long) -> Unit = {},
        actions: TimelineActions = TimelineActions(),
        onUndoDelete: (DeletedItem) -> Unit = {},
        onDismissDelete: (DeletedItem) -> Unit = {},
        onSearch: () -> Unit = {},
        modifier: Modifier = Modifier,
    ) {
        liveState = state
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                capturedScheme =
                    Scheme(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.primaryContainer)
                HomeContent(
                    state = liveState,
                    confirmations = confirmations,
                    pendingDeletions = pending,
                    onSelectDay = onSelectDay,
                    onCheckIn = onCheckIn,
                    onUndo = onUndo,
                    actions = actions,
                    onUndoDelete = onUndoDelete,
                    onDismissDelete = onDismissDelete,
                    onSearch = onSearch,
                    modifier = modifier,
                )
            }
        }
    }

    @Test
    fun theSearchButtonIsInTheHeaderAndOpensSearch() {
        var searches = 0
        show(onSearch = { searches++ })
        rule.onNodeWithContentDescription("Search").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithContentDescription("Search").performClick()
        assertEquals(1, searches)
    }

    /** The header is one merged heading; its parts are looked up in the unmerged tree. */
    private fun headerText(text: String) = rule.onNodeWithText(text, useUnmergedTree = true)

    @Test
    fun theHeaderLeadsWithABigDayNumberBesideTheWeekdayAndMonth() {
        show(modifier = Modifier.size(360.dp, 640.dp))
        // 2026-11-23 is a Monday.
        val number = headerText("23").assertIsDisplayed().getUnclippedBoundsInRoot()
        val weekday = headerText("Monday").assertIsDisplayed().getUnclippedBoundsInRoot()
        val month = headerText("November 2026").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(weekday.left >= number.right)
        assertTrue(month.top >= weekday.bottom - 1.dp)
        // It replaces the old "Today" title and date line.
        rule.onNodeWithText("Today").assertDoesNotExist()
        rule.onNodeWithText("Monday, November 23, 2026").assertDoesNotExist()
        // The big number is the big type: 64sp.
        assertTrue("number is ${number.height}", number.height >= 60.dp)
    }

    @Test
    fun theHeaderIsOneHeadingThatTalkBackReadsAsTodayWithTheFullDate() {
        show()
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        rule.onNode(hasContentDescription("Today, Monday, November 23, 2026") and heading).assertExists()
    }

    @Test
    fun searchSitsOnTheRightOfTheHeaderRow() {
        show(modifier = Modifier.size(360.dp, 640.dp))
        val search = rule.onNodeWithContentDescription("Search").getUnclippedBoundsInRoot()
        val number = headerText("23").getUnclippedBoundsInRoot()
        assertTrue(search.left > number.right)
        // The icon is on the screen's 16dp margin: the 48dp button ends 4dp short of the edge.
        assertEquals(360f - 4f, search.right.value, 0.5f)
        // And level with the day number, in the same row.
        assertTrue(search.top < number.bottom)
    }

    @Test
    fun theHeaderStillFitsAt320dpAndFontScale2AndScrollsWithTheList() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    HomeContent(
                        state = ui(items = listOf(entry(1, "Slept well."), entry(2, "Lunch.", LocalTime.of(12, 0)))),
                        confirmations = emptyFlow(),
                        pendingDeletions = emptyList(),
                        onSelectDay = {},
                        onCheckIn = {},
                        onUndo = {},
                        actions = TimelineActions(),
                        onUndoDelete = {},
                        onDismissDelete = {},
                        onSearch = {},
                        modifier = Modifier.size(320.dp, 480.dp),
                    )
                }
            }
        }
        val list = rule.onNodeWithTag("homeList")
        // The list opens at the bottom, so the header is not on screen until it is scrolled to.
        list.performScrollToNode(hasText("23") or hasContentDescription("Today, ", substring = true))
        val number = headerText("23").assertIsDisplayed().getUnclippedBoundsInRoot()
        val weekday = headerText("Monday").assertIsDisplayed().getUnclippedBoundsInRoot()
        val search = rule.onNodeWithContentDescription("Search").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("weekday ${weekday.right} runs into search ${search.left}", weekday.right <= search.left)
        assertTrue(number.right <= weekday.left)
        // Only the big number stops growing (64sp at 1.3 times); the weekday scales with the font (its 26sp line is
        // 31dp at 1.3 times and 45dp at 2 times, where Android's font scaling is not linear).
        assertTrue("number is ${number.height}", number.height <= 84.dp)
        assertTrue("weekday is ${weekday.height}", weekday.height >= 40.dp)
        assertTrue(search.right <= 320.dp)
        assertTrue(weekday.left >= 0.dp)
    }

    @Test
    fun todaysCellInTheStripIsTintedWithTheDayMood() {
        val moods = listOf(null, null, null, null, null, 2, 4)
        show(ui(week = week(moods = moods)), modifier = Modifier.size(360.dp, 640.dp))
        val palette = moodPaletteFor(dark = false)
        assertSame(palette.of(4).soft, highlightPixel(6), "today with a mood")
        // Another day's cell has no tint of its own, whatever its mood.
        assertSame(capturedScheme.background, highlightPixel(5), "yesterday")
    }

    @Test
    fun todaysCellKeepsTheDefaultTintWithoutADayMood() {
        show(ui(), modifier = Modifier.size(360.dp, 640.dp))
        assertSame(capturedScheme.primaryContainer, highlightPixel(6), "today without a mood")
    }

    private class Scheme(
        val background: Color,
        val primaryContainer: Color,
    )

    /** The colours of the theme the last [show] drew with. */
    private var capturedScheme = Scheme(Color.Unspecified, Color.Unspecified)

    /** The colour of a cell's highlight at its left edge, level with its middle, clear of its content. */
    private fun highlightPixel(index: Int): Color {
        val highlight =
            rule.onAllNodes(hasTestTag("dayHighlight"), useUnmergedTree = true)[index].getUnclippedBoundsInRoot()
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        val x = ((highlight.left.value + 4f) * density).toInt()
        val y = ((highlight.top.value + highlight.bottom.value) / 2 * density).toInt()
        return image[x, y]
    }

    private fun assertSame(
        expected: Color,
        actual: Color,
        message: String,
    ) {
        val distance =
            abs(expected.red - actual.red) + abs(expected.green - actual.green) + abs(expected.blue - actual.blue)
        assertTrue("$message: expected $expected but was $actual", distance < 0.06f)
    }

    /** What the view model holds: read by the screen, changed by Undo and by a snackbar timing out. */
    private var pending by mutableStateOf(emptyList<DeletedItem>())

    @Test
    fun stripShowsSevenDays() {
        show()
        rule.onAllNodesWithTag("weekDay").assertCountEquals(7)
    }

    @Test
    fun daysAfterTodayArePlainCellsWithoutAClickThatSayNotYet() {
        // Mon 23 to Sun 29 November 2026, today is the Wednesday: Thursday onwards is the future.
        val monday = LocalDate.of(2026, 11, 23)
        val week =
            (0..6L).map { i ->
                val date = monday.plusDays(i)
                if (i > 2) {
                    DayOverview(date, 0, null, isExplicit = false, isFuture = true)
                } else {
                    DayOverview(date, 2, 4, isExplicit = false)
                }
            }
        val clicked = mutableListOf<LocalDate>()
        show(HomeUi(week, emptyList(), monday.plusDays(2)), onSelectDay = { clicked += it })
        val days = rule.onAllNodesWithTag("weekDay")
        repeat(3) { days[it].assertHasClickAction() }
        days[2].performClick()
        assertEquals(listOf(monday.plusDays(2)), clicked)
        clicked.clear()
        (3..6).forEach { i ->
            days[i].assertHasNoClickAction()
            days[i].assert(hasContentDescription("not yet", substring = true))
            days[i].performClick()
        }
        assertTrue("a future day was clicked: $clicked", clicked.isEmpty())
        // No pips on the future days: the three days up to today have two each.
        rule.onAllNodes(hasTestTag("pip"), useUnmergedTree = true).assertCountEquals(6)
        // Today keeps its description with the mood and the entries.
        days[2].assert(hasContentDescription("Today, ", substring = true))
        days[2].assert(hasContentDescription("Good mood, 2 entries", substring = true))
    }

    private fun assertStripDaysAtLeast48dpAtWidth(width: Int) {
        show(ui(week = week(counts = List(7) { 3 })), modifier = Modifier.size(width.dp, 640.dp))
        val days = rule.onAllNodesWithTag("weekDay")
        days.assertCountEquals(7)
        repeat(7) { days[it].assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp) }
        days[6].assertIsDisplayed() // today is visible without scrolling
        val strip = rule.onNodeWithTag("weekStrip").getUnclippedBoundsInRoot()
        assertTrue(days[6].getUnclippedBoundsInRoot().right <= strip.right + 0.5.dp)

        // The painted highlight is inset 4dp inside the tap target, so it never touches the screen edge.
        val cell = days[6].getUnclippedBoundsInRoot()
        val highlights = rule.onAllNodes(hasTestTag("dayHighlight"), useUnmergedTree = true)
        val highlight = highlights[6].getUnclippedBoundsInRoot()
        assertEquals(4f, (highlight.left - cell.left).value, 0.5f)
        assertEquals(4f, (cell.right - highlight.right).value, 0.5f)
        assertTrue(strip.right - highlight.right >= 3.5.dp)
        // Two pips and the plus still fit inside it.
        val pips = rule.onAllNodes(hasTestTag("pip"), useUnmergedTree = true)
        val bounds =
            listOf(pips[12], pips[13], rule.onAllNodes(hasTestTag("pipPlus"), useUnmergedTree = true)[6])
                .map { it.getUnclippedBoundsInRoot() }
        bounds.forEach { assertTrue(it.left >= highlight.left && it.right <= highlight.right) }
    }

    @Test
    fun stripDaysAreAtLeast48dpWideAt320dp() = assertStripDaysAtLeast48dpAtWidth(320)

    @Test
    fun stripDaysAreAtLeast48dpWideAt360dp() = assertStripDaysAtLeast48dpAtWidth(360)

    @Test
    fun stripScrollsHorizontallyWhenSevenTargetsDoNotFit() {
        show(modifier = Modifier.size(320.dp, 640.dp))
        val strip = rule.onNodeWithTag("weekStrip")
        val first = rule.onAllNodesWithTag("weekDay")[0]
        val today = rule.onAllNodesWithTag("weekDay")[6]
        // Opens scrolled to today: the first day is off the left edge and today ends 12dp (the end padding,
        // part of the scrolled content) short of the right edge.
        assertTrue(first.getUnclippedBoundsInRoot().left < strip.getUnclippedBoundsInRoot().left)
        assertEquals(12f, (strip.getUnclippedBoundsInRoot().right - today.getUnclippedBoundsInRoot().right).value, 0.5f)
        strip.performTouchInput { swipeRight() }
        rule.waitForIdle()
        // Scrolled back to the start: the first day is 12dp in, so the padding scrolls with the content.
        assertEquals(12f, (first.getUnclippedBoundsInRoot().left - strip.getUnclippedBoundsInRoot().left).value, 0.5f)
    }

    @Test
    fun at360dpTheStripFitsWithoutScrollingAnd12dpPaddingEitherSide() {
        show(modifier = Modifier.size(360.dp, 640.dp))
        val strip = rule.onNodeWithTag("weekStrip")
        val first = rule.onAllNodesWithTag("weekDay")[0]
        val last = rule.onAllNodesWithTag("weekDay")[6]

        fun insets() =
            strip.getUnclippedBoundsInRoot().let { s ->
                (first.getUnclippedBoundsInRoot().left - s.left).value to
                    (s.right - last.getUnclippedBoundsInRoot().right).value
            }
        assertEquals(12f, insets().first, 0.5f)
        assertEquals(12f, insets().second, 0.5f)
        repeat(7) { rule.onAllNodesWithTag("weekDay")[it].assertWidthIsAtLeast(48.dp) }
        strip.performTouchInput { swipeLeft() }
        strip.performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(12f, insets().first, 0.5f) // nothing scrolled
        assertEquals(12f, insets().second, 0.5f)
    }

    private fun assertStripFitsAt360dpWithDensity(density: Float) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    HomeContent(
                        ui(),
                        emptyFlow(),
                        emptyList(),
                        {},
                        {},
                        {},
                        TimelineActions(),
                        {},
                        {},
                        {},
                        Modifier.size(360.dp, 640.dp),
                    )
                }
            }
        }
        val strip = rule.onNodeWithTag("weekStrip").getUnclippedBoundsInRoot()
        val first = rule.onAllNodesWithTag("weekDay")[0].getUnclippedBoundsInRoot()
        assertEquals("density $density", 12f, (first.left - strip.left).value, 0.5f)
        repeat(7) { rule.onAllNodesWithTag("weekDay")[it].assertWidthIsAtLeast(48.dp) }
    }

    @Test
    fun at360dpTheStripStillFitsAtDensity1_75() = assertStripFitsAt360dpWithDensity(1.75f)

    @Test
    fun at360dpTheStripStillFitsAtDensity2_625() = assertStripFitsAt360dpWithDensity(2.625f)

    @Test
    fun at360dpTheStripStillFitsAtDensity2_75() = assertStripFitsAt360dpWithDensity(2.75f)

    @Test
    fun at360dpTheStripStillFitsAtDensity3_0() = assertStripFitsAt360dpWithDensity(3.0f)

    @Test
    fun tappingADayEmitsItsDate() {
        val emitted = mutableListOf<LocalDate>()
        show(onSelectDay = { emitted += it })
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        assertEquals(listOf(today.minusDays(4)), emitted)
    }

    @Test
    fun everyStripDayDescribesItsDateMoodAndEntryCount() {
        show(ui(week = week(counts = listOf(0, 1, 2, 3, 4, 5, 2), moods = listOf(null, 1, 2, 3, 4, 5, 4))))
        val days = rule.onAllNodesWithTag("weekDay")
        days[6].assert(hasContentDescription("Today, ", substring = true))
        days[6].assert(hasContentDescription("Good mood, 2 entries", substring = true))
        days[1].assert(hasContentDescription("Very low mood, 1 entry", substring = true))
        days[0].assert(hasContentDescription("no mood, 0 entries", substring = true))
    }

    @Test
    fun pipsAreOneTwoThenTwoWithAPlusForThreeOrMoreAndAFaintOneForEmptyDays() {
        show(ui(week = week(counts = listOf(0, 1, 2, 3, 4, 5, 10))))
        rule
            .onAllNodes(hasTestTag("pip"), useUnmergedTree = true)
            .assertCountEquals(1 + 1 + 2 + 2 + 2 + 2 + 2)
        rule.onAllNodes(hasTestTag("pipPlus"), useUnmergedTree = true).assertCountEquals(4)
    }

    @Test
    fun emptyStateShowsWhenThereAreNoCheckinsAndNoEntries() {
        show()
        rule.onNodeWithText("Nothing yet today").assertIsDisplayed()
    }

    @Test
    fun entriesReplaceTheEmptyState() {
        show(ui(items = listOf(entry(1, "Slept well."))))
        rule.onNodeWithText("Slept well.").assertIsDisplayed()
        rule.onAllNodesWithTag("emptyState").assertCountEquals(0)
    }

    @Test
    fun aCheckinAloneAlsoReplacesTheEmptyState() {
        show(ui(items = listOf(checkinRow(1, 4, LocalTime.of(7, 0)))))
        rule.onAllNodesWithTag("emptyState").assertCountEquals(0)
        rule.onAllNodesWithTag("timelineCheckin").assertCountEquals(1)
    }

    @Test
    fun theTimelineKeepsItsOrderAndShowsTheLinkedMoodOnTheCard() {
        show(
            ui(
                items =
                    listOf(
                        checkinRow(1, 2, LocalTime.of(7, 0)),
                        entry(2, "Lunch.", LocalTime.of(12, 0), mood = 5),
                    ),
            ),
        )
        val checkin = rule.onAllNodesWithTag("timelineCheckin")[0].getUnclippedBoundsInRoot()
        val entry = rule.onAllNodesWithTag("timelineEntry")[0].getUnclippedBoundsInRoot()
        assertTrue(checkin.top < entry.top)
        rule.onNodeWithContentDescription("Great", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun tappingAnEntryOpensItAndLongPressOffersDelete() {
        val opened = mutableListOf<Long>()
        val deleted = mutableListOf<DayItem>()
        val item = entry(7, "Slept well.")
        show(ui(items = listOf(item)), actions = TimelineActions({ opened += it }, { deleted += it }))

        rule.onNodeWithText("Slept well.").performClick()
        assertEquals(listOf(7L), opened)

        rule.onNodeWithText("Slept well.").performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf<DayItem>(item), deleted)
    }

    @Test
    fun deleteIsAlsoAnAccessibilityAction() {
        val deleted = mutableListOf<DayItem>()
        val row = checkinRow(3, 4, LocalTime.of(7, 0))
        show(ui(items = listOf(row)), actions = TimelineActions(onDelete = { deleted += it }))

        val node = rule.onNodeWithTag("timelineCheckin").onChild().fetchSemanticsNode()
        val delete = node.config[SemanticsActions.CustomActions].first { it.label == "Delete" }
        rule.runOnUiThread { delete.action() }
        // The action asks first, like a long press; only the answer deletes.
        assertTrue(deleted.isEmpty())
        rule.onNodeWithText("Delete this check-in?").assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf<DayItem>(row), deleted)
    }

    private fun scrollPosition(tag: String): Float =
        rule
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()

    @Test
    fun aSnackbarFloatsOverTheListWithoutResizingOrScrollingIt() {
        val items = (1..20).map { entry(it.toLong(), "Entry $it", LocalTime.of(0, 0).plusMinutes(it * 30L)) }
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        show(
            ui(items = items),
            confirmations = confirmations,
            onCheckIn = { confirmations.tryEmit(CheckInConfirmation(1, it, LocalTime.of(20, 0))) },
            modifier = Modifier.size(360.dp, 640.dp),
        )
        rule.waitForIdle()
        val height = rule.onNodeWithTag("homeList").getUnclippedBoundsInRoot().height
        val scrolled = scrollPosition("homeList")
        assertTrue("the list opens at the bottom: $scrolled", scrolled > 0f)

        rule.onNodeWithContentDescription("Check in: Great").performClick()
        rule.onNodeWithText("Checked in: Great, at", substring = true).assertIsDisplayed()
        rule.waitForIdle()

        val heightAfter = rule.onNodeWithTag("homeList").getUnclippedBoundsInRoot().height
        assertEquals(height.value, heightAfter.value, 0.5f)
        assertEquals(scrolled, scrollPosition("homeList"), 0.5f)
    }

    @Test
    fun theConfirmationSaysTodayStaysWhenTheDayMoodIsExplicit() {
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        show(
            confirmations = confirmations,
            onCheckIn = { confirmations.tryEmit(CheckInConfirmation(1, it, LocalTime.of(20, 0), explicitDayMood = 3)) },
        )
        rule.onNodeWithContentDescription("Check in: Great").performClick()
        rule.onNodeWithText("Checked in: Great, at", substring = true).assertIsDisplayed()
        rule.onNodeWithText("today stays Okay", substring = true).assertIsDisplayed()
        rule.assertNoEmoji()
    }

    @Test
    fun noEmojiIsLeftAnywhereOnHome() {
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        show(
            ui(
                week = week(counts = List(7) { 1 }, moods = listOf(1, 2, 3, 4, 5, 4, 3)),
                items = listOf(entry(1, "Walked.", mood = 4), checkinRow(2, 2, LocalTime.of(13, 5))),
            ),
            confirmations = confirmations,
            onCheckIn = { confirmations.tryEmit(CheckInConfirmation(9, it, LocalTime.of(20, 0))) },
        )
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        rule.onNodeWithText("Checked in: Good, at", substring = true).assertIsDisplayed()
        rule.assertNoEmoji()
    }

    @Test
    fun anEntrysFaceIsNamedAndTheFacesOfRowsThatSayTheMoodAreHidden() {
        show(
            ui(
                week = week(counts = List(7) { 1 }, moods = listOf(null, null, null, null, null, 2, 4)),
                items = listOf(entry(1, "Walked.", mood = 4), checkinRow(2, 2, LocalTime.of(13, 5))),
            ),
            modifier = Modifier.size(360.dp, 640.dp),
        )
        // The entry's own face is named; the strip's cells and the check-in row already say their mood.
        rule.onAllNodesWithContentDescription("Good", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithContentDescription("Low", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun moodRowHasFiveLabelledButtonsOfAtLeast48dp() {
        show()
        moodNames.forEach {
            rule
                .onNodeWithContentDescription("Check in: $it")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun tappingAMoodShowsTheConfirmationWithUndoAndSelectsNothing() {
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        val undone = mutableListOf<Long>()
        show(
            confirmations = confirmations,
            onCheckIn = { level -> confirmations.tryEmit(CheckInConfirmation(41, level, LocalTime.of(20, 0))) },
            onUndo = { undone += it },
        )

        rule.onNodeWithContentDescription("Check in: Great").performClick()

        rule.onNodeWithText("Checked in: Great, at", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        moodNames.forEach {
            rule
                .onNodeWithContentDescription("Check in: $it")
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
                .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
        }

        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(listOf(41L), undone)
    }

    @Test
    fun aNewerConfirmationReplacesTheOlderAndUndoRefersToItsOwnCheckin() {
        val confirmations = MutableSharedFlow<CheckInConfirmation>(extraBufferCapacity = 4)
        val undone = mutableListOf<Long>()
        var next = 1L
        show(
            confirmations = confirmations,
            onCheckIn = { level -> confirmations.tryEmit(CheckInConfirmation(next++, level, LocalTime.of(20, 0))) },
            onUndo = { undone += it },
        )

        rule.onNodeWithContentDescription("Check in: Okay").performClick()
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        rule.onNodeWithText("Checked in: Good, at", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()

        assertEquals(listOf(2L), undone)
    }

    @Test
    fun layoutScrollsAtTheLargestFontOnANarrowPhone() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    HomeContent(
                        state = ui(items = listOf(entry(1, "Long walk after lunch. ".repeat(6)))),
                        confirmations = emptyFlow(),
                        pendingDeletions = emptyList(),
                        onSelectDay = {},
                        onCheckIn = {},
                        onUndo = {},
                        actions = TimelineActions(),
                        onUndoDelete = {},
                        onDismissDelete = {},
                        onSearch = {},
                        modifier = Modifier.size(320.dp, 480.dp),
                    )
                }
            }
        }
        // At this size the header scrolls with the list, and the list opens at the bottom: bring it into view.
        val list = rule.onNodeWithTag("homeList")
        list.performScrollToNode(hasTestTag("weekStrip"))
        rule.onAllNodesWithTag("weekDay").assertCountEquals(7)
        list.performScrollToNode(hasContentDescription("Check in: Great"))
        rule.onNodeWithContentDescription("Check in: Great").assertIsDisplayed()
        list.performScrollToNode(hasText("Long walk after lunch.", substring = true))
        rule.onNodeWithText("Long walk after lunch.", substring = true).assertIsDisplayed()
    }
}
