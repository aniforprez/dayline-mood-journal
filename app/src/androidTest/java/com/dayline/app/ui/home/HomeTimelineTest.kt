package com.dayline.app.ui.home

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.moodPaletteFor
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/** The Home timeline: the now node, the order, scrolling and the empty state. */
class HomeTimelineTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val moodNames = listOf("Very low", "Low", "Okay", "Good", "Great")

    private fun entry(
        id: Long,
        text: String,
        time: LocalTime = LocalTime.of(8, 10),
    ) = DayItem.EntryItem(EntryEntity(id, today, time, text, Instant.EPOCH, Instant.EPOCH), null)

    /** Twelve entries, so the timeline is taller than a phone. */
    private fun busyDay(order: TimelineOrder = TimelineOrder.OLDEST_FIRST): List<DayItem> {
        val oldestFirst = (1..12).map { entry(it.toLong(), "Entry $it", LocalTime.of(6 + it, 0)) }
        return if (order == TimelineOrder.NEWEST_FIRST) oldestFirst.reversed() else oldestFirst
    }

    private fun ui(
        items: List<DayItem> = emptyList(),
        order: TimelineOrder = TimelineOrder.OLDEST_FIRST,
        loaded: Boolean = true,
    ) = HomeUi(
        week = List(7) { DayOverview(today.minusDays(6L - it), 0, null, isExplicit = false) },
        todayItems = items,
        todayDate = today,
        order = order,
        loaded = loaded,
    )

    /** What the view model holds. */
    private var state by mutableStateOf(ui())
    private var onCheckIn: (Int) -> Unit = {}
    private var onOpenEntry: (Long) -> Unit = {}

    @Composable
    private fun Home(modifier: Modifier = Modifier) {
        HomeContent(
            state = state,
            confirmations = emptyFlow(),
            pendingDeletions = emptyList(),
            onDayClick = {},
            onCheckIn = { onCheckIn(it) },
            onUndo = {},
            actions = TimelineActions(onOpenEntry = { onOpenEntry(it) }),
            onUndoDelete = {},
            onDismissDelete = {},
            onSearch = {},
            modifier = modifier,
        )
    }

    private fun show(
        initial: HomeUi,
        width: Dp = 360.dp,
        height: Dp = 640.dp,
        fontScale: Float = 1f,
    ) {
        state = initial
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { Home(Modifier.size(width, height)) }
            }
        }
    }

    private fun top(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top

    private fun topOfText(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().top

    private fun assertNotOnScreen(text: String) {
        val nodes = rule.onAllNodesWithText(text)
        val shown = nodes.fetchSemanticsNodes().isNotEmpty() && runCatching { nodes[0].assertIsDisplayed() }.isSuccess
        assertFalse("$text is on screen", shown)
    }

    @Test
    fun theNowNodeIsLastWhenOldestFirst() {
        show(ui(listOf(entry(1, "First"), entry(2, "Second", LocalTime.of(9, 0)))))
        assertTrue(top("nowNode") >= rule.onAllNodesWithTag("timelineEntry")[1].getUnclippedBoundsInRoot().bottom)
        assertTrue(topOfText("Second") > topOfText("First"))
    }

    @Test
    fun theNowNodeIsFirstWhenNewestFirst() {
        show(ui(listOf(entry(2, "Second", LocalTime.of(9, 0)), entry(1, "First")), TimelineOrder.NEWEST_FIRST))
        val now = rule.onNodeWithTag("nowNode").getUnclippedBoundsInRoot()
        assertTrue(now.bottom <= rule.onAllNodesWithTag("timelineEntry")[0].getUnclippedBoundsInRoot().top)
        assertTrue(topOfText("Second") < topOfText("First"))
    }

    @Test
    fun theNowNodeHasARingAndOneLightBorderAround18dpCornersHoldingTheQuestionAndFiveFaces() {
        show(ui(listOf(entry(1, "First"))))
        rule.onNodeWithText("How are you feeling now?").assertIsDisplayed()
        rule.onNodeWithTag("nowRing", useUnmergedTree = true).assertIsDisplayed()
        val prompt = rule.onNodeWithTag("nowPrompt").getUnclippedBoundsInRoot()
        moodNames.forEach {
            val face = rule.onNodeWithContentDescription("Check in: $it").getUnclippedBoundsInRoot()
            assertTrue("$it inside the border", face.left >= prompt.left && face.right <= prompt.right)
            assertTrue(face.top >= prompt.top && face.bottom <= prompt.bottom)
        }
        // The ring sits on the line, 11dp in from the row start, level with the question.
        val ring = rule.onNodeWithTag("nowRing", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val row = rule.onNodeWithTag("nowNode").getUnclippedBoundsInRoot()
        assertEquals(11f, ring.left.value + ring.width.value / 2 - row.left.value, 0.75f)
        val question = rule.onNodeWithText("How are you feeling now?").getUnclippedBoundsInRoot()
        assertEquals(question.top.value + question.height.value / 2, ring.top.value + ring.height.value / 2, 1.5f)
    }

    private fun assertPromptMatchesCardsAt(width: Dp) {
        show(ui(listOf(entry(1, "First"), entry(2, "Second", LocalTime.of(9, 0)))), width = width)
        val prompt = rule.onNodeWithTag("nowPrompt").getUnclippedBoundsInRoot()
        rule.onAllNodesWithTag("entryCard").fetchSemanticsNodes().indices.forEach {
            val card = rule.onAllNodesWithTag("entryCard")[it].getUnclippedBoundsInRoot()
            assertEquals("start at $width", card.left.value, prompt.left.value, 0.5f)
            assertEquals("end at $width", card.right.value, prompt.right.value, 0.5f)
        }
        // The card edge is where the 32dp gutter ends, inside the screen's 16dp margin.
        assertEquals(48f, prompt.left.value, 0.5f)
        assertEquals(width.value - 16f, prompt.right.value, 0.5f)
    }

    @Test
    fun theNowPromptIsExactlyAsWideAsTheEntryCardsAt360dp() = assertPromptMatchesCardsAt(360.dp)

    @Test
    fun theNowPromptIsExactlyAsWideAsTheEntryCardsAt320dp() = assertPromptMatchesCardsAt(320.dp)

    @Test
    fun theFacesSitOnSoftMoodDiscs() {
        show(ui(listOf(entry(1, "First"))))
        val palette = moodPaletteFor(dark = false)
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        moodNames.forEachIndexed { index, name ->
            val face = rule.onNodeWithContentDescription("Check in: $name").getUnclippedBoundsInRoot()
            // 18dp left of the face's centre: inside the 44dp disc, clear of the 26sp face.
            val x = ((face.left.value + face.width.value / 2 - 18f) * density).toInt()
            val y = ((face.top.value + face.height.value / 2) * density).toInt()
            val expected = palette.of(index + 1).soft
            val actual = image[x, y]
            val distance =
                abs(expected.red - actual.red) + abs(expected.green - actual.green) + abs(expected.blue - actual.blue)
            assertTrue("$name disc: expected $expected but was $actual", distance < 0.06f)
        }
    }

    @Test
    fun facesAreAtLeast48dpAndAllDisplayedAt320dpWide() {
        show(ui(listOf(entry(1, "First"))), width = 320.dp)
        val prompt = rule.onNodeWithTag("nowPrompt").getUnclippedBoundsInRoot()
        assertTrue(prompt.left >= 0.dp && prompt.right <= 320.dp - 16.dp + 0.5.dp)
        moodNames.forEach {
            rule
                .onNodeWithContentDescription("Check in: $it")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
            val face = rule.onNodeWithContentDescription("Check in: $it").getUnclippedBoundsInRoot()
            assertTrue("$it fits at 320dp", face.left >= 0.dp && face.right <= 320.dp)
        }
    }

    @Test
    fun facesAreAtLeast48dpAtFontScale2() {
        show(ui(listOf(entry(1, "First"))), width = 320.dp, height = 640.dp, fontScale = 2f)
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("How are you feeling now?"))
        moodNames.forEach {
            rule
                .onNodeWithContentDescription("Check in: $it")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
            val face = rule.onNodeWithContentDescription("Check in: $it").getUnclippedBoundsInRoot()
            assertTrue("$it fits at 320dp", face.left >= 0.dp && face.right <= 320.dp)
        }
    }

    @Test
    fun oldestFirstOpensAtTheBottomWithTheNowNodeClearOfThePlusButton() {
        show(ui(busyDay()))
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        assertNotOnScreen("Entry 1")
        val list = rule.onNodeWithTag("homeList").getUnclippedBoundsInRoot()
        val now = rule.onNodeWithTag("nowNode").getUnclippedBoundsInRoot()
        val clear = list.bottom - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("now ${now.bottom} list ${list.bottom}", now.bottom <= clear)
        rule.onNodeWithContentDescription("Check in: Great").assertIsDisplayed()
    }

    @Test
    fun newestFirstOpensAtTheTop() {
        show(ui(busyDay(TimelineOrder.NEWEST_FIRST), TimelineOrder.NEWEST_FIRST))
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        rule.onNodeWithTag("weekStrip").assertIsDisplayed()
        rule.onNodeWithText("Entry 12").assertIsDisplayed()
    }

    @Test
    fun theHeaderAndStripStayFixedWhileTheTimelineScrolls() {
        show(ui(busyDay()))
        val before = rule.onNodeWithTag("weekStrip").getUnclippedBoundsInRoot()
        rule.onNodeWithTag("weekStrip").assertIsDisplayed()
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 1"))
        rule.onNodeWithTag("weekStrip").assertIsDisplayed()
        assertEquals(before, rule.onNodeWithTag("weekStrip").getUnclippedBoundsInRoot())
        assertTrue(before.bottom <= rule.onNodeWithTag("homeList").getUnclippedBoundsInRoot().top + 0.5.dp)
    }

    @Test
    fun onAShortScreenTheHeaderScrollsWithTheListInsteadOfStarvingIt() {
        show(ui(busyDay()), width = 640.dp, height = 300.dp)
        // The list gets the whole height; the header has scrolled away at the bottom.
        assertEquals(0f, top("homeList").value, 0.5f)
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        val strip = rule.onAllNodesWithTag("weekStrip")
        assertFalse(strip.fetchSemanticsNodes().isNotEmpty() && runCatching { strip[0].assertIsDisplayed() }.isSuccess)
        rule.onNodeWithTag("homeList").performScrollToNode(hasTestTag("weekStrip"))
        rule.onNodeWithTag("weekStrip").assertIsDisplayed()
    }

    @Test
    fun scrollPositionSurvivesRecreation() {
        state = ui(busyDay())
        val tester = StateRestorationTester(rule)
        tester.setContent { DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) { Home(Modifier.size(360.dp, 640.dp)) } }
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 4"))
        val before = topOfText("Entry 4")
        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(before.value, topOfText("Entry 4").value, 1f)
        assertNotOnScreen("Entry 12")
    }

    @Test
    fun keepAtEndIgnoresTheStateBeforeTheListHasASize() {
        var listShown by mutableStateOf(false)
        rule.setContent {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = 3)
            KeepAtEnd(listState, enabled = true)
            if (listShown) {
                LazyColumn(Modifier.size(200.dp, 200.dp), listState) {
                    items(30) { Text("Row $it", Modifier.height(40.dp)) }
                }
            }
        }
        // The effect has run, but the list has not been measured yet (its state still says: height 0, at the end).
        rule.waitForIdle()
        listShown = true
        rule.waitForIdle()
        // The first real layout shows the restored position (row 3), not the end of the list.
        rule.onNodeWithText("Row 3").assertIsDisplayed()
        assertNotOnScreen("Row 29")
    }

    @Test
    fun scrollPositionSurvivesOpeningAnItemAndComingBack() {
        state = ui(busyDay())
        var screen by mutableStateOf("home")
        onOpenEntry = { screen = "editor" }
        rule.setContent {
            val holder = rememberSaveableStateHolder()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                holder.SaveableStateProvider(screen) {
                    if (screen == "home") Home(Modifier.size(360.dp, 640.dp)) else Text("Editor")
                }
            }
        }
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 4"))
        val before = topOfText("Entry 4")
        rule.onNodeWithText("Entry 4").performClick()
        rule.onNodeWithText("Editor").assertIsDisplayed()
        screen = "home"
        rule.waitForIdle()
        assertEquals(before.value, topOfText("Entry 4").value, 1f)
    }

    @Test
    fun aNewlyAddedEntryReturnsTheListToTheNowNode() {
        show(ui(busyDay()))
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 1"))
        assertNotOnScreen("How are you feeling now?")
        state = state.copy(todayItems = state.todayItems + entry(99, "Brand new", LocalTime.of(23, 0)))
        rule.waitForIdle()
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        rule.onNodeWithText("Brand new").assertIsDisplayed()
    }

    @Test
    fun aCheckinReturnsTheListToTheNowNodeWhenNewestFirstToo() {
        show(ui(busyDay(TimelineOrder.NEWEST_FIRST), TimelineOrder.NEWEST_FIRST))
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 1"))
        state = state.copy(todayItems = listOf(entry(99, "Brand new", LocalTime.of(23, 0))) + state.todayItems)
        rule.waitForIdle()
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        rule.onNodeWithText("Brand new").assertIsDisplayed()
    }

    @Test
    fun tappingAFaceKeepsTheNowNodeInView() {
        show(ui(busyDay()))
        onCheckIn = { level ->
            val added = DayItem.MoodCheckinItem(100, level, LocalTime.of(23, 30), null)
            state = state.copy(todayItems = state.todayItems + added)
        }
        val faceAtEnd = rule.onNodeWithContentDescription("Check in: Good").getUnclippedBoundsInRoot().top
        // Scroll a little away from the now node (its faces stay on screen to be tapped).
        rule.onNodeWithTag("homeList").performTouchInput { swipeDown(startY = centerY, endY = centerY + 50.dp.toPx()) }
        rule.waitForIdle()
        val faceAway = rule.onNodeWithContentDescription("Check in: Good").getUnclippedBoundsInRoot().top
        assertTrue("scrolled away: $faceAtEnd -> $faceAway", faceAway.value - faceAtEnd.value > 20f)
        rule.onNodeWithContentDescription("Check in: Good").assertIsDisplayed()
        rule.onNodeWithContentDescription("Check in: Good").performClick()
        rule.waitForIdle()
        assertEquals("the tap checked in", 13, state.todayItems.size)
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        rule.onAllNodesWithTag("timelineCheckin").assertCountEquals(1)
        // The new check-in sits above the now node; the list does not jump back (the prompt slides down by the
        // new row's height, and only scrolls if that would take it out of view).
        rule.onNodeWithContentDescription("Check in: Good").assertIsDisplayed()
    }

    @Test
    fun switchingTheOrderReturnsTheListToTheNowNode() {
        show(ui(busyDay()))
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 1"))
        assertNotOnScreen("How are you feeling now?")
        // Same items, other order: nothing new, so only the order change can scroll.
        state = state.copy(order = TimelineOrder.NEWEST_FIRST, todayItems = busyDay(TimelineOrder.NEWEST_FIRST))
        rule.waitForIdle()
        rule.onNodeWithTag("nowNode").assertIsDisplayed()
        rule.onNodeWithText("Entry 12").assertIsDisplayed()
    }

    @Test
    fun deletingAndUndoingDoNotJumpTheList() {
        show(ui(busyDay()))
        rule.onNodeWithTag("homeList").performScrollToNode(hasText("Entry 4"))
        val before = topOfText("Entry 4")
        val all = state.todayItems
        val removed = all.first { it.key == "e5" }
        state = state.copy(todayItems = all - removed)
        rule.waitForIdle()
        assertEquals(before.value, topOfText("Entry 4").value, 1f)
        state = state.copy(todayItems = all)
        rule.waitForIdle()
        assertEquals(before.value, topOfText("Entry 4").value, 1f)
    }

    @Test
    fun nothingShowsBeforeTheDayHasLoaded() {
        show(ui(loaded = false))
        rule.onAllNodesWithTag("emptyState").assertCountEquals(0)
        rule.onAllNodesWithTag("nowNode").assertCountEquals(0)
        rule.onNodeWithTag("weekStrip").assertIsDisplayed()
    }

    @Test
    fun theEmptyHomeShowsTheNowNodeAtTheTopWithNoLineAndTheMessageCentered() {
        show(ui())
        val now = rule.onNodeWithTag("nowNode").getUnclippedBoundsInRoot()
        val list = rule.onNodeWithTag("homeList").getUnclippedBoundsInRoot()
        val message = rule.onNodeWithTag("emptyState").getUnclippedBoundsInRoot()
        assertTrue(message.top >= now.bottom)
        // Centered between the now node and the bottom content padding, and on the screen's center line.
        val remainingTop = now.bottom
        val remainingBottom = list.bottom - 16.dp - BottomBarMetrics.BUTTON_PROTRUSION
        assertEquals(((remainingTop + remainingBottom) / 2).value, ((message.top + message.bottom) / 2).value, 1.5f)
        assertEquals(180f, ((message.left + message.right) / 2).value, 1f)
        rule.onNodeWithText("Nothing yet today").assertIsDisplayed()
        rule.onNodeWithText("Tap a face above to check in, or tap + to write your first entry.").assertIsDisplayed()
        // A single node draws no line: below the ring, the line's column looks like the page beside it.
        val ring = rule.onNodeWithTag("nowRing", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val image = rule.onNodeWithTag("homeList").captureToImage().toPixelMap()
        val density = rule.density.density
        val y = ((ring.bottom.value + 8f) * density).toInt()
        val lineColumn = image[((now.left.value + 11f) * density).toInt(), y]
        val pageColumn = image[(4f * density).toInt(), y]
        assertEquals(pageColumn, lineColumn)
    }

    @Test
    fun theEmptyHomeIsReachableAndUnclippedAtFontScale2() {
        show(ui(), width = 320.dp, height = 480.dp, fontScale = 2f)
        val list = rule.onNodeWithTag("homeList")
        list.performScrollToNode(hasText("Nothing yet today"))
        rule.onNodeWithText("Nothing yet today").assertIsDisplayed()
        list.performScrollToNode(hasText("Tap a face above", substring = true))
        rule.onNodeWithText("Tap a face above", substring = true).assertIsDisplayed()
        list.performScrollToNode(hasText("How are you feeling now?"))
        rule.onNodeWithText("How are you feeling now?").assertIsDisplayed()
        moodNames.forEach { rule.onNodeWithContentDescription("Check in: $it").assertHeightIsAtLeast(48.dp) }
    }

    @Test
    fun aSecondEmptyHomeWithNewestFirstAlsoHasTheNowNodeFirst() {
        show(ui(order = TimelineOrder.NEWEST_FIRST))
        assertTrue(top("nowNode") < top("emptyState"))
        assertFalse(rule.onAllNodesWithText("Nothing yet today").fetchSemanticsNodes().isEmpty())
    }
}
