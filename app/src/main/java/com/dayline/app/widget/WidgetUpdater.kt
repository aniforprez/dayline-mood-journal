package com.dayline.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock

/**
 * Brings every widget up to date. [refreshAll] is called after a check-in from a widget, at midnight
 * ([WidgetDayReceiver]) and, once [start]ed, after any write to the journal and when the colour theme, light/dark
 * setting or timeline order changes. The app lock is no part of it: the widgets show the same either way.
 */
class WidgetUpdater(
    private val midnight: MidnightAlarm?,
    private val updateAll: suspend () -> Unit,
) {
    constructor(updateAll: suspend () -> Unit) : this(null, updateAll)

    constructor(context: Context, clock: Clock) :
        this(MidnightAlarm(context, clock), { updateEveryWidget(context.applicationContext) })

    private val version = MutableStateFlow(0)

    /** Ticks on every [refreshAll]; a widget whose session is still running reloads what it shows on each tick. */
    val changes: Flow<Int> get() = version

    suspend fun refreshAll() {
        version.update { it + 1 }
        midnight?.arm()
        updateAll()
    }

    /**
     * Sets the midnight alarm without refreshing anything. The widgets' receivers call it when a widget is placed
     * and on every update, and [start] does when the app starts, so that the alarm is back after a force-stop or a
     * reboot even if nothing is written before midnight.
     */
    fun armMidnight() {
        midnight?.arm()
    }

    /**
     * Watches the journal's tables (every write goes through the one database, whoever makes it) and the
     * colour theme, light/dark and timeline order settings, refreshing the widgets on each change. Arms the midnight
     * alarm. Call once per process.
     */
    fun start(
        scope: CoroutineScope,
        database: AppDatabase,
        settings: Flow<AppSettings>,
    ) {
        armMidnight()
        scope.launch {
            database.invalidationTracker
                .createFlow("entries", "mood_checkins", "day_moods", emitInitialState = false)
                .collect { refreshQuietly() }
        }
        scope.launch {
            settings
                .map { WidgetSettings(it.colorTheme, it.themeMode, it.timelineOrder) }
                .distinctUntilChanged()
                .drop(1) // What is stored at the start is what the widgets already show.
                .collect { refreshQuietly() }
        }
    }

    // A widget that cannot refresh must never take the app down; it just stays as it was until the next change.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun refreshQuietly() {
        try {
            refreshAll()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return
        }
    }
}

/** The settings that change what a widget shows. */
private data class WidgetSettings(
    val colorTheme: ColorTheme,
    val themeMode: ThemeMode,
    val timelineOrder: TimelineOrder,
)

private suspend fun updateEveryWidget(context: Context) {
    WriteWidget().updateAll(context)
    MoodWidget().updateAll(context)
    MoodTileWidget().updateAll(context)
    MoodWriteWidget().updateAll(context)
    WeekWidget().updateAll(context)
    TodayWidget().updateAll(context)
}
