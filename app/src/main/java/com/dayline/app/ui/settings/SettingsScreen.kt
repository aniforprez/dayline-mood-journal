package com.dayline.app.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.BuildConfig
import com.dayline.app.R
import com.dayline.app.data.backup.ContentResolverBackupFiles
import com.dayline.app.reminder.postReminderNotification
import com.dayline.app.services
import com.dayline.app.ui.common.TimePickerDialog
import com.dayline.app.ui.navigation.BottomBarMetrics
import com.dayline.app.ui.navigation.LocalBottomBarPadding
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val MINUTES_PER_HOUR = 60
private const val DEFAULT_REMINDER_MINUTE = 20 * MINUTES_PER_HOUR
private const val BACKUP_MIME_TYPE = "application/json"

// Some file managers label a .json file as plain text or as bytes, so the picker has to offer those too.
internal val IMPORT_MIME_TYPES = arrayOf(BACKUP_MIME_TYPE, "text/plain", "application/octet-stream")

/** Keeps a snackbar above the + button, which rises above the bar into the content. */
private val SnackbarGap = BottomBarMetrics.BUTTON_PROTRUSION + Spacing.Sm

/** What the Settings screen can ask for. */
data class SettingsActions(
    val onReminder: (Int?) -> Unit,
    val onThemeMode: (ThemeMode) -> Unit,
    val onColorTheme: (ColorTheme) -> Unit,
    val onTimelineOrder: (TimelineOrder) -> Unit,
    val onWeekStart: (WeekStart) -> Unit,
    val onImport: () -> Unit,
    val onExport: () -> Unit,
    val onOpenNotificationSettings: () -> Unit = {},
    /** Debug builds only: posts the reminder at once, to try its actions. Null hides the row. */
    val onSendTestReminder: (() -> Unit)? = null,
    val onLockEnabled: (Boolean) -> Unit = {},
    val onRelockAfter: (RelockAfter) -> Unit = {},
)

/** Whether to warn that the reminder cannot show: it is set, but the app's notifications are off. */
fun reminderNotificationsOff(
    minute: Int?,
    notificationsEnabled: Boolean,
): Boolean = minute != null && !notificationsEnabled

/** Settings tab: wires [SettingsViewModel] and [ImportViewModel] to [SettingsContent] and the file pickers. */
@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel =
        viewModel(
            factory =
                LocalContext.current.services.let {
                    SettingsViewModel.factory(it.settingsStore, it.reminderScheduler)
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
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val importState by backup.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // The system pickers: a cancelled one returns no URI and nothing happens.
    val exportPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE)) { uri ->
            if (uri != null) backup.export(uri)
        }
    val importPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) backup.startImport(uri)
        }
    val clock = context.services.clock
    val appLock = context.services.appLock
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            // The picker stops the app's activity; coming back from it must not lock.
            appLock.expectExternalActivity()
            when (it) {
                SettingsEvent.OpenExport -> exportPicker.launch("dayline-backup-${LocalDate.now(clock)}.json")
                SettingsEvent.OpenImport -> importPicker.launch(IMPORT_MIME_TYPES)
            }
        }
    }
    // A newer message replaces the one on show, as the other tabs' snackbars do.
    LaunchedEffect(backup) {
        backup.events.collect {
            snackbarHostState.currentSnackbarData?.dismiss()
            launch { snackbarHostState.showSnackbar(backupMessage(resources, it)) }
        }
    }
    ImportDialog(importState, onConfirm = backup::confirm, onDismiss = backup::dismiss)
    // Turning the reminder on asks for the notification permission on Android 13+; the reminder is set either way.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val actions =
        remember(viewModel, context) {
            SettingsActions(
                onReminder = {
                    if (it != null &&
                        !context.canPostNotifications()
                    ) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    viewModel.setReminder(it)
                },
                onThemeMode = viewModel::setThemeMode,
                onColorTheme = viewModel::setColorTheme,
                onTimelineOrder = viewModel::setTimelineOrder,
                onWeekStart = viewModel::setWeekStart,
                onImport = viewModel::openImport,
                onExport = viewModel::export,
                onOpenNotificationSettings = { context.openNotificationSettings() },
                onSendTestReminder =
                    if (BuildConfig.DEBUG) {
                        {
                            if (context.canPostNotifications()) {
                                postReminderNotification(context)
                            } else {
                                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    } else {
                        null
                    },
                onLockEnabled = viewModel::setLockEnabled,
                onRelockAfter = viewModel::setRelockAfter,
            )
        }
    // Read again on resume: the user may turn notifications on, or set a screen lock, in the system settings.
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var lockAvailable by remember { mutableStateOf(appLock.canEnable(context)) }
    LifecycleResumeEffect(Unit) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        lockAvailable = appLock.canEnable(context)
        onPauseOrDispose {}
    }
    SettingsContent(
        state,
        actions,
        BuildConfig.VERSION_NAME,
        modifier,
        notificationsEnabled,
        snackbarHostState,
        lockAvailable,
    )
}

