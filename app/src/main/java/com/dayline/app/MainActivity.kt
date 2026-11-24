package com.dayline.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme

/** Hosts the Compose UI. Extends [FragmentActivity] because BiometricPrompt requires it. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = services.settingsStore.settings()
        setContent {
            // Null until the first value is read off the main thread; draw nothing (the window background
            // already matches the system light/dark setting) rather than a wrong-themed frame.
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    NavGraph()
                }
            }
        }
    }
}
