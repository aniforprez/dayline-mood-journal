package com.dayline.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

private const val MAX_PIPS = 3
private const val FAINT_ALPHA = 0.4f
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
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Seven equal cells fill the width; when that would make them narrower than a touch target, they
        // stay at the minimum and the strip scrolls, starting at today (the last day).
        val cellWidth = maxOf(MinTouchTarget, maxWidth / week.size.coerceAtLeast(1))
        val scroll = rememberScrollState()
        LaunchedEffect(scroll) {
            snapshotFlow { scroll.maxValue }.first { it > 0 }.let { scroll.scrollTo(it) }
        }
        Row(Modifier.testTag("weekStrip").horizontalScroll(scroll)) {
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
                    description =
                        if (isToday) stringResource(R.string.strip_today_prefix, description) else description,
                    onClick = { onDayClick(day.date) },
                    modifier = Modifier.width(cellWidth),
                )
            }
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
            // A no-break space when there is no mood, so the slot keeps its height and the cells line up.
            text = emoji ?: " ",
            style = MaterialTheme.typography.titleLarge,
            color = contentColor,
            modifier = Modifier.clearAndSetSemantics {},
        )
        // Pips use the cell's strongest text colour so they stand out on the highlighted today cell too.
        Pips(pips, if (isToday) colors.onPrimaryContainer else colors.primary)
    }
}

/** One pip per entry (the caller caps the count); a single faint pip when there are none. */
@Composable
private fun Pips(
    count: Int,
    color: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.clearAndSetSemantics {},
    ) {
        repeat(count.coerceAtLeast(1)) {
            Box(
                Modifier
                    .testTag("pip")
                    .size(6.dp)
                    .background(if (count == 0) color.copy(alpha = FAINT_ALPHA) else color, CircleShape),
            )
        }
    }
}
