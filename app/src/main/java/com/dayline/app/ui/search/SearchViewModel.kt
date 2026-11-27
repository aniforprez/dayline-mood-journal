package com.dayline.app.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.db.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take

/** How long the query must stay unchanged before it is searched. */
internal const val DEBOUNCE_MILLIS = 200L
private const val STOP_TIMEOUT_MILLIS = 5_000L

data class SearchUi(
    val query: String,
    /** The results of the latest query that finished searching; the previous ones while the next is pending. */
    val results: List<SearchResult>,
    /** True when [results] are for [query]; false while a newer query is waiting to be searched. */
    val loaded: Boolean = true,
)

private class Found(
    val query: String,
    val results: List<SearchResult>,
)

/**
 * The search field and its results. The query is kept in the [SavedStateHandle], so it survives process death
 * and coming back from a day opened from a result. [search] is `JournalRepository::search`.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    search: (String) -> Flow<List<SearchResult>>,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    private val query = savedState.getStateFlow(QUERY_KEY, "")

    /** The last answer. The upstream stops while the screen is away, so this seeds it when it comes back. */
    private var lastFound: Found? = null

    /**
     * The query to search: the current one at once whenever the upstream (re)starts, so coming back from a day is
     * not delayed; after that, clearing the field is at once and typing waits for a pause.
     */
    private val queriesToSearch: Flow<String> =
        merge(
            query.take(1),
            query.drop(1).debounce { if (it.isBlank()) 0L else DEBOUNCE_MILLIS },
        )

    private val found: Flow<Found?> =
        queriesToSearch
            .flatMapLatest { q -> search(q).map { Found(q, it).also { found -> lastFound = found } } }
            .onStart<Found?> { emit(lastFound) }

    val state: StateFlow<SearchUi> =
        combine(query, found) { q, latest ->
            SearchUi(q, latest?.results.orEmpty(), loaded = latest?.query == q)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            SearchUi(query.value, emptyList(), loaded = false),
        )

    fun setQuery(text: String) {
        savedState[QUERY_KEY] = text
    }

    companion object {
        internal const val QUERY_KEY = "query"

        fun factory(search: (String) -> Flow<List<SearchResult>>) =
            viewModelFactory { initializer { SearchViewModel(search, createSavedStateHandle()) } }
    }
}
