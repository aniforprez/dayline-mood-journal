package com.dayline.app

import android.app.Application
import android.content.Context
import com.dayline.app.ui.settings.SettingsStore
import com.dayline.app.ui.settings.createSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Application class; owns the [ServiceLocator]. */
class DaylineApp : Application() {
    val services: ServiceLocator by lazy { ServiceLocator(this) }
}

/** Hand-rolled service locator. Holds the process-wide singletons (exactly one DataStore instance). */
class ServiceLocator(
    context: Context,
) {
    private val appContext = context.applicationContext

    val settingsStore: SettingsStore by lazy {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        // Under filesDir/datastore, which data_extraction_rules.xml includes for device transfer.
        val file = File(appContext.filesDir, "datastore/settings.preferences_pb")
        SettingsStore(createSettingsDataStore(file, scope))
    }
}

val Context.services: ServiceLocator
    get() = (applicationContext as DaylineApp).services
