package com.dayline.app.ui.quickentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.editor.DiscardDialog
import com.dayline.app.ui.editor.EntryTextField
import kotlinx.coroutines.launch

private val QuickTextMinHeight = 120.dp
private val QuickTextMaxHeight = 220.dp
private val MinTouchTarget = 48.dp

/**
 * The quick-entry drawer: the journal text box, focused with the keyboard up, a Save button that waits for some
 * text and a quiet More. [onSave] and [onMore] get the typed text; [onDismiss] ends the drawer. Dismissing (a drag
 * down, the scrim, Back) with text first asks whether to discard it; with none it just closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEntryDrawer(
    onSave: (String) -> Unit,
    onMore: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val hasText by rememberUpdatedState(text.isNotBlank())
    val scope = rememberCoroutineScope()
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = {
                // A way of hiding the sheet with text typed asks first; the sheet stays where it is.
                val allowed = it != SheetValue.Hidden || !hasText
                if (!allowed) askDiscard = true
                allowed
            },
        )
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier, sheetState = sheetState) {
        Column(
            Modifier.testTag("quickEntrySheet").padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                focus.requestFocus()
                keyboard?.show()
            }
            EntryTextField(
                text = text,
                onTextChange = { text = it },
                // Long text scrolls inside the card, so Save and More are never pushed off the sheet.
                modifier = Modifier.fillMaxWidth().heightIn(max = QuickTextMaxHeight).focusRequester(focus),
                minHeight = QuickTextMinHeight,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onMore(text) }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.quick_entry_more))
                }
                Button(
                    onClick = { onSave(text) },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.padding(start = 8.dp).heightIn(min = MinTouchTarget),
                ) {
                    Text(stringResource(R.string.editor_save))
                }
            }
        }
    }
    if (askDiscard) {
        DiscardDialog(
            onKeepEditing = { askDiscard = false },
            onDiscard = {
                askDiscard = false
                text = ""
                scope.launch {
                    sheetState.hide()
                    onDismiss()
                }
            },
        )
    }
}
