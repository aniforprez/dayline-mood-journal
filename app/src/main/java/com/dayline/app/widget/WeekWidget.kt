package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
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
internal const val WEEK_LOCKED_TAG = "weekLocked"

private const val DAYS = 7
private val FACE_SIZE = 22.dp
private val PIP_SIZE = 5.dp
private val CELL_CORNER = 14.dp
private val LETTER_SIZE = 11.sp
private val NUMBER_SIZE = 10.sp

/** Week strip (4x1): the last seven days ending today, each with its mood and an entry pip; a tap opens that day. */
class WeekWidget : GlanceAppWidget() {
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
                locked = snapshot.locked,
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            )
        }
    }
}

/**
 * One day: weekday letter, day number, its face (a dashed circle for none, a plain ring while the app lock is on) and
 * a pip when it has entries. Locked, [day] is null and nothing of the journal is drawn.
 */
@Composable
@GlanceComposable
private fun DayCell(
    date: LocalDate,
    day: WidgetDay?,
    isToday: Boolean,
    locked: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val dayName = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
    val mood = day?.moodLevel?.let(MoodLevels::of)
    val description =
        when {
            locked -> dayName
            else ->
                context.getString(
                    R.string.widget_week_day,
                    dayName,
                    mood?.let { context.getString(it.nameRes) } ?: context.getString(R.string.widget_week_no_mood),
                )
        }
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
            style = TextStyle(color = color, fontSize = LETTER_SIZE, fontWeight = weight),
        )
        Text(
            text = date.dayOfMonth.toString(),
            style = TextStyle(color = color, fontSize = NUMBER_SIZE, fontWeight = weight),
        )
        Spacer(GlanceModifier.height(2.dp))
        when {
            locked -> Placeholder(R.drawable.widget_ring, WEEK_LOCKED_TAG)
            mood != null ->
                WidgetFace(
                    level = mood.level,
                    size = FACE_SIZE,
                    description = null,
                    modifier = GlanceModifier.semantics { testTag = WEEK_FACE_TAG },
                )
            else -> Placeholder(R.drawable.widget_face_empty, WEEK_EMPTY_TAG)
        }
        Spacer(GlanceModifier.height(2.dp))
        if (day?.hasEntries == true && !locked) {
            Image(
                provider = ImageProvider(R.drawable.widget_dot),
                contentDescription = null,
                colorFilter = ColorFilter.tint(WidgetColors.pip),
                modifier = GlanceModifier.size(PIP_SIZE).semantics { testTag = WEEK_PIP_TAG },
            )
        } else {
            Spacer(GlanceModifier.size(PIP_SIZE))
        }
    }
}

/** A neutral stand-in where a face would be: the dashed circle for no mood, a plain ring while locked. */
@Composable
@GlanceComposable
private fun Placeholder(
    drawable: Int,
    tag: String,
) {
    Image(
        provider = ImageProvider(drawable),
        contentDescription = null,
        colorFilter = ColorFilter.tint(WidgetColors.outlineVariant),
        modifier = GlanceModifier.size(FACE_SIZE).semantics { testTag = tag },
    )
}
