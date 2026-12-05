package com.dayline.app.ui.quickmood

import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * A bottom-sheet drawer over whatever is on screen: pick a face, a check-in is added for now, and it closes. It never
 * opens the app, and Back, a drag down or a tap outside close it without writing.
 */
class QuickMoodActivity : ComponentActivity() {
    private var saving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = services.settingsStore.settings()
        setContent {
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    QuickMoodDrawer(onMood = ::checkIn, onDismiss = ::finish)
                }
            }
        }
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
