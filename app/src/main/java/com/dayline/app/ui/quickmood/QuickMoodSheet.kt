package com.dayline.app.ui.quickmood

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.mood.MoodChoiceRow

/**
 * What a mood drawer says besides its faces. The quick-mood drawer uses the defaults: the question and nothing else.
 * The day-mood drawer gives the day as [title], a [subtitle] saying where the day's mood comes from, the face that is
 * [selected], and an [extraAction] under the faces.
 */
class MoodDrawerContent(
    val title: String? = null,
    val subtitle: String? = null,
    val selected: Int? = null,
    val extraAction: DrawerAction? = null,
)

/** A text button under the faces. */
class DrawerAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * The mood drawer: a small bottom sheet over whatever is on screen. A face reports [onMood]; the scrim, a drag down
 * and Back report [onDismiss] and nothing else.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickMoodDrawer(
    onMood: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: MoodDrawerContent = MoodDrawerContent(),
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier) {
        QuickMoodSheet(onMood = onMood, content = content)
    }
}

/** The content of the mood drawer: a question and the five faces. It shows nothing from the journal. */
@Composable
fun QuickMoodSheet(
    onMood: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: MoodDrawerContent = MoodDrawerContent(),
) {
    Column(modifier.testTag("quickMoodSheet").padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        Text(
            text = content.title ?: stringResource(R.string.quick_mood_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 8.dp, bottom = if (content.subtitle == null) 16.dp else 4.dp),
        )
        if (content.subtitle != null) {
            Text(
                text = content.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
            )
        }
        // Bigger than the editor's faces: tapped quickly, from anywhere, often one-handed.
        MoodChoiceRow(selected = content.selected, onSelect = onMood, faceSize = DrawerFaceSize)
        content.extraAction?.let { action ->
            TextButton(onClick = action.onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(action.label) }
        }
    }
}

private val DrawerFaceSize = 44.dp