private fun Context.openNotificationSettings() {
    // A system screen that stops the app's activity; coming back from it must not lock.
    services.appLock.expectExternalActivity()
    val intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No settings app to show them in.
    }
}

private fun Context.canPostNotifications() =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

@Composable
fun SettingsContent(
    state: SettingsUi,
    actions: SettingsActions,
    version: String,
    modifier: Modifier = Modifier,
    notificationsEnabled: Boolean = true,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    lockAvailable: Boolean = true,
) {
    var pickingReminder by remember { mutableStateOf(false) }
    var pickingRelock by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize()) {
        SettingsList(
            state,
            actions,
            version,
            notificationsEnabled,
            lockAvailable,
            onPickRelock = { pickingRelock = true },
        ) { pickingReminder = true }
        // Floats over the list, so a bar never changes the list's size or scroll; the gap starts at the bar's top.
        SnackbarHost(
            snackbarHostState,
            Modifier.align(Alignment.BottomCenter).padding(bottom = SnackbarGap + LocalBottomBarPadding.current),
        )
    }
    if (pickingReminder) {
        val initial = (state.reminderMinuteOfDay ?: DEFAULT_REMINDER_MINUTE).toLocalTime()
        TimePickerDialog(
            title = stringResource(R.string.settings_reminder_dialog_title),
            initial = initial,
            isAllowed = { true },
            onConfirm = {
                pickingReminder = false
                actions.onReminder(it.hour * MINUTES_PER_HOUR + it.minute)
            },
            onDismiss = { pickingReminder = false },
            onOff = {
                pickingReminder = false
                actions.onReminder(null)
            },
        )
    }
    if (pickingRelock) {
        RelockDialog(
            selected = state.relockAfter,
            onSelect = {
                pickingRelock = false
                actions.onRelockAfter(it)
            },
            onDismiss = { pickingRelock = false },
        )
    }
}

@Suppress("LongParameterList") // The list's state, each piece from a different source.
@Composable
private fun SettingsList(
    state: SettingsUi,
    actions: SettingsActions,
    version: String,
    notificationsEnabled: Boolean,
    lockAvailable: Boolean,
    onPickRelock: () -> Unit,
    onPickReminder: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settingsList"),
        // The bottom padding clears the + button and the bar, which the content draws under.
        contentPadding = PaddingValues(bottom = tabBottomPadding(Spacing.Md)),
    ) {
        item {
            Text(
                text = stringResource(R.string.nav_settings),
                style = DaylineType.tabTitle,
                modifier =
                    Modifier
                        .padding(horizontal = Spacing.Md)
                        .padding(top = Spacing.Md)
                        .testTag("tabTitle")
                        .semantics { heading() },
            )
        }
        item { SectionLabel(R.string.settings_section_reminder) }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_reminder)) },
                supportingContent = { Text(reminderLabel(state.reminderMinuteOfDay)) },
                modifier = Modifier.testTag("reminderRow").clickable(role = Role.Button, onClick = onPickReminder),
            )
        }
        if (reminderNotificationsOff(state.reminderMinuteOfDay, notificationsEnabled)) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_notifications_off)) },
                    supportingContent = { Text(stringResource(R.string.settings_notifications_off_hint)) },
                    modifier =
                        Modifier
                            .testTag("notificationsOffRow")
                            .clickable(role = Role.Button, onClick = actions.onOpenNotificationSettings),
                )
            }
        }
        item { SectionLabel(R.string.settings_section_appearance) }
        item {
            DropdownRow(
                title = R.string.settings_theme_mode,
                options = ThemeMode.entries,
                selected = state.themeMode,
                label = { stringResource(themeLabel(it)) },
                onSelect = actions.onThemeMode,
                tag = "themeMode",
            )
        }
        item {
            DropdownRow(
                title = R.string.settings_color_theme,
                options = state.colorThemes,
                selected = state.colorTheme,
                label = { stringResource(colorLabel(it)) },
                onSelect = actions.onColorTheme,
                tag = "colorTheme",
            )
        }
        item {
            DropdownRow(
                title = R.string.settings_timeline_order,
                options = TimelineOrder.entries,
                selected = state.timelineOrder,
                label = { stringResource(orderLabel(it)) },
                onSelect = actions.onTimelineOrder,
                tag = "timelineOrder",
            )
        }
        item {
            DropdownRow(
                title = R.string.settings_week_start,
                options = WeekStart.entries,
                selected = state.weekStart,
                label = { stringResource(weekStartLabel(it)) },
                onSelect = actions.onWeekStart,
                tag = "weekStart",
            )
        }
        item { SectionLabel(R.string.settings_section_privacy) }
        item { AppLockRow(on = state.lockEnabled && lockAvailable, available = lockAvailable, actions.onLockEnabled) }
        if (state.lockEnabled && lockAvailable) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_relock_after)) },
                    supportingContent = { Text(stringResource(relockLabel(state.relockAfter))) },
                    modifier = Modifier.testTag("relockRow").clickable(role = Role.Button, onClick = onPickRelock),
                )
            }
        }
        item { SectionLabel(R.string.settings_section_data) }
        item {
            ActionRow(R.string.settings_import, R.string.settings_import_hint, "importRow", actions.onImport)
        }
        item {
            ActionRow(R.string.settings_export, R.string.settings_export_hint, "exportRow", actions.onExport)
        }
        item { SectionLabel(R.string.settings_section_about) }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_version)) },
                supportingContent = { Text(version) },
                modifier = Modifier.testTag("versionRow"),
            )
        }
        actions.onSendTestReminder?.let { send ->
            item {
                ActionRow(
                    R.string.settings_test_reminder,
                    R.string.settings_test_reminder_hint,
                    "testReminderRow",
                    send,
                )
            }
        }
    }
}

