package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class NavGraphUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private val otherDay = LocalDate.of(2026, 11, 20)
    private lateinit var navController: NavHostController

    @Before
    fun setUp() {
        val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
        rule.setContent {
            navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                NavGraph(
                    navController = navController,
                    clock = clock,
                    home = { onOpenDay, onOpenEntry, onOpenSearch ->
                        Column {
                            Button(onClick = { onOpenDay(otherDay) }) { Text("open day") }
                            Button(onClick = { onOpenEntry(42) }) { Text("open entry") }
                            Button(onClick = onOpenSearch) { Text("open search") }
                        }
                    },
                    search = { onBack, onOpenDay ->
                        Column {
                            Text("search screen")
                            Button(onClick = { onOpenDay(otherDay) }) { Text("found day") }
                            Button(onClick = onBack) { Text("search up") }
                        }
                    },
                    calendar = { onOpenDay, onOpenEntry, onNewEntry, onSelectedChange ->
                        Column {
                            Text("calendar tab")
                            Button(onClick = { onSelectedChange(otherDay) }) { Text("select day") }
                            Button(onClick = { onSelectedChange(null) }) { Text("clear selection") }
                            Button(onClick = { onOpenDay(otherDay) }) { Text("calendar open day") }
                            Button(onClick = { onOpenEntry(7) }) { Text("calendar open entry") }
                            Button(onClick = { onNewEntry(otherDay) }) { Text("calendar backfill") }
                        }
                    },
                    day = { date, onBack, _, onNewEntry ->
                        Column {
                            Text("day $date")
                            Button(onClick = { onNewEntry(date) }) { Text("new on day") }
                            Button(onClick = onBack) { Text("up") }
                        }
                    },
                    editor = { entryId, date, onClose ->
                        Column {
                            Text("editor $entryId $date")
                            Button(onClick = onClose) { Text("close") }
                        }
                    },
                )
            }
        }
    }

    private fun route() = rule.runOnIdle { navController.currentBackStackEntry?.destination?.route }

    private fun dateArgument() =
        rule.runOnIdle { navController.currentBackStackEntry?.arguments?.getString(Routes.ARG_DATE) }

    @Test
    fun newEntryButtonShowsOnTheFourTabsOnly() {
        listOf("Today", "Calendar", "Mood", "Settings").forEach {
            rule.onNodeWithText(it).performClick()
            rule.onNodeWithContentDescription("New entry").assertIsDisplayed()
        }
        rule.onNodeWithText("Today").performClick()
        rule.onNodeWithText("open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
        rule.onNodeWithText("Calendar").assertDoesNotExist()
    }

    @Test
    fun newEntryOpensTheEditorForTodayFromAnotherTab() {
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        assertEquals(Routes.EDITOR_PATTERN, route())
        assertEquals(today.toString(), dateArgument())
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
    }

    @Test
    fun onCalendarTheNewEntryButtonUsesTheSelectedDay() {
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        assertEquals(Routes.EDITOR_PATTERN, route())
        assertEquals(otherDay.toString(), dateArgument())
    }

    @Test
    fun onCalendarWithNoSelectionTheNewEntryButtonUsesToday() {
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithText("clear selection").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        assertEquals(today.toString(), dateArgument())
    }

    @Test
    fun theCalendarSelectionDoesNotChangeWhereTheButtonGoesOnOtherTabs() {
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("select day").performClick()
        rule.onNodeWithText("Today").performClick()
        rule.onNodeWithContentDescription("New entry").performClick()
        assertEquals(today.toString(), dateArgument())
    }

    @Test
    fun theCalendarOpensDaysEntriesAndTheEditorForBackfill() {
        rule.onNodeWithText("Calendar").performClick()
        rule.onNodeWithText("calendar open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        assertEquals(otherDay.toString(), dateArgument())
        rule.runOnIdle { navController.popBackStack() }
        rule.onNodeWithText("calendar open entry").performClick()
        assertEquals(Routes.EDITOR_ENTRY_PATTERN, route())
        rule.runOnIdle { navController.popBackStack() }
        rule.onNodeWithText("calendar backfill").performClick()
        assertEquals(Routes.EDITOR_PATTERN, route())
        assertEquals(otherDay.toString(), dateArgument())
    }

    @Test
    fun newEntryOpensTheEditorForTodayFromHome() {
        rule.onNodeWithContentDescription("New entry").performClick()
        assertEquals(Routes.EDITOR_PATTERN, route())
        assertEquals(today.toString(), dateArgument())
    }

    @Test
    fun aStripDayOpensTheDayScreenWithItsDate() {
        rule.onNodeWithText("open day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        assertEquals(otherDay.toString(), dateArgument())
        rule.onNodeWithText("day $otherDay").assertIsDisplayed()
    }

    @Test
    fun aMalformedOrFutureDayDateFallsBackToToday() {
        rule.runOnIdle { navController.navigate("day/not-a-date") }
        rule.onNodeWithText("day $today").assertIsDisplayed()
        rule.runOnIdle { navController.navigate("day/2999-01-01") }
        rule.onNodeWithText("day $today").assertIsDisplayed()
        rule.runOnIdle { navController.navigate("editor/oops") }
        rule.onNodeWithText("editor null $today").assertIsDisplayed()
    }

    @Test
    fun theNewEntryButtonOnADayOpensTheEditorForThatDay() {
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("new on day").performClick()
        assertEquals(Routes.EDITOR_PATTERN, route())
        assertEquals(otherDay.toString(), dateArgument())
        rule.onNodeWithText("editor null $otherDay").assertIsDisplayed()
    }

    @Test
    fun doubleTappingUpGoesBackOneScreenNotTwo() {
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("up").performTouchInput { doubleClick() }
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("open day").assertIsDisplayed()
    }

    @Test
    fun closingTheEditorTwiceNeverPopsThePreviousScreenToo() {
        rule.onNodeWithText("open day").performClick()
        rule.onNodeWithText("new on day").performClick()
        rule.onNodeWithText("close").performTouchInput { doubleClick() }
        rule.waitForIdle()
        assertEquals(Routes.DAY_PATTERN, route())
        rule.onNodeWithText("day $otherDay").assertIsDisplayed()
    }

    @Test
    fun doubleTappingAnEntryOpensTheEditorOnce() {
        rule.onNodeWithText("open entry").performTouchInput { doubleClick() }
        rule.waitForIdle()
        assertEquals(Routes.EDITOR_ENTRY_PATTERN, route())
        rule.onNodeWithText("close").performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
    }

    @Test
    fun searchOpensFromHomeWithoutABottomBar() {
        rule.onNodeWithText("open search").performClick()
        assertEquals(Routes.SEARCH, route())
        rule.onNodeWithText("search screen").assertIsDisplayed()
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
        rule.onNodeWithText("Calendar").assertDoesNotExist()
    }

    @Test
    fun aSearchResultOpensItsDayAndBackReturnsToSearch() {
        rule.onNodeWithText("open search").performClick()
        rule.onNodeWithText("found day").performClick()
        assertEquals(Routes.DAY_PATTERN, route())
        assertEquals(otherDay.toString(), dateArgument())
        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        assertEquals(Routes.SEARCH, route())
        rule.onNodeWithText("search up").performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
    }

    @Test
    fun anEntryOpensTheEditorByIdWithoutABottomBar() {
        rule.onNodeWithText("open entry").performClick()
        assertEquals(Routes.EDITOR_ENTRY_PATTERN, route())
        rule.onNodeWithText("editor 42 $today").assertIsDisplayed()
        rule.onNodeWithContentDescription("New entry").assertDoesNotExist()
    }
}
