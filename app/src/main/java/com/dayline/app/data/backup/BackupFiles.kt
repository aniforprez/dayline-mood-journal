package com.dayline.app.data.backup

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException

/** Reads and writes the backup file the user picked. Both throw [IOException] when the file cannot be used. */
interface BackupFiles {
    suspend fun read(uri: Uri): String

    suspend fun write(
        uri: Uri,
        text: String,
    )
}

/** [BackupFiles] over the content URIs the system file picker returns. Call from a background thread. */
class ContentResolverBackupFiles(
    private val resolver: ContentResolver,
) : BackupFiles {
    override suspend fun read(uri: Uri): String {
        val stream = openOrThrow { resolver.openInputStream(uri) }
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    override suspend fun write(
        uri: Uri,
        text: String,
    ) {
        // "wt" truncates: a file picked over an older, longer one must not keep its tail.
        val stream = openOrThrow { resolver.openOutputStream(uri, "wt") }
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    private fun <T : Any> openOrThrow(open: () -> T?): T {
        val stream =
            try {
                open()
            } catch (e: SecurityException) {
                throw IOException("No access to the file", e)
            }
        return stream ?: throw IOException("The file could not be opened")
    }
}
