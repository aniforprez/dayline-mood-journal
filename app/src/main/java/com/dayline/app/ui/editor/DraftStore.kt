package com.dayline.app.ui.editor

import java.io.File

/**
 * Unsaved entry text kept in a private directory instead of in the saved instance state, which Android limits
 * to about 1 MB for the whole app; a long entry would otherwise crash the app when it goes to the background.
 * The directory belongs under `noBackupFilesDir`, so drafts are never backed up or transferred. Text is never
 * logged.
 */
class DraftStore(
    private val dir: File,
) {
    /** The file for [id]; any character that is not a letter, digit or `-` becomes `_`, so it stays in [dir]. */
    fun fileFor(id: String): File {
        val safe = id.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
        return File(dir, safe)
    }

    /** The draft for [id], or null when there is none. */
    fun read(id: String): String? =
        try {
            fileFor(id).takeIf { it.isFile }?.readText()
        } catch (_: java.io.IOException) {
            null
        }

    /** Writes the draft through a temporary file so a crash never leaves half a draft. */
    fun write(
        id: String,
        text: String,
    ) {
        try {
            dir.mkdirs()
            val target = fileFor(id)
            val temp = File(dir, "${target.name}$TEMP_SUFFIX")
            temp.writeText(text)
            if (!temp.renameTo(target)) temp.delete()
        } catch (_: java.io.IOException) {
            // A draft is a safety net; failing to write it must not break editing.
        }
    }

    fun delete(id: String) {
        fileFor(id).delete()
    }

    fun count(): Int = dir.listFiles { file -> !file.name.endsWith(TEMP_SUFFIX) }?.size ?: 0

    /**
     * Removes drafts whose last write is older than [olderThanMillis]; abandoned ones would otherwise stay.
     * The drafts for [keepIds], those in use, are never removed however old their files are.
     */
    fun prune(
        olderThanMillis: Long,
        keepIds: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val keep = keepIds.map { fileFor(it).name }
        dir
            .listFiles()
            ?.filter { it.name !in keep && it.name.removeSuffix(TEMP_SUFFIX) !in keep }
            ?.filter { nowMillis - it.lastModified() > olderThanMillis }
            ?.forEach { it.delete() }
    }

    private companion object {
        const val TEMP_SUFFIX = ".tmp"
    }
}
