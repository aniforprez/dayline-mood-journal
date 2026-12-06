package com.dayline.app.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.ui.settings.AppSettings
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.settings.TimelineOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalTime

/** The widgets refresh after a write to the journal and on a new colour theme, light/dark or timeline order. */
@RunWith(RobolectricTestRunner::class)
class WidgetUpdaterTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: JournalRepository
    private lateinit var scope: CoroutineScope
    private val refreshes = Channel<Unit>(Channel.UNLIMITED)
    private val settings = MutableStateFlow(AppSettings())
    private lateinit var updater: WidgetUpdater

    private val day = LocalDate.of(2026, 12, 6)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = JournalRepository(db)
        scope = CoroutineScope(Dispatchers.Default)
        updater = WidgetUpdater { refreshes.send(Unit) }
        updater.start(scope, db, settings)
        // The first value the updater sees is what is stored at the start; change nothing before it has seen it.
        runBlocking { withTimeout(TIMEOUT_MILLIS) { settings.subscriptionCount.first { it > 0 } } }
        Thread.sleep(SETTLE_MILLIS)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private fun awaitRefresh() = runBlocking { withTimeout(TIMEOUT_MILLIS) { refreshes.receive() } }

    private fun noRefresh() = runBlocking { withTimeoutOrNull(QUIET_MILLIS) { refreshes.receive() } }

    @Test
    fun refreshAllUpdatesEveryWidget() {
        runBlocking { updater.refreshAll() }
        awaitRefresh()
    }

    @Test
    fun anEntryWrittenRefreshesTheWidgets() {
        runBlocking { repo.addEntry(day, LocalTime.of(9, 0), "hello") }
        awaitRefresh()
    }

    @Test
    fun aCheckinWrittenRefreshesTheWidgets() {
        runBlocking { repo.addCheckin(day, LocalTime.of(9, 0), 3) }
        awaitRefresh()
    }

    @Test
    fun aDayMoodWrittenRefreshesTheWidgets() {
        runBlocking { repo.setDayMood(day, 2) }
        awaitRefresh()
    }

    @Test
    fun turningTheLockOnOrOffRefreshesNothingAsTheWidgetsShowTheSameEitherWay() {
        settings.value = settings.value.copy(lockEnabled = true)
        assertNull(noRefresh())
        settings.value = settings.value.copy(lockEnabled = false)
        assertNull(noRefresh())
    }

    @Test
    fun aNewColourThemeRefreshesTheWidgets() {
        settings.value = settings.value.copy(colorTheme = ColorTheme.WALLPAPER)
        awaitRefresh()
    }

    @Test
    fun aNewLightOrDarkSettingRefreshesTheWidgets() {
        settings.value = settings.value.copy(themeMode = ThemeMode.DARK)
        awaitRefresh()
        settings.value = settings.value.copy(themeMode = ThemeMode.LIGHT)
        awaitRefresh()
    }

    @Test
    fun aNewTimelineOrderRefreshesTheWidgets() {
        settings.value = settings.value.copy(timelineOrder = TimelineOrder.NEWEST_FIRST)
        awaitRefresh()
    }

    @Test
    fun otherSettingsAndTheStartDoNotRefreshAnything() {
        settings.value = settings.value.copy(cloudBackupEnabled = true, onboardingDone = true)
        assertNull(noRefresh())
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val QUIET_MILLIS = 700L
        const val SETTLE_MILLIS = 200L
    }
}
