package com.dayline.app.ui.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import com.dayline.app.ui.common.DAYS_IN_WEEK
import com.dayline.app.ui.settings.WeekStart
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

/** The one place the first day of the week is decided: the setting, or [locale]'s own rule for SYSTEM. */
fun WeekStart.firstDay(locale: Locale): DayOfWeek =
    when (this) {
        WeekStart.SYSTEM -> WeekFields.of(locale).firstDayOfWeek
        WeekStart.MONDAY -> DayOfWeek.MONDAY
        WeekStart.SUNDAY -> DayOfWeek.SUNDAY
    }

/** The week start setting, provided once above the app so every screen reads the same value. */
@Suppress("CompositionLocalAllowlist") // One value for every screen and the date picker, set where the theme is.
val LocalWeekStart = compositionLocalOf { WeekStart.SYSTEM }

/** The first day of the week for the current setting and the phone's locale. */
@Composable
@ReadOnlyComposable
fun currentFirstDay(): DayOfWeek = LocalWeekStart.current.firstDay(LocalConfiguration.current.locales[0])

/** The month as rows of seven dates starting on [firstDayOfWeek]; null for cells before the 1st and after the last. */
internal fun monthWeeks(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
): List<List<LocalDate?>> {
    val leading = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + DAYS_IN_WEEK) % DAYS_IN_WEEK
    val cells = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    val trailing = (DAYS_IN_WEEK - cells.size % DAYS_IN_WEEK) % DAYS_IN_WEEK
    return (cells + List(trailing) { null }).chunked(DAYS_IN_WEEK)
}
