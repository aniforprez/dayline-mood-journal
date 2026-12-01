package com.dayline.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dayline.app.reminder.consumeNewEntryRequest
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.theme.DaylineTheme
import java.time.LocalDate

/** Hosts the Compose UI. Extends [FragmentActivity] because BiometricPrompt requires it. */
class MainActivity : FragmentActivity() {
    // An editor request from a tap on the daily reminder while the app is already running.
    private var editorRequest by mutableStateOf<EditorTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsFlow = services.settingsStore.settings()
        val initialEditor = intent.consumeNewEntryRequest(LocalDate.now(services.clock))
        setContent {
            // Null until the first value is read off the main thread; draw nothing (the window background
            // already matches the system light/dark setting) rather than a wrong-themed frame.
            val settings: AppSettings? by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            settings?.let {
                DaylineTheme(themeMode = it.themeMode, colorTheme = it.colorTheme) {
                    NavGraph(
                        initialEditor = initialEditor,
                        editorRequest = editorRequest,
                        onConsumeEditorRequest = { editorRequest = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        editorRequest = intent.consumeNewEntryRequest(LocalDate.now(services.clock)) ?: editorRequest
    }
}
