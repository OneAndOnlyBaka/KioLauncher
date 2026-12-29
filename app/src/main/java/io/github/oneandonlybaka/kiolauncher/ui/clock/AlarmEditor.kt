// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmMusic
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSchedule
import io.github.oneandonlybaka.kiolauncher.alarm.Tone
import io.github.oneandonlybaka.kiolauncher.music.MusicLibrary
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as DayNameStyle
import java.util.Locale

private const val HOURS = 24
private const val MINUTES = 60

/** What the buttons "−5" and "+5" add to the minutes. */
private const val MINUTE_JUMP = 5
private const val VOLUME_STEP = 5
private const val MAX_VOLUME = 100
private const val MIN_SNOOZE = 1

/** Changes the alarm being edited: gets it as it is now and returns what it becomes. */
private typealias AlarmEdit = ((Alarm) -> Alarm) -> Unit

/**
 * The alarm as it is stored: without a date that is no longer needed or already over, which would
 * keep the alarm from ringing, and without a day left out or a pause where the alarm does not repeat.
 */
internal fun Alarm.readyToSave(now: Instant, zone: ZoneId): Alarm {
    val keptDate = date?.takeIf { !repeating && AlarmSchedule.next(copy(enabled = true), now, zone) != null }
    return copy(date = keptDate, skip = skip?.takeIf { repeating }, pause = pause?.takeIf { repeating })
}

/**
 * The day a one-off alarm without a date rings on, if it is set at [now]. Asked of the schedule and not read off
 * the clock: in the hour that comes twice, a time the clock still has ahead may be over already.
 */
internal fun Alarm.dayWithoutDate(now: Instant, zone: ZoneId): LocalDate =
    AlarmSchedule.next(copy(enabled = true, days = emptySet(), date = null), now, zone)!!.toLocalDate()

/** The day a repeating alarm rings on next, whether or not that day is left out; null if it does not repeat. */
internal fun Alarm.nextRepeatDay(now: Instant, zone: ZoneId): LocalDate? =
    if (repeating) AlarmSchedule.next(copy(enabled = true, skip = null), now, zone)?.toLocalDate() else null

/** One alarm with everything that can be set on it. Covers the screen it is placed in. */
@Composable
internal fun AlarmEditor(
    initial: Alarm,
    isNew: Boolean,
    tones: List<Tone>,
    music: MusicLibrary,
    onSave: (Alarm) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    var alarm by remember { mutableStateOf(initial) }
    var pickTone by remember { mutableStateOf(false) }
    var pickMusic by remember { mutableStateOf(false) }
    val edit: AlarmEdit = { alarm = it(alarm) }
    val now = Instant.now()
    val zone = ZoneId.systemDefault()
    val autoDate = alarm.dayWithoutDate(now, zone)
    val nextRepeat = alarm.nextRepeatDay(now, zone)

    CoveringPage {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 40.dp, vertical = 16.dp)
                .widthIn(max = 900.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            EditorTitle(isNew = isNew, onDelete = onDelete, onCancel = onCancel, onSave = { onSave(alarm.readyToSave(Instant.now(), ZoneId.systemDefault())) })
            TimeSteppers(alarm, edit)
            OutlinedTextField(
                value = alarm.name,
                onValueChange = { name -> edit { it.copy(name = name.take(Alarm.MAX_NAME)) } },
                singleLine = true,
                label = { Text(stringResource(R.string.alarm_name)) },
                modifier = Modifier.width(480.dp),
            )
            DayChips(alarm, edit)
            if (!alarm.repeating) {
                OneOffDateRow(alarm, autoDate, edit)
            } else if (nextRepeat != null) {
                SkipNextRow(alarm, nextRepeat, edit)
            }
            alarm.pause?.takeIf { alarm.repeating }?.let { pause ->
                LabelledRow(pauseText(pause)) {
                    OutlinedButton(onClick = { edit { it.copy(pause = null) } }) {
                        Text(stringResource(R.string.alarm_pause_end), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            MusicRows(alarm, onPick = { pickMusic = true }, edit = edit)
            LabelledRow(stringResource(if (alarm.music != null) R.string.alarm_tone_fallback else R.string.alarm_tone)) {
                OutlinedButton(onClick = { pickTone = true }) { Text(toneTitle(alarm.tone, tones), style = MaterialTheme.typography.titleMedium) }
            }
            SnoozeRow(alarm, edit)
            InsistRow(alarm, edit)
            Spacer(Modifier.padding(8.dp))
        }
        if (pickTone) {
            BackHandler { pickTone = false }
            TonePicker(current = alarm.tone, tones = tones, onPick = { tone ->
                edit { it.copy(tone = tone) }
                pickTone = false
            }, onCancel = { pickTone = false })
        }
        if (pickMusic) {
            BackHandler { pickMusic = false }
            MusicPicker(current = alarm.music, library = music, onPick = { picked ->
                edit { it.copy(music = picked) }
                pickMusic = false
            }, onCancel = { pickMusic = false })
        }
    }
}

@Composable
private fun EditorTitle(isNew: Boolean, onDelete: () -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (isNew) R.string.alarm_new else R.string.alarm_edit),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (!isNew) {
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.alarm_delete), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium) }
        Button(onClick = onSave) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
    }
}

