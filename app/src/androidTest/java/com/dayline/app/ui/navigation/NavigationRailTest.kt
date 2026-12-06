package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The navigation chrome follows the window, not the device: a portrait phone gets the notched bottom bar, a window
 * that is wide (at least medium) or short (compact height) gets a rail on the left. The windows are forced sizes.
 */
class NavigationRailTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val otherDay = LocalDate.of(2026, 11, 20)
    private lateinit var navController: NavHostController
    private var size by mutableStateOf(PORTRAIT)

    /** [fontScale] and [verticalInsets] (a status and a gesture bar, as padding) make the window like a real one. */
    private fun start(
        initial: DpSize,
        fontScale: Float = 1f,
        verticalInsets: Dp = 0.dp,
    ) {
        size = initial
        val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
        rule.setContent {
            navController = rememberNavController()
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                    DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                        Box(Modifier.fillMaxSize().padding(vertical = verticalInsets)) { Graph(clock) }
                    }
                }
            }
        }
    }

    @Composable
    private fun Graph(clock: Clock) {
        NavGraph(
            navController = navController,
            clock = clock,
            home = { _, _, onOpenSearch ->
                Column {
                    Text("home tab")
                    Text("padding ${LocalBottomBarPadding.current.value}", Modifier.testTag("padding"))
                    Button(onClick = { navController.navigate(Routes.day(otherDay)) }) { Text("open day") }
                    Button(onClick = onOpenSearch) { Text("open search") }
                }
            },
            search = { onBack, _ ->
                Column {
                    Text("search screen")
                    Button(onClick = onBack) { Text("search up") }
                }
            },
            calendar = { _, _, _, _ ->
                Column {
                    Text("calendar tab")
                    // Saved with the tab's own entry: it only survives a size change if the host is kept.
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Button(onClick = { count++ }) { Text("count $count") }
                }
            },
            mood = { Text("mood tab") },
            day = { date, onBack, _, _ ->
                Column {
                    Text("day $date")
                    Button(onClick = onBack) { Text("up") }
                }
            },
            editor = { session ->
                LaunchedEffect(session.closeRequests) { session.closeRequests.collect { session.onClose() } }
                Column {
                    val target = session.target
                    if (target is EditorTarget.New) Text("editor ${target.date}")
                    Button(onClick = session.onClose) { Text("close") }
                }
            },
        )
    }

    private fun route() = rule.runOnIdle { navController.currentBackStackEntry?.destination?.route }

    private fun assertRail() {
        rule.onNodeWithTag("navigationRail").assertIsDisplayed()
        rule.onNodeWithTag("bottomBar").assertDoesNotExist()
    }

    private fun assertBar() {
        rule.onNodeWithTag("bottomBar").assertIsDisplayed()
        rule.onNodeWithTag("navigationRail").assertDoesNotExist()
    }

    @Test
    fun aPortraitPhoneShowsTheBottomBarAndNoRail() {
        start(PORTRAIT)
        assertBar()
    }

    @Test
    fun aPhoneOnItsSideShowsTheRailAndNoBar() {
        start(PHONE_LANDSCAPE)
        assertRail()
    }

    @Test
    fun aTabletShowsTheRailAndNoBar() {
        start(TABLET)
        assertRail()
    }

    @Test
    fun aNarrowButTallWindowKeepsTheBar() {
        // The 599 x 480 boundary itself is in AppLayoutTest; this one fits the emulator's window.
        start(DpSize(400.dp, 480.dp))
        assertBar()
    }

    @Test
    fun theRailHasTheFourTabsAndMarksTheSelectedOne() {
        start(PHONE_LANDSCAPE)
        listOf("Today", "Calendar", "Mood", "Settings").forEach {
            rule.onNodeWithText(it).assertIsDisplayed()
        }
        rule.onNodeWithContentDescription("Today").assertIsSelected()
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithContentDescription("Calendar").assertIsSelected()
        assertEquals(Routes.CALENDAR, route())
    }

    @Test
    fun tabTapsInTheRailSwitchTabs() {
        start(PHONE_LANDSCAPE)
        rule.onNodeWithText("Mood").performClick()
        rule.onNodeWithText("mood tab").assertIsDisplayed()
        rule.onNodeWithText("Today").performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("home tab").assertIsDisplayed()
    }

    @Test
    fun thePlusInTheRailOpensTheEditorForToday() {
        start(PHONE_LANDSCAPE)
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor $today").assertIsDisplayed()
        assertEquals(Routes.HOME, route())
    }

    @Test
    fun theRailIsHiddenWhereTheBarIs() {
        start(PHONE_LANDSCAPE)
        rule.onNodeWithText("open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithTag("navigationRail").assertDoesNotExist()
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("open search").performClick()
        assertEquals(Routes.SEARCH, route())
        rule.onNodeWithTag("navigationRail").assertDoesNotExist()
    }

    @Test
    fun theTabsReserveBottomBarSpaceOnlyWithTheBar() {
        start(PORTRAIT)
        assertTrue("the bar's height is reserved", padding() >= BottomBarMetrics.BAR_HEIGHT.value)
        rule.runOnIdle { size = PHONE_LANDSCAPE }
        rule.waitForIdle()
        assertEquals("nothing is reserved beside the rail", 0f, padding(), 0f)
    }

    @Test
    fun theContentSitsRightOfTheRail() {
        start(PHONE_LANDSCAPE)
        val rail = rule.onNodeWithTag("navigationRail").getUnclippedBoundsInRoot()
        val content = rule.onNodeWithText("home tab").getUnclippedBoundsInRoot()
        assertTrue(
            "content ${content.left} starts at or after the rail's end ${rail.right}",
            content.left >= rail.right,
        )
    }

    /** Every item of the rail can be brought fully into view with a touch height of at least 48 dp, and be tapped. */
    private fun assertRailReachable(
        fontScale: Float,
        window: DpSize,
        insets: Dp,
    ) {
        start(window, fontScale, insets)
        listOf("New entry", "Today", "Calendar", "Mood", "Settings").forEach { name ->
            val node = rule.onNodeWithContentDescription(name)
            node.performScrollTo()
            val whole = node.getUnclippedBoundsInRoot()
            val seen = node.getBoundsInRoot()
            assertEquals("$name is not clipped", whole.height.value, seen.height.value, 0.5f)
            assertTrue("$name is ${whole.height} high at font scale $fontScale", whole.height >= 48.dp)
        }
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.waitForIdle()
        assertEquals(Routes.SETTINGS, route())
    }

    @Test
    fun theRailIsReachableOnAPhoneOnItsSideWithRealInsetsAndBigText() {
        // 24 dp status bar + 24 dp gesture area, then the largest text size.
        assertRailReachable(fontScale = 2f, window = PHONE_LANDSCAPE, insets = 24.dp)
        rule.onNodeWithContentDescription("Today").assertExists()
    }

    @Test
    fun theRailIsReachableInAShortWindow() {
        assertRailReachable(fontScale = 1f, window = DpSize(640.dp, 320.dp), insets = 24.dp)
    }

    @Test
    fun theRailIsReachableAtTheNormalTextSize() {
        assertRailReachable(fontScale = 1f, window = PHONE_LANDSCAPE, insets = 24.dp)
    }

    private fun padding(): Float {
        val config = rule.onNodeWithTag("padding").fetchSemanticsNode().config
        return config[SemanticsProperties.Text].joinToString().removePrefix("padding ").toFloat()
    }

    @Test
    fun switchingFromPortraitToWideKeepsTheTabAndItsState() {
        start(PORTRAIT)
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("count 0").performClick()
        rule.onNodeWithText("count 1").assertIsDisplayed()
        rule.runOnIdle { size = PHONE_LANDSCAPE }
        rule.waitForIdle()
        assertRail()
        assertEquals(Routes.CALENDAR, route())
        rule.onNodeWithText("count 1").assertIsDisplayed()
        rule.runOnIdle { size = PORTRAIT }
        rule.waitForIdle()
        assertBar()
        rule.onNodeWithText("count 1").assertIsDisplayed()
    }

    @Test
    fun switchingSizeKeepsTheBackStackAndAnOpenEditor() {
        start(PORTRAIT)
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("day $otherDay").assertIsDisplayed()
        rule.runOnIdle { size = PHONE_LANDSCAPE }
        rule.waitForIdle()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor $today").assertIsDisplayed()
        rule.runOnIdle { size = PORTRAIT }
        rule.waitForIdle()
        rule.onNodeWithText("editor $today").assertIsDisplayed()
        rule.runOnIdle { size = TABLET }
        rule.waitForIdle()
        rule.onNodeWithText("editor $today").assertIsDisplayed()
    }

    private companion object {
        val PORTRAIT = DpSize(411.dp, 900.dp)
        val PHONE_LANDSCAPE = DpSize(800.dp, 360.dp)
        val TABLET = DpSize(840.dp, 900.dp)
    }
}
