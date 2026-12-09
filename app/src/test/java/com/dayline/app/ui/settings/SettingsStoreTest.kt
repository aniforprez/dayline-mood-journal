package com.dayline.app.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var file: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        file = File(folder.root, "settings.preferences_pb")
        dataStore = createSettingsDataStore(file, scope)
        store = SettingsStore(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun freshStoreReturnsDefaults() =
        runTest {
            assertEquals(AppSettings(), store.settings().first())
        }

    @Test
    fun theDaylineColoursAreTheDefaultAndAStoredWallpaperChoiceIsKept() =
        runTest {
            assertEquals(ColorTheme.DAYLINE, AppSettings().colorTheme)
            assertEquals(ColorTheme.DAYLINE, store.settings().first().colorTheme)
            store.setColorTheme(ColorTheme.WALLPAPER)
            assertEquals(ColorTheme.WALLPAPER, store.settings().first().colorTheme)
        }

    @Test
    fun roundTripsEveryField() =
        runTest {
            store.setReminderMinuteOfDay(8 * 60 + 30)
            store.setLockEnabled(true)
            store.setRelockAfter(RelockAfter.APP_RESTART)
            store.setThemeMode(ThemeMode.DARK)
            store.setColorTheme(ColorTheme.WALLPAPER)
            store.setCloudBackupEnabled(true)
            store.setTimelineOrder(TimelineOrder.NEWEST_FIRST)
            store.setWeekStart(WeekStart.MONDAY)
            store.setOnboardingDone()

            assertEquals(
                AppSettings(
                    reminderMinuteOfDay = 510,
                    lockEnabled = true,
                    relockAfter = RelockAfter.APP_RESTART,
                    themeMode = ThemeMode.DARK,
                    colorTheme = ColorTheme.WALLPAPER,
                    timelineOrder = TimelineOrder.NEWEST_FIRST,
                    weekStart = WeekStart.MONDAY,
                    cloudBackupEnabled = true,
                    onboardingDone = true,
                ),
                store.settings().first(),
            )
        }

    @Test
    fun reminderCanBeSetBackToNull() =
        runTest {
            store.setReminderMinuteOfDay(60)
            store.setReminderMinuteOfDay(null)
            assertEquals(null, store.settings().first().reminderMinuteOfDay)
        }

    @Test
    fun everyEnumValueRoundTrips() =
        runTest {
            RelockAfter.entries.forEach {
                store.setRelockAfter(it)
                assertEquals(it, store.settings().first().relockAfter)
            }
            ThemeMode.entries.forEach {
                store.setThemeMode(it)
                assertEquals(it, store.settings().first().themeMode)
            }
            ColorTheme.entries.forEach {
                store.setColorTheme(it)
                assertEquals(it, store.settings().first().colorTheme)
            }
            TimelineOrder.entries.forEach {
                store.setTimelineOrder(it)
                assertEquals(it, store.settings().first().timelineOrder)
            }
        }

    @Test
    fun theWeekStartDefaultsToThePhonesSettingAndRoundTrips() =
        runTest {
            assertEquals(WeekStart.SYSTEM, AppSettings().weekStart)
            assertEquals(WeekStart.SYSTEM, store.settings().first().weekStart)
            WeekStart.entries.forEach {
                store.setWeekStart(it)
                assertEquals(it, store.settings().first().weekStart)
                assertEquals(it, store.weekStart().first())
            }
        }

    @Test
    fun theTimelineOrderDefaultsToOldestFirst() =
        runTest {
            assertEquals(TimelineOrder.OLDEST_FIRST, AppSettings().timelineOrder)
            assertEquals(TimelineOrder.OLDEST_FIRST, store.settings().first().timelineOrder)
        }

    @Test
    fun timelineOrderChangesAreEmittedByTheOrderFlow() =
        runTest {
            store.setTimelineOrder(TimelineOrder.NEWEST_FIRST)
            assertEquals(TimelineOrder.NEWEST_FIRST, store.timelineOrder().first())
        }

    @Test
    fun theLockSettingIsStored() =
        runTest {
            assertEquals(false, store.settings().first().lockEnabled)
            store.setLockEnabled(true)
            assertEquals(true, store.settings().first().lockEnabled)
        }

    @Test
    fun unknownStoredEnumValuesFallBackToDefaults() =
        runTest {
            dataStore.edit {
                it[stringPreferencesKey("relock_after")] = "EVERY_FULL_MOON"
                it[stringPreferencesKey("theme_mode")] = "SEPIA"
                it[stringPreferencesKey("color_theme")] = "NEON"
                it[stringPreferencesKey("timeline_order")] = "SIDEWAYS"
            }
            val settings = store.settings().first()
            assertEquals(TimelineOrder.OLDEST_FIRST, settings.timelineOrder)
            assertEquals(RelockAfter.FIVE_MINUTES, settings.relockAfter)
            assertEquals(ThemeMode.SYSTEM, settings.themeMode)
            assertEquals(ColorTheme.DAYLINE, settings.colorTheme)
        }

    @Test
    fun corruptSettingsFileYieldsDefaults() =
        runTest {
            file.parentFile?.mkdirs()
            file.writeBytes(byteArrayOf(0x7F, 0x01, 0x02, 0x03, 0x55, 0x66, 0x77, 0x13))
            assertEquals(AppSettings(), store.settings().first())
            store.setThemeMode(ThemeMode.LIGHT)
            assertEquals(ThemeMode.LIGHT, store.settings().first().themeMode)
        }
}
