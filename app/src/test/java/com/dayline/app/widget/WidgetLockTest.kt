package com.dayline.app.widget

import android.content.Context
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.assertHasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.assertHasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescription
import androidx.glance.testing.unit.hasTestTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.R
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.settings.ColorTheme
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

/**
 * While the app lock is on, a widget shows nothing of the journal (no mood) and keeps only its actions. The widgets
 * refresh when the lock turns on or off (see [WidgetUpdaterTest]).
 */
@RunWith(RobolectricTestRunner::class)
class WidgetLockTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository

    private val today = LocalDate.of(2026, 12, 6)
    private val locked = WidgetSnapshot(today, locked = true, todayMood = null)
    private val goodDay = WidgetSnapshot(today, locked = false, todayMood = GOOD)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun theSnapshotHidesTheMoodWhileLocked() =
        runTest {
            repo.addCheckin(today, LocalTime.of(9, 0), GOOD)
            repo.setDayMood(today, GREAT)
            val snapshot = WidgetData(repo) { true }.load(today)
            assertTrue(snapshot.locked)
            assertNull(snapshot.todayMood)
        }

    @Test
    fun theSnapshotShowsTheMoodAgainOnceUnlocked() =
        runTest {
            repo.addCheckin(today, LocalTime.of(9, 0), GOOD)
            var lock = true
            val data = WidgetData(repo) { lock }
            assertNull(data.load(today).todayMood)
            lock = false
            assertEquals(GOOD, data.load(today).todayMood)
        }

    private fun moodName(level: Int) = context.getString(checkNotNull(MoodLevels.of(level)).nameRes)

    private fun describedAs(text: String) = hasContentDescription(text)

    private fun widget(block: GlanceAppWidgetUnitTest.() -> Unit) =
        runGlanceAppWidgetUnitTest {
            setContext(context)
            block()
        }

    @Test
    fun theMoodWidgetShowsALockInPlaceOfTodaysMoodAndKeepsTheFaces() =
        widget {
            provideComposable { WidgetTheme(ColorTheme.DAYLINE) { MoodWidgetContent(locked) } }
            onNode(describedAs(context.getString(R.string.widget_locked))).assertExists()
            onNode(hasTestTag(TODAY_MOOD_TAG)).assertDoesNotExist()
            for (level in 1..MoodLevels.all.size) {
                onNode(describedAs(context.getString(R.string.home_check_in_as, moodName(level))))
                    .assertExists()
                    .assertHasRunCallbackClickAction<CheckInCallback>(
                        actionParametersOf(CheckInCallback.LEVEL to level),
                    )
            }
        }

    @Test
    fun theMoodWidgetShowsTodaysMoodWhenUnlocked() =
        widget {
            provideComposable { WidgetTheme(ColorTheme.DAYLINE) { MoodWidgetContent(goodDay) } }
            onNode(describedAs(context.getString(R.string.widget_today_mood, moodName(GOOD)))).assertExists()
            onNode(describedAs(context.getString(R.string.widget_locked))).assertDoesNotExist()
        }

    @Test
    fun theMoodAndWriteWidgetHidesTheMoodButKeepsBothActions() =
        widget {
            provideComposable { WidgetTheme(ColorTheme.DAYLINE) { MoodWriteWidgetContent(locked) } }
            onNode(describedAs(context.getString(R.string.widget_today_mood, moodName(GOOD)))).assertDoesNotExist()
            onNode(describedAs(context.getString(R.string.shortcut_mood_long)))
                .assertExists()
                .assertHasStartActivityClickAction(DeepLinks.quickMoodIntent(context))
            onNode(describedAs(context.getString(R.string.new_entry)))
                .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
            onNode(hasTestTag(TODAY_MOOD_TAG)).assertDoesNotExist()
        }

    @Test
    fun theWriteWidgetStillWrites() =
        widget {
            provideComposable { WidgetTheme(ColorTheme.DAYLINE) { WriteWidgetContent() } }
            onNode(describedAs(context.getString(R.string.new_entry)))
                .assertHasStartActivityClickAction(DeepLinks.quickEntryIntent(context))
        }

    private companion object {
        const val GOOD = 4
        const val GREAT = 5
    }
}
