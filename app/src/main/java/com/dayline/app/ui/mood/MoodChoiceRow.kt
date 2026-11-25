package com.dayline.app.ui.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val MinTouchTarget = 48.dp

/**
 * The five moods as a radio group of emoji, each at least 48dp. [selected] is the highlighted level, if any.
 * [descriptionFor] turns a mood name into the accessibility label, for example "New check-in: Good".
 */
@Composable
fun MoodChoiceRow(
    selected: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    descriptionFor: @Composable (String) -> String = { it },
) {
    val selectedColor = MaterialTheme.colorScheme.primaryContainer
    Row(modifier.fillMaxWidth().selectableGroup()) {
        MoodLevels.all.forEach { mood ->
            val description = descriptionFor(stringResource(mood.nameRes))
            val isSelected = mood.level == selected
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = MinTouchTarget)
                        .background(if (isSelected) selectedColor else Color.Transparent, RoundedCornerShape(12.dp))
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(mood.level) })
                        .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mood.emoji,
                    fontSize = 26.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}
