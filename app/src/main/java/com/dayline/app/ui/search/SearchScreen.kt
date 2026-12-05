package com.dayline.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.data.db.SearchResult
import com.dayline.app.services
import com.dayline.app.ui.common.CenteredRemainder
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.mood.MoodFace
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.searchMark
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val MinTouchTarget = 48.dp
private val ResultFaceSize = 16.dp
private const val RESULT_MAX_LINES = 3

/** Search: wires [SearchViewModel] to [SearchContent]. [onOpenDay] gets the date of the tapped result. */
@Composable
fun SearchRoute(
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = viewModel(factory = rememberSearchViewModelFactory()),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The field shows the view model's own state, which has what was typed the moment it was typed; the flow's
    // copy of the query comes back later and is only for the results.
    SearchContent(state.copy(query = viewModel.query), { viewModel.setQuery(it) }, onOpenDay, onBack, modifier)
}

@Composable
private fun rememberSearchViewModelFactory(): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services) { SearchViewModel.factory(services.repository::search) }
}

/** Stateless search screen: the field with a back button, then the results or one of the two empty messages. */
@Composable
fun SearchContent(
    state: SearchUi,
    onQueryChange: (String) -> Unit,
    onOpenResult: (LocalDate) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().imePadding()) {
        SearchBar(state.query, onQueryChange, onBack)
        when {
            state.results.isNotEmpty() -> Results(state.results, state.query, onOpenResult)
            state.query.isBlank() -> EmptyMessage("searchHint", R.string.search_hint_title, R.string.search_hint_body)
            state.loaded ->
                EmptyMessage("searchNoResults", R.string.search_no_results_title, R.string.search_no_results_body)
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Once per visit: coming back from a day does not pop the keyboard up again.
    var focusedOnArrival by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!focusedOnArrival) {
            focusRequester.requestFocus()
            keyboard?.show()
            focusedOnArrival = true
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = Spacing.Xs, end = Spacing.Md, top = Spacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        IconButton(onClick = onBack, Modifier.size(MinTouchTarget)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester).testTag("searchField"),
            placeholder = { Text(stringResource(R.string.search_field_label)) },
            singleLine = true,
            shape = CircleShape,
            colors =
                TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = Color.Transparent,
                ),
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }, Modifier.size(MinTouchTarget)) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
    }
}

/** The results in their order, with each run of results on one day under that day. */
internal fun groupByDay(results: List<SearchResult>): List<Pair<LocalDate, List<SearchResult>>> {
    val groups = mutableListOf<Pair<LocalDate, MutableList<SearchResult>>>()
    results.forEach {
        val last = groups.lastOrNull()
        if (last != null && last.first == it.entry.date) {
            last.second += it
        } else {
            groups += it.entry.date to mutableListOf(it)
        }
    }
    return groups
}

/** Results grouped under a day heading, each in the timeline style: its time, then its text. */
@Suppress("UnstableCollections") // A list of results that is replaced as a whole.
@Composable
private fun Results(
    results: List<SearchResult>,
    query: String,
    onOpenResult: (LocalDate) -> Unit,
) {
    val timeFormat = rememberTimeFormatter()
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    val groups = remember(results) { groupByDay(results) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("searchResults"),
        contentPadding = PaddingValues(start = Spacing.Md, end = Spacing.Md, top = Spacing.Sm, bottom = Spacing.Md),
    ) {
        groups.forEachIndexed { index, (date, group) ->
            item(key = "day-$date", contentType = "day") {
                DayHeading(dateFormat.format(date), isFirst = index == 0, onClick = { onOpenResult(date) })
            }
            items(group, key = { it.entry.id }, contentType = { "result" }) { result ->
                ResultRow(result, query, timeFormat, onOpenResult)
            }
        }
    }
}

@Composable
private fun DayHeading(
    text: String,
    isFirst: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = if (isFirst) 0.dp else Spacing.Lg)
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = stringResource(R.string.calendar_open_day), onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = DaylineType.sectionLabel,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun ResultRow(
    result: SearchResult,
    query: String,
    timeFormat: TimeOfDayFormatter,
    onOpen: (LocalDate) -> Unit,
) {
    val entry = result.entry
    val mood = result.level?.let { MoodLevels.of(it) }
    val text = highlighted(entry.text, query)
    Column(
        Modifier
            .testTag("searchResult")
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = stringResource(R.string.calendar_open_day)) { onOpen(entry.date) }
            .padding(vertical = Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = timeFormat.format(entry.time),
                style = DaylineType.time,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (mood != null) {
                val description = stringResource(R.string.strip_mood, stringResource(mood.nameRes))
                // The 13sp time style's emoji, about 1.15 times its size.
                MoodFace(mood.level, ResultFaceSize, Modifier.padding(start = Spacing.Sm), description = description)
            }
        }
        Text(text, style = DaylineType.entryText, maxLines = RESULT_MAX_LINES, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * [text] with the parts that match [query] marked in the fixed sand [searchMark] pair. The ranges are worked out
 * once per text and query (not on every recomposition), and only for the part of the text that can show.
 */
@Composable
private fun highlighted(
    text: String,
    query: String,
): AnnotatedString {
    val mark = searchMark()
    return remember(text, query, mark) {
        buildAnnotatedString {
            append(text)
            highlightRanges(text, query).forEach {
                addStyle(SpanStyle(color = mark.text, background = mark.background), it.start, it.end)
            }
        }
    }
}

@Composable
private fun EmptyMessage(
    tag: String,
    titleRes: Int,
    bodyRes: Int,
) {
    CenteredRemainder(
        bottomInset = 0.dp,
        message = {
            Column(
                Modifier.padding(horizontal = Spacing.Md).testTag(tag),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                Text(
                    stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(bodyRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        },
    ) {}
}
