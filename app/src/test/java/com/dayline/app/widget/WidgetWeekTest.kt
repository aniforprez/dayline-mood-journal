package com.dayline.app.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.assertHasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.GlanceNodeMatcher
import androidx.glance.testing.unit.MappedNode
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasTestTag
import androidx.glance.text.EmittableText
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.ColorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The Week strip: seven days ending today, a face and a pip each; a tap opens the day. */
@RunWith(RobolectricTestRunner::class)
class WidgetWeekTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 12, 6) // A Sunday.

    private fun days(block: (LocalDate) -> WidgetDay) = (6L downTo 0L).map { block(today.minusDays(it)) }

    private val quiet = WidgetSnapshot(today, todayMood = null, week = days { WidgetDay(it, null, 0) })

    private val busy =
        WidgetSnapshot(
            today,
            todayMood = 4,
            week =
                listOf(
                    WidgetDay(today.minusDays(6), moodLevel = 4, entryCount = 2),
                    WidgetDay(today.minusDays(5), moodLevel = 3, entryCount = 1),
                    WidgetDay(today.minusDays(4), moodLevel = null, entryCount = 0),
                    WidgetDay(today.minusDays(3), moodLevel = 2, entryCount = 3),
                    WidgetDay(today.minusDays(2), moodLevel = 4, entryCount = 0),
                    WidgetDay(today.minusDays(1), moodLevel = 5, entryCount = 1),
                    WidgetDay(today, moodLevel = 4, entryCount = 4),
                ),
        )

    private fun widget(
        snapshot: WidgetSnapshot,
        size: DpSize = ONE_ROW,
        block: GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(size)
        provideComposable { WidgetTheme(ColorTheme.DAYLINE) { WeekWidgetContent(snapshot) } }
        block()
    }

    private fun describedAs(text: String) = hasContentDescription(text)

    // hasText matches a substring, and "3" is in "30".
    private fun hasExactText(text: String) =
        GlanceNodeMatcher<MappedNode>("has the text \"$text\"") { (it.value.emittable as? EmittableText)?.text == text }

    // The six days before today, and today's own cell, which has its own tag.
    private fun GlanceAppWidgetUnitTest.assertSevenDays() {
        onAllNodes(hasTestTag(WEEK_DAY_TAG)).assertCountEquals(6)
        onAllNodes(hasTestTag(WEEK_TODAY_TAG)).assertCountEquals(1)
    }

    @Test
    fun itShowsSevenDaysWithTheirWeekdayLetterAndDayNumber() =
        widget(busy) {
            assertSevenDays()
            // 30 Nov 2026 is a Monday: M T W T F S S, then 30 1 2 3 4 5 6.
            mapOf("M" to 1, "T" to 2, "W" to 1, "F" to 1, "S" to 2).forEach { (letter, count) ->
                onAllNodes(hasExactText(letter)).assertCountEquals(count)
            }
            listOf("30", "1", "2", "3", "4", "5", "6").forEach { onNode(hasExactText(it)).assertExists() }
        }

    @Test
    fun eachDayHasAFaceOrADashedCircleAndAPipOnlyWhenItHasEntries() =
        widget(busy) {
            // Six of the seven days have a mood; four have entries.
            onAllNodes(hasTestTag(WEEK_FACE_TAG)).assertCountEquals(6)
            onAllNodes(hasTestTag(WEEK_EMPTY_TAG)).assertCountEquals(1)
            onAllNodes(hasTestTag(WEEK_PIP_TAG)).assertCountEquals(5)
        }

    @Test
    fun aDayNamesItselfAndItsMoodForTalkBack() =
        widget(busy) {
            onNode(describedAs("Sunday, December 6, 2026, Good")).assertExists()
            onNode(describedAs("Thursday, December 3, 2026, Low")).assertExists()
            onNode(describedAs("Tuesday, December 1, 2026, Okay")).assertExists()
            onNode(describedAs("Saturday, December 5, 2026, Great")).assertExists()
        }

    @Test
    fun aDayWithoutAMoodSaysSo() =
        widget(busy) {
            onNode(describedAs("Wednesday, December 2, 2026, no mood")).assertExists()
        }

    @Test
    fun tappingADayOpensThatDay() =
        widget(busy) {
            busy.week.forEach { day ->
                onNode(describedAs(fullDate(day.date) + ", " + (day.moodLevel?.let(::moodName) ?: "no mood")))
                    .assertHasStartActivityClickAction(DeepLinks.dayIntent(context, day.date))
            }
        }

    private fun fullDate(date: LocalDate) =
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.US))

    private fun moodName(level: Int) = context.getString(checkNotNull(MoodLevels.of(level)).nameRes)

    @Test
    fun anEmptyWeekIsSevenDashedCirclesAndNoPips() =
        widget(quiet) {
            assertSevenDays()
            onAllNodes(hasTestTag(WEEK_FACE_TAG)).assertCountEquals(0)
            onAllNodes(hasTestTag(WEEK_EMPTY_TAG)).assertCountEquals(7)
            onAllNodes(hasTestTag(WEEK_PIP_TAG)).assertCountEquals(0)
        }

    @Test
    fun oneRowTallShowsPipsAndNoCounts() =
        widget(busy, ONE_ROW) {
            onAllNodes(hasTestTag(WEEK_PIP_TAG)).assertCountEquals(5)
            onAllNodes(hasTestTag(WEEK_COUNT_TAG)).assertCountEquals(0)
        }

    @Test
    fun twoRowsTallShowEachDaysEntryCountInPlaceOfThePip() =
        widget(busy, TWO_ROWS) {
            assertSevenDays()
            onAllNodes(hasTestTag(WEEK_PIP_TAG)).assertCountEquals(0)
            // Five of the seven days have entries: 2, 1, 3, 1 and 4.
            onAllNodes(hasTestTag(WEEK_COUNT_TAG)).assertCountEquals(5)
            listOf("2", "3", "4").forEach { onNode(hasExactText(it) and hasTestTag(WEEK_COUNT_TAG)).assertExists() }
            onAllNodes(hasExactText("1") and hasTestTag(WEEK_COUNT_TAG)).assertCountEquals(2)
        }

    @Test
    fun threeToFiveCellsWideStillShowSevenDays() {
        listOf(NARROW, ONE_ROW, WIDE).forEach { size ->
            widget(busy, size) { assertSevenDays() }
            widget(busy, size.copy(height = TWO_ROWS.height)) { assertSevenDays() }
        }
    }

    @Test
    fun todaysCellIsTheLastAndOpensToday() =
        widget(busy) {
            onNode(hasTestTag(WEEK_TODAY_TAG)).assertHasStartActivityClickAction(DeepLinks.dayIntent(context, today))
            onNode(hasTestTag(WEEK_TODAY_TAG)).assertExists()
        }

    private companion object {
        // The designed sizes: three, four and five cells wide, one and two rows tall.
        val NARROW = DpSize(180.dp, 40.dp)
        val ONE_ROW = DpSize(250.dp, 40.dp)
        val WIDE = DpSize(320.dp, 40.dp)
        val TWO_ROWS = DpSize(250.dp, 110.dp)
    }
}
