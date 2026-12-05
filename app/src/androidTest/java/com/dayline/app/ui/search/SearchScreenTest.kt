package com.dayline.app.ui.search

import android.app.Activity
import android.content.Context
import android.os.ParcelFileDescriptor
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.SearchResult
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.navigation.Routes
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import com.dayline.app.ui.theme.searchMarkFor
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
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class SearchScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val day = LocalDate.of(2026, 11, 20)
    private var db: AppDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    private fun result(
        id: Long,
        text: String,
        level: Int? = null,
        date: LocalDate = day,
        time: LocalTime = LocalTime.of(9, 0),
    ) = SearchResult(EntryEntity(id, date, time, text, Instant.EPOCH, Instant.EPOCH), level)

    private var state by mutableStateOf(SearchUi("", emptyList(), loaded = true))
    private val typed = mutableListOf<String>()
    private val opened = mutableListOf<LocalDate>()
    private var backs = 0
    private var hostView: View? = null

    private fun show(
        modifier: Modifier = Modifier,
        fontScale: Float = 1f,
    ) {
        rule.setContent {
            val density = LocalDensity.current
            hostView = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    SearchContent(
                        state = state,
                        onQueryChange = {
                            typed += it
                            state = state.copy(query = it)
                        },
                        onOpenResult = { opened += it },
                        onBack = { backs++ },
                        modifier = modifier,
                    )
                }
            }
        }
    }

    private fun keyboardVisible() =
        hostView?.let { ViewCompat.getRootWindowInsets(it)?.isVisible(WindowInsetsCompat.Type.ime()) } == true

    /**
     * The sized layout tests draw a small box at the top of a large window, but the keyboard's padding is that of
     * the whole window, so they close the keyboard (which opens on arrival) and look at the layout without it.
     */
    private fun closeKeyboard() {
        val view = checkNotNull(hostView)
        rule.waitUntil(KEYBOARD_TIMEOUT_MILLIS) { keyboardVisible() }
        rule.runOnUiThread {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).hide(WindowInsetsCompat.Type.ime())
        }
        rule.waitUntil(KEYBOARD_TIMEOUT_MILLIS) { !keyboardVisible() }
    }

    @Test
    fun theFieldIsFocusedWithTheKeyboardOpenOnArrival() {
        show()
        rule.onNodeWithTag("searchField").assertIsFocused()
        rule.waitUntil(KEYBOARD_TIMEOUT_MILLIS) { keyboardVisible() }
    }

    @Test
    fun nothingTypedShowsTheHintNotTheNoResultsMessage() {
        show()
        rule.onNodeWithTag("searchHint").assertIsDisplayed()
        rule.onNodeWithTag("searchNoResults").assertDoesNotExist()
    }

    @Test
    fun noMatchShowsTheNoResultsMessageNotTheHint() {
        state = SearchUi("zzz", emptyList(), loaded = true)
        show()
        rule.onNodeWithTag("searchNoResults").assertIsDisplayed()
        rule.onNodeWithTag("searchHint").assertDoesNotExist()
    }

    @Test
    fun whileSearchingNeitherEmptyMessageShows() {
        state = SearchUi("zzz", emptyList(), loaded = false)
        show()
        rule.onNodeWithTag("searchNoResults").assertDoesNotExist()
        rule.onNodeWithTag("searchHint").assertDoesNotExist()
    }

    @Test
    fun aResultShowsItsDateAndTimeOnOneLineThenItsMoodAndText() {
        state = SearchUi("cafe", listOf(result(1, "Café au lait with Sam", level = 4)), loaded = true)
        show()
        // One line holds the date and the time (9:00 whether the device shows 9:00 AM or 09:00).
        val line = rule.onNodeWithText(mediumDate(day), substring = true, useUnmergedTree = true)
        line.assertIsDisplayed()
        line.assert(hasText("9:00", substring = true))
        rule.onAllNodesWithText(fullDate(day)).assertCountEquals(0)
        // The mood is a drawn face named after its level, not an emoji.
        rule.onNodeWithContentDescription("Good mood").assertIsDisplayed()
        rule.assertNoEmoji()
        rule.onNodeWithText("Café au lait with Sam").assertIsDisplayed()
    }

    private fun fullDate(date: LocalDate) =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()).format(date)

    private fun mediumDate(date: LocalDate) =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(date)

    @Test
    fun eachResultCarriesItsOwnDateWithNoDayHeadings() {
        val earlier = day.minusDays(5)
        state =
            SearchUi(
                "note",
                listOf(
                    result(1, "Evening note", date = day, time = LocalTime.of(20, 0)),
                    result(2, "Morning note", date = day, time = LocalTime.of(9, 0)),
                    result(3, "Old note", date = earlier, time = LocalTime.of(10, 0)),
                ),
                loaded = true,
            )
        show(Modifier.size(360.dp, 640.dp))
        closeKeyboard()
        // No day headings: each result's line has its own date.
        rule.onAllNodesWithText(fullDate(day)).assertCountEquals(0)
        rule.onAllNodesWithText(fullDate(earlier)).assertCountEquals(0)
        rule.onAllNodesWithText(mediumDate(day), substring = true, useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodesWithText(mediumDate(earlier), substring = true, useUnmergedTree = true).assertCountEquals(1)
        val evening = rule.onNodeWithText("Evening note", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val morning = rule.onNodeWithText("Morning note", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val old = rule.onNodeWithText("Old note", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(evening.bottom <= morning.top && morning.bottom <= old.top)
        // The date and time line sits 4dp above its text.
        val line = rule.onNodeWithText("9:00", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(4f, (morning.top - line.bottom).value, 0.75f)
    }

    @Test
    fun tappingAResultOpensItsDay() {
        state = SearchUi("note", listOf(result(1, "A note")), loaded = true)
        show()
        rule.onNodeWithText("A note").performClick()
        assertEquals(listOf(day), opened)
    }

    @Test
    fun theFieldIsAFilledPillStarting4dpAfterTheBackTarget() {
        show(Modifier.size(360.dp, 640.dp))
        closeKeyboard()
        val back = rule.onNodeWithContentDescription("Back").getUnclippedBoundsInRoot()
        val field = rule.onNodeWithTag("searchField").getUnclippedBoundsInRoot()
        assertEquals(48f, back.width.value, 0.5f)
        assertEquals(4f, (field.left - back.right).value, 0.5f)
        // Filled and borderless: the field's own background is not the page's.
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        val middle = ((field.top.value + field.bottom.value) / 2 * density).toInt()
        val inside = image[((field.left.value + 10f) * density).toInt(), middle]
        val page = image[((field.left.value - 2f) * density).toInt(), middle]
        assertTrue("field $inside is the page $page", inside != page)
        // A pill: the corner of its box shows the page.
        val corner = image[((field.left.value + 1f) * density).toInt(), ((field.top.value + 1f) * density).toInt()]
        assertEquals(page, corner)
    }

    @Test
    fun matchedWordsAreHighlightedInTheOriginalText() {
        state = SearchUi("cafe sam", listOf(result(1, "Café au lait with Sam")), loaded = true)
        show()
        val node = rule.onNodeWithText("Café au lait with Sam", useUnmergedTree = true).fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text]
        val marked = text.single().spanStyles.filter { it.item.background != Color.Unspecified }
        assertEquals(listOf(0 to 4, 18 to 21), marked.map { it.start to it.end })
        // The fixed sand mark and its text colour, not a theme container.
        val mark = searchMarkFor(dark = false)
        marked.forEach {
            assertEquals(mark.background, it.item.background)
            assertEquals(mark.text, it.item.color)
        }
    }

    @Test
    fun anUnmatchedResultTextHasNoHighlight() {
        state = SearchUi("zzz", listOf(result(1, "Café au lait")), loaded = true)
        show()
        val node = rule.onNodeWithText("Café au lait", useUnmergedTree = true).fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text]
        assertEquals(0, text.single().spanStyles.size)
    }

    @Test
    fun aResultWithoutACheckinShowsNoMood() {
        state = SearchUi("note", listOf(result(1, "A plain note")), loaded = true)
        show()
        rule.onNodeWithText("A plain note").assertIsDisplayed()
        MOODS.forEach { rule.onNodeWithContentDescription(it).assertDoesNotExist() }
    }

    @Test
    fun longTextIsCutAfterAFewLines() {
        val long = "word ".repeat(400)
        state = SearchUi("word", listOf(result(1, long)), loaded = true)
        show(Modifier.size(360.dp, 640.dp))
        // The row is the date line plus three lines of text plus padding, about 130dp; 400 words in full would
        // be many times that.
        val height = rule.onNodeWithText("word word", substring = true).getUnclippedBoundsInRoot().height
        assertTrue("row is $height tall", height < 160.dp)
    }

    @Test
    fun typingReportsTheQuery() {
        show()
        rule.onNodeWithTag("searchField").performTextInput("caf")
        assertEquals("caf", typed.last())
        rule.onNodeWithTag("searchField").assertTextContains("caf")
    }

    /**
     * The real view model behind the real route, typed into key by key as fast as the instrumentation can send
     * (no waiting for the screen between keys), the way a quick typist or a swipe keyboard does. The field must
     * keep every character, in order. (An IME composition itself cannot be driven from a test without a real
     * IME; the same fast path is what scrambled it, and it is checked by hand with `adb shell input text`.)
     */
    @Test
    fun fastTypingThroughTheRealViewModelKeepsEveryCharacterInOrder() {
        val viewModel = SearchViewModel({ flowOf(emptyList()) }, SavedStateHandle())
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                SearchRoute(onBack = {}, onOpenDay = {}, viewModel = viewModel)
            }
        }
        rule.onNodeWithTag("searchField").assertIsFocused()
        val typed = "river dentist walk by the lake"
        // The same `input text` command as adb: its key events arrive back to back, not one per frame.
        val shell =
            InstrumentationRegistry
                .getInstrumentation()
                .uiAutomation
                .executeShellCommand("input text ${typed.replace(" ", "%s")}")
        ParcelFileDescriptor.AutoCloseInputStream(shell).use { it.readBytes() }
        rule.waitForIdle()
        rule.onNodeWithTag("searchField").assertTextEquals(typed)
        assertEquals(typed, viewModel.state.value.query)
    }

    /**
     * Several inputs with the screen's frame clock stopped between them, so the view model's answer cannot come
     * back before the next key: the field must be bound to a state that already has what was typed.
     */
    @Test
    fun typingSeveralTimesBeforeTheScreenHasRecomposedKeepsEverything() {
        val viewModel = SearchViewModel({ flowOf(emptyList()) }, SavedStateHandle())
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                SearchRoute(onBack = {}, onOpenDay = {}, viewModel = viewModel)
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        listOf("riv", "er", " dent", "ist").forEach { rule.onNodeWithTag("searchField").performTextInput(it) }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithTag("searchField").assertTextEquals("river dentist")
    }

    @Test
    fun clearEmptiesTheQuery() {
        state = SearchUi("caf", emptyList(), loaded = true)
        show()
        rule.onNodeWithContentDescription("Clear").performClick()
        assertEquals("", typed.last())
    }

    @Test
    fun backCallsOnBack() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun tappingAResultOpensThatDay() {
        val other = LocalDate.of(2026, 10, 3)
        state = SearchUi("note", listOf(result(1, "first note"), result(2, "second note", date = other)), true)
        show()
        rule.onNodeWithText("second note").performClick()
        assertEquals(listOf(other), opened)
    }

    @Test
    fun worksOnANarrowScreenAtTheLargestFont() {
        state = SearchUi("walk", List(5) { result(it + 1L, "Long walk after lunch $it", level = 3) }, true)
        show(Modifier.size(320.dp, 480.dp), fontScale = 2f)
        closeKeyboard()
        rule.onNodeWithTag("searchField").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.onNodeWithText("Long walk after lunch 0").assertIsDisplayed()
        rule.onNodeWithTag("searchResults").performScrollToNode(hasText("Long walk after lunch 4"))
        rule.onNodeWithText("Long walk after lunch 4").assertIsDisplayed()
    }

    @Test
    fun worksInLandscape() {
        state = SearchUi("walk", List(5) { result(it + 1L, "Long walk after lunch $it", level = 3) }, true)
        show(Modifier.size(640.dp, 320.dp))
        closeKeyboard()
        rule.onNodeWithTag("searchField").assertIsDisplayed()
        rule.onNodeWithText("Long walk after lunch 0").assertIsDisplayed()
        rule.onNodeWithTag("searchResults").performScrollToNode(hasText("Long walk after lunch 4"))
        rule.onNodeWithText("Long walk after lunch 4").assertIsDisplayed()
    }

    @Test
    fun theHintAlsoFitsLandscape() {
        show(Modifier.size(640.dp, 320.dp))
        closeKeyboard()
        rule.onNodeWithTag("searchHint").assertIsDisplayed()
    }

    @Test
    fun backFromADayKeepsTheQueryAndResults() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db = database
        val repo = JournalRepository(database)
        runBlocking {
            repo.addEntry(day, LocalTime.of(9, 0), "Café au lait with Sam")
            repo.addEntry(day.minusDays(1), LocalTime.of(8, 0), "Tea instead")
        }
        lateinit var navController: NavHostController
        rule.setContent {
            navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                NavGraph(
                    navController = navController,
                    clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC),
                    home = { _, _, _ -> Text("home") },
                    search = { onBack, onOpenDay ->
                        SearchRoute(
                            onBack = onBack,
                            onOpenDay = onOpenDay,
                            viewModel = viewModel(factory = SearchViewModel.factory(repo::search)),
                        )
                    },
                    day = { date, onBack, _, _ ->
                        Text("day $date")
                        Button(onClick = onBack) { Text("up") }
                    },
                )
            }
        }
        rule.runOnIdle { navController.navigate(Routes.SEARCH) }
        rule.onNodeWithTag("searchField").performTextInput("cafe")
        waitForResultCount(1)
        rule.onNodeWithText("Café au lait with Sam").performClick()
        rule.onNodeWithText("day $day").assertIsDisplayed()
        // Longer than the 5 s the view model keeps searching after its screen has left.
        Thread.sleep(AWAY_MILLIS)

        rule.onNodeWithText("up").performClick()
        rule.waitForIdle()
        // Right away, with no waiting: the results must not vanish and come back.
        rule.onNodeWithTag("searchField").assertTextContains("cafe")
        rule.onAllNodesWithTag("searchResult").assertCountEquals(1)
        waitForResultCount(1)
        rule.onAllNodesWithTag("searchResult").onFirst().assertIsDisplayed()
        assertEquals(Routes.SEARCH, rule.runOnIdle { navController.currentBackStackEntry?.destination?.route })
        // Search is not a tab: no bottom bar.
        rule.onNodeWithText("Calendar").assertDoesNotExist()
    }

    private fun waitForResultCount(count: Int) {
        rule.waitUntil(RESULTS_TIMEOUT_MILLIS) {
            rule.onAllNodesWithTag("searchResult").fetchSemanticsNodes().size == count
        }
    }

    private companion object {
        const val KEYBOARD_TIMEOUT_MILLIS = 5_000L
        const val RESULTS_TIMEOUT_MILLIS = 5_000L
        const val AWAY_MILLIS = 6_000L
        val MOODS = listOf("Very low mood", "Low mood", "Okay mood", "Good mood", "Great mood")
    }
}
