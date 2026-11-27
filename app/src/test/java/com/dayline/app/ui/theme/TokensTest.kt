package com.dayline.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import com.dayline.app.ui.settings.ColorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TokensTest {
    @Test
    fun spacingIsOnlyTheFiveSteps() {
        assertEquals(listOf(4f, 8f, 16f, 24f, 32f), Spacing.steps.map { it.value })
        assertEquals(4f, Spacing.Xs.value, 0f)
        assertEquals(8f, Spacing.Sm.value, 0f)
        assertEquals(16f, Spacing.Md.value, 0f)
        assertEquals(24f, Spacing.Lg.value, 0f)
        assertEquals(32f, Spacing.Xl.value, 0f)
    }

    /** The screens of this pass spell no padding or gap that is not one of the steps. */
    @Test
    fun noPaddingOrGapInThisPassIsOffTheSteps() {
        val allowed = setOf(0, 4, 8, 16, 24, 32)
        val spacing = Regex("(?:padding|spacedBy|offset)\\(([^)]*)\\)")
        val literal = Regex("(\\d+(?:\\.\\d+)?)\\.dp")
        val files =
            listOf(
                "day/Timeline.kt",
                "day/DayScreen.kt",
                "home/HomeScreen.kt",
                "home/NowPrompt.kt",
                "home/WeekStrip.kt",
                "search/SearchScreen.kt",
                "common/DateHeader.kt",
            )

        fun offStep(call: MatchResult): Boolean {
            val values = literal.findAll(call.groupValues[1]).map { it.groupValues[1].toFloat().toInt() }
            return values.any { it !in allowed }
        }

        val offenders =
            files.flatMap { name ->
                val source = File("src/main/java/com/dayline/app/ui/$name")
                assertTrue("missing $name", source.exists())
                spacing
                    .findAll(source.readText())
                    .filter(::offStep)
                    .map { "$name: ${it.value}" }
                    .toList()
            }
        assertTrue("off-step spacing: $offenders", offenders.isEmpty())
    }

    @Test
    fun typeTokensMatchThePass() {
        assertEquals(28f, DaylineType.tabTitle.fontSize.value, 0f)
        assertEquals(22f, DaylineType.screenTitle.fontSize.value, 0f)
        assertEquals(16f, DaylineType.entryText.fontSize.value, 0f)
        assertEquals(24f, DaylineType.entryText.lineHeight.value, 0f)
        assertEquals(14f, DaylineType.sectionLabel.fontSize.value, 0f)
        assertEquals(FontWeight.Medium, DaylineType.sectionLabel.fontWeight)
        assertEquals(13f, DaylineType.time.fontSize.value, 0f)
        assertEquals(FontWeight.Medium, DaylineType.time.fontWeight)
    }

    @Test
    fun everyMoodLevelHasAStrongAndASoftColourInLightAndDark() {
        listOf(false, true).forEach { dark ->
            val palette = moodPaletteFor(dark)
            val all = (1..5).map { palette.of(it) }
            assertEquals(5, all.map { it.strong }.distinct().size)
            assertEquals(5, all.map { it.soft }.distinct().size)
            assertTrue(palette.of(1) != moodPaletteFor(!dark).of(1))
        }
    }

    @Test
    fun moodColoursMeetContrast() {
        listOf(false, true).forEach { dark ->
            val scheme = colorSchemeFor(ColorTheme.DAYLINE, dark)
            val palette = moodPaletteFor(dark)
            (1..5).forEach { level ->
                val mood = palette.of(level)
                val at = "dark=$dark level=$level"
                // Text on a soft tint: the entry text, and the muted time on a card.
                assertTrue("$at onSurface/soft", contrast(scheme.onSurface, mood.soft) >= 4.5)
                assertTrue("$at onSurfaceVariant/soft", contrast(scheme.onSurfaceVariant, mood.soft) >= 4.5)
                // A strong dot on the page, as a graphic.
                assertTrue("$at strong/background", contrast(mood.strong, scheme.background) >= 3.0)
                // The soft disc stands out from the page, and a yellow emoji face stands out from the soft disc.
                assertTrue("$at soft/background", contrast(mood.soft, scheme.background) >= 1.08)
                assertTrue("$at face/soft", contrast(EMOJI_FACE_YELLOW, mood.soft) >= 1.1)
            }
            (1..4).forEach { level ->
                val a = palette.of(level)
                val b = palette.of(level + 1)
                assertTrue("dark=$dark strong $level vs ${level + 1}", distance(a.strong, b.strong) >= 0.2f)
                assertTrue("dark=$dark soft $level vs ${level + 1}", distance(a.soft, b.soft) >= 0.04f)
            }
        }
    }

    private fun contrast(
        a: Color,
        b: Color,
    ): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun distance(
        a: Color,
        b: Color,
    ): Float = kotlin.math.abs(a.red - b.red) + kotlin.math.abs(a.green - b.green) + kotlin.math.abs(a.blue - b.blue)

    private companion object {
        /** The face colour most emoji sets share. */
        val EMOJI_FACE_YELLOW = Color(0xFFFFCC4D)
    }
}
