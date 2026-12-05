package com.dayline.app.reminder

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainActivity
import com.dayline.app.R
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.shortcut.DeepLinkRequest
import com.dayline.app.shortcut.DeepLinks
import com.dayline.app.ui.quickmood.QuickMoodActivity
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class QuickReplyReceiverTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(Instant.parse("2026-11-23T20:00:00Z"), ZoneOffset.UTC)
    private val today = LocalDate.of(2026, 11, 23)
    private lateinit var scope: CoroutineScope
    private lateinit var db: AppDatabase
    private lateinit var repository: JournalRepository
    private lateinit var store: SettingsStore
    private val manager get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val notifications get() = shadowOf(manager)

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = JournalRepository(db)
        store = SettingsStore(createSettingsDataStore(File(folder.root, "s.preferences_pb"), scope))
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
    }

    private fun postReminder() =
        runBlocking {
            store.setReminderMinuteOfDay(20 * 60)
            ReminderFirer(context, store, ReminderScheduler(context, store, clock), clock).fire()
        }

    private fun shown(): Notification = notifications.allNotifications.single()

    private fun replyIntent(text: CharSequence?): Intent {
        val intent = Intent(context, QuickReplyReceiver::class.java)
        val input = RemoteInput.Builder(ReminderActions.KEY_REPLY).build()
        RemoteInput.addResultsToIntent(
            arrayOf(input),
            intent,
            Bundle().apply { if (text != null) putCharSequence(ReminderActions.KEY_REPLY, text) },
        )
        return intent
    }

    private fun reply(
        text: CharSequence?,
        at: Clock = clock,
    ) = runBlocking { QuickReplySaver(context, repository, at).handle(replyIntent(text)) }

    private fun entries(date: LocalDate = today) = runBlocking { repository.entriesFor(date).first() }

    private fun titleOf(notification: Notification) = notification.extras.getCharSequence(Notification.EXTRA_TITLE)

    private fun action(title: String) = shown().actions.single { it.title == title }

    @Test
    fun reminderOffersWriteAndMoodActions() {
        postReminder()
        assertEquals(
            listOf("Write", "How are you feeling?"),
            shown().actions.map { it.title.toString() },
        )
        val remoteInputs = action("Write").remoteInputs
        assertEquals(listOf(ReminderActions.KEY_REPLY), remoteInputs.map { it.resultKey })
        assertTrue(action("How are you feeling?").remoteInputs.isNullOrEmpty())
    }

    @Test
    fun bothActionsNeedAnUnlockedPhone() {
        postReminder()
        assertTrue(shown().actions.all { it.isAuthenticationRequired })
    }

    @Test
    fun writeActionIsAMutableBroadcastToTheReceiver() {
        postReminder()
        val pending = shadowOf(action("Write").actionIntent)
        assertTrue(pending.isBroadcastIntent)
        assertEquals(QuickReplyReceiver::class.java.name, pending.savedIntent.component?.className)
        assertNotEquals(0, pending.flags and PendingIntent.FLAG_MUTABLE)
    }

    @Test
    fun moodActionIsAnImmutableOpenOfTheQuickMoodSheet() {
        postReminder()
        val pending = shadowOf(action("How are you feeling?").actionIntent)
        assertTrue(pending.isActivity)
        assertEquals(QuickMoodActivity::class.java.name, pending.savedIntent.component?.className)
        assertNotEquals(0, pending.flags and PendingIntent.FLAG_IMMUTABLE)
    }

    @Test
    fun tappingTheBodyStillOpensTheEditorForToday() {
        postReminder()
        val pending = shadowOf(shown().contentIntent)
        assertEquals(MainActivity::class.java.name, pending.savedIntent.component?.className)
        assertEquals(DeepLinkRequest.NewEntry(), DeepLinks.parse(pending.savedIntent))
    }

    @Test
    fun aReplySavesOneEntryForTodayWithNoCheckin() {
        postReminder()
        reply("Walked by the river")
        val entry = entries().single()
        assertEquals("Walked by the river", entry.text)
        assertEquals(today, entry.date)
        assertEquals(LocalTime.of(20, 0), entry.time)
        assertEquals(0, runBlocking { repository.checkinsFor(today).first() }.size)
        assertNull(runBlocking { repository.checkinForEntry(entry.id) })
    }

    @Test
    fun dateAndTimeComeFromOneClockReading() {
        // Every read of this clock is a second later; a second read would land on the next day.
        val readings = mutableListOf<Instant>()
        val ticking =
            object : Clock() {
                override fun getZone(): ZoneId = ZoneOffset.UTC

                override fun withZone(zone: ZoneId): Clock = this

                override fun instant(): Instant =
                    Instant.parse("2026-11-23T23:59:59Z").plusSeconds(readings.size.toLong()).also { readings += it }
            }
        reply("late", ticking)
        assertEquals(1, readings.size)
        val entry = entries().single()
        assertEquals(LocalTime.of(23, 59, 59), entry.time)
        assertEquals(today, entry.date)
    }

    @Test
    fun afterAReplyTheNotificationSaysSavedAndTimesOut() {
        postReminder()
        reply("Walked by the river")
        val saved = shown()
        assertEquals(context.getString(R.string.reminder_saved), titleOf(saved).toString())
        assertTrue(saved.timeoutAfter > 0)
        assertTrue(saved.actions.isNullOrEmpty())
    }

    @Test
    fun theReplyTextNeverAppearsInTheNotification() {
        postReminder()
        reply("secret words")
        val everything = shown().extras.keySet().mapNotNull { shown().extras.get(it)?.toString() }
        assertFalse(everything.any { it.contains("secret words") })
    }

    @Test
    fun blankRepliesSaveNothingAndLeaveTheNotification() {
        postReminder()
        val before = shown()
        listOf("", "   \n\t ", null).forEach { reply(it) }
        assertEquals(0, entries().size)
        val after = shown()
        assertEquals(titleOf(before).toString(), titleOf(after).toString())
        assertEquals(before.actions.size, after.actions.size)
        assertEquals(1, notifications.allNotifications.size)
    }

    @Test
    fun aMissingReplyBundleSavesNothing() {
        postReminder()
        val bare = Intent(context, QuickReplyReceiver::class.java)
        runBlocking { QuickReplySaver(context, repository, clock).handle(bare) }
        assertEquals(0, entries().size)
        assertNotNull(shown())
    }

    @Test
    fun twoRepliesSaveTwoEntriesAndOneBroadcastSavesOne() {
        postReminder()
        reply("same")
        assertEquals(1, entries().size)
        reply("same")
        assertEquals(listOf("same", "same"), entries().map { it.text })
    }

    @Test
    fun theReplyIsSavedWithoutItsSurroundingBlankSpace() {
        reply("  hello  \n")
        assertEquals("hello", entries().single().text)
    }
}
