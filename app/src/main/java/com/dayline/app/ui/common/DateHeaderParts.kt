package com.dayline.app.ui.common

import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone
import android.text.format.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** The three parts of a date header, all from the locale: the day of the month, the weekday, and month and year. */
data class DateHeaderParts(
    val day: String,
    val weekday: String,
    val monthYear: String,
)

fun dateHeaderParts(
    date: LocalDate,
    locale: Locale,
): DateHeaderParts {
    val digits = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
    return DateHeaderParts(
        day = digits.format(date.dayOfMonth),
        weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale),
        monthYear = monthYear(date, locale),
    )
}

/** The locale's own order of month and year. The ICU pattern is applied with ICU, as in `TimeOfDayFormatter`. */
private fun monthYear(
    date: LocalDate,
    locale: Locale,
): String {
    val format = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "LLLLy"), locale)
    format.timeZone = TimeZone.getTimeZone("UTC")
    return format.format(Date.from(date.atStartOfDay().toInstant(ZoneOffset.UTC)))
}
