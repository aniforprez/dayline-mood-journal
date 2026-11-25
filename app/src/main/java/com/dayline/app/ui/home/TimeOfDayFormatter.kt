package com.dayline.app.ui.home

import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/**
 * Formats a time of day for [locale] in the user's 12 or 24-hour style.
 *
 * The pattern from [DateFormat.getBestDateTimePattern] is ICU syntax (e.g. `B` day periods for zh-TW), so it is
 * applied with ICU's own [SimpleDateFormat]. `java.time.format.DateTimeFormatter.ofPattern` rejects some ICU
 * letters on older Android versions and would crash.
 */
class TimeOfDayFormatter(
    locale: Locale,
    is24Hour: Boolean,
) {
    private val format =
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm"), locale).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun format(time: LocalTime): String {
        val instant = LocalDate.ofEpochDay(0).atTime(time).toInstant(ZoneOffset.UTC)
        return format.format(Date.from(instant))
    }
}

/** A [TimeOfDayFormatter] for the user's locale and 12/24-hour setting. */
@Composable
fun rememberTimeFormatter(): TimeOfDayFormatter {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    return remember(locale, is24Hour) { TimeOfDayFormatter(locale, is24Hour) }
}
