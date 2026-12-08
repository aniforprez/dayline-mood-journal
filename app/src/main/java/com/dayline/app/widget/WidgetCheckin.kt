package com.dayline.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.dayline.app.data.JournalRepository
import com.dayline.app.services
import com.dayline.app.ui.mood.MoodLevels
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime

private val DOUBLE_TAP = Duration.ofSeconds(2)

/** Adds a check-in for now, as a face on a widget asks; [refresh] then brings the widgets up to date. */
class WidgetCheckin(
    private val repository: JournalRepository,
    private val clock: Clock,
    private val refresh: suspend () -> Unit,
) {
    /**
     * Does nothing for a level that is not one of the five, or when the same level was added in the last two
     * seconds (a double tap).
     */
    suspend fun add(level: Int) {
        if (MoodLevels.of(level) == null) return
        val now = LocalDateTime.now(clock)
        val recent =
            repository.checkinsFor(now.toLocalDate()).first().any {
                val age = Duration.between(it.time, now.toLocalTime())
                it.level == level && !age.isNegative && age <= DOUBLE_TAP
            }
        if (recent) return
        repository.addCheckin(now.toLocalDate(), now.toLocalTime(), level)
        refresh()
    }
}

/**
 * A face on the Mood check-in widget: adds the check-in with no app launch. It does not look at the app lock, as the
 * faces only write and show nothing of the journal.
 */
class CheckInCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val level = parameters[LEVEL] ?: return
        val services = context.services
        WidgetCheckin(services.repository, services.clock, services.widgetUpdater::refreshAll).add(level)
    }

    companion object {
        val LEVEL = ActionParameters.Key<Int>("level")
    }
}
