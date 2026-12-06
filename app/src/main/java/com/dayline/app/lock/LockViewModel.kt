package com.dayline.app.lock

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.launch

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
    private val isLocked: StateFlow<Boolean>,
    private val isAvailable: () -> Boolean,
    private val unlocker: (FragmentActivity) -> Unit,
) : ViewModel() {
    private val available = MutableStateFlow(isAvailable())

    val state: StateFlow<LockUi?> =
        combine(settings.map { it.lockEnabled }.distinctUntilChanged(), isLocked, available) { on, locked, usable ->
            LockUi(enabled = on, locked = on && usable && locked, inactive = on && !usable)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * [state] for the screen to draw from. It follows [state], and [refresh] also sets it at once from the lock
     * itself, so that the first frame after a return from the background already has the gate up.
     */
    var gate: LockUi? by mutableStateOf(null)
        private set

    init {
        viewModelScope.launch { state.collect { gate = it } }
    }

    /**
     * Called as the screen resumes: reads the lock as it is now (it may have locked as the app came back), and checks
     * the phone's screen lock again, which the user may have set or removed while away.
     */
    fun refresh() {
        val usable = isAvailable()
        available.value = usable
        gate = gate?.let { it.copy(locked = it.enabled && usable && isLocked.value, inactive = it.enabled && !usable) }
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
