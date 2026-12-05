package com.dayline.app.ui.common

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dayline.app.R
import com.dayline.app.ui.calendar.LocalWeekStart
import com.dayline.app.ui.settings.WeekStart
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

private fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toPickerDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/**
 * The locale with a "fw" (first day of week) keyword for Monday or Sunday, which `WeekFields` and Material's date
 * model honour; the locale itself when the phone decides.
 */
private fun Locale.withFirstDayOfWeek(weekStart: WeekStart): Locale {
    val keyword =
        when (weekStart) {
            WeekStart.SYSTEM -> return this
            WeekStart.MONDAY -> "mon"
            WeekStart.SUNDAY -> "sun"
        }
    return Locale
        .Builder()
        .setLocale(this)
        .setUnicodeLocaleKeyword("fw", keyword)
        .build()
}

/**
 * Like `rememberDatePickerState`, but for [locale]: that function always uses the phone's locale, while the
 * [DatePickerState] function takes one. The selection, the shown month and the mode survive a rotation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberDatePickerStateFor(
    locale: Locale,
    initialSelectedDateMillis: Long,
    selectableDates: SelectableDates,
): DatePickerState =
    rememberSaveable(
        locale,
        selectableDates,
        saver =
            Saver(
                save = { listOf(it.selectedDateMillis, it.displayedMonthMillis, it.displayMode == DisplayMode.Input) },
                restore = {
                    DatePickerState(
                        locale = locale,
                        initialSelectedDateMillis = it[0] as Long?,
                        initialDisplayedMonthMillis = it[1] as Long?,
                        initialDisplayMode = if (it[2] as Boolean) DisplayMode.Input else DisplayMode.Picker,
                        selectableDates = selectableDates,
                    )
                },
            ),
    ) { DatePickerState(locale, initialSelectedDateMillis, selectableDates = selectableDates) }

/**
 * Material 3 date picker that cannot select anything after [maxDate]. It takes its first day of the week from the
 * week start setting (see [withFirstDayOfWeek]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialog(
    initial: LocalDate,
    maxDate: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val weekStart = LocalWeekStart.current
    val phoneLocale = LocalConfiguration.current.locales[0]
    val locale = remember(weekStart, phoneLocale) { phoneLocale.withFirstDayOfWeek(weekStart) }
    val selectable =
        remember(maxDate) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !utcTimeMillis.toPickerDate().isAfter(maxDate)

                override fun isSelectableYear(year: Int) = year <= maxDate.year
            }
        }
    val state = rememberDatePickerStateFor(locale, initial.toPickerMillis(), selectable)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onConfirm(it.toPickerDate()) } },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.picker_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state)
    }
}

/**
 * Material 3 time picker in the user's 12 or 24-hour style. OK is disabled, with a message, while
 * [isAllowed] rejects the chosen time (for example a time later than now).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    title: String,
    initial: LocalTime,
    isAllowed: (LocalTime) -> Boolean,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
    /** When set, the dialog also offers an Off button (the daily reminder uses it). */
    onOff: (() -> Unit)? = null,
) {
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour)
    val picked = LocalTime.of(state.hour, state.minute)
    val allowed = isAllowed(picked)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(16.dp),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth())
                TimePicker(state)
                if (!allowed) {
                    Text(
                        text = stringResource(R.string.picker_future_time),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (onOff != null) {
                        TextButton(onClick = onOff) { Text(stringResource(R.string.picker_off)) }
                        Spacer(Modifier.weight(1f))
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = { onConfirm(picked) }, enabled = allowed) {
                        Text(stringResource(R.string.picker_ok))
                    }
                }
            }
        }
    }
}
