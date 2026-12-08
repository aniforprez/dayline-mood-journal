package com.dayline.app.ui.mood

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.dayline.app.R

/**
 * What a mood face looks like: its [disc] and [features] colours (the same in light and dark), its [mouth] as an SVG
 * path on the 24-unit grid of [FaceGeometry], whether the mouth is [mouthFilled], and the [arcEyes] paths (happy
 * eyes); a face with no arc eyes has the two dot eyes of [FaceGeometry.DOT_EYES]. One place for the data, so the
 * widgets can draw the same faces.
 */
data class FaceShape(
    val disc: Color,
    val features: Color,
    val mouth: String,
    val mouthFilled: Boolean = false,
    val arcEyes: List<String> = emptyList(),
)

/** The face's measures, in units of a 24 x 24 grid. */
object FaceGeometry {
    const val GRID = 24f
    const val CENTER = 12f
    const val DISC_RADIUS = 10.3f
    const val EYE_RADIUS = 1.15f
    const val STROKE = 1.5f
    val DOT_EYES = listOf(Offset(9.1f, 10.2f), Offset(14.9f, 10.2f))
}

/** One of the five mood levels: its number (1..5), the string resource naming it and its face. */
data class MoodLevel(
    val level: Int,
    @StringRes val nameRes: Int,
    val face: FaceShape,
)

object MoodLevels {
    /** The one place for the range of valid levels. */
    val range = 1..5

    val all =
        listOf(
            MoodLevel(
                1,
                R.string.mood_very_low,
                FaceShape(Color(0xFFFBCFC5), Color(0xFFB02E1A), "M8.2 16.4 q3.8 -3.6 7.6 0"),
            ),
            MoodLevel(
                2,
                R.string.mood_low,
                // The approved #C2610A is 2.98:1 on this disc; #C05F09 reaches the 3:1 a graphic needs.
                FaceShape(Color(0xFFFBD3A3), Color(0xFFC05F09), "M8.6 15.8 q3.4 -1.8 6.8 0"),
            ),
            MoodLevel(3, R.string.mood_okay, FaceShape(Color(0xFFF6E38A), Color(0xFF8A7300), "M8.6 15.2 h6.8")),
            MoodLevel(4, R.string.mood_good, FaceShape(Color(0xFFCDEBA8), Color(0xFF4F8A14), "M8.4 14.4 q3.6 3 7.2 0")),
            MoodLevel(
                5,
                R.string.mood_great,
                FaceShape(
                    disc = Color(0xFFB2EBD3),
                    features = Color(0xFF13804A),
                    mouth = "M7.8 13.6 q4.2 5.2 8.4 0 z",
                    mouthFilled = true,
                    arcEyes = listOf("M7.9 10.4 q1.2 -1.4 2.4 0", "M13.7 10.4 q1.2 -1.4 2.4 0"),
                ),
            ),
        )

    fun of(level: Int): MoodLevel? = all.firstOrNull { it.level == level }
}
