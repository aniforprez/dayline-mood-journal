package com.dayline.app.ui.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Tags the circle around a [MoodFaceButton]'s face, which shows the press and the selection. */
const val MOOD_FACE_HIGHLIGHT_TAG = "moodFaceHighlight"

private val MinTouchTarget = 48.dp

/** The highlight circle reaches this far beyond the face on each side. */
private val HighlightMargin = 4.dp

/**
 * A mood face that is a button. The touch target is the whole cell (at least 48dp high; the caller sizes its width),
 * but the pressed and held highlight, and the selection, are a circle just around the face. With [selected] null it
 * is a plain button; otherwise a radio button of a group (the caller wraps them in a `selectableGroup`).
 * [description] is its accessible name; the face itself is hidden from screen readers. [faceModifier] goes on the
 * face, for a caller that needs its position.
 */
@Composable
fun MoodFaceButton(
    level: Int,
    faceSize: Dp,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    faceModifier: Modifier = Modifier,
    selected: Boolean? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    // The cell takes the touch and the semantics; the indication is drawn by the circle, which shares the source.
    val press =
        if (selected == null) {
            Modifier.clickable(interactionSource, indication = null, role = Role.Button, onClick = onClick)
        } else {
            Modifier.selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
        }
    Box(
        modifier = modifier.heightIn(min = MinTouchTarget).then(press).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .testTag(MOOD_FACE_HIGHLIGHT_TAG)
                .size(faceSize + HighlightMargin * 2)
                .clip(CircleShape)
                .background(if (selected == true) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .indication(interactionSource, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            MoodFace(level, faceSize, faceModifier, decorative = true)
        }
    }
}
