package com.dayline.app.ui.settings

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.reminder.ReminderScheduler
import com.dayline.app.ui.common.STOP_TIMEOUT_MILLIS
import com.dayline.app.ui.theme.effectiveColorTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the Settings screen shows. [colorThemes] are the color themes this device offers. */
data class SettingsUi(
    val reminderMinuteOfDay: Int? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorTheme: ColorTheme = ColorTheme.WALLPAPER,
    val timelineOrder: TimelineOrder = TimelineOrder.OLDEST_FIRST,
    val colorThemes: List<ColorTheme> = ColorTheme.entries,
)

/** One-shot requests to the screen. */
sealed interface SettingsEvent {
    data object OpenExport : SettingsEvent

    data object OpenImport : SettingsEvent
}

/** Reads and writes settings through [SettingsStore]; the reminder also arms or cancels its alarm. */
class SettingsViewModel(
    private val store: SettingsStore,
    private val reminder: ReminderScheduler,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
) : ViewModel() {
    // Material You wallpaper colors exist from Android 12 (API 31).
    private val colorThemes =
        ColorTheme.entries.filter { it != ColorTheme.WALLPAPER || sdkInt >= Build.VERSION_CODES.S }

    val state: StateFlow<SettingsUi> =
        store
            .settings()
            .map {
                // The stored default is WALLPAPER, which API 26-30 cannot show: select what is applied.
                SettingsUi(
                    it.reminderMinuteOfDay,
                    it.themeMode,
                    effectiveColorTheme(it.colorTheme, sdkInt),
                    it.timelineOrder,
                    colorThemes,
                )
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                SettingsUi(colorTheme = effectiveColorTheme(ColorTheme.WALLPAPER, sdkInt), colorThemes = colorThemes),
            )

    private val eventChannel = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = eventChannel.receiveAsFlow()

    /** Sets the daily reminder to [minute] minutes after midnight, or turns it off with null. */
    fun setReminder(minute: Int?) {
        viewModelScope.launch { reminder.schedule(minute) }
    }

    fun setThemeMode(value: ThemeMode) {
        viewModelScope.launch { store.setThemeMode(value) }
    }

    fun setColorTheme(value: ColorTheme) {
        viewModelScope.launch { store.setColorTheme(value) }
    }

    fun setTimelineOrder(value: TimelineOrder) {
        viewModelScope.launch { store.setTimelineOrder(value) }
    }

    fun export() {
        eventChannel.trySend(SettingsEvent.OpenExport)
    }

    fun openImport() {
        eventChannel.trySend(SettingsEvent.OpenImport)
    }

    companion object {
        fun factory(
            store: SettingsStore,
            reminder: ReminderScheduler,
        ) = viewModelFactory { initializer { SettingsViewModel(store, reminder) } }
    }
}
