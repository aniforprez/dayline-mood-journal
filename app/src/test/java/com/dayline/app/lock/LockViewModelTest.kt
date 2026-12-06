package com.dayline.app.lock

import com.dayline.app.MainDispatcherRule
import com.dayline.app.ui.settings.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LockViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val settings = MutableStateFlow(AppSettings(lockEnabled = true))
    private val locked = MutableStateFlow(true)
    private var available = true

    private fun viewModel() =
        main.track(LockViewModel(settings, locked, isAvailable = { available }, unlocker = {})).also {
            // The screen collects the state while it is shown.
            main.dispatcher.scheduler.runCurrent()
        }

    private fun LockViewModel.current() = checkNotNull(state.value)

    @Test
    fun withTheLockOnAndAScreenLockTheGateShowsUntilUnlocked() {
        val vm = viewModel()
        assertEquals(LockUi(enabled = true, locked = true, inactive = false), vm.current())
        locked.value = false
        assertEquals(LockUi(enabled = true, locked = false, inactive = false), vm.current())
    }

    @Test
    fun withTheLockOffThereIsNoGate() {
        settings.value = AppSettings(lockEnabled = false)
        locked.value = false
        assertEquals(LockUi(enabled = false, locked = false, inactive = false), viewModel().current())
    }

    @Test
    fun aLockRestoredOntoAPhoneWithNoScreenLockDoesNotLockTheUserOut() {
        available = false
        val vm = viewModel()
        assertEquals(LockUi(enabled = true, locked = false, inactive = true), vm.current())
    }

    @Test
    fun settingAScreenLockLaterMakesTheLockApplyAgain() {
        available = false
        val vm = viewModel()
        available = true
        vm.refresh()
        assertEquals(LockUi(enabled = true, locked = true, inactive = false), vm.current())
    }
}
