package com.dayline.app.ui.tablet

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.SearchResult
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.calendar.CalendarActions
import com.dayline.app.ui.calendar.CalendarBody
import com.dayline.app.ui.calendar.CalendarContent
import com.dayline.app.ui.calendar.CalendarDay
import com.dayline.app.ui.calendar.CalendarUi
import com.dayline.app.ui.calendar.monthWeeks
import com.dayline.app.ui.common.Granularity
import com.dayline.app.ui.common.Periods
import com.dayline.app.ui.day.DayActions
import com.dayline.app.ui.day.DayContent
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.DayUi
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.home.HomeContent
import com.dayline.app.ui.home.HomeUi
import com.dayline.app.ui.mood.MoodActions
import com.dayline.app.ui.mood.MoodBody
import com.dayline.app.ui.mood.MoodContent
import com.dayline.app.ui.mood.MoodUi
import com.dayline.app.ui.mood.moodMix
import com.dayline.app.ui.search.SearchContent
import com.dayline.app.ui.search.SearchUi
import com.dayline.app.ui.settings.SettingsActions
import com.dayline.app.ui.settings.SettingsContent
import com.dayline.app.ui.settings.SettingsUi
import kotlinx.coroutines.flow.emptyFlow
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset

/** The screens that have the rail, and the ones that do not, with a little data, sized to the window they are in. */
object Screens {
    val today: LocalDate = LocalDate.of(2026, 11, 23)
    private val monday = today.minusDays(2)
    private val busyDay = LocalDate.of(2026, 11, 10)
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)

    private fun item(
        id: Long,
        date: LocalDate,
        text: String,
    ) = DayItem.EntryItem(EntryEntity(id, date, LocalTime.of(8, 10), text, Instant.EPOCH, Instant.EPOCH), null)

    @Composable
    fun Calendar(
        size: DpSize,
        modifier: Modifier = Modifier,
    ) {
        val weeks =
            monthWeeks(YearMonth.of(2026, 11), DayOfWeek.MONDAY).map { week ->
                week.map { date -> date?.let { CalendarDay(it, if (it == busyDay) 1 else 0) } }
            }
        val state =
            CalendarUi(
                period = Periods.containing(today, Granularity.MONTH, DayOfWeek.MONDAY),
                today = today,
                canGoNext = true,
                daysWritten = 1,
                daysCounted = 23,
                entryCount = 1,
                body = CalendarBody.Month(weeks, busyDay, listOf(item(1, busyDay, "Walked by the river"))),
            )
        CalendarContent(state, emptyList(), CalendarActions(), modifier.size(size), DayOfWeek.MONDAY)
    }

    @Composable
    fun Mood(
        size: DpSize,
        modifier: Modifier = Modifier,
    ) {
        val period = Periods.containing(today, Granularity.MONTH, DayOfWeek.MONDAY)
        val levels = mapOf(LocalDate.of(2026, 11, 10) to 4, LocalDate.of(2026, 11, 14) to 2)
        val dates = generateSequence(period.start) { it.plusDays(1) }.takeWhile { it <= period.end }.toList()
        val state =
            MoodUi(
                period = period,
                today = today,
                canGoNext = true,
                recorded = levels.size,
                counted = period.daysThrough(today),
                run = 1,
                mix = moodMix(levels.values),
                body = MoodBody.Trend(dates, dates.map { if (it <= today) levels[it] else null }),
            )
        MoodContent(state, MoodActions(), modifier.size(size), DayOfWeek.MONDAY)
    }

    @Composable
    fun Home(
        size: DpSize,
        modifier: Modifier = Modifier,
    ) {
        val week = (0..6L).map { monday.plusDays(it) }
        val items = listOf(item(1, today, "Morning walk"))
        val state =
            HomeUi(
                week =
                    week.map {
                        DayOverview(
                            it,
                            if (it ==
                                today
                            ) {
                                1
                            } else {
                                0
                            },
                            null,
                            isExplicit = false,
                            isFuture = it > today,
                        )
                    },
                items = items,
                todayDate = today,
                loaded = true,
                selectedDate = today,
                itemsByDate = week.filter { it <= today }.associateWith { if (it == today) items else emptyList() },
            )
        HomeContent(
            state = state,
            confirmations = emptyFlow(),
            pendingDeletions = emptyList(),
            onSelectDay = {},
            onCheckIn = {},
            onUndo = {},
            actions = TimelineActions(),
            onUndoDelete = {},
            onDismissDelete = {},
            onSearch = {},
            modifier = modifier.size(size),
        )
    }

    @Composable
    fun Settings(
        size: DpSize,
        modifier: Modifier = Modifier,
    ) {
        val actions =
            SettingsActions(
                onReminder = {},
                onThemeMode = {},
                onColorTheme = {},
                onTimelineOrder = {},
                onWeekStart = {},
                onImport = {},
                onExport = {},
                onLockEnabled = {},
                onRelockAfter = {},
            )
        SettingsContent(SettingsUi(), actions, version = "1.0", modifier = modifier.size(size))
    }

    @Composable
    fun Day(
        size: DpSize,
        modifier: Modifier = Modifier,
    ) {
        val state = DayUi(today, null, false, listOf(item(1, today, "Morning walk")), true)
        DayContent(state, emptyList(), emptyFlow(), DayActions(), clock, modifier.size(size))
    }

    @Composable
    fun Search(
        size: DpSize,
        modifier: Modifier = Modifier,
    ) {
        val results = listOf(SearchResult(item(1, today, "Morning walk").entry, null))
        SearchContent(SearchUi("walk", results), onQueryChange = {
        }, onOpenResult = {}, onBack = {}, modifier = modifier.size(size))
    }
}
