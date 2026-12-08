package com.dayline.app.ui.common

import android.icu.text.DateFormat
import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.TimeZone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/**
 * The header of the Calendar and Mood tabs: the tab's [title] at 28, then a Week / Month / Year switch, then the
 * label of the shown [period] with Previous and Next at its end. Next is off when [canGoNext] is false: there is
 * nothing after the period that holds today. A "Today" button sits before the arrows when [onToday] is given.
 */
@Composable
fun PeriodHeader(
    title: String,
    period: Period,
    today: LocalDate,
    canGoNext: Boolean,
    onGranularity: (Granularity) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onToday: (() -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val label = remember(period, locale, today.year) { periodLabel(period, locale, today) }
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.Md),
        verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        Text(
            text = title,
            style = DaylineType.tabTitle,
            modifier = Modifier.padding(top = Spacing.Md).testTag("tabTitle").semantics { heading() },
        )
        GranularitySwitch(period.granularity, onGranularity)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).testTag("periodLabel"),
            )
            if (onToday != null) {
                TextButton(
                    onClick = onToday,
                    modifier = Modifier.heightIn(min = MinTouchTarget).testTag("periodToday"),
                ) {
                    Text(stringResource(R.string.period_today), maxLines = 1)
                }
            }
            IconButton(onClick = onPrevious, modifier = Modifier.testTag("periodPrevious")) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.period_previous),
                )
            }
            IconButton(onClick = onNext, enabled = canGoNext, modifier = Modifier.testTag("periodNext")) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.period_next),
                )
            }
        }
    }
}

@Composable
private fun GranularitySwitch(
    selected: Granularity,
    onSelect: (Granularity) -> Unit,
) {
    val names =
        mapOf(
            Granularity.WEEK to stringResource(R.string.period_week),
            Granularity.MONTH to stringResource(R.string.period_month),
            Granularity.YEAR to stringResource(R.string.period_year),
        )
    val description = stringResource(R.string.period_switch_description)
    // The three words must fit on the narrowest phone: like the bottom bar, they stop growing at 1.3 times, and the
    // selected one is shown by its fill, not by a check mark that would take room from its word.
    val density = LocalDensity.current
    val capped = Density(density.density, density.fontScale.coerceAtMost(MAX_SWITCH_FONT_SCALE))
    CompositionLocalProvider(LocalDensity provides capped) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().semantics { contentDescription = description }) {
            Granularity.entries.forEachIndexed { index, granularity ->
                SegmentedButton(
                    selected = granularity == selected,
                    onClick = { onSelect(granularity) },
                    shape = SegmentedButtonDefaults.itemShape(index, Granularity.entries.size),
                    modifier = Modifier.testTag("granularity_${granularity.name}"),
                    icon = {},
                ) {
                    Text(names.getValue(granularity), maxLines = 1)
                }
            }
        }
    }
}

private const val MAX_SWITCH_FONT_SCALE = 1.3f

private val MinTouchTarget = 48.dp

/**
 * The label of [period] in the user's language and order: "Nov 22 – 28", "November 2026", "2026". A week that is
 * not within [today]'s year carries its year(s) ("Nov 24 – 30, 2025"), or the label would be ambiguous once you
 * page back a year. Dates are read as UTC dates so the zone never moves a day.
 */
internal fun periodLabel(
    period: Period,
    locale: Locale,
    today: LocalDate,
): String =
    when (period.granularity) {
        Granularity.WEEK -> {
            val thisYear = period.start.year == today.year && period.end.year == today.year
            val format = DateIntervalFormat.getInstance(if (thisYear) "MMMd" else "yMMMd", locale)
            format.timeZone = TimeZone.GMT_ZONE
            format.format(DateInterval(period.start.utcMillis(), period.end.utcMillis()))
        }
        Granularity.MONTH -> formatUtc("yMMMM", period.start, locale)
        Granularity.YEAR -> formatUtc("y", period.start, locale)
    }

private fun formatUtc(
    skeleton: String,
    date: LocalDate,
    locale: Locale,
): String {
    val format = DateFormat.getInstanceForSkeleton(skeleton, locale)
    format.timeZone = TimeZone.GMT_ZONE
    return format.format(Date(date.utcMillis()))
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
