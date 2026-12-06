package com.dayline.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.appDatabaseBuilder
import com.dayline.app.lock.AppLockManager
import com.dayline.app.lock.ElapsedRealtimeClock
import com.dayline.app.reminder.ReminderScheduler
import com.dayline.app.ui.editor.DraftStore
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import com.dayline.app.widget.WidgetData
import com.dayline.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.File
import java.time.Clock

/** Application class; owns the [ServiceLocator] and tells the app lock when the app leaves and returns. */
class DaylineApp : Application() {
    val services: ServiceLocator by lazy { ServiceLocator(this) }

    override fun onCreate() {
        super.onCreate()
        // Every write to the journal, and a new lock or colour setting, refreshes the home screen widgets.
        services.widgetUpdater.start(
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
            services.database,
            services.settingsStore.settings(),
        )
        // The whole process, not one activity: moving between the app's own activities is not leaving the app.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = services.appLock.onForeground()

                override fun onStop(owner: LifecycleOwner) = services.appLock.onBackground()
            },
        )
    }
}

/** Hand-rolled service locator. Holds the process-wide singletons (exactly one DataStore instance). */
class ServiceLocator(
    context: Context,
) {
    private val appContext = context.applicationContext

    /** The wall clock; follows the device's current time zone. */
    val clock: Clock = DeviceClock

    /**
     * The one Room database of the process, in the default `databases/` directory (the device-transfer rules
     * include that directory). No destructive migration fallback: a missing migration must fail loudly.
     */
    val database: AppDatabase by lazy {
        appDatabaseBuilder(appContext, "dayline.db").build()
    }

    val repository: JournalRepository by lazy { JournalRepository(database) }

    /** Unsaved editor text, in the no-backup directory so it is never backed up or transferred. */
    val draftStore: DraftStore by lazy { DraftStore(File(appContext.noBackupFilesDir, "drafts")) }

    /** What the home screen widgets show; with the app lock on it reads and shows nothing of the journal. */
    val widgetData: WidgetData by lazy {
        WidgetData(
            repository,
            timelineOrder = { settingsStore.settings().first().timelineOrder },
            isLocked = { settingsStore.settings().first().lockEnabled },
        )
    }

    val widgetUpdater: WidgetUpdater by lazy { WidgetUpdater(appContext, clock) }

    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext, settingsStore, clock) }

    /** The app lock. Its time away is measured since boot, which setting the clock back cannot shorten. */
    val appLock: AppLockManager by lazy {
        AppLockManager(
            settingsStore.settings(),
            ElapsedRealtimeClock,
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )
    }

    val settingsStore: SettingsStore by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        // Under filesDir/datastore, which data_extraction_rules.xml includes for device transfer.
        val file = File(appContext.filesDir, "datastore/settings.preferences_pb")
        SettingsStore(createSettingsDataStore(file, scope))
    }
}

val Context.services: ServiceLocator
    get() = (applicationContext as DaylineApp).services
