package com.dayline.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.AppSettings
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
 * ([WidgetDayReceiver]) and, once [start]ed, after any write to the journal and when the app lock or the colour
 * theme changes.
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
     * Watches the journal's tables (every write goes through the one database, whoever makes it) and the lock and
     * colour theme settings, refreshing the widgets on each change. Call once per process.
     */
    fun start(
        scope: CoroutineScope,
        database: AppDatabase,
        settings: Flow<AppSettings>,
    ) {
        scope.launch {
            database.invalidationTracker
                .createFlow("entries", "mood_checkins", "day_moods", emitInitialState = false)
                .collect { refreshQuietly() }
        }
        scope.launch {
            settings
                .map { Triple(it.lockEnabled, it.colorTheme, it.themeMode) }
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

private suspend fun updateEveryWidget(context: Context) {
    WriteWidget().updateAll(context)
    MoodWidget().updateAll(context)
    MoodWriteWidget().updateAll(context)
}
