package com.dayline.app.ui.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.home.HomeRoute
import com.dayline.app.ui.home.HomeViewModel
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** The real Home in the real graph: picking a day stays on Home, and + then writes for that day. */
class HomeDayNavTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    // Wednesday 25 November 2026, in a week that starts on Monday the 23rd.
    private val monday = LocalDate.of(2026, 11, 23)
    private val clock = Clock.fixed(Instant.parse("2026-11-25T20:00:00Z"), ZoneOffset.UTC)
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var navController: NavHostController

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = JournalRepository(db)
        runBlocking {
            repo.addEntry(monday, LocalTime.of(8, 0), "Monday note")
            repo.addEntry(monday.plusDays(2), LocalTime.of(8, 0), "Today note")
        }
        rule.setContent {
            navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                NavGraph(
                    navController = navController,
                    clock = clock,
                    home = { onSelectedChange, onOpenEntry, onOpenSearch ->
                        val vm = remember { HomeViewModel(repo, clock) }
                        HomeRoute(onSelectedChange, onOpenEntry, onOpenSearch, viewModel = vm)
                    },
                    editor = { session ->
                        LaunchedEffect(session.closeRequests) { session.closeRequests.collect { session.onClose() } }
                        Text("editor for ${(session.target as? EditorTarget.New)?.date}")
                    },
                )
            }
        }
        // Room answers on its own threads, which the rule does not wait for.
        rule.waitUntil(LOAD_TIMEOUT_MILLIS) { rule.onAllNodesWithText("Today note").fetchSemanticsNodes().isNotEmpty() }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun route() = rule.runOnIdle { navController.currentBackStackEntry?.destination?.route }

    @Test
    fun aPastDayTappedInTheStripShowsOnHomeAndPlusWritesForIt() {
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithText("Monday note").assertIsDisplayed()
        rule.onNodeWithText("Today note").assertDoesNotExist()

        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor for $monday").assertIsDisplayed()
    }

    @Test
    fun aSwipeToYesterdayThenPlusWritesForYesterday() {
        rule.onNodeWithTag("homeDay").performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(Routes.HOME, route())
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor for ${monday.plusDays(1)}").assertIsDisplayed()
    }

    @Test
    fun withTodaySelectedPlusWritesForToday() {
        rule.onAllNodesWithTag("weekDay")[0].performClick()
        rule.onAllNodesWithTag("weekDay")[2].performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("New entry").performClick()
        rule.onNodeWithText("editor for ${monday.plusDays(2)}").assertIsDisplayed()
    }

    private companion object {
        const val LOAD_TIMEOUT_MILLIS = 5_000L
    }
}
