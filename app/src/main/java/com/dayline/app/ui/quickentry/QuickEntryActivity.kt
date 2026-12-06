package com.dayline.app.ui.quickentry

import android.os.Bundle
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
import com.dayline.app.services
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.lock.LockScreen
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * A bottom-sheet drawer over whatever is on screen, for a line or two of journal: Save writes one entry for now and
 * closes, More carries the text into the app's editor. It never brings the app forward by itself; it runs in its own
 * task, out of Recents. While the app is locked it shows the lock gate, and the drawer once unlocked.
 */
class QuickEntryActivity : FragmentActivity() {
    private var saving = false

    private val lock: LockViewModel by viewModels { LockViewModel.factory(applicationContext) }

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
                    // Behind the app lock like the app itself: the gate first, then the drawer. Back closes either.
                    when {
                        gate == null -> Unit
                        gate.locked -> LockScreen(onUnlock = { lock.unlock(this) })
                        else -> QuickEntryDrawer(onSave = ::save, onMore = ::more, onDismiss = ::finish)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lock.refresh()
    }

    private fun save(text: String) {
        val trimmed = text.trim()
        if (saving || trimmed.isEmpty()) return
        saving = true
        lifecycleScope.launch {
            // One reading, so an entry saved at midnight cannot get one day's date and the next day's time.
            val now = LocalDateTime.now(services.clock)
            services.repository.addEntry(now.toLocalDate(), now.toLocalTime(), trimmed)
            Toast.makeText(applicationContext, R.string.quick_entry_saved, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun more(text: String) {
        if (saving) return
        saving = true
        startActivity(DeepLinks.newEntryIntent(this, text))
        finish()
    }
}
