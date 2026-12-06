package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceComposable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.semantics.testTag
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.mood.MoodLevels
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as DateTextStyle

internal const val WEEK_DAY_TAG = "weekDay"
internal const val WEEK_TODAY_TAG = "weekToday"
internal const val WEEK_FACE_TAG = "weekFace"
internal const val WEEK_EMPTY_TAG = "weekEmpty"
internal const val WEEK_PIP_TAG = "weekPip"
internal const val WEEK_COUNT_TAG = "weekCount"

private const val DAYS = 7
private val PIP_SIZE = 5.dp
private val CELL_CORNER = 14.dp

// Three to five cells wide, one or two rows tall. Below four cells (about 250dp) the cells are smaller, from two rows
// the faces are larger and the pip becomes the entry count.
private val NARROW_WIDTH = 250.dp
private val TALL_HEIGHT = 110.dp
private val WEEK_SIZES =
    setOf(
        DpSize(180.dp, 40.dp),
        DpSize(180.dp, TALL_HEIGHT),
        DpSize(NARROW_WIDTH, 40.dp),
        DpSize(NARROW_WIDTH, TALL_HEIGHT),
    )

/** Week strip's measures for one size: smaller at three cells wide, with room for the counts from two rows tall. */
private class WeekLayout(
    val faceSize: Dp,
    val letterSize: TextUnit,
    val numberSize: TextUnit,
    val counts: Boolean,
) {
    companion object {
        @Composable
        fun current(): WeekLayout {
            val size = LocalSize.current
            val compact = size.width < NARROW_WIDTH
            val tall = size.height >= TALL_HEIGHT
            return WeekLayout(
                faceSize =
                    when {
                        compact -> 18.dp
                        tall -> 26.dp
                        else -> 22.dp
                    },
                letterSize = if (compact) 10.sp else 11.sp,
                numberSize = if (compact) 9.sp else 10.sp,
                counts = tall,
            )
        }
    }
}

/**
 * Week strip (4x1; 3 to 5 cells wide, 1 or 2 rows): the last seven days ending today, each with its mood and an entry
 * pip, or from two rows its entry count; a tap opens that day.
 */
class WeekWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(WEEK_SIZES)

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { WeekWidgetContent(it) }
    }
}

class WeekWidgetReceiver : DaylineWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeekWidget()
}

@Composable
@GlanceComposable
internal fun WeekWidgetContent(snapshot: WidgetSnapshot) {
    val byDate = snapshot.week.associateBy { it.date }
    val layout = WeekLayout.current()
    Row(
        modifier =
            GlanceModifier
                .widgetSurface(
                    WidgetColors.surfaceContainer,
                ).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (back in DAYS - 1 downTo 0) {
            val date = snapshot.today.minusDays(back.toLong())
            DayCell(
                date = date,
                day = byDate[date],
                isToday = back == 0,
                layout = layout,
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            )
        }
    }
}

/** One day: weekday letter, day number, its face (a dashed circle for none) and a pip, or the count, for entries. */
@Composable
@GlanceComposable
private fun DayCell(
    date: LocalDate,
    day: WidgetDay?,
    isToday: Boolean,
    layout: WeekLayout,
    modifier: GlanceModifier = GlanceModifier,
) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val dayName = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
    val mood = day?.moodLevel?.let(MoodLevels::of)
    val description =
        context.getString(
            R.string.widget_week_day,
            dayName,
            mood?.let { context.getString(it.nameRes) } ?: context.getString(R.string.widget_week_no_mood),
        )
    val color = if (isToday) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant
    val weight = if (isToday) FontWeight.Medium else FontWeight.Normal
    val highlight =
        if (isToday) {
            GlanceModifier
                .background(
                    WidgetColors.selected,
                ).cornerRadius(CELL_CORNER)
        } else {
            GlanceModifier
        }
    Column(
        modifier =
            modifier
                .then(highlight)
                .padding(vertical = 3.dp)
                .clickable(actionStartActivity(DeepLinks.dayIntent(context, date)))
                .semantics {
                    contentDescription = description
                    testTag = if (isToday) WEEK_TODAY_TAG else WEEK_DAY_TAG
                },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = date.dayOfWeek.getDisplayName(DateTextStyle.NARROW, locale),
            style = TextStyle(color = color, fontSize = layout.letterSize, fontWeight = weight),
        )
        Text(
            text = date.dayOfMonth.toString(),
            style = TextStyle(color = color, fontSize = layout.numberSize, fontWeight = weight),
        )
        Spacer(GlanceModifier.height(2.dp))
        if (mood != null) {
            WidgetFace(
                level = mood.level,
                size = layout.faceSize,
                description = null,
                modifier = GlanceModifier.semantics { testTag = WEEK_FACE_TAG },
            )
        } else {
            Image(
                provider = ImageProvider(R.drawable.widget_face_empty),
                contentDescription = null,
                colorFilter = ColorFilter.tint(WidgetColors.outlineVariant),
                modifier = GlanceModifier.size(layout.faceSize).semantics { testTag = WEEK_EMPTY_TAG },
            )
        }
        Spacer(GlanceModifier.height(2.dp))
        EntryMark(day?.entryCount ?: 0, layout.counts)
    }
}

/** What a day's entries look like: a pip when it has any, or from two rows tall the number of them. */
@Composable
@GlanceComposable
private fun EntryMark(
    count: Int,
    asCount: Boolean,
) {
    when {
        count == 0 -> Spacer(GlanceModifier.size(PIP_SIZE))
        asCount ->
            Text(
                text = count.toString(),
                style = TextStyle(color = WidgetColors.pip, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                modifier = GlanceModifier.semantics { testTag = WEEK_COUNT_TAG },
            )
        else ->
            Image(
                provider = ImageProvider(R.drawable.widget_dot),
                contentDescription = null,
                colorFilter = ColorFilter.tint(WidgetColors.pip),
                modifier = GlanceModifier.size(PIP_SIZE).semantics { testTag = WEEK_PIP_TAG },
            )
    }
}
