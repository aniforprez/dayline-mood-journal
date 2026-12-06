package com.dayline.app.ui.mood

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The 26sp emoji's visible size, about 1.15 times its font size. */
private val ChoiceFaceSize = 30.dp

/**
 * The five moods as a radio group of faces, each at least 48dp. [selected] is the highlighted level, if any.
 * [descriptionFor] turns a mood name into the accessibility label, for example "New check-in: Good". [faceSize] is
 * the faces' size; the mood drawer uses larger faces than the editor.
 */
@Composable
fun MoodChoiceRow(
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    faceSize: Dp = ChoiceFaceSize,
    descriptionFor: @Composable (String) -> String = { it },
) {
    Row(modifier.fillMaxWidth().selectableGroup()) {
        MoodLevels.all.forEach { mood ->
            // The option's own description names the mood; the press and the selection are a circle round the face.
            MoodFaceButton(
                level = mood.level,
                faceSize = faceSize,
                description = descriptionFor(stringResource(mood.nameRes)),
                onClick = { onSelect(mood.level) },
                modifier = Modifier.weight(1f),
                selected = mood.level == selected,
            )
        }
    }
}
