package com.dayline.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.dayline.app.lock.LockUi
import com.dayline.app.lock.LockViewModel
import com.dayline.app.shortcut.DeepLinkRequest
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.calendar.LocalWeekStart
import com.dayline.app.ui.editor.EditorSessions
import com.dayline.app.ui.lock.LockInactiveDialog
import com.dayline.app.ui.lock.LockScreen
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.onboarding.OnboardingViewModel
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.launch

/** Hosts the Compose UI behind the app lock. Extends [FragmentActivity] because BiometricPrompt requires it. */
class MainActivity : FragmentActivity() {
    // A link into the app (the reminder, the shortcut, the tile), at start or while running, until the graph has
    // carried it out. This is the one place links come in: while the app is locked it is held here.
    private var deepLink by mutableStateOf<DeepLinkRequest?>(null)

    private val onboarding: OnboardingViewModel by viewModels {
        OnboardingViewModel.factory(services.repository, services.settingsStore)
    }

    private val lock: LockViewModel by viewModels { LockViewModel.factory(applicationContext) }

    // The editor's view models; the graph gets this same holder (the activity is its view model owner).
    private val editorSessions: EditorSessions by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Here and not in the graph: the lock gate takes the graph out of the composition, and a save taken then
        // must still carry an open editor's state.
        editorSessions.keepInSavedState(savedStateRegistry)
        enableEdgeToEdge()
        keepOutOfScreenshotsWhileTheLockIsOn()
        val settingsFlow = services.settingsStore.settings()
        // Only for a fresh start: an activity restored after its process was killed gets its original launch intent
        // again, whose "handled" mark died with the process, and must not repeat the link.
        if (savedInstanceState == null) deepLink = DeepLinks.parse(intent)
        setContent {
            // Null until the first value is read off the main thread; draw nothing (the window background
            // already matches the system light/dark setting) rather than a wrong-themed frame.
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            // Keeps the app's saved screen state (the back stack, an open editor) while the gate is up.
            val appState = rememberSaveableStateHolder()
            // Decided once, on a first run, and kept across a rotation. A link at start skips onboarding without
            // marking it done.
            var startOnboarding: Boolean? by rememberSaveable { mutableStateOf(null) }
            LaunchedEffect(Unit) {
                if (startOnboarding == null) startOnboarding = deepLink == null && onboarding.shouldImport()
            }
            val onboardingFirst = startOnboarding
            // Read straight from the view model's snapshot state, which onResume sets before the first frame.
            val gate = lock.gate
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    if (onboardingFirst != null && gate != null) {
                        LockedContent(
                            gate,
                            onUnlock = { lock.unlock(this) },
                            onLeave = { moveTaskToBack(true) },
                        ) {
                            appState.SaveableStateProvider(APP_CONTENT_KEY) {
                                CompositionLocalProvider(LocalWeekStart provides it.weekStart) {
                                    // Composed only while unlocked, so a link waits here until the unlock.
                                    NavGraph(
                                        deepLink = deepLink,
                                        onConsumeDeepLink = { deepLink = null },
                                        startOnboarding = onboardingFirst,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Whenever the lock is on (not only while locked), so that Recents never shows a thumbnail of the journal. */
    private fun keepOutOfScreenshotsWhileTheLockIsOn() {
        lifecycleScope.launch {
            lock.state.collect {
                if (it?.enabled == true) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else if (it != null) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // After the process's own start (where the lock re-locks) and after onNewIntent, before the first frame.
        lock.refresh()
        services.appLock.onResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLink = DeepLinks.parse(intent) ?: deepLink
    }
}

private const val APP_CONTENT_KEY = "app"

/**
 * The gate or the app, never both: while locked the app is not composed at all, so none of its windows (the editor
 * sheet, a dialog quoting an entry) can show over the gate. [content] keeps its saved state through a
 * `SaveableStateProvider`, so the unlock returns to the same screen. Back on the gate leaves the app ([onLeave]).
 */
@Composable
private fun LockedContent(
    gate: LockUi,
    onUnlock: () -> Unit,
    onLeave: () -> Unit,
    content: @Composable () -> Unit,
) {
    var inactiveNoticeSeen by rememberSaveable { mutableStateOf(false) }
    if (gate.locked) {
        BackHandler(onBack = onLeave)
        LockScreen(onUnlock = onUnlock)
    } else {
        content()
        if (gate.inactive && !inactiveNoticeSeen) LockInactiveDialog(onDismiss = { inactiveNoticeSeen = true })
    }
}
