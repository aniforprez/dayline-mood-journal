package com.dayline.app.ui.tablet

import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.compose.rememberNavController
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowMetricsCalculator
import androidx.window.testing.layout.TestWindowLayoutInfo
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import com.dayline.app.ui.common.ReadingColumn
import com.dayline.app.ui.editor.EditorTarget
import com.dayline.app.ui.navigation.NavGraph
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import androidx.window.testing.layout.FoldingFeature as fakeFoldingFeature

/**
 * The fold as the system reports it (androidx.window's test publisher, on the real emulator window): the whole app,
 * not forced sizes. A tabletop (horizontal fold) keeps the rail, the screens and the editor above the fold, and when
 * the fold goes away everything is as before; a book (vertical fold) keeps a one-pane screen and the editor on one
 * side of the hinge.
 */
class FoldNavGraphTest {
    private val publisher = WindowLayoutInfoPublisherRule()
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(publisher).around(compose)

    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)

    private fun start(rtl: Boolean = false) {
        compose.setContent {
            val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                    NavGraph(
                        navController = rememberNavController(),
                        clock = clock,
                        home = { _, _, _ -> Text("home tab", Modifier.testTag("homeStub")) },
                        mood = { Text("mood tab") },
                        settings = {
                            ReadingColumn {
                                Box(
                                    Modifier.fillMaxSize().testTag("settingsStub"),
                                ) { Text("settings tab") }
                            }
                        },
                        editor = { session ->
                            Column(Modifier.testTag("editorStub")) {
                                val target = session.target
                                if (target is EditorTarget.New) Text("editor ${target.date}")
                                Button(onClick = session.onClose) { Text("close editor") }
                            }
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun window(): Rect =
        WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(compose.activity).bounds

    private fun fold(
        orientation: FoldingFeature.Orientation,
        size: Int = 40,
    ): FoldingFeature {
        val bounds = window()
        val center =
            if (orientation ==
                FoldingFeature.Orientation.HORIZONTAL
            ) {
                bounds.height() / 2
            } else {
                // Off centre, so the two sides differ and the larger one is not the same in both directions.
                bounds.width() * 2 / 5
            }
        return fakeFoldingFeature(compose.activity, center, size, FoldingFeature.State.HALF_OPENED, orientation)
    }

    private fun publish(feature: FoldingFeature?) {
        publisher.overrideWindowLayoutInfo(TestWindowLayoutInfo(listOfNotNull(feature)))
        compose.waitForIdle()
    }

    private fun boundsOf(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow

    @Test
    fun aTabletopKeepsTheRailAndTheScreenAboveTheFold() {
        start()
        compose.onNodeWithTag("bottomBar").assertIsDisplayed()
        val feature = fold(FoldingFeature.Orientation.HORIZONTAL)
        publish(feature)
        val top = feature.bounds.top
        compose.onNodeWithTag("navigationRail").assertIsDisplayed()
        compose.onNodeWithTag("bottomBar").assertDoesNotExist()
        val rail = boundsOf("navigationRail")
        val home = boundsOf("homeStub")
        assertTrue("the rail is above the fold ($top): $rail", rail.bottom <= top + 1f)
        assertTrue("the screen is above the fold ($top): $home", home.bottom <= top + 1f)
    }

    @Test
    fun theLayoutGoesBackWhenTheFoldGoesAway() {
        start()
        publish(fold(FoldingFeature.Orientation.HORIZONTAL))
        compose.onNodeWithTag("navigationRail").assertIsDisplayed()
        publish(null)
        compose.onNodeWithTag("bottomBar").assertIsDisplayed()
        compose.onNodeWithTag("navigationRail").assertDoesNotExist()
    }

    @Test
    fun aFlatCreaseThatNeitherSeparatesNorHidesChangesNothing() {
        start()
        val bounds = window()
        // A zero-size flat fold is not separating on a flat display: it is not one the layout cares about.
        publish(
            fakeFoldingFeature(
                compose.activity,
                bounds.height() / 2,
                0,
                FoldingFeature.State.FLAT,
                FoldingFeature.Orientation.HORIZONTAL,
            ),
        )
        compose.onNodeWithTag("bottomBar").assertIsDisplayed()
        compose.onNodeWithTag("navigationRail").assertDoesNotExist()
    }

    @Test
    fun theEditorSheetStaysAboveATabletopFold() {
        start()
        val feature = fold(FoldingFeature.Orientation.HORIZONTAL)
        publish(feature)
        compose.onNodeWithContentDescription("New entry").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("editorStub").assertIsDisplayed()
        val editor = boundsOf("editorStub")
        assertTrue(
            "the editor is above the fold (${feature.bounds.top}): $editor",
            editor.bottom <= feature.bounds.top + 1f,
        )
    }

    @Test
    fun aBookKeepsAOnePaneScreenAndTheEditorOnOneSideOfTheHinge() = assertBookKeepsOneSide(rtl = false)

    @Test
    fun rtlABookKeepsAOnePaneScreenAndTheEditorOnOneSideOfTheHinge() = assertBookKeepsOneSide(rtl = true)

    private fun assertBookKeepsOneSide(rtl: Boolean) {
        start(rtl)
        val feature = fold(FoldingFeature.Orientation.VERTICAL)
        publish(feature)
        val hinge = feature.bounds
        compose.onNodeWithText("Settings").performClick()
        compose.waitForIdle()
        val settings = boundsOf("settingsStub")
        assertTrue(
            "settings is not across the hinge $hinge: $settings",
            settings.right <= hinge.left + 1f || settings.left >= hinge.right - 1f,
        )
        compose.onNodeWithContentDescription("New entry").performClick()
        compose.waitForIdle()
        val editor = boundsOf("editorStub")
        assertTrue(
            "the editor is not across the hinge $hinge: $editor",
            editor.right <= hinge.left + 1f || editor.left >= hinge.right - 1f,
        )
    }
}
