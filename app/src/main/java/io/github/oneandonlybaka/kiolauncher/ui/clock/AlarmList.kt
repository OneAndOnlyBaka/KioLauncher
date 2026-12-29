// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmPause
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSchedule
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private const val DAYS_IN_WEEK = 7

private val weekday: DateTimeFormatter get() = DateTimeFormatter.ofPattern("EEE", TimeFormat.locale)

/** Weekday, day and month in the order the system's language is used to. */
internal val alarmDayDate: DateTimeFormatter get() = TimeFormat.date("EEEdMMM", "EEE d. MMM")

/** Where a day stands in the week as the system's language counts it: Sunday first in some, Monday in others. */
internal fun weekPlace(day: DayOfWeek): Int = weekPlace(day, TimeFormat.locale)

internal fun weekPlace(day: DayOfWeek, locale: Locale): Int =
    (day.value - WeekFields.of(locale).firstDayOfWeek.value + DAYS_IN_WEEK) % DAYS_IN_WEEK

/** "Fri 06:30"; with the date where the weekday alone would be taken for the coming one. */
fun formatAlarmTime(at: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String =
    at.format(if (at.toLocalDate().isBefore(now.toLocalDate().plusDays(DAYS_IN_WEEK.toLong()))) weekday else alarmDayDate) + " " + TimeFormat.text(at.hour, at.minute)

/** The alarms with a button for a new one; a tap on an alarm opens it. */
@Composable
internal fun AlarmList(
    alarms: List<Alarm>,
    now: LocalDateTime,
    onNew: () -> Unit,
    onVacation: () -> Unit,
    onToggle: (Alarm, Boolean) -> Unit,
    onEdit: (Alarm) -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolsColumn(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.alarms),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (alarms.any { it.repeating }) {
                TextButton(onClick = onVacation) { Text(stringResource(R.string.vacation), style = MaterialTheme.typography.titleMedium) }
            }
            FilledTonalButton(onClick = onNew) { Text(stringResource(R.string.alarm_new), style = MaterialTheme.typography.titleMedium) }
        }
        if (alarms.isEmpty()) {
            Text(stringResource(R.string.alarms_none), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (alarm in alarms) {
            AlarmRow(alarm = alarm, now = now, onToggle = { onToggle(alarm, it) }, onClick = { onEdit(alarm) })
        }
    }
}

@Composable
internal fun daysText(alarm: Alarm): String = when {
    alarm.days.size == DAYS_IN_WEEK -> stringResource(R.string.alarm_daily)
    alarm.repeating -> alarm.days.sortedBy(::weekPlace).joinToString(" ") { it.getDisplayName(TextStyle.SHORT, TimeFormat.locale) }
    alarm.date != null -> alarm.date.format(alarmDayDate)
    else -> stringResource(R.string.alarm_once)
}

/** From when to when an alarm is paused. */
@Composable
internal fun pauseText(pause: AlarmPause): String {
    val until = pause.until.format(alarmDayDate)
    return pause.from?.let { stringResource(R.string.alarm_paused, it.format(alarmDayDate), until) }
        ?: stringResource(R.string.alarm_paused_until, until)
}

/** Name, days, next ringing, the day left out and the pause, as far as there is something to say. */
@Composable
private fun alarmSummary(alarm: Alarm, now: LocalDateTime): String {
    val next = AlarmSchedule.next(alarm, now)
    val parts = listOfNotNull(
        alarm.name.takeIf { it.isNotBlank() },
        daysText(alarm),
        next?.let { stringResource(R.string.alarm_next, formatAlarmTime(it, now)) },
        alarm.skip?.let { stringResource(R.string.alarm_skipped, it.format(alarmDayDate)) },
        alarm.pause?.takeIf { alarm.repeating }?.let { pauseText(it) },
    )
    return parts.joinToString("  ·  ")
}

@Composable
private fun AlarmRow(alarm: Alarm, now: LocalDateTime, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    TimeFormat.text(alarm.hour, alarm.minute),
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Light,
                    color = if (alarm.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(alarmSummary(alarm, now), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
        }
    }
}
