package com.dayline.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.theme.DaylineType

/** The editor's default minimum height for the text card. */
private val EditorTextMinHeight = 200.dp

/**
 * The journal text box both editors use: a soft card (no border, no floating label) on `surfaceContainer`, with
 * "What's going on?" as the placeholder and the field's accessible label. [text] is the one source of truth; the
 * cursor starts at its end, and the user's own edits keep it. Put a focus requester or other behaviour on [modifier].
 * With [fillHeight] the card takes all the height it is given (give [modifier] a bounded height) and long text
 * scrolls inside it.
 */
@Composable
fun EntryTextField(
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = EditorTextMinHeight,
    fillHeight: Boolean = false,
) {
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    val label = stringResource(R.string.editor_text_label)
    BasicTextField(
        value = field,
        onValueChange = {
            field = it
            onTextChange(it.text)
        },
        modifier =
            modifier
                .testTag("entryText")
                .semantics { contentDescription = label },
        textStyle = DaylineType.entryText.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    // Either as tall as the room it is given (the text then scrolls inside), or at least [minHeight].
                    .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.heightIn(min = minHeight))
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                if (field.text.isEmpty()) {
                    Text(
                        text = label,
                        style = DaylineType.entryText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                inner()
            }
        },
    )
}
