package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import com.dayline.app.data.JournalRepository
import com.dayline.app.domain.DayOverviewBuilder
import com.dayline.app.services
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineBuilder
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime

/** One day of the Week strip: its effective mood (null for none) and whether it has any entry. */
data class WidgetDay(
    val date: LocalDate,
    val moodLevel: Int?,
    val hasEntries: Boolean,
)

/**
 * One row of Today's entries: an entry ([entryId] set, with the level of its linked mood if any) or a check-in of
 * its own ([entryId] null, empty [text]). [text] is the entry's first non-blank line.
 */
data class WidgetItem(
    val entryId: Long?,
    val time: LocalTime,
    val moodLevel: Int?,
    val text: String,
)

/**
 * What the widgets show for [today]. While the app lock is on, [locked] is true and nothing of the journal is in
 * here: no mood, no week, no items.
 */
data class WidgetSnapshot(
    val today: LocalDate,
    val locked: Boolean,
    /** Today's effective mood: the day's mood if the user set one, else the latest check-in. Null for none. */
    val todayMood: Int?,
    /** The last seven days ending [today], oldest first. */
    val week: List<WidgetDay> = emptyList(),
    /** Today's timeline in the user's timeline order. */
    val items: List<WidgetItem> = emptyList(),
)

/** Reads the journal through the repository into a [WidgetSnapshot]; Glance state holds none of it. */
class WidgetData(
    private val repository: JournalRepository,
    private val timelineOrder: suspend () -> TimelineOrder = { TimelineOrder.OLDEST_FIRST },
    private val isLocked: suspend () -> Boolean,
) {
    /** The snapshot for [today]. With the lock on the journal is not even read. */
    suspend fun load(today: LocalDate): WidgetSnapshot {
        if (isLocked()) return WidgetSnapshot(today, locked = true, todayMood = null)
        val first = today.minusDays(WEEK_DAYS - 1L)
        val entries = repository.entriesBetween(first, today).first().groupBy { it.date }
        val checkins = repository.checkinsBetween(first, today).first().groupBy { it.date }
        val dayMoods = repository.dayMoodsBetween(first, today).first().associateBy { it.date }
        val week =
            (0 until WEEK_DAYS).map { offset ->
                val date = first.plusDays(offset.toLong())
                val overview =
                    DayOverviewBuilder.build(date, entries[date].orEmpty(), checkins[date].orEmpty(), dayMoods[date])
                WidgetDay(date, overview.moodLevel, hasEntries = overview.entryCount > 0)
            }
        val items =
            TimelineBuilder
                .build(entries[today].orEmpty(), checkins[today].orEmpty(), timelineOrder())
                .map { it.toWidgetItem() }
        return WidgetSnapshot(today, locked = false, todayMood = week.last().moodLevel, week = week, items = items)
    }

    private fun DayItem.toWidgetItem(): WidgetItem =
        when (this) {
            is DayItem.EntryItem -> WidgetItem(entry.id, time, moodLevel, firstLine(entry.text))
            is DayItem.MoodCheckinItem -> WidgetItem(null, time, level, text = "")
        }

    private fun firstLine(text: String): String =
        text
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
            .trim()

    private companion object {
        const val WEEK_DAYS = 7
    }
}

/** What one widget needs to draw itself: the colour theme setting and the snapshot of today. */
class WidgetState(
    val colorTheme: ColorTheme,
    val themeMode: ThemeMode,
    val snapshot: WidgetSnapshot,
)

internal suspend fun Context.loadWidgetState(): WidgetState {
    val services = services
    val settings = services.settingsStore.settings().first()
    return WidgetState(
        settings.colorTheme,
        settings.themeMode,
        services.widgetData.load(LocalDate.now(services.clock)),
    )
}

/**
 * Provides a widget's content in the app's colours, kept current. Glance runs `provideGlance` once for as long as a
 * widget's session lives, so the state is read again each time the widgets are refreshed ([WidgetUpdater.changes]),
 * and not only when the session starts.
 */
internal suspend fun GlanceAppWidget.provideWidgetContent(
    context: Context,
    content: @Composable (WidgetSnapshot) -> Unit,
) {
    val initial = context.loadWidgetState()
    provideContent {
        val states =
            remember {
                context.services.widgetUpdater.changes
                    .map { context.loadWidgetState() }
            }
        val state by states.collectAsState(initial)
        WidgetTheme(state.colorTheme, state.themeMode) { content(state.snapshot) }
    }
}
