package com.dayline.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dayline.app.shortcut.DeepLinkRequest
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.calendar.LocalWeekStart
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.onboarding.OnboardingViewModel
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme

/** Hosts the Compose UI. Extends [FragmentActivity] because BiometricPrompt requires it. */
class MainActivity : FragmentActivity() {
    // A link into the app (the reminder, the shortcut, the tile), at start or while running, until the graph has
    // carried it out. This is the one place links come in, so that a later lock can hold them back.
    private var deepLink by mutableStateOf<DeepLinkRequest?>(null)

    private val onboarding: OnboardingViewModel by viewModels {
        OnboardingViewModel.factory(services.repository, services.settingsStore)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = services.settingsStore.settings()
        // Only for a fresh start: an activity restored after its process was killed gets its original launch intent
        // again, whose "handled" mark died with the process, and must not repeat the link.
        if (savedInstanceState == null) deepLink = DeepLinks.parse(intent)
        setContent {
            // Null until the first value is read off the main thread; draw nothing (the window background
            // already matches the system light/dark setting) rather than a wrong-themed frame.
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            // Decided once, on a first run, and kept across a rotation. A link at start skips onboarding without
            // marking it done.
            var startOnboarding: Boolean? by rememberSaveable { mutableStateOf(null) }
            LaunchedEffect(Unit) {
                if (startOnboarding == null) startOnboarding = deepLink == null && onboarding.shouldImport()
            }
            val onboardingFirst = startOnboarding
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    if (onboardingFirst != null) {
                        CompositionLocalProvider(LocalWeekStart provides it.weekStart) {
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLink = DeepLinks.parse(intent) ?: deepLink
    }
}
