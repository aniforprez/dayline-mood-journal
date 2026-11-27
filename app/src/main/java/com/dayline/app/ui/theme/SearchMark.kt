package com.dayline.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** The highlight of a matched word in Search: a [background] and the [text] colour on it. */
@Immutable
data class SearchMark(
    val background: Color,
    val text: Color,
)

// A fixed sand pair, like a highlighter, so it reads the same under every colour theme. Text on it is at least
// 4.5:1 and it stands out from the page by at least 1.2:1 (both checked in TokensTest).
private val LightSearchMark = SearchMark(background = Color(0xFFF9DC8A), text = Color(0xFF1C1B18))
private val DarkSearchMark = SearchMark(background = Color(0xFF5C4A12), text = Color(0xFFF3EEE2))

fun searchMarkFor(dark: Boolean): SearchMark = if (dark) DarkSearchMark else LightSearchMark

/** The search highlight for the current theme: the dark pair when the theme's background is dark. */
@Composable
@ReadOnlyComposable
fun searchMark(): SearchMark = searchMarkFor(dark = MaterialTheme.colorScheme.background.luminance() < 0.5f)
