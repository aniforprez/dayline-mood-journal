package com.dayline.app.ui.quickentry

import android.app.NotificationManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dayline.app.R
import com.dayline.app.data.JournalRepository
import com.dayline.app.lock.LockViewModel
import com.dayline.app.lock.keepOutOfScreenshotsWhileTheLockIsOn
import com.dayline.app.reminder.NOTIFICATION_ID
import com.dayline.app.reminder.ReminderActions
import com.dayline.app.services
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.editor.DraftStore
import com.dayline.app.ui.lock.LockScreen
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDateTime

internal const val QUICK_ENTRY_DRAFT_ID = "quick-entry"

/**
 * A bottom-sheet drawer over whatever is on screen, for a line or two of journal: Save writes one entry for now and
 * closes, More carries the text into the app's editor. It never brings the app forward by itself; it runs in its own
 * task, out of Recents. Opened from the shortcut or the tile it is behind the app lock (the gate first, then the
 * drawer; Back closes either); opened from the reminder's Write action it is not, as the drawer shows nothing of the
 * journal, unless a draft is waiting, and it takes the reminder down. Its "More" link goes through the app's own gate.
 */
class QuickEntryActivity : FragmentActivity() {
    private var saving = false
    private var draft by mutableStateOf<String?>(null)
    private var draftRead by mutableStateOf(false)

    // Whether a draft was waiting when the drawer last started or stopped; only that decides if the reminder's drawer
    // goes behind the gate, so what is typed in a drawer that is up never raises one.
    private var draftWaiting by mutableStateOf(false)

    private val lock: LockViewModel by viewModels { LockViewModel.factory(applicationContext) }

    private val fromReminder: Boolean get() = intent.action == ReminderActions.ACTION_WRITE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Opened from the reminder's Write action: the reminder has done its job.
        if (fromReminder) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
        }
        keepOutOfScreenshotsWhileTheLockIsOn(lock)
        // Read once, off the main thread; the drawer waits for it. After that [keepDraft] is the only writer, and it
        // keeps [draft] in step, so a drawer that appears again after an unlock starts from the latest text.
        lifecycleScope.launch {
            draft = withContext(Dispatchers.IO) { services.draftStore.read(QUICK_ENTRY_DRAFT_ID) }
            draftWaiting = draft != null
            draftRead = true
        }
        val settingsFlow = services.settingsStore.settings()
        setContent {
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val gate = lock.gate
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    // A saved draft is journal text, so the drawer holds it behind the gate even from the reminder.
                    val behindLock = !fromReminder || draftWaiting
                    when {
                        gate == null || !draftRead -> Unit
                        gate.locked && behindLock -> LockScreen(onUnlock = { lock.unlock(this) })
                        else ->
                            QuickEntryDrawer(
                                initialText = draft.orEmpty(),
                                onSave = ::save,
                                onMore = ::more,
                                onDraft = ::keepDraft,
                                onDismiss = ::finish,
                            )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lock.refresh()
    }

    override fun onStop() {
        super.onStop()
        // The drawer has just kept its text as the draft: from now on it is something to hold behind the gate. Not
        // while the drawer is up, or Clear's Undo and More would swap it for the gate under the user's finger.
        draftWaiting = draft != null
    }

    /** Keeps the text as the draft, or none for blank text. Not once Save or More has taken it. */
    private fun keepDraft(text: String) {
        if (saving) return
        if (text.isBlank()) {
            services.draftStore.delete(QUICK_ENTRY_DRAFT_ID)
            draft = null
        } else {
            services.draftStore.write(QUICK_ENTRY_DRAFT_ID, text)
            draft = text
        }
    }

    private fun save(text: String) {
        val trimmed = text.trim()
        if (saving || trimmed.isEmpty()) return
        saving = true
        lifecycleScope.launch {
            if (saveQuickEntry(services.repository, services.draftStore, services.clock, trimmed)) {
                Toast.makeText(applicationContext, R.string.quick_entry_saved, Toast.LENGTH_SHORT).show()
                finish()
            } else {
                // The drawer stays open with the text, which is also the draft.
                saving = false
                Toast.makeText(applicationContext, R.string.quick_entry_save_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun more(text: String) {
        if (saving) return
        // The draft stays until the editor has stored the text as its own (see EditorViewModel), so a link held
        // behind the gate or an open editor, or lost with the process, costs nothing.
        keepDraft(text)
        saving = true
        startActivity(DeepLinks.newEntryIntent(this, text))
        finish()
    }
}

/**
 * Writes [text] as one entry for now. The text is written as the draft first and the draft goes only once the entry
 * is stored, so a failed write (false) or a drawer dismissed meanwhile loses nothing. The write is not cancelled.
 */
internal suspend fun saveQuickEntry(
    repository: JournalRepository,
    drafts: DraftStore,
    clock: Clock,
    text: String,
): Boolean =
    withContext(NonCancellable) {
        try {
            drafts.write(QUICK_ENTRY_DRAFT_ID, text)
            // One reading, so an entry saved at midnight cannot get one day's date and the next day's time.
            val now = LocalDateTime.now(clock)
            repository.addEntry(now.toLocalDate(), now.toLocalTime(), text)
            drafts.delete(QUICK_ENTRY_DRAFT_ID)
            true
        } catch (_: Exception) {
            false
        }
    }
