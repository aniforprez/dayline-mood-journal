package com.dayline.app.widget

import android.content.Context
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.assertHasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasTestTag
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.home.TimeOfDayFormatter
import com.dayline.app.ui.settings.ColorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** Today's entries: the header, the day's timeline, the empty day and the lock. */
@RunWith(RobolectricTestRunner::class)
class WidgetTodayTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 12, 6) // A Sunday.
    private val time = TimeOfDayFormatter(Locale.US, is24Hour = false)

    private val items =
        listOf(
            WidgetItem(11L, LocalTime.of(8, 5), moodLevel = 3, text = "Slow start, coffee on the balcony"),
            WidgetItem(
                12L,
                LocalTime.of(12, 40),
                moodLevel = null,
                text = "Lunch with Meera, a long talk about the move",
            ),
            WidgetItem(null, LocalTime.of(16, 15), moodLevel = 4, text = ""),
        )
    private val busy = WidgetSnapshot(today, locked = false, todayMood = 4, items = items)
    private val empty = WidgetSnapshot(today, locked = false, todayMood = null)
    private val locked = WidgetSnapshot(today, locked = true, todayMood = null)

    private fun widget(
        snapshot: WidgetSnapshot,
        block: GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest {
        setContext(context)
        provideComposable { WidgetTheme(ColorTheme.DAYLINE) { TodayWidgetContent(snapshot) } }
        block()
    }

    private fun describedAs(text: String) = hasContentDescription(text)

    @Test
    fun theHeaderHasTheBigDayNumberTheWeekdayAndTheMonth() =
        widget(busy) {
            onNode(hasText("6")).assertExists()
            onNode(hasText("Sunday · December")).assertExists()
        }

    @Test
    fun theHeaderOpensHomeAndThePlusOpensTheQuickEntryDrawer() =
        widget(busy) {
            onNode(hasTestTag(TODAY_HEADER_TAG)).assertHasStartActivityClickAction(DeepLinks.homeIntent(context))
            onNode(describedAs(context.getString(R.string.new_entry)))
                .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
        }

    @Test
    fun everyItemIsARowWithItsTimeAndFirstLine() =
        widget(busy) {
            onAllNodes(hasTestTag(TODAY_ENTRY_TAG)).assertCountEquals(items.size)
            items.forEach { onNode(hasText(time.format(it.time))).assertExists() }
            onNode(hasText("Slow start, coffee on the balcony")).assertExists()
            onNode(hasText("Lunch with Meera, a long talk about the move")).assertExists()
        }

    @Test
    fun aCheckinWithoutTextSaysCheckedIn() =
        widget(busy) {
            onNode(hasText(context.getString(R.string.widget_checked_in))).assertExists()
        }

    @Test
    fun anEntryOpensInTheEditorAndACheckinOpensHome() =
        widget(busy) {
            onNode(describedAs("${time.format(LocalTime.of(8, 5))}, Slow start, coffee on the balcony"))
                .assertHasStartActivityClickAction(DeepLinks.entryIntent(context, 11L))
            onNode(describedAs("${time.format(LocalTime.of(12, 40))}, Lunch with Meera, a long talk about the move"))
                .assertHasStartActivityClickAction(DeepLinks.entryIntent(context, 12L))
            onNode(describedAs("Good check-in at ${time.format(LocalTime.of(16, 15))}"))
                .assertHasStartActivityClickAction(DeepLinks.homeIntent(context))
        }

    @Test
    fun theFacesOfCheckinsAndLinkedMoodsAreShown() =
        widget(busy) {
            onAllNodes(hasTestTag(TODAY_FACE_TAG)).assertCountEquals(2)
        }

    @Test
    fun anEmptyDaySaysSoAndOffersWrite() =
        widget(empty) {
            onNode(hasText(context.getString(R.string.widget_nothing_today))).assertExists()
            onAllNodes(hasTestTag(TODAY_ENTRY_TAG)).assertCountEquals(0)
            onNode(hasTestTag(TODAY_WRITE_TAG)).assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
            onNode(hasText(context.getString(R.string.widget_write_button))).assertExists()
        }

    @Test
    fun whileLockedItInvitesOpeningDaylineAndHidesEverythingElse() =
        widget(locked) {
            onNode(hasText(context.getString(R.string.widget_open_to_see_today))).assertExists()
            onNode(describedAs(context.getString(R.string.widget_locked))).assertExists()
            onAllNodes(hasTestTag(TODAY_ENTRY_TAG)).assertCountEquals(0)
            onNode(hasText(context.getString(R.string.widget_nothing_today))).assertDoesNotExist()
            // The date is not the journal; the header and the plus keep working through the gate.
            onNode(hasText("6")).assertExists()
            onNode(hasTestTag(TODAY_HEADER_TAG)).assertHasStartActivityClickAction(DeepLinks.homeIntent(context))
            onNode(describedAs(context.getString(R.string.new_entry)))
                .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
        }

    @Test
    fun theLockedStateKeepsEntriesOutEvenIfAnItemSlippedIn() =
        widget(locked.copy(items = items)) {
            onAllNodes(hasTestTag(TODAY_ENTRY_TAG)).assertCountEquals(0)
            onNode(hasText("Slow start, coffee on the balcony")).assertDoesNotExist()
        }
}
