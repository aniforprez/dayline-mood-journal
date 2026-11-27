package com.dayline.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.dayline.app.ui.mood.MoodLevels
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val ScreenPadding = 16.dp
private val MinTouchTarget = 48.dp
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
    SearchContent(state, { viewModel.setQuery(it) }, onOpenDay, onBack, modifier)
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
            state.results.isNotEmpty() -> Results(state.results, onOpenResult)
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
        Modifier.fillMaxWidth().padding(end = ScreenPadding, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, Modifier.size(MinTouchTarget)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester).testTag("searchField"),
            placeholder = { Text(stringResource(R.string.search_field_label)) },
            singleLine = true,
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

@Suppress("UnstableCollections") // A list of results that is replaced as a whole.
@Composable
private fun Results(
    results: List<SearchResult>,
    onOpenResult: (LocalDate) -> Unit,
) {
    val timeFormat = rememberTimeFormatter()
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    LazyColumn(
        Modifier.fillMaxSize().testTag("searchResults"),
        contentPadding = PaddingValues(top = 8.dp, bottom = ScreenPadding),
    ) {
        items(results, key = { it.entry.id }) { result ->
            ResultRow(result, dateFormat, timeFormat, onOpenResult)
            HorizontalDivider()
        }
    }
}

@Composable
private fun ResultRow(
    result: SearchResult,
    dateFormat: DateTimeFormatter,
    timeFormat: TimeOfDayFormatter,
    onOpen: (LocalDate) -> Unit,
) {
    val entry = result.entry
    val mood = result.level?.let { MoodLevels.of(it) }
    Column(
        Modifier
            .testTag("searchResult")
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = stringResource(R.string.calendar_open_day)) { onOpen(entry.date) }
            .padding(horizontal = ScreenPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val whenText =
                stringResource(
                    R.string.search_result_when,
                    dateFormat.format(entry.date),
                    timeFormat.format(entry.time),
                )
            Text(
                text = whenText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (mood != null) {
                val description = stringResource(R.string.strip_mood, stringResource(mood.nameRes))
                Text(mood.emoji, Modifier.semantics { contentDescription = description })
            }
        }
        Text(entry.text, maxLines = RESULT_MAX_LINES, overflow = TextOverflow.Ellipsis)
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
                Modifier.padding(horizontal = ScreenPadding).testTag(tag),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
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
