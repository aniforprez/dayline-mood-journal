package com.dayline.app.data.backup

import com.dayline.app.data.JournalRepository
import com.dayline.app.data.db.EntryEntity
import com.dayline.app.data.db.MoodCheckinEntity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

private const val MIN_LEVEL = 1
private const val MAX_LEVEL = 5

/** Reads a backup file and merges it into the journal; it never deletes or overwrites what is already there. */
object JsonImporter {
    /**
     * Parses [json] as a backup. Throws [BackupException.NotABackup] for anything that is not one, and
     * [BackupException.NewerVersion] for a file from a newer version of the app, whatever else its shape.
     */
    fun parse(json: String): Backup {
        val root = readRoot(json)
        val version = versionOf(root)
        if (version > BACKUP_VERSION) throw BackupException.NewerVersion(version)
        return try {
            BackupJson.decodeFromJsonElement<Backup>(root)
        } catch (e: IllegalArgumentException) {
            // A missing field or a wrong type: kotlinx.serialization's exceptions are IllegalArgumentExceptions.
            throw BackupException.NotABackup(e)
        }
    }

    private fun readRoot(json: String): JsonObject {
        val root =
            try {
                BackupJson.parseToJsonElement(json)
            } catch (e: IllegalArgumentException) {
                throw BackupException.NotABackup(e)
            }
        return root as? JsonObject ?: throw BackupException.NotABackup()
    }

    private fun versionOf(root: JsonObject): Int {
        val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: throw BackupException.NotABackup()
        if (version < 1) throw BackupException.NotABackup()
        return version
    }

    /** Merges [backup] into [repository] in one transaction and returns what was added, skipped and rejected. */
    suspend fun import(
        repository: JournalRepository,
        backup: Backup,
    ): ImportResult = merge(repository, backup, dryRun = false)

    /** Counts what [import] would do, on the same code path, then rolls it back: nothing is written. */
    suspend fun preview(
        repository: JournalRepository,
        backup: Backup,
    ): ImportResult = merge(repository, backup, dryRun = true)

    /** A dry run merges for real inside the transaction, then throws this to roll it back with the counts. */
    private class DryRunDone(
        val result: ImportResult,
    ) : Exception()

    /** [beforeLinks] runs once the rows are inserted, before the links are made; tests use it to force a failure. */
    internal suspend fun merge(
        repository: JournalRepository,
        backup: Backup,
        dryRun: Boolean,
        beforeLinks: suspend () -> Unit = {},
    ): ImportResult =
        try {
            repository.inTransaction {
                val result = Merge(repository).run(backup, beforeLinks)
                if (dryRun) throw DryRunDone(result)
                result
            }
        } catch (done: DryRunDone) {
            done.result
        }

    private class Merge(
        private val repository: JournalRepository,
    ) {
        private var entries = 0
        private var checkins = 0
        private var dayMoods = 0
        private var duplicates = 0
        private var skipped = 0

        /** File entry ID to the ID of the same entry here, whether it was added or was already here. */
        private val entryIds = mutableMapOf<Long, Long>()

        /** Each imported check-in's ID here, with the file ID of the entry it is linked to. */
        private val links = mutableListOf<Pair<Long, Long>>()

        suspend fun run(
            backup: Backup,
            beforeLinks: suspend () -> Unit,
        ): ImportResult {
            backup.entries.forEach { mergeEntry(it) }
            backup.checkins.forEach { mergeCheckin(it) }
            backup.dayMoods.forEach { mergeDayMood(it) }
            beforeLinks()
            links.forEach { (checkinId, fileEntryId) -> link(checkinId, fileEntryId) }
            return ImportResult(entries, checkins, dayMoods, duplicates, skipped)
        }

        private suspend fun mergeEntry(row: BackupEntry) {
            val date = row.date.toDate()
            val time = row.time.toTime()
            val text = row.text
            if (date == null || time == null || text == null) {
                skipped++
                return
            }
            val existing = repository.findEntry(date, time, text)
            val id =
                if (existing != null) {
                    duplicates++
                    existing.id
                } else {
                    entries++
                    val createdAt = row.createdAt.toInstant() ?: Instant.now()
                    val updatedAt = row.updatedAt.toInstant() ?: createdAt
                    repository.insertImportedEntry(EntryEntity(0, date, time, text, createdAt, updatedAt))
                }
            row.id?.let { entryIds[it] = id }
        }

        private suspend fun mergeCheckin(row: BackupCheckin) {
            val date = row.date.toDate()
            val time = row.time.toTime()
            val level = row.level.takeIf { it in MIN_LEVEL..MAX_LEVEL }
            if (date == null || time == null || level == null) {
                skipped++
                return
            }
            val existing = repository.findCheckin(date, time, level)
            val id =
                if (existing != null) {
                    duplicates++
                    existing.id
                } else {
                    checkins++
                    repository.insertImportedCheckin(MoodCheckinEntity(date = date, time = time, level = level))
                }
            if (row.entryId != null) links += id to row.entryId
        }

        private suspend fun mergeDayMood(row: BackupDayMood) {
            val date = row.date.toDate()
            val level = row.level.takeIf { it in MIN_LEVEL..MAX_LEVEL }
            when {
                date == null || level == null -> skipped++
                repository.getDayMood(date) != null -> duplicates++
                else -> {
                    repository.setDayMood(date, level)
                    dayMoods++
                }
            }
        }

        /** Links the check-in to its entry unless either already has a link: what is here wins over the file. */
        private suspend fun link(
            checkinId: Long,
            fileEntryId: Long,
        ) {
            val entryId = entryIds[fileEntryId] ?: return // The entry is not in the file: the check-in stays unlinked.
            val checkin = repository.getCheckin(checkinId) ?: return
            if (checkin.entryId == null && repository.checkinForEntry(entryId) == null) {
                repository.link(entryId, checkinId)
            }
        }
    }
}

private fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

private fun String?.toTime(): LocalTime? = this?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

private fun String?.toInstant(): Instant? = this?.let { runCatching { Instant.parse(it) }.getOrNull() }
