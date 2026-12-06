package com.dayline.app.ui.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.R
import com.dayline.app.data.backup.ContentResolverBackupFiles
import com.dayline.app.services
import com.dayline.app.ui.settings.BackupEvent
import com.dayline.app.ui.settings.IMPORT_MIME_TYPES
import com.dayline.app.ui.settings.ImportDialog
import com.dayline.app.ui.settings.ImportViewModel
import com.dayline.app.ui.theme.Spacing

/**
 * First run: import a backup (the Settings import, with its own confirmation) or start fresh. Either way, onboarding
 * is marked done and [onDone] takes the user to Home.
 */
@Composable
fun OnboardingRoute(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel =
        viewModel(
            factory =
                LocalContext.current.services.let {
                    OnboardingViewModel.factory(it.repository, it.settingsStore)
                },
        ),
    backup: ImportViewModel =
        viewModel(
            factory =
                LocalContext.current.applicationContext.let {
                    ImportViewModel.factory(it.services.repository, ContentResolverBackupFiles(it.contentResolver))
                },
        ),
) {
    val finish by rememberUpdatedState {
        viewModel.finish()
        onDone()
    }
    val importState by backup.state.collectAsStateWithLifecycle()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) backup.startImport(uri)
        }
    // A finished import leaves onboarding; a dismissed or failed one stays here.
    LaunchedEffect(backup) {
        backup.events.collect { if (it is BackupEvent.Imported) finish() }
    }
    ImportDialog(importState, onConfirm = backup::confirm, onDismiss = backup::dismiss)
    val appLock = LocalContext.current.services.appLock
    OnboardingContent(
        onImport = {
            // The picker stops the app's activity; coming back from it must not lock.
            appLock.expectExternalActivity()
            picker.launch(IMPORT_MIME_TYPES)
        },
        onStartFresh = { finish() },
        modifier = modifier,
    )
}

@Composable
fun OnboardingContent(
    onImport: () -> Unit,
    onStartFresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(Spacing.Lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.Md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.onboarding_text),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onStartFresh, modifier = Modifier.fillMaxWidth().testTag("startFresh")) {
            Text(stringResource(R.string.onboarding_start_fresh))
        }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth().testTag("importBackup")) {
            Text(stringResource(R.string.onboarding_import))
        }
    }
}
