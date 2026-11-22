package com.dayline.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.theme.DaylineTheme

/** Hosts the Compose UI. Extends [FragmentActivity] because BiometricPrompt requires it. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DaylineTheme {
                NavGraph()
            }
        }
    }
}
