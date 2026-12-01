package com.dayline.app.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dayline.app.BuildConfig
import com.dayline.app.R
import com.dayline.app.services
import com.dayline.app.ui.common.TimePickerDialog
import com.dayline.app.ui.navigation.tabBottomPadding
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Placeholder, until the owner supplies the real link. The app makes no network calls: the row only hands this
 * address to the user's browser.
 */
const val DONATE_URL = "https://example.com/donate"

private const val MINUTES_PER_HOUR = 60
private const val DEFAULT_REMINDER_MINUTE = 20 * MINUTES_PER_HOUR

/** What the Settings screen can ask for. */
data class SettingsActions(
    val onReminder: (Int?) -> Unit,
    val onThemeMode: (ThemeMode) -> Unit,
    val onColorTheme: (ColorTheme) -> Unit,
    val onTimelineOrder: (TimelineOrder) -> Unit,
    val onImport: () -> Unit,
    val onExport: () -> Unit,
    val onDonate: () -> Unit,
    val onOpenNotificationSettings: () -> Unit = {},
)

/** Whether to warn that the reminder cannot show: it is set, but the app's notifications are off. */
fun reminderNotificationsOff(
    minute: Int?,
    notificationsEnabled: Boolean,
): Boolean = minute != null && !notificationsEnabled

/** Settings tab: wires [SettingsViewModel] to [SettingsContent]. */
@Composable
fun SettingsRoute(
    onOpenImport: () -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel =
        viewModel(
            factory =
                LocalContext.current.services.let {
                    SettingsViewModel.factory(it.settingsStore, it.reminderScheduler)
                },
        ),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openImport by rememberUpdatedState(onOpenImport)
    val openExport by rememberUpdatedState(onOpenExport)
    LaunchedEffect(viewModel) {
        viewModel.events.collect {
            when (it) {
                SettingsEvent.OpenExport -> openExport()
                SettingsEvent.OpenImport -> openImport()
            }
        }
    }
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
                onImport = viewModel::openImport,
                onExport = viewModel::export,
                onDonate = { context.openDonateLink() },
                onOpenNotificationSettings = { context.openNotificationSettings() },
            )
        }
    // Read again on resume: the user may turn notifications on in the system settings and come back.
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    LifecycleResumeEffect(Unit) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    SettingsContent(state, actions, BuildConfig.VERSION_NAME, modifier, notificationsEnabled)
}

private fun Context.openNotificationSettings() {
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

private fun Context.openDonateLink() {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, DONATE_URL.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.settings_donate_unavailable, Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun SettingsContent(
    state: SettingsUi,
    actions: SettingsActions,
    version: String,
    modifier: Modifier = Modifier,
    notificationsEnabled: Boolean = true,
) {
    var pickingReminder by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("settingsList"),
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
                modifier = Modifier.testTag("reminderRow").clickable(role = Role.Button) { pickingReminder = true },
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
            OptionGroup(
                title = R.string.settings_theme_mode,
                options = ThemeMode.entries,
                selected = state.themeMode,
                label = { stringResource(themeLabel(it)) },
                onSelect = actions.onThemeMode,
                tag = "themeMode",
            )
        }
        item {
            OptionGroup(
                title = R.string.settings_color_theme,
                options = state.colorThemes,
                selected = state.colorTheme,
                label = { stringResource(colorLabel(it)) },
                onSelect = actions.onColorTheme,
                tag = "colorTheme",
            )
        }
        item {
            OptionGroup(
                title = R.string.settings_timeline_order,
                options = TimelineOrder.entries,
                selected = state.timelineOrder,
                label = { stringResource(orderLabel(it)) },
                onSelect = actions.onTimelineOrder,
                tag = "timelineOrder",
            )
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
        item {
            ActionRow(R.string.settings_donate, R.string.settings_donate_hint, "donateRow", actions.onDonate)
        }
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

/** A titled group of radio rows: exactly one option is selected. */
@Suppress("UnstableCollections") // A handful of options.
@Composable
private fun <T> OptionGroup(
    title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    tag: String,
) {
    Column {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = Spacing.Md).padding(top = Spacing.Sm, bottom = Spacing.Xs),
        )
        Column(Modifier.selectableGroup().testTag(tag)) {
            options.forEach { option ->
                ListItem(
                    headlineContent = { Text(label(option)) },
                    leadingContent = { RadioButton(selected = option == selected, onClick = null) },
                    modifier = Modifier.selectable(option == selected, role = Role.RadioButton) { onSelect(option) },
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

private fun orderLabel(order: TimelineOrder) =
    when (order) {
        TimelineOrder.OLDEST_FIRST -> R.string.settings_order_oldest
        TimelineOrder.NEWEST_FIRST -> R.string.settings_order_newest
    }
