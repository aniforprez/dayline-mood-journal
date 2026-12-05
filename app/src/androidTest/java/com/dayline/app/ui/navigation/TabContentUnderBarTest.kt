package com.dayline.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.navigation.compose.rememberNavController
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs

/**
 * On the tab screens the content draws under the bottom bar, so the notch around the + button shows the content
 * behind it and not the plain page; the scrolling container still ends clear of the bar and the button.
 */
class TabContentUnderBarTest {
    @get:Rule
    val rule = createComposeRule()

    private val marker = Color(0xFFFF00FF)
    private val itemCount = 30

    @Before
    fun setUp() {
        val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
        rule.setContent {
            val navController = rememberNavController()
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                NavGraph(
                    navController = navController,
                    clock = clock,
                    home = { _, _, _ ->
                        Column(Modifier.fillMaxSize()) {
                            Text("padding ${LocalBottomBarPadding.current.value}", Modifier.testTag("padding"))
                            // Home no longer opens a day; Calendar, Mood and Search do.
                            val date = clock.instant().atZone(ZoneOffset.UTC).toLocalDate()
                            Button(onClick = { navController.navigate(Routes.day(date)) }) {
                                Text("open day")
                            }
                            LazyColumn(
                                Modifier.fillMaxSize().testTag("tabList"),
                                contentPadding = PaddingValues(bottom = tabBottomPadding(0.dp)),
                            ) {
                                items(itemCount) { index ->
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(100.dp)
                                            .background(marker)
                                            .testTag("item_$index"),
                                    )
                                }
                            }
                        }
                    },
                    day = { _, _, _, _ ->
                        Text("padding ${LocalBottomBarPadding.current.value}", Modifier.testTag("padding"))
                    },
                )
            }
        }
    }

    private fun barTop() = rule.onNodeWithContentDescription("Calendar").getUnclippedBoundsInRoot().top

    private fun close(
        a: Color,
        b: Color,
    ) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.06f

    @Test
    fun aListItemScrolledIntoTheNotchIsDrawnThereBesideTheButton() {
        // The list's items are taller than the screen, so one is behind the notch without scrolling.
        val image = rule.onRoot().captureToImage().toPixelMap()
        val density = rule.density.density
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        // Inside the cutout (40dp radius, its centre 3.5dp below the bar's top) and outside the 56dp button.
        val x = (root.width.value / 2 - 34f) * density
        val y = (barTop().value + 3.5f) * density
        val pixel = image[x.toInt(), y.toInt()]
        assertTrue("expected the item colour in the notch but was $pixel", close(pixel, marker))
        // The bar itself stays opaque: well inside it, away from the cutout, the surface shows.
        val inBar = image[(20 * density).toInt(), ((barTop().value + 40f) * density).toInt()]
        assertTrue("expected the bar's surface but was $inBar", !close(inBar, marker))
    }

    @Test
    fun theLastItemScrollsFullyAboveTheButton() {
        rule.onNodeWithTag("tabList").performScrollToIndex(itemCount - 1)
        rule.waitForIdle()
        val last = rule.onNodeWithTag("item_${itemCount - 1}").getUnclippedBoundsInRoot()
        val clear = barTop() - BottomBarMetrics.BUTTON_PROTRUSION + 0.5.dp
        assertTrue("last item ends at ${last.bottom}, the button's top is at $clear", last.bottom <= clear)
    }

    @Test
    fun theBarPaddingIsHandedToTabsAndNotToOtherRoutes() {
        fun padding(): String {
            val config = rule.onNodeWithTag("padding").fetchSemanticsNode().config
            return config[SemanticsProperties.Text].joinToString()
        }

        val value = padding().removePrefix("padding ").toFloat()
        assertTrue("padding $value is at least the bar's height", value >= BottomBarMetrics.BAR_HEIGHT.value)
        rule.onNodeWithText("open day").performClick()
        rule.waitForIdle()
        assertEquals("padding 0.0", padding())
    }
}
