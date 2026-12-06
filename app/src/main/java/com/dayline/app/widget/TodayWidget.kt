package com.dayline.app.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.semantics.testTag
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.mood.MoodLevels
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle

internal const val TODAY_HEADER_TAG = "todayHeader"
internal const val TODAY_ENTRY_TAG = "todayEntry"
internal const val TODAY_FACE_TAG = "todayFace"
internal const val TODAY_WRITE_TAG = "todayWrite"

private val DAY_NUMBER_SIZE = 26.sp
private val DATE_SIZE = 12.5.sp
private val TEXT_SIZE = 13.sp
private val TIME_SIZE = 11.5.sp
private val ADD_SIZE = 30.dp
private val ROW_FACE_SIZE = 18.dp
private val NODE_SLOT = 8.dp
private val NODE_SIZE = 7.dp
private val NODE_HOLE = 4.dp
private val TIME_WIDTH = 66.dp
private val LINE_WIDTH = 1.5.dp
private val LINE_START = 3.25.dp

/**
 * Today's entries (4x2, resizable): the day number and name with a round + to write, then today's timeline as a
 * list that shows as many rows as fit. A row opens its entry, the header opens Home and the + opens the quick-entry
 * drawer. An empty day says so and offers Write; with the app lock on, an invitation to open Dayline and no journal.
 */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideWidgetContent(context) { TodayWidgetContent(it) }
    }
}

class TodayWidgetReceiver : DaylineWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

@Composable
@GlanceComposable
internal fun TodayWidgetContent(snapshot: WidgetSnapshot) {
    Column(
        modifier =
            GlanceModifier
                .widgetSurface(WidgetColors.surfaceContainer)
                .padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 10.dp),
    ) {
        Header(snapshot.today)
        Spacer(GlanceModifier.height(6.dp))
        when {
            snapshot.locked -> Message(R.string.widget_open_to_see_today, lock = true)
            snapshot.items.isEmpty() -> Message(R.string.widget_nothing_today, withWrite = true)
            else -> Timeline(snapshot.items)
        }
    }
}

/** The big day number and "Sunday · December" open Home; the round + opens the quick-entry drawer. */
@Composable
@GlanceComposable
private fun Header(today: LocalDate) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val date =
        context.getString(
            R.string.widget_today_header,
            today.dayOfWeek.getDisplayName(DateTextStyle.FULL, locale),
            today.month.getDisplayName(DateTextStyle.FULL, locale),
        )
    val openHome = context.getString(R.string.widget_open_home)
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier =
                GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(DeepLinks.homeIntent(context)))
                    .semantics {
                        contentDescription = openHome
                        testTag = TODAY_HEADER_TAG
                    },
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = today.dayOfMonth.toString(),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = DAY_NUMBER_SIZE),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = date,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = DATE_SIZE),
                modifier = GlanceModifier.padding(bottom = 3.dp),
            )
        }
        Box(modifier = GlanceModifier.size(ADD_SIZE).writeClickable(), contentAlignment = Alignment.Center) {
            Image(
                provider = ImageProvider(R.drawable.widget_dot),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primaryContainer),
                modifier = GlanceModifier.size(ADD_SIZE),
            )
            Image(
                provider = ImageProvider(R.drawable.ic_widget_plus),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                modifier = GlanceModifier.size(16.dp),
            )
        }
    }
}

/** A centred line of muted text, with the lock above it while the app lock is on. */
@Composable
@GlanceComposable
private fun Message(
    text: Int,
    lock: Boolean = false,
    withWrite: Boolean = false,
) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lock) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_lock),
                contentDescription = context.getString(R.string.widget_locked),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(22.dp),
            )
            Spacer(GlanceModifier.height(8.dp))
        }
        Text(
            text = context.getString(text),
            style =
                TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = TEXT_SIZE,
                    textAlign = TextAlign.Center,
                ),
        )
        if (withWrite) {
            Spacer(GlanceModifier.height(8.dp))
            WriteButton()
        }
    }
}

