package com.dayline.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors =
    lightColorScheme(
        primary = Teal40,
        secondary = Sand40,
        tertiary = Slate40,
    )

private val DarkColors =
    darkColorScheme(
        primary = Teal80,
        secondary = Sand80,
        tertiary = Slate80,
    )

@Composable
fun DaylineTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = DaylineTypography,
        content = content,
    )
}
