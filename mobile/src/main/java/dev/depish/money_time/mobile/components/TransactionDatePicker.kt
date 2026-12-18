package dev.depish.money_time.mobile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import dev.depish.money_time.format.formatPeriod
import dev.depish.money_time.search.JournalPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDatePicker(timestamp: Long, onChange: (Long) -> Unit, enabled: Boolean = true) {
    val zone = ZoneId.systemDefault()
    val current = Instant.ofEpochMilli(timestamp).atZone(zone)
    val selected = current.toLocalDate()
    val today = LocalDate.now(zone)
    val choices = listOf(today.minusDays(1) to "Вчера", today to "Сегодня", today.plusDays(1) to "Завтра")
    var showCalendar by rememberSaveable { mutableStateOf(false) }

    fun pick(date: LocalDate) {
        onChange(current.with(date).toInstant().toEpochMilli())
    }

    Column {
        if (choices.none { (date, _) -> date == selected }) {
            Text(
                text = formatPeriod(JournalPeriod(selected, selected), today),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (date, label) ->
                FilterChip(
                    selected = selected == date,
                    onClick = { pick(date) },
                    enabled = enabled,
                    label = { Text(label) },
                )
            }
            IconButton(onClick = { showCalendar = true }, enabled = enabled) {
                Icon(Icons.Filled.DateRange, contentDescription = "Выбрать дату в календаре")
            }
        }
    }

    if (showCalendar && enabled) {
        // The Material picker uses UTC midnights. The operation retains local time.
        val state = rememberDatePickerState(
            initialSelectedDateMillis = selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { pick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    showCalendar = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showCalendar = false }) { Text("Отмена") } },
        ) {
            DatePicker(state = state)
        }
    }
}
