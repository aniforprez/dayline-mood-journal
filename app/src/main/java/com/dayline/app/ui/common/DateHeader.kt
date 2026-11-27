package com.dayline.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import com.dayline.app.R
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The big day number stops growing here (64sp at 1.3 times), so it leaves room for the weekday on a narrow phone. */
private const val MAX_HEADER_FONT_SCALE = 1.3f

/**
 * The header of Today and Day: a big day number, with the weekday and the month beside it, and [trailing] (Today's
 * Search button) at the end. TalkBack reads it as one heading with the full date; [isToday] puts "Today" first.
 */
@Composable
fun DateHeader(
    date: LocalDate,
    modifier: Modifier = Modifier,
    isToday: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val parts = remember(date, locale) { dateHeaderParts(date, locale) }
    val full =
        remember(date, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(date) }
    val description = if (isToday) stringResource(R.string.strip_today_prefix, full) else full
    val density = LocalDensity.current
    val capped = Density(density.density, density.fontScale.coerceAtMost(MAX_HEADER_FONT_SCALE))
    Row(
        modifier.semantics(mergeDescendants = true) {
            heading()
            contentDescription = description
        },
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Only the big number stops growing; the weekday and the month scale fully and wrap.
        CompositionLocalProvider(LocalDensity provides capped) {
            Text(text = parts.day, style = DaylineType.dateNumber)
        }
        Column(Modifier.weight(1f)) {
            Text(text = parts.weekday, style = DaylineType.dateWeekday)
            Text(
                text = parts.monthYear,
                style = DaylineType.sectionLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
    }
}
