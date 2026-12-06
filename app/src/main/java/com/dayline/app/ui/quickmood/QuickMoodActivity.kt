package com.dayline.app.ui.quickmood

import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dayline.app.R
import com.dayline.app.lock.LockUi
import com.dayline.app.lock.LockViewModel
import com.dayline.app.reminder.ReminderActions
import com.dayline.app.services
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.lock.LockScreen
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * A bottom-sheet drawer over whatever is on screen: pick a face, a check-in is added for now, and it closes. It never
 * opens the app, and Back, a drag down or a tap outside close it without writing. Opened from the "Check in mood"
 * shortcut it is behind the app lock (the gate first, then the drawer); opened from the reminder's action it is not,
 * as the reminder's actions only write and show nothing of the journal.
 */
class QuickMoodActivity : FragmentActivity() {
    private var saving = false

    private val lock: LockViewModel by viewModels { LockViewModel.factory(applicationContext) }

    private val behindLock: Boolean get() = intent.action != ReminderActions.ACTION_MOOD

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = services.settingsStore.settings()
        setContent {
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val lockUi: LockUi? by lock.state.collectAsStateWithLifecycle()
            val gate = lockUi
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    when {
                        gate == null -> Unit
                        gate.locked && behindLock -> LockScreen(onUnlock = { lock.unlock(this) })
                        else -> QuickMoodDrawer(onMood = ::checkIn, onDismiss = ::finish)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lock.refresh()
    }

    // In place of android:noHistory, which would also end the drawer while the screen-lock check is over it (on
    // Android 10 and older that check is an activity of its own) and so lose the unlock.
    override fun onStop() {
        super.onStop()
        val gateUp = behindLock && lock.state.value?.locked == true
        if (!isChangingConfigurations && !gateUp) finish()
    }

    private fun checkIn(level: Int) {
        if (saving) return
        saving = true
        lifecycleScope.launch {
            val now = LocalDateTime.now(services.clock)
            services.repository.addCheckin(now.toLocalDate(), now.toLocalTime(), level)
            val is24Hour = DateFormat.is24HourFormat(this@QuickMoodActivity)
            val time = TimeOfDayFormatter(resources.configuration.locales[0], is24Hour).format(now.toLocalTime())
            val mood = MoodLevels.of(level)?.let { getString(it.nameRes) }.orEmpty()
            val message = getString(R.string.home_checked_in, mood, time)
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
