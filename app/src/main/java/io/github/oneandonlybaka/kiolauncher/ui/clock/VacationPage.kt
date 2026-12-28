// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmPause
import java.time.LocalDate

private const val WEEK = 7

/** The days of a vacation being set, and the alarms that stay silent on them. */
internal data class VacationDraft(val from: LocalDate, val until: LocalDate, val selected: Set<String>) {
    /** The first day moves by [days], but not into the past; it takes the last day along rather than pass it. */
    fun moveFrom(days: Long, today: LocalDate): VacationDraft {
        val moved = maxOf(from.plusDays(days), today)
        return copy(from = moved, until = maxOf(until, moved))
    }

    fun moveUntil(days: Long): VacationDraft = copy(until = maxOf(until.plusDays(days), from))

    fun toggle(id: String): VacationDraft = copy(selected = if (id in selected) selected - id else selected + id)

    companion object {
        /**
         * What the page starts with. During a vacation these are the alarms that are paused, so
         * that one set since stays out of it; otherwise all that are switched on. Where Home
         * Assistant gave them different days, it is the whole stretch.
         */
        fun of(alarms: List<Alarm>, today: LocalDate): VacationDraft {
            val paused = alarms.filter { it.pause != null && !it.pause.until.isBefore(today) }
            val pauses = paused.mapNotNull { it.pause }
            val from = maxOf(pauses.minOfOrNull { it.from ?: today } ?: today, today)
            return VacationDraft(
                from = from,
                until = pauses.maxOfOrNull { it.until } ?: from.plusDays(WEEK - 1L),
                selected = (paused.ifEmpty { alarms.filter { it.enabled } }).map { it.id }.toSet(),
            )
        }
    }
}

/** Pauses chosen alarms from one day to another. [alarms] are those that repeat. */
@Composable
internal fun VacationPage(alarms: List<Alarm>, onSave: (Set<String>, AlarmPause) -> Unit, onCancel: () -> Unit) {
    val today = LocalDate.now()
    var draft by remember { mutableStateOf(VacationDraft.of(alarms, today)) }
    fun save(ids: Set<String>) = onSave(ids, AlarmPause(draft.from, draft.until))

    CoveringPage {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 40.dp, vertical = 16.dp)
                .widthIn(max = 900.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            VacationTitle(
                onEnd = if (alarms.any { it.pause != null }) ({ save(emptySet()) }) else null,
                onCancel = onCancel,
                onSave = { save(draft.selected) },
            )
            LabelledRow(stringResource(R.string.vacation_first_day)) {
                DayStepper(draft.from) { draft = draft.moveFrom(it, today) }
            }
            LabelledRow(stringResource(R.string.vacation_last_day)) {
                DayStepper(draft.until) { draft = draft.moveUntil(it) }
            }
            Text(
                stringResource(R.string.vacation_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (alarm in alarms) {
                VacationAlarmRow(alarm, selected = alarm.id in draft.selected, onToggle = { draft = draft.toggle(alarm.id) })
            }
        }
    }
}

@Composable
private fun VacationTitle(onEnd: (() -> Unit)?, onCancel: () -> Unit, onSave: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.vacation),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        onEnd?.let {
            TextButton(onClick = it) { Text(stringResource(R.string.vacation_end), style = MaterialTheme.typography.titleMedium) }
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) }
        Button(onClick = onSave) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
    }
}

/** A day with buttons for one day and one week less or more. */
@Composable
private fun DayStepper(day: LocalDate, onMove: (Long) -> Unit) = Stepper(
    day.format(alarmDayDate),
    onMinus = { onMove(-1L) },
    onPlus = { onMove(1L) },
    jump = WEEK,
    onMinusMore = { onMove(-WEEK.toLong()) },
    onPlusMore = { onMove(WEEK.toLong()) },
)

@Composable
private fun VacationAlarmRow(alarm: Alarm, selected: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Switch(checked = selected, onCheckedChange = { onToggle() })
        Text(
            TimeFormat.text(alarm.hour, alarm.minute),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            listOf(alarm.name, daysText(alarm)).filter { it.isNotBlank() }.joinToString("  ·  "),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
