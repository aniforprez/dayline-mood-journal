package com.dayline.app.ui.common

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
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
        monthYear = DateTimeFormatter.ofPattern("LLLL y", locale).format(date),
    )
}
