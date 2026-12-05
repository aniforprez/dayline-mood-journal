package com.dayline.app.ui.quickmood

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.mood.MoodChoiceRow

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
) {
    ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier) {
        QuickMoodSheet(onMood = onMood)
    }
}

/** The content of the mood drawer: a question and the five faces. It shows nothing from the journal. */
@Composable
fun QuickMoodSheet(
    onMood: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag("quickMoodSheet").padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        Text(
            text = stringResource(R.string.quick_mood_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 8.dp, bottom = 16.dp),
        )
        // Bigger than the editor's faces: tapped quickly, from anywhere, often one-handed.
        MoodChoiceRow(selected = null, onSelect = onMood, faceSize = DrawerFaceSize)
    }
}

private val DrawerFaceSize = 44.dp
