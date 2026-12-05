package com.dayline.app.ui.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.assertNoEmoji
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class MoodFaceTest {
    @get:Rule
    val rule = createComposeRule()

    private val names = listOf("Very low", "Low", "Okay", "Good", "Great")

    private fun show(dark: Boolean = false) {
        rule.setContent {
            DaylineTheme(if (dark) ThemeMode.DARK else ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                Row(Modifier.background(Color.White)) {
                    MoodLevels.all.forEach {
                        MoodFace(it.level, 96.dp, Modifier.testTag("face${it.level}"))
                    }
                }
            }
        }
    }

    @Test
    fun eachFaceIsNamedAfterItsLevelAndHasNoText() {
        show()
        names.forEachIndexed { index, name ->
            val config = rule.onNodeWithTag("face${index + 1}").fetchSemanticsNode().config
            assertEquals(listOf(name), config[SemanticsProperties.ContentDescription])
            assertNull(config.getOrNull(SemanticsProperties.Text))
        }
        rule.assertNoEmoji()
    }

    @Test
    fun aFaceCanBeHiddenFromScreenReadersWhenARowAlreadySaysTheMood() {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                MoodFace(4, 48.dp, Modifier.testTag("hidden"), decorative = true)
            }
        }
        rule.onAllNodesWithContentDescription("Good", useUnmergedTree = true).assertCountEquals(0)
        val config = rule.onNodeWithTag("hidden", useUnmergedTree = true).fetchSemanticsNode().config
        assertNull(config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test
    fun theDiscAndTheFeaturesAreDrawnInTheLevelsColours() {
        show(dark = false)
        // The disc 7 units left of centre is clear of the eyes and the mouth; the left eye of the levels with dots
        // is at (9.1, 10.2) on the 24-unit grid.
        MoodLevels.all.forEach { mood ->
            val image = rule.onNodeWithTag("face${mood.level}").captureToImage().toPixelMap()
            val unit = image.width / 24f

            fun at(
                x: Float,
                y: Float,
            ) = image[(x * unit).toInt(), (y * unit).toInt()]

            assertSame(mood.face.disc, at(5f, 12f), "level ${mood.level} disc")
            assertSame(Color.White, at(0.5f, 0.5f), "level ${mood.level} corner is outside the disc")
            if (mood.face.arcEyes.isEmpty()) {
                assertSame(mood.face.features, at(9.1f, 10.2f), "level ${mood.level} dot eye")
                assertSame(mood.face.features, at(14.9f, 10.2f), "level ${mood.level} other dot eye")
            } else {
                // The happy eye is an arc, its top at y 9.7 over the middle of where a dot would be.
                assertSame(mood.face.features, at(9.1f, 9.7f), "level ${mood.level} arc eye")
            }
        }
    }

    @Test
    fun theWideSmileIsFilledAndTheFlatMouthIsNot() {
        show()

        fun pixel(
            level: Int,
            x: Float,
            y: Float,
        ): Color {
            val image = rule.onNodeWithTag("face$level").captureToImage().toPixelMap()
            val unit = image.width / 24f
            return image[(x * unit).toInt(), (y * unit).toInt()]
        }

        // Inside the wide smile's bowl, below its top edge at y 13.6 and above its bottom at about 16.
        assertSame(MoodLevels.of(5)!!.face.features, pixel(5, 12f, 15f), "level 5 mouth is filled")
        // The flat mouth is a line at y 15.2: just below it is still the disc.
        assertSame(MoodLevels.of(3)!!.face.features, pixel(3, 12f, 15.2f), "level 3 mouth line")
        assertSame(MoodLevels.of(3)!!.face.disc, pixel(3, 12f, 17.5f), "level 3 below the mouth")
    }

    @Test
    fun theFacesAreTheSameInLightAndDark() {
        show(dark = true)
        val image = rule.onNodeWithTag("face4").captureToImage().toPixelMap()
        assertSame(MoodLevels.of(4)!!.face.disc, image[(5f * image.width / 24f).toInt(), image.height / 2], "dark disc")
        rule.onNodeWithContentDescription("Good").assertExists()
    }

    @Test
    fun theFaceFillsTheSizeItIsGiven() {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                Box(Modifier.size(40.dp).testTag("box")) { MoodFace(2, 40.dp, Modifier.testTag("small")) }
            }
        }
        val node = rule.onNodeWithTag("small").fetchSemanticsNode()
        assertEquals(node.size.width, node.size.height)
        assertTrue(node.size.width > 0)
    }

    private fun assertSame(
        expected: Color,
        actual: Color,
        message: String,
    ) {
        val distance =
            abs(expected.red - actual.red) + abs(expected.green - actual.green) + abs(expected.blue - actual.blue)
        assertTrue("$message: expected $expected but was $actual", distance < 0.06f)
    }
}
