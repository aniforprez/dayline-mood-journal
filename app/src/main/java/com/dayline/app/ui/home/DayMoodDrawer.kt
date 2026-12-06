package com.dayline.app.ui.home

import android.icu.text.SimpleDateFormat
import android.icu.util.TimeZone
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.dayline.app.R
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.quickmood.DrawerAction
import com.dayline.app.ui.quickmood.MoodDrawerContent
import com.dayline.app.ui.quickmood.QuickMoodDrawer
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/**
 * The mood drawer for one day of the week strip. Its title is the day; the day's current mood (set by hand, else from
 * its check-ins) is the highlighted face, none when the day has no mood. A face reports [onMood] (the day mood is then
 * set by hand); "Use check-ins", only when it was, reports [onUseCheckins]. The scrim, a drag down and Back report
 * [onDismiss] and change nothing.
 */
@Composable
fun DayMoodDrawer(
    day: DayOverview,
    onMood: (Int) -> Unit,
    onUseCheckins: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val title = remember(day.date, locale) { dayMoodTitle(day.date, locale) }
    val useCheckins = stringResource(R.string.day_mood_drawer_use_checkins)
    QuickMoodDrawer(
        onMood = onMood,
        onDismiss = onDismiss,
        content =
            MoodDrawerContent(
                title = title,
                selected = day.moodLevel,
                extraAction = if (day.isExplicit) DrawerAction(useCheckins, onUseCheckins) else null,
            ),
    )
}

/**
 * The day as weekday, day and month in [locale]'s own order ("Sunday, December 6", "Sunday 6 December"). The best
 * pattern is ICU syntax, so it is applied with ICU's [SimpleDateFormat], as [TimeOfDayFormatter] does.
 */
internal fun dayMoodTitle(
    date: LocalDate,
    locale: Locale,
): String {
    val format =
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM"), locale).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    return format.format(Date.from(date.atStartOfDay().toInstant(ZoneOffset.UTC)))
}
