package com.dayline.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainDispatcherRule
import com.dayline.app.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Clock
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val main = MainDispatcherRule()

    private lateinit var scope: CoroutineScope
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = SettingsStore(createSettingsDataStore(File(folder.root, "s.preferences_pb"), scope))
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun viewModel(sdk: Int = 34): SettingsViewModel {
        val context: Context = ApplicationProvider.getApplicationContext()
        return main.track(SettingsViewModel(store, ReminderScheduler(context, store, Clock.systemUTC()), sdk))
    }

    private suspend fun SettingsViewModel.await(done: (SettingsUi) -> Boolean): SettingsUi =
        withTimeout(10.seconds) { state.first(done) }

    @Test
    fun roundTripsReminderThemeColorAndOrder() =
        runBlocking {
            val vm = viewModel()
            vm.setReminder(8 * 60 + 30)
            vm.setThemeMode(ThemeMode.DARK)
            vm.setColorTheme(ColorTheme.WALLPAPER)
            vm.setTimelineOrder(TimelineOrder.NEWEST_FIRST)
            val ui = vm.await { it.timelineOrder == TimelineOrder.NEWEST_FIRST && it.reminderMinuteOfDay != null }
            assertEquals(8 * 60 + 30, ui.reminderMinuteOfDay)
            assertEquals(ThemeMode.DARK, ui.themeMode)
            assertEquals(ColorTheme.WALLPAPER, ui.colorTheme)
            vm.setReminder(null)
            assertEquals(null, vm.await { it.reminderMinuteOfDay == null }.reminderMinuteOfDay)
        }

    @Test
    fun theWeekStartRoundTripsAndDefaultsToThePhonesSetting() =
        runBlocking {
            val vm = viewModel()
            assertEquals(WeekStart.SYSTEM, vm.state.value.weekStart)
            vm.setWeekStart(WeekStart.MONDAY)
            assertEquals(WeekStart.MONDAY, vm.await { it.weekStart == WeekStart.MONDAY }.weekStart)
            vm.setWeekStart(WeekStart.SUNDAY)
            assertEquals(WeekStart.SUNDAY, vm.await { it.weekStart == WeekStart.SUNDAY }.weekStart)
            assertEquals(WeekStart.SUNDAY, store.settings().first().weekStart)
        }

    @Test
    fun wallpaperIsOfferedOnlyFromApi31() =
        runBlocking {
            assertEquals(listOf(ColorTheme.DAYLINE), viewModel(sdk = 30).state.value.colorThemes)
            // The default is DAYLINE everywhere.
            assertEquals(ColorTheme.DAYLINE, viewModel(sdk = 30).state.value.colorTheme)
            assertEquals(ColorTheme.DAYLINE, viewModel(sdk = 31).state.value.colorTheme)
            assertEquals(listOf(ColorTheme.WALLPAPER, ColorTheme.DAYLINE), viewModel(sdk = 31).state.value.colorThemes)
            // A stored WALLPAPER choice is kept where it is offered and shows as DAYLINE where it is not.
            store.setColorTheme(ColorTheme.WALLPAPER)
            store.setTimelineOrder(TimelineOrder.NEWEST_FIRST)
            val loaded = { ui: SettingsUi -> ui.timelineOrder == TimelineOrder.NEWEST_FIRST }
            assertEquals(ColorTheme.WALLPAPER, viewModel(sdk = 31).await(loaded).colorTheme)
            assertEquals(ColorTheme.DAYLINE, viewModel(sdk = 30).await(loaded).colorTheme)
        }

    @Test
    fun theNotificationsOffHintShowsOnlyForAnActiveReminder() {
        assertEquals(true, reminderNotificationsOff(minute = 20 * 60, notificationsEnabled = false))
        assertEquals(false, reminderNotificationsOff(minute = 20 * 60, notificationsEnabled = true))
        assertEquals(false, reminderNotificationsOff(minute = null, notificationsEnabled = false))
    }

    @Test
    fun theLockAndItsRelockPeriodRoundTrip() =
        runBlocking {
            val vm = viewModel()
            assertEquals(false, vm.state.value.lockEnabled)
            assertEquals(RelockAfter.FIVE_MINUTES, vm.state.value.relockAfter)
            vm.setLockEnabled(true)
            vm.setRelockAfter(RelockAfter.APP_RESTART)
            val ui = vm.await { it.lockEnabled && it.relockAfter == RelockAfter.APP_RESTART }
            assertEquals(true, ui.lockEnabled)
            assertEquals(true, store.settings().first().lockEnabled)
            assertEquals(RelockAfter.APP_RESTART, store.settings().first().relockAfter)
            vm.setLockEnabled(false)
            assertEquals(false, vm.await { !it.lockEnabled }.lockEnabled)
        }

    @Test
    fun exportAndImportAreOneShotEvents() =
        runBlocking {
            val vm = viewModel()
            vm.export()
            vm.openImport()
            assertEquals(SettingsEvent.OpenExport, vm.events.first())
            assertEquals(SettingsEvent.OpenImport, vm.events.first())
        }
}
