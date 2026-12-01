package com.dayline.app

import android.app.Application
import android.content.Context
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.AppDatabase
import com.dayline.app.data.db.appDatabaseBuilder
import com.dayline.app.reminder.ReminderScheduler
import com.dayline.app.ui.editor.DraftStore
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.time.Clock

/** Application class; owns the [ServiceLocator]. */
class DaylineApp : Application() {
    val services: ServiceLocator by lazy { ServiceLocator(this) }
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

    val reminderScheduler: ReminderScheduler by lazy { ReminderScheduler(appContext, settingsStore, clock) }

    val settingsStore: SettingsStore by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        // Under filesDir/datastore, which data_extraction_rules.xml includes for device transfer.
        val file = File(appContext.filesDir, "datastore/settings.preferences_pb")
        SettingsStore(createSettingsDataStore(file, scope))
    }
}

val Context.services: ServiceLocator
    get() = (applicationContext as DaylineApp).services
