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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dayline.app.R
import com.dayline.app.ui.editor.EntryTextField
import kotlinx.coroutines.flow.first

private val QuickTextMinHeight = 120.dp
private val QuickTextMaxHeight = 220.dp
private val MinTouchTarget = 48.dp

/**
 * The quick-entry drawer: the journal text box, focused with the keyboard up, a Save button that waits for some
 * text and a quiet More. It starts with [initialText], the saved draft; [onSave] and [onMore] get the typed text;
 * [onDismiss] ends the drawer. Leaving it (a drag down, the scrim, Back, another app) keeps the text: [onDraft]
 * gets it when the screen stops, and "" when Clear empties the box.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEntryDrawer(
    initialText: String,
    onSave: (String) -> Unit,
    onMore: (String) -> Unit,
    onDraft: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf(initialText) }
    // What Clear wiped, for its Undo; typing something else ends the Undo.
    var cleared by rememberSaveable { mutableStateOf<String?>(null) }
    val currentOnDraft by rememberUpdatedState(onDraft)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { currentOnDraft(text) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier, sheetState = sheetState) {
        Column(
            Modifier.testTag("quickEntrySheet").padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val focus = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            LaunchedEffect(Unit) {
                // The keyboard waits for the sheet to finish opening, so it never covers the box mid-animation.
                snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded }
                focus.requestFocus()
                keyboard?.show()
            }
            EntryTextField(
                text = text,
                onTextChange = {
                    text = it
                    if (it.isNotEmpty()) cleared = null
                },
                // Long text scrolls inside the card, so Save and More are never pushed off the sheet.
                modifier = Modifier.fillMaxWidth().heightIn(max = QuickTextMaxHeight).focusRequester(focus),
                minHeight = QuickTextMinHeight,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (text.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            cleared = text
                            text = ""
                            onDraft("")
                        },
                        modifier = Modifier.heightIn(min = MinTouchTarget),
                    ) {
                        Text(stringResource(R.string.quick_entry_clear))
                    }
                } else {
                    // Clear is one tap away from More; until something is typed it can be taken back.
                    cleared?.let { before ->
                        TextButton(
                            onClick = {
                                text = before
                                cleared = null
                                onDraft(before)
                            },
                            modifier = Modifier.heightIn(min = MinTouchTarget),
                        ) {
                            Text(stringResource(R.string.quick_entry_undo_clear))
                        }
                    }
                }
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
}
