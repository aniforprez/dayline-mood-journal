package com.dayline.app.data.backup

import com.dayline.app.data.JournalRepository
import kotlinx.serialization.encodeToString
import java.time.format.DateTimeFormatter

/** Writes the whole journal as the version 1 backup JSON. */
object JournalExporter {
    /** The whole journal as JSON text. */
    suspend fun export(repository: JournalRepository): String = encode(backup(repository))

    fun encode(backup: Backup): String = BackupJson.encodeToString(backup)

    /** Reads every entry, check-in and day mood in one transaction, so the file is one consistent moment. */
    suspend fun backup(repository: JournalRepository): Backup =
        repository.inTransaction {
            Backup(
                version = BACKUP_VERSION,
                entries =
                    repository.allEntriesOnce().map {
                        BackupEntry(
                            id = it.id,
                            date = it.date.toString(),
                            time = it.time.format(DateTimeFormatter.ISO_LOCAL_TIME),
                            text = it.text,
                            createdAt = it.createdAt.toString(),
                            updatedAt = it.updatedAt.toString(),
                        )
                    },
                checkins =
                    repository.allCheckinsOnce().map {
                        BackupCheckin(
                            id = it.id,
                            date = it.date.toString(),
                            time = it.time.format(DateTimeFormatter.ISO_LOCAL_TIME),
                            level = it.level,
                            entryId = it.entryId,
                        )
                    },
                dayMoods = repository.allDayMoodsOnce().map { BackupDayMood(it.date.toString(), it.level) },
            )
        }
}
