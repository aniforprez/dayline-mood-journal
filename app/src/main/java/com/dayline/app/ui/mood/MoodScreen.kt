package com.dayline.app.ui.mood

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.calendar.currentFirstDay
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.PeriodHeader
import com.dayline.app.ui.common.Stat
import com.dayline.app.ui.common.StatCards
import com.dayline.app.ui.common.TwoPane
import com.dayline.app.ui.common.YearGrid
import com.dayline.app.ui.common.periodLabel
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.moodPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** The trend's line height in the wide layout, where the pane is as tall as the window. */
private val WideTrendHeight = 180.dp
private val LegendSquare = 10.dp

/** The labelMedium (12sp) emoji's visible size. */
private val LegendFaceSize = 14.dp
private val LegendCorner = 2.dp
private const val MONTH_LABEL_STEP = 7

/** What the Mood screen can do. */
class MoodActions(
    val onPrevious: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onGranularity: (Granularity) -> Unit = {},
    /** Tapping a point of the trend, or a square of the year, opens that day. */
    val onOpenDay: (LocalDate) -> Unit = {},
)

/** Mood tab: wires [MoodViewModel] to [MoodContent]. */
@Composable
fun MoodRoute(
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    firstDay: DayOfWeek = currentFirstDay(),
    viewModel: MoodViewModel = viewModel(key = "mood-$firstDay", factory = rememberFactory(firstDay)),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions =
        remember(viewModel, onOpenDay) {
            MoodActions(
                onPrevious = { viewModel.previous() },
                onNext = { viewModel.next() },
                onGranularity = { viewModel.setGranularity(it) },
                onOpenDay = onOpenDay,
            )
        }
    MoodContent(state, actions, modifier, firstDay)
}

@Composable
private fun rememberFactory(firstDay: DayOfWeek): ViewModelProvider.Factory {
    val services = LocalContext.current.services
    return remember(services, firstDay) { MoodViewModel.factory(services.repository, services.clock, firstDay) }
}

/**
 * Stateless Mood screen, in one scrolling list so a large font or landscape never clips anything: the header (title,
 * Week / Month / Year, the period with its arrows), days recorded and the current run, then the trend (Week, Month)
 * or the year in squares (Year), then the mood mix. Tapping a point or a square opens that day. [firstDay] is the
 * first weekday of the year view.
 */
@Composable
fun MoodContent(
    state: MoodUi,
    actions: MoodActions,
    modifier: Modifier = Modifier,
    firstDay: DayOfWeek = currentFirstDay(),
) {
    if (LocalAppLayout.current.wide) {
        // Two panes: the header, the stats and the mix stay on the left, the trend (or the year) is on the right.
        TwoPane(
            modifier = modifier,
            side = {
                MoodHeader(state, actions)
                Spacer(Modifier.height(Spacing.Sm))
                MoodStats(state, stacked = true)
                Spacer(Modifier.height(Spacing.Md))
                MoodMixSection(state)
                Spacer(Modifier.height(Spacing.Md))
            },
            main = {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("moodList"),
                    contentPadding = PaddingValues(vertical = Spacing.Md),
                ) {
                    item { MoodBodySection(state, firstDay, actions, wide = true) }
                }
            },
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("moodList"),
        // The bottom padding clears the + button and the bar, which the content draws under.
        contentPadding = PaddingValues(bottom = tabBottomPadding(Spacing.Md)),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md),
    ) {
        item { MoodHeader(state, actions) }
        item { MoodStats(state) }
        item { MoodBodySection(state, firstDay, actions, wide = false) }
        item { MoodMixSection(state) }
    }
}

@Composable
private fun MoodHeader(
    state: MoodUi,
    actions: MoodActions,
) {
    PeriodHeader(
        title = stringResource(R.string.nav_mood),
        period = state.period,
        today = state.today,
        canGoNext = state.canGoNext,
        onGranularity = actions.onGranularity,
        onPrevious = actions.onPrevious,
        onNext = actions.onNext,
    )
}

@Composable
private fun MoodStats(
    state: MoodUi,
    stacked: Boolean = false,
) {
    val ofDays = stringResource(R.string.stat_of, state.recorded, state.counted)
    val recorded = Stat(ofDays, stringResource(R.string.mood_days_recorded))
    val run = Stat(state.run.toString(), pluralStringResource(R.plurals.mood_run_stat, state.run))
    StatCards(recorded, run, stacked = stacked)
}

