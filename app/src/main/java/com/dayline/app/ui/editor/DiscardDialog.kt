package com.dayline.app.ui.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.dayline.app.R

/** The question both editors ask before throwing away unsaved text. */
@Composable
fun DiscardDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(R.string.editor_discard_title)) },
        text = { Text(stringResource(R.string.editor_discard_message)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.editor_discard_confirm)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.editor_keep_editing)) } },
    )
}
