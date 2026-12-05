package com.dayline.app.data.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The backup format version this app writes and the newest one it reads. */
const val BACKUP_VERSION = 1

/**
 * The backup file, version 1. This is the contract with the Writeaday converter (`tools/writeaday-converter`):
 * dates, times and instants are ISO-8601 strings, and IDs only tie a check-in to its entry within the file.
 *
 * Everything but [version] may be missing or wrong in a file from outside the app. A row that cannot be used is
 * skipped and counted at import, so its fields are nullable text here and are checked there. Unknown fields are
 * ignored. `searchText` is derived and is never in the file.
 */
@Serializable
data class Backup(
    val version: Int,
    val entries: List<BackupEntry> = emptyList(),
    val checkins: List<BackupCheckin> = emptyList(),
    val dayMoods: List<BackupDayMood> = emptyList(),
)

/** [date] is `2026-11-20`, [time] is `09:30:00`, [createdAt] and [updatedAt] are `2026-11-20T09:31:12Z`. */
@Serializable
data class BackupEntry(
    val id: Long? = null,
    val date: String? = null,
    val time: String? = null,
    val text: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

/** [level] is 1 to 5. [entryId] is the ID of an entry in the same file, or null for a check-in with no entry. */
@Serializable
data class BackupCheckin(
    val id: Long? = null,
    val date: String? = null,
    val time: String? = null,
    val level: Int? = null,
    val entryId: Long? = null,
)

/** The day's mood [level], 1 to 5, that the user set by hand. */
@Serializable
data class BackupDayMood(
    val date: String? = null,
    val level: Int? = null,
)

/** What an import added, skipped and rejected. */
data class ImportResult(
    /** Newly added. */
    val entries: Int,
    val checkins: Int,
    val dayMoods: Int,
    /** Already present, skipped. */
    val duplicates: Int,
    /** Invalid rows. */
    val skipped: Int,
) {
    val addedAnything: Boolean get() = entries + checkins + dayMoods > 0
}

/** Why a file cannot be imported. */
sealed class BackupException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The file is not JSON, or not shaped like a backup. */
    class NotABackup(
        cause: Throwable? = null,
    ) : BackupException("Not a Dayline backup", cause)

    /** The file was written by a newer version of the app, [version], than this one reads. */
    class NewerVersion(
        val version: Int,
    ) : BackupException("Backup version $version is newer than $BACKUP_VERSION")
}

internal val BackupJson =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
