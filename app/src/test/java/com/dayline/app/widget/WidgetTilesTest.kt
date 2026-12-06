package com.dayline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.AndroidResourceImageProvider
import androidx.glance.EmittableImage
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.assertHasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.assertHasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.GlanceNodeMatcher
import androidx.glance.testing.unit.MappedNode
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasTestTag
import androidx.glance.testing.unit.hasText
import androidx.glance.text.EmittableText
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.R
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.ColorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/**
 * The small widgets: Write, Mood (1x1), Mood + write and the Mood check-in (4x1). The ones that resize have a layout
 * for each designed size; the mood actions open the drawer without the app lock's gate, the write actions with it.
 */
@RunWith(RobolectricTestRunner::class)
class WidgetTilesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val today = LocalDate.of(2026, 12, 6)

    private fun widget(
        size: DpSize,
        content: @Composable () -> Unit,
        block: GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest {
        setContext(context)
        setAppWidgetSize(size)
        provideComposable { WidgetTheme(ColorTheme.DAYLINE) { content() } }
        block()
    }

    private fun describedAs(text: String) = hasContentDescription(text)

    private fun moodName(level: Int) = context.getString(checkNotNull(MoodLevels.of(level)).nameRes)

    // A text of its own; hasText matches a substring.
    private fun hasExactText(text: String) =
        GlanceNodeMatcher<MappedNode>("has the text \"$text\"") { (it.value.emittable as? EmittableText)?.text == text }

    private fun drawsFace(level: Int) =
        GlanceNodeMatcher<MappedNode>("draws the face of level $level") {
            val image = it.value.emittable as? EmittableImage
            (image?.provider as? AndroidResourceImageProvider)?.resId == FACES[level - 1]
        }

    @Test
    fun writeIsJustTheIconAtOneByOneAndOpensTheQuickEntryDrawer() =
        widget(ICON, { WriteWidgetContent() }) {
            onNode(hasText(context.getString(R.string.widget_write_button))).assertDoesNotExist()
            onNode(describedAs(context.getString(R.string.new_entry)))
                .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
        }

    @Test
    fun writeGrowsALabelNextToTheIconAtTwoByOneAndTwoByTwo() {
        listOf(WIDE, BIG).forEach { size ->
            widget(size, { WriteWidgetContent() }) {
                onNode(hasExactText(context.getString(R.string.widget_write_button))).assertExists()
                onNode(describedAs(context.getString(R.string.new_entry)))
                    .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
            }
        }
    }

    @Test
    fun theMoodTileIsTheGoodFaceAndOpensTheMoodDrawerWithoutTheGate() =
        widget(ICON, { MoodTileWidgetContent() }) {
            onNode(drawsFace(GOOD)).assertExists()
            onNode(hasText(context.getString(R.string.widget_check_in_label))).assertDoesNotExist()
            onNode(describedAs(context.getString(R.string.shortcut_mood_long)))
                .assertHasStartActivityClickAction(WidgetActions.moodIntent(context))
        }

    @Test
    fun theMoodTileGrowsALabelNextToTheFaceAtTwoByOneAndTwoByTwo() {
        listOf(WIDE, BIG).forEach { size ->
            widget(size, { MoodTileWidgetContent() }) {
                onNode(drawsFace(GOOD)).assertExists()
                onNode(hasExactText(context.getString(R.string.widget_check_in_label))).assertExists()
                onNode(describedAs(context.getString(R.string.shortcut_mood_long)))
                    .assertHasStartActivityClickAction(WidgetActions.moodIntent(context))
            }
        }
    }

    @Test
    fun moodAndWriteStacksTheTwoHalvesAtOneByTwo() =
        widget(TALL, { MoodWriteWidgetContent() }) {
            onNode(hasTestTag(MOOD_WRITE_COLUMN_TAG)).assertExists()
            onNode(hasTestTag(MOOD_WRITE_ROW_TAG)).assertDoesNotExist()
            assertBothHalves()
        }

    @Test
    fun moodAndWritePutsTheTwoHalvesSideBySideAtTwoByOne() =
        widget(WIDE, { MoodWriteWidgetContent() }) {
            onNode(hasTestTag(MOOD_WRITE_ROW_TAG)).assertExists()
            onNode(hasTestTag(MOOD_WRITE_COLUMN_TAG)).assertDoesNotExist()
            assertBothHalves()
        }

    private fun GlanceAppWidgetUnitTest.assertBothHalves() {
        // Always the Good face, not today's mood; it opens the mood drawer outside the gate.
        onNode(drawsFace(GOOD)).assertExists()
        onNode(describedAs(context.getString(R.string.shortcut_mood_long)))
            .assertHasStartActivityClickAction(WidgetActions.moodIntent(context))
        onNode(describedAs(context.getString(R.string.new_entry)))
            .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
    }

    @Test
    fun theMoodCheckinWidgetShowsTodaysMoodWithTheLockOnOrOffAndFivefaces() =
        widget(FOUR_BY_ONE, { MoodWidgetContent(WidgetSnapshot(today, todayMood = GOOD)) }) {
            onNode(describedAs(context.getString(R.string.widget_today_mood, moodName(GOOD)))).assertExists()
            for (level in 1..MoodLevels.all.size) {
                onNode(describedAs(context.getString(R.string.home_check_in_as, moodName(level))))
                    .assertExists()
                    .assertHasRunCallbackClickAction<CheckInCallback>(
                        actionParametersOf(CheckInCallback.LEVEL to level),
                    )
            }
        }

    @Test
    fun theMoodCheckinWidgetShowsADashedCircleWhenThereIsNoMoodYet() =
        widget(FOUR_BY_ONE, { MoodWidgetContent(WidgetSnapshot(today, todayMood = null)) }) {
            onNode(describedAs(context.getString(R.string.widget_no_mood))).assertExists()
        }

    private companion object {
        const val GOOD = 4
        val FACES =
            listOf(
                R.drawable.ic_widget_face_1,
                R.drawable.ic_widget_face_2,
                R.drawable.ic_widget_face_3,
                R.drawable.ic_widget_face_4,
                R.drawable.ic_widget_face_5,
            )

        // The designed sizes, in dp: one cell is about 40 wide and tall at the least, two about 110.
        val ICON = DpSize(40.dp, 40.dp)
        val WIDE = DpSize(110.dp, 40.dp)
        val BIG = DpSize(110.dp, 110.dp)
        val TALL = DpSize(40.dp, 110.dp)
        val FOUR_BY_ONE = DpSize(250.dp, 40.dp)
    }
}
