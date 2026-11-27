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

    /**
     * In the files of this pass, no padding, gap, offset or `PaddingValues` is spelled with a dp literal (other
     * than 0), and no constant named for padding, gap, inset, margin or spacing is: they come from [Spacing].
     * The exceptions are sizes that are not spacing, or that tests pin, each with its reason.
     */
    @Test
    fun noSpacingInThisPassIsOffTheTokens() {
        val exceptions =
            mapOf(
                "navigation/NotchedBottomBar.kt:GAP_WIDTH" to "width reserved for the notch",
                "home/WeekStrip.kt:StripPadding" to "12 dp, pinned by tests: highlight meets the 16 dp margin",
            )
        val calls = Regex("(?:padding|spacedBy|offset|PaddingValues)\\(([^)]*)\\)")
        val named =
            Regex(
                "val\\s+(\\w*(?:Padding|Gap|Inset|Margin|Spacing)\\w*)" +
                    "\\s*(?::\\s*Dp\\s*)?(?:get\\(\\))?\\s*=\\s*([^\\n]*)",
                RegexOption.IGNORE_CASE,
            )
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
                "navigation/NotchedBottomBar.kt",
            )

        fun hasLiteral(text: String) = literal.findAll(text).any { it.groupValues[1].toFloat() != 0f }

        val offenders =
            files.flatMap { name ->
                val source = File("src/main/java/com/dayline/app/ui/$name")
                assertTrue("missing $name", source.exists())
                val text = source.readText()
                val inCalls = calls.findAll(text).filter { hasLiteral(it.groupValues[1]) }.map { it.value }
                val inNames =
                    named
                        .findAll(text)
                        .filter { hasLiteral(it.groupValues[2]) && "$name:${it.groupValues[1]}" !in exceptions }
                        .map { it.value }
                (inCalls + inNames).map { "$name: $it" }.toList()
            }
        assertTrue("spacing off the tokens: $offenders", offenders.isEmpty())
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

    /**
     * Text on a soft tint and a strong dot on the page are checked in ThemeTest's contrast test. Here: a soft disc
     * is a decorative tint behind a face that carries its own dark features, so it needs only to stand out from
     * the page, 1.2:1 (the lowest tint step that is still plainly a disc on a phone in daylight), not the 3:1 of
     * a graphic that carries meaning alone. Neighbouring levels differ in colour (not only in lightness).
     */
    @Test
    fun softDiscsStandOutFromThePageAndNeighbouringLevelsDiffer() {
        listOf(false, true).forEach { dark ->
            val background = colorSchemeFor(ColorTheme.DAYLINE, dark).background
            val palette = moodPaletteFor(dark)
            (1..5).forEach { level ->
                val ratio = contrast(palette.of(level).soft, background)
                assertTrue("dark=$dark level=$level soft/background $ratio < 1.2", ratio >= 1.2)
            }
            (1..4).forEach { level ->
                val a = palette.of(level)
                val b = palette.of(level + 1)
                assertTrue("dark=$dark strong $level vs ${level + 1}", distance(a.strong, b.strong) >= 0.2f)
                assertTrue("dark=$dark soft $level vs ${level + 1}", distance(a.soft, b.soft) >= 0.04f)
            }
        }
    }

    /** The highlight is a fixed sand pair: text on it needs the 4.5:1 of body text; it stands out from the page. */
    @Test
    fun theSearchMarkIsReadableAndVisibleInLightAndDark() {
        listOf(false, true).forEach { dark ->
            val mark = searchMarkFor(dark)
            val background = colorSchemeFor(ColorTheme.DAYLINE, dark).background
            assertTrue("dark=$dark text/mark", contrast(mark.text, mark.background) >= 4.5)
            assertTrue("dark=$dark mark/page", contrast(mark.background, background) >= 1.2)
        }
        assertTrue(searchMarkFor(false) != searchMarkFor(true))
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
}