/**
 * The app lock's switch. Without a screen lock on the phone it cannot work: it shows off, cannot be turned on, and
 * says why. Turning it on only changes the setting; it never asks for the screen lock here.
 */
@Composable
private fun AppLockRow(
    on: Boolean,
    available: Boolean,
    onChange: (Boolean) -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_app_lock)) },
        supportingContent = {
            Text(
                stringResource(
                    if (available) R.string.settings_app_lock_hint else R.string.settings_app_lock_unavailable,
                ),
            )
        },
        trailingContent = { Switch(checked = on, onCheckedChange = null, enabled = available) },
        modifier =
            Modifier
                .testTag("appLockRow")
                .toggleable(value = on, enabled = available, role = Role.Switch, onValueChange = onChange),
    )
}

/** The re-lock period: one choice of the four, picked with a tap. */
@Composable
private fun RelockDialog(
    selected: RelockAfter,
    onSelect: (RelockAfter) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.settings_relock_after)) },
        text = {
            Column(Modifier.selectableGroup()) {
                RelockAfter.entries.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = option == selected,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option) },
                                ).padding(vertical = Spacing.Sm),
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(stringResource(relockLabel(option)), Modifier.padding(start = Spacing.Md))
                    }
                }
            }
        },
        modifier = Modifier.testTag("relockDialog"),
    )
}

private fun relockLabel(value: RelockAfter) =
    when (value) {
        RelockAfter.IMMEDIATELY -> R.string.settings_relock_immediately
        RelockAfter.FIVE_MINUTES -> R.string.settings_relock_five_minutes
        RelockAfter.FIFTEEN_MINUTES -> R.string.settings_relock_fifteen_minutes
        RelockAfter.APP_RESTART -> R.string.settings_relock_app_restart
    }

private fun Int.toLocalTime(): LocalTime = LocalTime.of(this / MINUTES_PER_HOUR, this % MINUTES_PER_HOUR)

@Composable
private fun reminderLabel(minute: Int?): String =
    if (minute == null) {
        stringResource(R.string.settings_reminder_off)
    } else {
        remember(minute) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(minute.toLocalTime()) }
    }

@Composable
private fun SectionLabel(label: Int) {
    Text(
        text = stringResource(label),
        style = DaylineType.sectionLabel,
        color = MaterialTheme.colorScheme.primary,
        modifier =
            Modifier
                .padding(horizontal = Spacing.Md)
                .padding(top = Spacing.Lg, bottom = Spacing.Xs)
                .semantics { heading() },
    )
}

@Composable
private fun ActionRow(
    title: Int,
    hint: Int,
    tag: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(hint)) },
        modifier = Modifier.testTag(tag).clickable(role = Role.Button, onClick = onClick),
    )
}

/** A row with the setting's name and its current value; tapping it opens a menu of the options, one checked. */
@Suppress("UnstableCollections") // A handful of options.
@Composable
private fun <T> DropdownRow(
    title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    tag: String,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(stringResource(title)) },
            supportingContent = { Text(label(selected)) },
            trailingContent = {
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.testTag("${tag}Arrow"))
            },
            modifier = Modifier.testTag(tag).clickable(role = Role.DropdownList) { open = true },
        )
        // In line with the row's text (the ListItem's own start padding is 16 dp), just below the row.
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(Spacing.Md, 0.dp),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    trailingIcon = {
                        if (option == selected) Icon(Icons.Filled.Check, contentDescription = null)
                    },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

private fun themeLabel(mode: ThemeMode) =
    when (mode) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    }

private fun colorLabel(theme: ColorTheme) =
    when (theme) {
        ColorTheme.WALLPAPER -> R.string.settings_color_wallpaper
        ColorTheme.DAYLINE -> R.string.settings_color_dayline
    }

private fun weekStartLabel(value: WeekStart) =
    when (value) {
        WeekStart.SYSTEM -> R.string.settings_week_start_system
        WeekStart.MONDAY -> R.string.settings_week_start_monday
        WeekStart.SUNDAY -> R.string.settings_week_start_sunday
    }

private fun orderLabel(order: TimelineOrder) =
    when (order) {
        TimelineOrder.OLDEST_FIRST -> R.string.settings_order_oldest
        TimelineOrder.NEWEST_FIRST -> R.string.settings_order_newest
    }
