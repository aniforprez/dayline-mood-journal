package com.dayline.app.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.IOException

data class AppSettings(
    val reminderMinuteOfDay: Int? = null, // null = off
    val reminderLastFired: String? = null, // ISO date of the last reminder posted; keeps it to one a day
    val lockEnabled: Boolean = false,
    val relockAfter: RelockAfter = RelockAfter.FIVE_MINUTES,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorTheme: ColorTheme = ColorTheme.DAYLINE,
    val timelineOrder: TimelineOrder = TimelineOrder.OLDEST_FIRST,
    val weekStart: WeekStart = WeekStart.SYSTEM,
    val cloudBackupEnabled: Boolean = false, // no effect until Task 17
    val onboardingDone: Boolean = false,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** WALLPAPER is Material You (Android 12+). Adding a theme means a new entry here plus its schemes. */
enum class ColorTheme { WALLPAPER, DAYLINE }

/** Which end of a day's timeline comes first, on Home and on a Day. */
enum class TimelineOrder { OLDEST_FIRST, NEWEST_FIRST }

/** The first day of the week on Calendar, Mood, Home's strip and the date picker. SYSTEM follows the phone. */
enum class WeekStart { SYSTEM, MONDAY, SUNDAY }

/** How long after leaving the app the lock applies again. A null [minutes] means only on a cold start. */
enum class RelockAfter(
    val minutes: Int?,
) {
    IMMEDIATELY(0),
    FIVE_MINUTES(5),
    FIFTEEN_MINUTES(15),
    APP_RESTART(null),
}

/**
 * Builds the single settings DataStore. A corrupt or unreadable file is replaced by defaults instead of crashing.
 * Call once per process (see ServiceLocator); DataStore forbids two instances on the same file.
 */
fun createSettingsDataStore(
    file: File,
    scope: CoroutineScope,
): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
        produceFile = { file },
    )

/** The only owner of app settings. Enums are stored by name; unknown names fall back to the default. */
@Suppress("TooManyFunctions") // One small setter per setting; the store is the only owner of them all.
class SettingsStore(
    private val dataStore: DataStore<Preferences>,
) {
    fun settings(): Flow<AppSettings> =
        dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .map { it.toSettings() }
            .distinctUntilChanged()

    /** Only the timeline order, so a screen that needs nothing else does not restart on other settings. */
    fun timelineOrder(): Flow<TimelineOrder> = settings().map { it.timelineOrder }.distinctUntilChanged()

    suspend fun setTimelineOrder(value: TimelineOrder) = write { it[TIMELINE_ORDER] = value.name }

    /** Only the week start, so a screen that needs nothing else does not restart on other settings. */
    fun weekStart(): Flow<WeekStart> = settings().map { it.weekStart }.distinctUntilChanged()

    suspend fun setWeekStart(value: WeekStart) = write { it[WEEK_START] = value.name }

    suspend fun setThemeMode(value: ThemeMode) = write { it[THEME_MODE] = value.name }

    suspend fun setColorTheme(value: ColorTheme) = write { it[COLOR_THEME] = value.name }

    suspend fun setCloudBackupEnabled(enabled: Boolean) = write { it[CLOUD_BACKUP] = enabled }

    suspend fun setReminderMinuteOfDay(minute: Int?) =
        write { if (minute == null) it.remove(REMINDER_MINUTE) else it[REMINDER_MINUTE] = minute }

    suspend fun setReminderLastFired(isoDate: String) = write { it[REMINDER_LAST_FIRED] = isoDate }

    /** Only the app lock's on/off, for what must hide journal data while the lock is on (the widgets). */
    fun lockEnabled(): Flow<Boolean> = settings().map { it.lockEnabled }.distinctUntilChanged()

    suspend fun setLockEnabled(enabled: Boolean) = write { it[LOCK_ENABLED] = enabled }

    suspend fun setRelockAfter(value: RelockAfter) = write { it[RELOCK_AFTER] = value.name }

    /** [done] is false only so that tests can start from a first run. */
    suspend fun setOnboardingDone(done: Boolean = true) = write { it[ONBOARDING_DONE] = done }

    private suspend fun write(block: (MutablePreferences) -> Unit) {
        dataStore.edit(block)
    }
}

private val REMINDER_MINUTE = intPreferencesKey("reminder_minute_of_day")
private val REMINDER_LAST_FIRED = stringPreferencesKey("reminder_last_fired")
private val LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
private val RELOCK_AFTER = stringPreferencesKey("relock_after")
private val THEME_MODE = stringPreferencesKey("theme_mode")
private val COLOR_THEME = stringPreferencesKey("color_theme")
private val TIMELINE_ORDER = stringPreferencesKey("timeline_order")
private val WEEK_START = stringPreferencesKey("week_start")
private val CLOUD_BACKUP = booleanPreferencesKey("cloud_backup_enabled")
private val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")

private fun Preferences.toSettings(): AppSettings {
    val defaults = AppSettings()
    return AppSettings(
        reminderMinuteOfDay = this[REMINDER_MINUTE],
        reminderLastFired = this[REMINDER_LAST_FIRED],
        lockEnabled = this[LOCK_ENABLED] ?: defaults.lockEnabled,
        relockAfter = enumOrDefault(this[RELOCK_AFTER], defaults.relockAfter),
        themeMode = enumOrDefault(this[THEME_MODE], defaults.themeMode),
        colorTheme = enumOrDefault(this[COLOR_THEME], defaults.colorTheme),
        timelineOrder = enumOrDefault(this[TIMELINE_ORDER], defaults.timelineOrder),
        weekStart = enumOrDefault(this[WEEK_START], defaults.weekStart),
        cloudBackupEnabled = this[CLOUD_BACKUP] ?: defaults.cloudBackupEnabled,
        onboardingDone = this[ONBOARDING_DONE] ?: defaults.onboardingDone,
    )
}

private inline fun <reified E : Enum<E>> enumOrDefault(
    name: String?,
    default: E,
): E = enumValues<E>().firstOrNull { it.name == name } ?: default