/** The trend (Week, Month) or the year in squares (Year). */
@Composable
private fun MoodBodySection(
    state: MoodUi,
    firstDay: DayOfWeek,
    actions: MoodActions,
    wide: Boolean,
) {
    when (val body = state.body) {
        is MoodBody.Trend -> Trend(state, body, actions, if (wide) WideTrendHeight else null)
        is MoodBody.Year -> Year(state, body, firstDay, actions)
    }
}

@Composable
private fun MoodMixSection(state: MoodUi) {
    Section(stringResource(R.string.mood_mix_title)) { MoodMix(state.mix) }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Sm)) {
        Text(
            text = title,
            style = DaylineType.sectionLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.Md).semantics { heading() },
        )
        content()
    }
}

@Composable
private fun Trend(
    state: MoodUi,
    body: MoodBody.Trend,
    actions: MoodActions,
    plotHeight: Dp? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val recorded = state.recorded
    val description =
        stringResource(
            R.string.mood_trend_description,
            remember(state.period, locale) { periodLabel(state.period, locale, state.today) },
            pluralStringResource(R.plurals.mood_trend_days, recorded, recorded),
        )
    val labels = remember(body, locale) { trendLabels(body.dates, state.period.granularity, locale) }
    Section(stringResource(R.string.mood_trend_title)) {
        val modifier = Modifier.padding(horizontal = Spacing.Md).testTag("moodTrend")
        val onPointTap = { index: Int -> actions.onOpenDay(body.dates[index]) }
        // Said only once the period is known, so nothing reads "0 days recorded" while it is still loading.
        val said = description.takeIf { state.loaded }
        if (plotHeight == null) {
            TrendLine(body.levels, labels, said, onPointTap, modifier)
        } else {
            TrendLine(body.levels, labels, said, onPointTap, modifier, plotHeight)
        }
    }
}

/** Under the week the weekday letters; under the month the day of the month every week. */
private fun trendLabels(
    dates: List<LocalDate>,
    granularity: Granularity,
    locale: Locale,
): List<String?> =
    dates.mapIndexed { index, date ->
        when {
            granularity == Granularity.WEEK -> date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
            index % MONTH_LABEL_STEP == 0 -> date.dayOfMonth.toString()
            else -> null
        }
    }

@Composable
private fun Year(
    state: MoodUi,
    body: MoodBody.Year,
    firstDay: DayOfWeek,
    actions: MoodActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    val palette = moodPalette()
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val dateFormat =
        remember(locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        }
    val resources = LocalResources.current
    val firstDayOfYear = state.period.start
    val description = stringResource(R.string.mood_year_description, firstDayOfYear.year.toString())
    Section(stringResource(R.string.mood_year_title)) {
        Column(
            Modifier.semantics { contentDescription = description }.testTag("moodYear"),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md),
        ) {
            YearGrid(
                rows = body.rows,
                firstDay = firstDay,
                tag = "moodDay",
                colorOf = { day -> body.levels[day]?.let { palette.of(it).strong } ?: empty },
                descriptionOf = { day -> dayDescription(resources, dateFormat.format(day), body.levels[day]) },
                onOpenDay = actions.onOpenDay,
            )
            Legend()
        }
    }
}

/** "Monday, 23 November 2026, Good mood": what a screen reader says for a day's square. */
private fun dayDescription(
    resources: Resources,
    date: String,
    level: Int?,
): String {
    val mood = level?.let { MoodLevels.of(it) }
    val moodText =
        mood?.let { resources.getString(R.string.strip_mood, resources.getString(it.nameRes)) }
            ?: resources.getString(R.string.strip_no_mood)
    return resources.getString(R.string.mood_day_description, date, moodText)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    val palette = moodPalette()
    FlowRow(
        Modifier.padding(horizontal = Spacing.Md).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        MoodLevels.all.forEach { mood ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.Xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shape = RoundedCornerShape(LegendCorner)
                Box(Modifier.size(LegendSquare).background(palette.of(mood.level).strong, shape))
                // The legend is hidden from screen readers as a whole, so each face is too.
                MoodFace(mood.level, LegendFaceSize, decorative = true)
            }
        }
    }
}
