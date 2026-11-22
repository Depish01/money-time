package dev.depish.money_time.mobile.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.depish.money_time.search.JournalPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Picks a range of whole days, used by the journal filter and the statistics. One tapped day is a
 * one-day period. Days after today cannot be picked: nothing has been booked there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodPickerDialog(
    initial: JournalPeriod?,
    onPicked: (JournalPeriod) -> Unit,
    onDismiss: () -> Unit,
) {
    // The picker works in UTC midnights, whatever the device's time zone.
    fun LocalDate.pickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.pickerDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

    val lastPickable = remember { LocalDate.now().pickerMillis() }
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.start?.pickerMillis(),
        initialSelectedEndDateMillis = initial?.endInclusive?.pickerMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= lastPickable
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val start = state.selectedStartDateMillis?.pickerDate()
                    if (start != null) {
                        val end = state.selectedEndDateMillis?.pickerDate() ?: start
                        onPicked(JournalPeriod(start, end))
                    }
                    onDismiss()
                },
            ) { Text("Готово") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    ) {
        DateRangePicker(
            state = state,
            title = { Text("Период", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            showModeToggle = true,
            modifier = Modifier.weight(1f),
        )
    }
}
