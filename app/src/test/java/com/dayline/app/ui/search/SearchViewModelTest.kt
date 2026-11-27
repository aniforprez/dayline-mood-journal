package com.dayline.app.ui.search

import androidx.lifecycle.SavedStateHandle
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private val SearchViewModel.ui: SearchUi get() = state.value

private fun SearchUi.texts(): List<String> = results.map { it.entry.text }

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val searched = mutableListOf<String>()

    /** What each query answers with, after [delays] milliseconds (default none). */
    private val answers = mutableMapOf<String, List<SearchResult>>()
    private val delays = mutableMapOf<String, Long>()

    private val fakeSearch: (String) -> Flow<List<SearchResult>> = { query ->
        searched += query
        flow {
            delays[query]?.let { delay(it) }
            emit(answers[query].orEmpty())
        }
    }

    @Before
    fun setUp() {
        // runTest picks up this dispatcher's scheduler, so viewModelScope and the test share virtual time.
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun result(
        id: Long,
        text: String,
        level: Int? = null,
    ) = SearchResult(
        EntryEntity(id, LocalDate.of(2026, 11, 20), LocalTime.of(9, 0), text, Instant.EPOCH, Instant.EPOCH),
        level,
    )

    private fun TestScope.newViewModel(handle: SavedStateHandle = SavedStateHandle()): SearchViewModel {
        val vm = SearchViewModel(fakeSearch, handle)
        backgroundScope.launch { vm.state.collect {} }
        runCurrent() // the screen is showing before anything is typed
        return vm
    }

    @Test
    fun startsEmptyWithNothingTypedAndNoSearch() =
        runTest {
            val vm = newViewModel()
            advanceTimeBy(1_000)
            assertEquals("", vm.ui.query)
            assertTrue(vm.ui.results.isEmpty())
            assertTrue(vm.ui.loaded)
        }

    @Test
    fun resultsAppearAfterTheDebounce() =
        runTest {
            answers["moved"] = listOf(result(1, "Moved house"))
            val vm = newViewModel()
            vm.setQuery("moved")
            advanceTimeBy(DEBOUNCE_MILLIS - 1)
            runCurrent()
            assertEquals("moved", vm.ui.query)
            assertTrue(vm.ui.results.isEmpty())
            assertFalse(vm.ui.loaded)
            assertTrue(searched.none { it == "moved" })

            advanceTimeBy(2)
            runCurrent()
            assertEquals(listOf("Moved house"), vm.ui.texts())
            assertTrue(vm.ui.loaded)
        }

    @Test
    fun typingFastSearchesOnlyForTheLastQuery() =
        runTest {
            answers["abc"] = listOf(result(1, "abc"))
            val vm = newViewModel()
            listOf("a", "ab", "abc").forEach {
                vm.setQuery(it)
                advanceTimeBy(DEBOUNCE_MILLIS / 4)
            }
            advanceTimeBy(DEBOUNCE_MILLIS * 2)
            runCurrent()
            assertEquals(listOf("abc"), searched.filter { it.isNotEmpty() })
            assertEquals(listOf("abc"), vm.ui.texts())
        }

    @Test
    fun onlyTheLatestQuerysResultsEverShow() =
        runTest {
            answers["a"] = listOf(result(1, "from a"))
            answers["ab"] = listOf(result(2, "from ab"))
            delays["a"] = 1_000
            val seen = mutableListOf<List<String>>()
            val vm = SearchViewModel(fakeSearch, SavedStateHandle())
            backgroundScope.launch { vm.state.collect { state -> seen += state.texts() } }
            runCurrent()

            vm.setQuery("a")
            advanceTimeBy(DEBOUNCE_MILLIS + 100) // "a" is now searching, slowly
            vm.setQuery("ab")
            advanceTimeBy(DEBOUNCE_MILLIS + 100)
            advanceTimeBy(5_000)
            runCurrent()

            assertEquals(listOf("from ab"), vm.ui.texts())
            assertTrue(seen.none { "from a" in it })
        }

    @Test
    fun keepsTheLastResultsWhileTheNextQueryIsPending() =
        runTest {
            answers["a"] = listOf(result(1, "from a"))
            val vm = newViewModel()
            vm.setQuery("a")
            advanceTimeBy(DEBOUNCE_MILLIS + 1)
            runCurrent()
            vm.setQuery("ab")
            runCurrent()
            assertFalse(vm.ui.loaded)
            assertEquals(listOf("from a"), vm.ui.texts())
        }

    @Test
    fun clearingTheQueryClearsAtOnce() =
        runTest {
            answers["a"] = listOf(result(1, "from a"))
            val vm = newViewModel()
            vm.setQuery("a")
            advanceTimeBy(DEBOUNCE_MILLIS + 1)
            runCurrent()
            vm.setQuery("")
            runCurrent()
            assertTrue(vm.ui.results.isEmpty())
            assertTrue(vm.ui.loaded)
        }

    @Test
    fun theQuerySurvivesProcessDeath() =
        runTest {
            val first = SavedStateHandle()
            val vm = newViewModel(first)
            vm.setQuery("moved")

            // The new process starts from what was saved.
            answers["moved"] = listOf(result(1, "Moved house"))
            val saved = mapOf(SearchViewModel.QUERY_KEY to first.get<String>(SearchViewModel.QUERY_KEY))
            val restored = newViewModel(SavedStateHandle(saved))
            assertEquals("moved", restored.ui.query)
            advanceTimeBy(DEBOUNCE_MILLIS + 1)
            runCurrent()
            assertEquals(listOf("Moved house"), restored.ui.texts())
        }

    /**
     * What the field shows is a state the view model changes the moment a character is typed, with no flow,
     * dispatcher or collector between: a value that comes back later resets the text, the cursor and an IME's
     * composition, and fast typing is lost or reordered.
     */
    @Test
    fun theTypedQueryIsInTheFieldsStateAtOnceWithNothingRunning() {
        val handle = SavedStateHandle()
        val vm = SearchViewModel(fakeSearch, handle)
        assertEquals("", vm.query)
        vm.setQuery("r")
        vm.setQuery("ri")
        vm.setQuery("riv")
        assertEquals("riv", vm.query)
        assertEquals("riv", handle.get<String>(SearchViewModel.QUERY_KEY))
    }

    @Test
    fun theFieldsStateStartsFromTheSavedQuery() {
        val vm = SearchViewModel(fakeSearch, SavedStateHandle(mapOf(SearchViewModel.QUERY_KEY to "moved")))
        assertEquals("moved", vm.query)
    }

    @Test
    fun resultsAreStillThereWhenTheScreenComesBackAfterTheUpstreamStopped() =
        runTest {
            answers["moved"] = listOf(result(1, "Moved house"))
            val vm = SearchViewModel(fakeSearch, SavedStateHandle())
            val first = launch { vm.state.collect {} }
            runCurrent()
            vm.setQuery("moved")
            advanceTimeBy(DEBOUNCE_MILLIS + 1)
            runCurrent()
            assertEquals(listOf("Moved house"), vm.ui.texts())

            // Away on a Day screen for longer than the 5 s the upstream is kept.
            first.cancel()
            advanceTimeBy(6_000)
            runCurrent()

            val seen = mutableListOf<SearchUi>()
            val second = launch { vm.state.collect { seen += it } }
            runCurrent() // no time passes: no debounce is waited for
            second.cancel()
            assertTrue(seen.isNotEmpty())
            assertTrue("a state without results: $seen", seen.all { it.texts() == listOf("Moved house") })
            assertTrue(seen.last().loaded)
        }

    @Test
    fun resultsCarryTheMoodLevelOfTheLinkedCheckin() =
        runTest {
            answers["note"] = listOf(result(1, "note one", level = 4), result(2, "note two", level = null))
            val vm = newViewModel()
            vm.setQuery("note")
            advanceTimeBy(DEBOUNCE_MILLIS + 1)
            runCurrent()
            assertEquals(listOf(4, null), vm.ui.results.map { it.level })
        }

    @Test
    fun noMatchIsLoadedAndEmpty() =
        runTest {
            val vm = newViewModel()
            vm.setQuery("zzz")
            advanceTimeBy(DEBOUNCE_MILLIS + 1)
            runCurrent()
            assertTrue(vm.ui.results.isEmpty())
            assertTrue(vm.ui.loaded)
            assertEquals("zzz", vm.ui.query)
        }
}
