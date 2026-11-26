package com.dayline.app.ui.mood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.calendar.DayCellInfo
import com.dayline.app.ui.calendar.MonthDayCell
import com.dayline.app.ui.calendar.MonthGridLayout
import com.dayline.app.ui.calendar.MonthHeader
import com.dayline.app.ui.calendar.SelectedHeading
import com.dayline.app.ui.calendar.firstDayOfWeekFor
import com.dayline.app.ui.calendar.monthTitle
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.home.rememberTimeFormatter
import com.dayline.app.ui.navigation.BottomBarMetrics
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val ScreenPadding = 16.dp
private val SectionGap = 16.dp
private val MinTouchTarget = 48.dp

/** What the Mood screen can do. */
class MoodActions(
    val onPreviousMonth: () -> Unit = {},
    val onNextMonth: () -> Unit = {},
    /** A first tap on a day selects it. */
    val onSelect: (LocalDate) -> Unit = {},
    /** Tapping the selected day opens its Day screen. */
    val onOpenDay: (LocalDate) -> Unit = {},
)

/** Mood tab: wires [MoodViewModel] to [MoodContent]. */
@Composable
fun MoodRoute(
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    firstDay: DayOfWeek = firstDayOfWeekFor(LocalConfiguration.current.locales[0]),
    viewModel: MoodViewModel = viewModel(key = "mood-$firstDay", factory = rememberFactory(firstDay)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions =
        remember(viewModel, onOpenDay) {
            MoodActions(
                onPreviousMonth = { viewModel.previousMonth() },
                onNextMonth = { viewModel.nextMonth() },
                onSelect = { viewModel.select(it) },
                onOpenDay = onOpenDay,
            )
        }
    MoodContent(state, actions, modifier)
}

@Composable
private fun rememberFactory(firstDay: DayOfWeek): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services, firstDay) { MoodViewModel.factory(services.repository, services.clock, firstDay) }
}

/**
 * Stateless Mood screen: the month pager, the trend line, the emoji grid and the selected day's detail, in one
 * scrolling list so a large font or landscape never clips anything. The grid is the Calendar's; its cells show only
 * the day's mood. A first tap on a day selects it; tapping the selected day opens it.
 */
@Composable
fun MoodContent(
    state: MoodUi,
    actions: MoodActions,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val timeFormat = rememberTimeFormatter()
    val recorded = state.trend.count { it != null }
    val trendDescription =
        stringResource(
            R.string.mood_trend_description,
            remember(state.month, locale) { monthTitle(state.month, locale) },
            pluralStringResource(R.plurals.mood_trend_days, recorded, recorded),
        )
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("moodList"),
        // The bottom padding clears the + button, which rises above the bar into the content.
        contentPadding = PaddingValues(top = 8.dp, bottom = ScreenPadding + BottomBarMetrics.BUTTON_PROTRUSION),
    ) {
        item { MonthHeader(state.month, state.today, actions.onPreviousMonth, actions.onNextMonth) }
        item { MoodGrid(state, actions) }
        item {
            TrendLine(
                levels = state.trend,
                // Said only once the month is known, so nothing reads "0 days recorded" while it is still loading.
                description = trendDescription.takeIf { state.loaded },
                modifier = Modifier.padding(horizontal = ScreenPadding, vertical = SectionGap).testTag("moodTrend"),
            )
        }
        if (state.loaded && state.selected != null) {
            item { SelectedDayDetail(state, state.selected) }
            if (state.selectedCheckins.isNotEmpty()) {
                item { CheckinsHeading(state.selectedCheckins.size) }
                items(state.selectedCheckins, key = { it.id }) { CheckinRow(it, timeFormat) }
            }
        }
    }
}

@Composable
private fun MoodGrid(
    state: MoodUi,
    actions: MoodActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    val levels = remember(state.days) { state.days.toMap() }
    MonthGridLayout(state.weeks, { it }, Modifier.testTag("moodGrid")) { date, cellModifier ->
        val level = levels[date]
        val isSelected = date == state.selected
        val moodText =
            level?.let { MoodLevels.of(it) }?.let { stringResource(R.string.strip_mood, stringResource(it.nameRes)) }
                ?: stringResource(R.string.strip_no_mood)
        val description = stringResource(R.string.mood_day_description, dateFormat.format(date), moodText)
        val spoken = if (date == state.today) stringResource(R.string.strip_today_prefix, description) else description
        MonthDayCell(
            date = date,
            today = state.today,
            isSelected = isSelected,
            info =
                DayCellInfo(
                    tag = "moodDay_$date",
                    description = spoken,
                    clickLabel =
                        stringResource(if (isSelected) R.string.calendar_open_day else R.string.calendar_select_day),
                    emoji = level?.let { MoodLevels.of(it) }?.emoji,
                ),
            // A first tap selects; tapping the selected day opens it, whether or not it has anything yet.
            onClick = { if (isSelected) actions.onOpenDay(date) else actions.onSelect(date) },
            modifier = cellModifier,
        )
    }
}

/** The selected day's date and its mood, worded as the Day screen words it. */
@Composable
private fun SelectedDayDetail(
    state: MoodUi,
    date: LocalDate,
) {
    val mood = state.selectedMood?.let { MoodLevels.of(it) }
    val title = mood?.let { stringResource(it.nameRes) } ?: stringResource(R.string.day_mood_none)
    val caption =
        when {
            mood == null -> stringResource(R.string.day_mood_none_hint)
            state.selectedIsExplicit -> stringResource(R.string.day_mood_set)
            else -> stringResource(R.string.day_mood_auto)
        }
    Column(Modifier.fillMaxWidth().testTag("moodDetail")) {
        SelectedHeading(date)
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenPadding),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Row(
                Modifier.padding(16.dp).heightIn(min = MinTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(text = mood?.emoji ?: "·", fontSize = 40.sp, modifier = Modifier.clearAndSetSemantics {})
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckinsHeading(count: Int) {
    Text(
        text = pluralStringResource(R.plurals.day_checkin_count, count, count),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = SectionGap, bottom = 4.dp),
    )
}

/** One check-in of the day: its time and its emoji. */
@Composable
private fun CheckinRow(
    checkin: DayCheckin,
    timeFormat: TimeOfDayFormatter,
) {
    val mood = MoodLevels.of(checkin.level)
    val time = timeFormat.format(checkin.time)
    val description =
        mood?.let { stringResource(R.string.timeline_checkin_description, stringResource(it.nameRes), time) } ?: time
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .padding(horizontal = ScreenPadding)
            .testTag("moodCheckin_${checkin.id}")
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(mood?.emoji ?: "·", style = MaterialTheme.typography.titleLarge)
        Text(time, style = MaterialTheme.typography.bodyLarge)
    }
}
