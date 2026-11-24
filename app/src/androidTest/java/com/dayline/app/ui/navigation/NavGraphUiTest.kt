package com.dayline.app.ui.navigation

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
                    home = { onOpenDay ->
                        Button(onClick = { onOpenDay(otherDay) }) { Text("open day") }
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
    }
}
