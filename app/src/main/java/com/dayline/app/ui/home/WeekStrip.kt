package com.dayline.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.mood.MoodLevels
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

private const val MAX_PIPS = 3
private const val FAINT_ALPHA = 0.25f
private val MinTouchTarget = 48.dp

/**
 * The last seven days: weekday letter, mood emoji and entry pips. The last day is today.
 * The plan fixes the plain List signature; Kotlin 2's strong skipping already treats it as stable.
 */
@Suppress("UnstableCollections")
@Composable
fun WeekStrip(
    week: List<DayOverview>,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = week.lastOrNull()?.date
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        week.forEach { day ->
            val isToday = day.date == today
            val moodLevel = day.moodLevel?.let { MoodLevels.of(it) }
            val moodText =
                moodLevel?.let { stringResource(R.string.strip_mood, stringResource(it.nameRes)) }
                    ?: stringResource(R.string.strip_no_mood)
            val description =
                stringResource(
                    R.string.strip_day_description,
                    dateFormat.format(day.date),
                    moodText,
                    pluralStringResource(R.plurals.strip_entries, day.entryCount, day.entryCount),
                )
            DayCell(
                weekday = day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                emoji = moodLevel?.emoji,
                pips = day.entryCount.coerceAtMost(MAX_PIPS),
                isToday = isToday,
                description = if (isToday) stringResource(R.string.strip_today_prefix, description) else description,
                onClick = { onDayClick(day.date) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DayCell(
    weekday: String,
    emoji: String?,
    pips: Int,
    isToday: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = if (isToday) colors.onPrimaryContainer else colors.onSurfaceVariant
    Column(
        modifier =
            modifier
                .testTag("weekDay")
                .heightIn(min = MinTouchTarget)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isToday) colors.primaryContainer else colors.background)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = weekday,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = contentColor,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(
            text = emoji ?: "·",
            style = MaterialTheme.typography.titleLarge,
            color = contentColor,
            modifier = Modifier.alpha(if (emoji == null) FAINT_ALPHA else 1f).clearAndSetSemantics {},
        )
        Pips(pips)
    }
}

/** One pip per entry (the caller caps the count); a single faint pip when there are none. */
@Composable
private fun Pips(count: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.clearAndSetSemantics {},
    ) {
        repeat(count.coerceAtLeast(1)) {
            Box(
                Modifier
                    .testTag("pip")
                    .size(6.dp)
                    .alpha(if (count == 0) FAINT_ALPHA else 1f)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}
