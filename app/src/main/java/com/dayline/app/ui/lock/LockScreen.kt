package com.dayline.app.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.theme.Spacing

private val LockIconSize = 48.dp

/**
 * The gate in front of the journal: a lock and an Unlock button, over everything (it takes the touches and the
 * focus, so a keyboard below it closes). It asks for the screen lock once as it appears, and again on Unlock.
 */
@Composable
fun LockScreen(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unlock by rememberUpdatedState(onUnlock)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        unlock()
    }
    Surface(modifier.fillMaxSize().testTag("lockScreen"), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(Spacing.Lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.Md, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(LockIconSize).testTag("lockIcon"),
            )
            Text(
                stringResource(R.string.lock_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Button(onClick = onUnlock, modifier = Modifier.focusRequester(focus)) {
                Text(stringResource(R.string.lock_unlock))
            }
        }
    }
}

/** Tells the user the lock is on but cannot work, because the phone has no screen lock; the app opens anyway. */
@Composable
fun LockInactiveDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lock_inactive_ok)) } },
        title = { Text(stringResource(R.string.lock_inactive_title)) },
        text = { Text(stringResource(R.string.lock_inactive_text)) },
        modifier = modifier.testTag("lockInactiveDialog"),
    )
}
