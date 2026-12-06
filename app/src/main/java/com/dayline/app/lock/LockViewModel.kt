package com.dayline.app.lock

import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.services
import com.dayline.app.ui.settings.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * What a screen behind the lock shows. [enabled] is the setting (the window is then kept out of screenshots and
 * Recents); [locked] puts the gate up; [inactive] is a lock that is on but cannot work, because the phone has no
 * screen lock (a restored or transferred setting): the app opens and says so rather than lock the user out.
 */
data class LockUi(
    val enabled: Boolean,
    val locked: Boolean,
    val inactive: Boolean,
)

/** The lock gate of one activity. Null [state] until the settings have been read. */
class LockViewModel(
    settings: Flow<AppSettings>,
    isLocked: StateFlow<Boolean>,
    private val isAvailable: () -> Boolean,
    private val unlocker: (FragmentActivity) -> Unit,
) : ViewModel() {
    private val available = MutableStateFlow(isAvailable())

    val state: StateFlow<LockUi?> =
        combine(settings.map { it.lockEnabled }.distinctUntilChanged(), isLocked, available) { on, locked, usable ->
            LockUi(enabled = on, locked = on && usable && locked, inactive = on && !usable)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Checks the phone's screen lock again: the user may have set or removed one while away. */
    fun refresh() {
        available.value = isAvailable()
    }

    fun unlock(activity: FragmentActivity) = unlocker(activity)

    companion object {
        fun factory(context: Context) =
            viewModelFactory {
                initializer {
                    val appContext = context.applicationContext
                    val lock = appContext.services.appLock
                    LockViewModel(
                        appContext.services.settingsStore.settings(),
                        lock.isLocked(),
                        isAvailable = { lock.canEnable(appContext) },
                        unlocker = lock::unlock,
                    )
                }
            }
    }
}
