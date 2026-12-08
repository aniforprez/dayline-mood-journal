package com.dayline.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.dayline.app.ui.mood.MoodLevels

/**
 * One mood level's colours. [strong] is for small marks on the page (a trend point, a year square); [soft] is a
 * tint that holds a face or text (a check-in disc, an entry card, today's cell).
 */
@Immutable
class MoodColor(
    val strong: Color,
    val soft: Color,
)

/** The five mood levels' colours, for the light or the dark theme. Levels are 1 (very low) to 5 (great). */
@Immutable
class MoodPalette internal constructor(
    private val colors: List<MoodColor>,
) {
    fun of(level: Int): MoodColor = colors[level.coerceIn(MoodLevels.range) - 1]
}

// Brick, orange, gold, green, deep green. Strong colours keep 3:1 against the page; the soft tints keep 4.5:1
// for the theme's text on them. Both are checked in TokensTest.
private val LightMoodPalette =
    MoodPalette(
        listOf(
            MoodColor(strong = Color(0xFFA8321F), soft = Color(0xFFF3D6CF)),
            MoodColor(strong = Color(0xFFC26A12), soft = Color(0xFFF3D9BA)),
            MoodColor(strong = Color(0xFF8F7A12), soft = Color(0xFFEADDA0)),
            MoodColor(strong = Color(0xFF5E8A1F), soft = Color(0xFFD0E5BA)),
            MoodColor(strong = Color(0xFF1E8449), soft = Color(0xFFC4E6D8)),
        ),
    )

private val DarkMoodPalette =
    MoodPalette(
        listOf(
            MoodColor(strong = Color(0xFFEE6F5B), soft = Color(0xFF4A2A25)),
            MoodColor(strong = Color(0xFFF0A14A), soft = Color(0xFF4A3522)),
            MoodColor(strong = Color(0xFFD9C25A), soft = Color(0xFF453F20)),
            MoodColor(strong = Color(0xFF9BC96A), soft = Color(0xFF2F4023)),
            MoodColor(strong = Color(0xFF5DC49A), soft = Color(0xFF1F4237)),
        ),
    )

fun moodPaletteFor(dark: Boolean): MoodPalette = if (dark) DarkMoodPalette else LightMoodPalette

/** How far [mutedOnMoodTint] moves from the muted text colour toward the full text colour. */
private const val MUTED_ON_TINT_SHARE = 0.25f

/**
 * The muted text colour (times, captions) on a mood's soft tint: the scheme's `onSurfaceVariant` nudged toward
 * `onSurface`, so it keeps 4.5:1 on every tint. The Dayline `onSurfaceVariant` alone reaches only about 4:1 there.
 * The timeline's neutral entry dot uses it too, so it stays 1.5:1 apart from the line (`outline`) it sits on.
 */
fun mutedOnMoodTint(scheme: ColorScheme): Color = lerp(scheme.onSurfaceVariant, scheme.onSurface, MUTED_ON_TINT_SHARE)

/** A background darker than this is a dark theme. */
private const val DARK_BACKGROUND_LUMINANCE = 0.5f

/**
 * The mood colours of the current theme: the dark ones when the theme's background is dark, which also holds for
 * a wallpaper (Material You) scheme.
 */
@Composable
@ReadOnlyComposable
fun moodPalette(): MoodPalette =
    moodPaletteFor(dark = MaterialTheme.colorScheme.background.luminance() < DARK_BACKGROUND_LUMINANCE)
