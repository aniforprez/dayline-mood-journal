package com.dayline.app.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.day.DayItem
import com.dayline.app.ui.day.TimelineActions
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import com.dayline.app.ui.theme.DaylineTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** What Home does when a check-in arrives: the new row grows in and the prompt slides, it does not jump. */
class HomeMotionTest {
    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2026, 11, 23)
    private var state by mutableStateOf(ui(emptyList()))

    private fun ui(items: List<DayItem>) =
        HomeUi(
            week = (6 downTo 0L).map { DayOverview(today.minusDays(it), 0, null, isExplicit = false) },
            todayItems = items,
            todayDate = today,
            order = TimelineOrder.OLDEST_FIRST,
            loaded = true,
        )

    private fun checkin(
        id: Long,
        time: LocalTime,
    ): DayItem = DayItem.MoodCheckinItem(id, 4, time, null)

    private fun show() {
        rule.setContent {
            DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
                HomeContent(
                    state = state,
                    confirmations = emptyFlow(),
                    pendingDeletions = emptyList(),
                    onDayClick = {},
                    onCheckIn = {},
                    onUndo = {},
                    actions = TimelineActions(),
                    onUndoDelete = {},
                    onDismissDelete = {},
                    onSearch = {},
                    modifier = Modifier.size(360.dp, 640.dp),
                )
            }
        }
    }

    private fun promptTop(): Float =
        rule
            .onNodeWithTag("nowNode")
            .fetchSemanticsNode()
            .boundsInRoot.top

    private fun slideSamples(): List<Float> {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        val before = promptTop()
        rule.runOnUiThread { state = ui(state.todayItems + checkin(state.todayItems.size + 1L, LocalTime.of(8, 0))) }
        val seen = mutableListOf<Float>()
        repeat(FRAMES) {
            rule.mainClock.advanceTimeByFrame()
            runCatching { promptTop() }.getOrNull()?.let { seen += it }
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val after = promptTop()
        assertTrue("the prompt moved down: $before to $after", after > before)
        return seen.filter { it > before + 1f && it < after - 1f }
    }

    @Test
    fun aNewCheckinSlidesThePromptDownThroughPlacesInBetween() {
        state = ui(listOf(checkin(1, LocalTime.of(7, 0))))
        show()
        val between = slideSamples()
        assertTrue("the prompt jumped instead of sliding", between.isNotEmpty())
    }

    @Test
    fun theFirstCheckinOfADaySlidesThePromptToo() {
        show()
        rule.waitForIdle()
        val between = slideSamples()
        assertTrue("the prompt jumped instead of sliding", between.isNotEmpty())
    }

    private companion object {
        const val FRAMES = 40
    }
}