/** The pill that writes: the write icon and "Write", on the accent colour. */
@Composable
@GlanceComposable
private fun WriteButton() {
    val context = LocalContext.current
    Row(
        modifier =
            GlanceModifier
                .background(GlanceTheme.colors.primaryContainer)
                .cornerRadius(BUTTON_CORNER)
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .writeClickable()
                .semantics { testTag = TODAY_WRITE_TAG },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_write),
            contentDescription = null,
            modifier = GlanceModifier.size(20.dp),
        )
        Spacer(GlanceModifier.width(6.dp))
        Text(
            text = context.getString(R.string.widget_write_button),
            style =
                TextStyle(
                    color = GlanceTheme.colors.onPrimaryContainer,
                    fontSize = TEXT_SIZE,
                    fontWeight = FontWeight.Medium,
                ),
        )
    }
}

private val BUTTON_CORNER = 20.dp

/** The day's items in a lazy list, with the timeline's thin line behind them and a small node on it for each. */
@Suppress("UnstableCollections") // One day's rows; a Glance widget recomposes from scratch on every refresh anyway.
@Composable
@GlanceComposable
private fun Timeline(items: List<WidgetItem>) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val format = remember(locale) { TimeOfDayFormatter(locale, DateFormat.is24HourFormat(context)) }
    Box(modifier = GlanceModifier.fillMaxSize()) {
        Box(modifier = GlanceModifier.fillMaxHeight().padding(start = LINE_START)) {
            Spacer(GlanceModifier.width(LINE_WIDTH).fillMaxHeight().background(WidgetColors.outlineVariant))
        }
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            items(items, itemId = { it.itemId() }) { item -> TimelineRow(item, format.format(item.time)) }
        }
    }
}

// Stable per row: an entry by its id, a check-in by its time (the list ids are only a hint to the launcher).
private fun WidgetItem.itemId(): Long = entryId ?: -(time.toSecondOfDay() + 1L)

@Composable
@GlanceComposable
private fun TimelineRow(
    item: WidgetItem,
    time: String,
) {
    val context = LocalContext.current
    val mood = item.moodLevel?.let(MoodLevels::of)
    val checkIn = item.entryId == null
    val description =
        if (checkIn) {
            context.getString(
                R.string.timeline_checkin_description,
                mood?.let { context.getString(it.nameRes) }.orEmpty(),
                time,
            )
        } else {
            context.getString(R.string.widget_entry_description, time, item.text)
        }
    val open =
        if (item.entryId != null) DeepLinks.entryIntent(context, item.entryId) else DeepLinks.homeIntent(context)
    Row(
        modifier =
            GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .clickable(actionStartActivity(open))
                .semantics {
                    contentDescription = description
                    testTag = TODAY_ENTRY_TAG
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Node()
        Spacer(GlanceModifier.width(10.dp))
        Text(
            text = time,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = TIME_SIZE),
            modifier = GlanceModifier.width(TIME_WIDTH),
            maxLines = 1,
        )
        if (mood != null) {
            WidgetFace(
                level = mood.level,
                size = ROW_FACE_SIZE,
                description = null,
                modifier = GlanceModifier.semantics { testTag = TODAY_FACE_TAG },
            )
            Spacer(GlanceModifier.width(8.dp))
        }
        Text(
            text = if (checkIn) context.getString(R.string.widget_checked_in) else item.text,
            style =
                TextStyle(
                    color = if (checkIn) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                    fontSize = TEXT_SIZE,
                ),
            modifier = GlanceModifier.defaultWeight(),
            maxLines = 1,
        )
    }
}

/** A small ring on the line: a pip-coloured disc with a hole in the widget's own colour, which hides the line. */
@Composable
@GlanceComposable
private fun Node() {
    Box(modifier = GlanceModifier.width(NODE_SLOT), contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(R.drawable.widget_dot),
            contentDescription = null,
            colorFilter = ColorFilter.tint(WidgetColors.pip),
            modifier = GlanceModifier.size(NODE_SIZE),
        )
        Image(
            provider = ImageProvider(R.drawable.widget_dot),
            contentDescription = null,
            colorFilter = ColorFilter.tint(WidgetColors.surfaceContainer),
            modifier = GlanceModifier.size(NODE_HOLE),
        )
    }
}
