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
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * What the widgets show for [today]. While the app lock is on, [locked] is true and nothing of the journal is in
 * here. Later widgets (the week strip, today's entries) add their own fields, with defaults for the ones before.
 */
data class WidgetSnapshot(
    val today: LocalDate,
    val locked: Boolean,
    /** Today's effective mood: the day's mood if the user set one, else the latest check-in. Null for none. */
    val todayMood: Int?,
)

/** Reads the journal through the repository into a [WidgetSnapshot]; Glance state holds none of it. */
class WidgetData(
    private val repository: JournalRepository,
    private val isLocked: suspend () -> Boolean,
) {
    /** The snapshot for [today]. With the lock on the journal is not even read. */
    suspend fun load(today: LocalDate): WidgetSnapshot {
        if (isLocked()) return WidgetSnapshot(today, locked = true, todayMood = null)
        val overview =
            DayOverviewBuilder.build(
                date = today,
                entries = repository.entriesFor(today).first(),
                checkins = repository.checkinsFor(today).first(),
                dayMood = repository.dayMood(today).first(),
            )
        return WidgetSnapshot(today, locked = false, todayMood = overview.moodLevel)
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
