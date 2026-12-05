package com.dayline.app.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.dayline.app.R
import com.dayline.app.data.backup.ImportResult
import com.dayline.app.ui.theme.Spacing

private const val PART_SEPARATOR = " · "

/**
 * The dialog for the import in [state]: progress while reading or importing, the counts to confirm, or the error
 * to read. Shows nothing while idle. With nothing new to add it says so and offers only OK.
 */
@Composable
fun ImportDialog(
    state: ImportState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    when (state) {
        is ImportState.Confirm ->
            if (state.result.addedAnything) {
                AlertDialog(
                    onDismissRequest = onDismiss,
                    title = { Text(stringResource(R.string.backup_import_title)) },
                    text = { Text(importSummary(resources, state.result), Modifier.testTag("importSummary")) },
                    confirmButton = {
                        TextButton(onClick = onConfirm, modifier = Modifier.testTag("importConfirm")) {
                            Text(stringResource(R.string.backup_import_confirm))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onDismiss, modifier = Modifier.testTag("importCancel")) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                    modifier = modifier,
                )
            } else {
                OkDialog(importSummary(resources, state.result), onDismiss, modifier)
            }
        is ImportState.Failed -> OkDialog(stringResource(errorMessage(state.error)), onDismiss, modifier)
        ImportState.Reading -> ProgressDialog(R.string.backup_reading, modifier)
        ImportState.Importing -> ProgressDialog(R.string.backup_importing, modifier)
        ImportState.Idle -> Unit
    }
}

/** Work in progress: no buttons, and neither Back nor a tap outside closes it. */
@Composable
private fun ProgressDialog(
    @StringRes message: Int,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("importProgress")) {
                CircularProgressIndicator()
                Text(stringResource(message), Modifier.padding(start = Spacing.Md))
            }
        },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        modifier = modifier,
    )
}

@Composable
private fun OkDialog(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_import_title)) },
        text = { Text(message, Modifier.testTag("importMessage")) },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("importOk")) {
                Text(stringResource(R.string.backup_ok))
            }
        },
        modifier = modifier,
    )
}

@StringRes
private fun errorMessage(error: ImportError): Int =
    when (error) {
        ImportError.NOT_A_BACKUP -> R.string.backup_error_not_a_backup
        ImportError.NEWER_VERSION -> R.string.backup_error_newer
        ImportError.UNREADABLE -> R.string.backup_error_unreadable
        ImportError.IMPORT_FAILED -> R.string.backup_error_import_failed
    }

/** "812 entries, 640 check-ins, 30 day moods", leaving out what is zero; empty when nothing was added. */
private fun addedCounts(
    resources: Resources,
    result: ImportResult,
): String =
    listOfNotNull(
        result.entries.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.backup_entries, it, it) },
        result.checkins.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.backup_checkins, it, it) },
        result.dayMoods.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.backup_day_moods, it, it) },
    ).joinToString(", ")

/**
 * What the confirm dialog says: "Add 812 entries, 640 check-ins, 30 day moods · 12 already here · 2 invalid", or
 * "Nothing new to add · 12 already here" when there is nothing to add.
 */
fun importSummary(
    resources: Resources,
    result: ImportResult,
): String {
    val added = addedCounts(resources, result)
    val first =
        if (added.isEmpty()) {
            resources.getString(R.string.backup_nothing_new)
        } else {
            resources.getString(R.string.backup_add, added)
        }
    return listOfNotNull(
        first,
        result.duplicates.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.backup_already_here, it, it) },
        result.skipped.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.backup_invalid, it, it) },
    ).joinToString(PART_SEPARATOR)
}

/** The snackbar after an import: "Added 812 entries, 640 check-ins". */
fun importedMessage(
    resources: Resources,
    result: ImportResult,
): String = resources.getString(R.string.backup_added, addedCounts(resources, result))

/** The snackbar text for [event]. */
fun backupMessage(
    resources: Resources,
    event: BackupEvent,
): String =
    when (event) {
        is BackupEvent.Exported -> resources.getQuantityString(R.plurals.backup_exported, event.entries, event.entries)
        BackupEvent.ExportFailed -> resources.getString(R.string.backup_export_failed)
        is BackupEvent.Imported -> importedMessage(resources, event.result)
    }