/** Hours and minutes, each with buttons for one up and one down. */
@Composable
private fun TimeSteppers(alarm: Alarm, edit: AlarmEdit) {
    fun plusMinutes(minutes: Int): () -> Unit = { edit { it.copy(minute = (it.minute + minutes + MINUTES) % MINUTES) } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stepper(
            "%02d".format(Locale.ROOT, alarm.hour), big = true,
            onMinus = { edit { it.copy(hour = (it.hour + HOURS - 1) % HOURS) } },
            onPlus = { edit { it.copy(hour = (it.hour + 1) % HOURS) } },
        )
        Text(":", fontSize = 56.sp, fontWeight = FontWeight.Light, color = MaterialTheme.colorScheme.onSurface)
        Stepper(
            "%02d".format(Locale.ROOT, alarm.minute), big = true,
            onMinus = plusMinutes(-1),
            onPlus = plusMinutes(1),
            onMinusMore = plusMinutes(-MINUTE_JUMP),
            onPlusMore = plusMinutes(MINUTE_JUMP),
        )
        // The time is set on a day of 24 hours; where 12 are in use, it is said that way beside it.
        if (!TimeFormat.is24) {
            Text(
                "= " + TimeFormat.text(alarm.hour, alarm.minute),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The days of the week the alarm repeats on; none chosen makes it a one-off alarm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayChips(alarm: Alarm, edit: AlarmEdit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (day in DayOfWeek.entries.sortedBy(::weekPlace)) {
            FilterChip(
                selected = day in alarm.days,
                onClick = { edit { it.copy(days = if (day in it.days) it.days - day else it.days + day) } },
                label = {
                    Text(
                        day.getDisplayName(DayNameStyle.SHORT, TimeFormat.locale),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                    )
                },
            )
        }
    }
}

/** The day a one-off alarm rings on; [autoDate] is the day it would ring on by itself. */
@Composable
private fun OneOffDateRow(alarm: Alarm, autoDate: LocalDate, edit: AlarmEdit) {
    LabelledRow(stringResource(R.string.alarm_once_on)) {
        val shown = alarm.date?.takeIf { !it.isBefore(autoDate) } ?: autoDate
        Stepper(
            shown.format(alarmDayDate),
            onMinus = { edit { it.copy(date = shown.minusDays(1).takeIf { earlier -> earlier.isAfter(autoDate) }) } },
            onPlus = { edit { it.copy(date = shown.plusDays(1)) } },
        )
    }
}

/** The switch that leaves out the next ringing of a repeating alarm. */
@Composable
private fun SkipNextRow(alarm: Alarm, nextRepeat: LocalDate, edit: AlarmEdit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Switch(checked = alarm.skip != null, onCheckedChange = { skip -> edit { it.copy(skip = if (skip) nextRepeat else null) } })
        Text(
            stringResource(R.string.alarm_skip_next, (alarm.skip ?: nextRepeat).format(alarmDayDate)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** What Music Assistant plays for the alarm and, if something is chosen, how loud and in which order. */
@Composable
private fun MusicRows(alarm: Alarm, onPick: () -> Unit, edit: AlarmEdit) {
    LabelledRow(stringResource(R.string.alarm_music)) {
        OutlinedButton(onClick = onPick) {
            Text(alarm.music?.name ?: stringResource(R.string.alarm_music_none), style = MaterialTheme.typography.titleMedium)
        }
        if (alarm.music != null) {
            TextButton(onClick = { edit { it.copy(music = null) } }) { Text(stringResource(R.string.alarm_music_remove), style = MaterialTheme.typography.titleMedium) }
        }
    }
    if (alarm.music != null) {
        LabelledRow(stringResource(R.string.alarm_music_volume)) {
            Stepper(
                "${alarm.musicVolume} %",
                onMinus = { edit { it.copy(musicVolume = (it.musicVolume - VOLUME_STEP).coerceAtLeast(Alarm.MIN_MUSIC_VOLUME)) } },
                onPlus = { edit { it.copy(musicVolume = (it.musicVolume + VOLUME_STEP).coerceAtMost(MAX_VOLUME)) } },
            )
            if (alarm.music.type == AlarmMusic.PLAYLIST) {
                Switch(checked = alarm.shuffle, onCheckedChange = { shuffle -> edit { it.copy(shuffle = shuffle) } })
                Text(stringResource(R.string.alarm_music_shuffle), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun SnoozeRow(alarm: Alarm, edit: AlarmEdit) {
    LabelledRow(stringResource(R.string.alarm_snooze_length)) {
        Stepper(
            stringResource(R.string.timer_minutes, alarm.snoozeMinutes),
            onMinus = { edit { it.copy(snoozeMinutes = (it.snoozeMinutes - 1).coerceAtLeast(MIN_SNOOZE)) } },
            onPlus = { edit { it.copy(snoozeMinutes = (it.snoozeMinutes + 1).coerceAtMost(Alarm.MAX_SNOOZE)) } },
        )
    }
}

/** Whether the alarm goes on until somebody answers it. */
@Composable
private fun InsistRow(alarm: Alarm, edit: AlarmEdit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Switch(checked = alarm.insist, onCheckedChange = { insist -> edit { it.copy(insist = insist) } })
        Column {
            Text(stringResource(R.string.alarm_insist), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.alarm_insist_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A setting on one line: what it is, and behind it what sets it. */
@Composable
internal fun LabelledRow(label: String, content: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

/** A value between a button for less and one for more; [onMinusMore] and [onPlusMore] add buttons for steps of [jump]. */
@Composable
internal fun Stepper(
    text: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    big: Boolean = false,
    jump: Int = MINUTE_JUMP,
    onMinusMore: (() -> Unit)? = null,
    onPlusMore: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        onMinusMore?.let { StepButton("−$jump", MaterialTheme.typography.titleMedium, it) }
        StepButton("−", MaterialTheme.typography.titleLarge, onMinus)
        Text(
            text,
            fontSize = if (big) 56.sp else 22.sp,
            fontWeight = if (big) FontWeight.Light else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        StepButton("+", MaterialTheme.typography.titleLarge, onPlus)
        onPlusMore?.let { StepButton("+$jump", MaterialTheme.typography.titleMedium, it) }
    }
}

@Composable
private fun StepButton(sign: String, style: TextStyle, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.heightIn(min = 56.dp)) { Text(sign, style = style) }
}
