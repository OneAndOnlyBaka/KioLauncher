// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerCenter
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson

private const val MINUTE_MS = 60_000L

/** Lengths in minutes that start a timer with one tap. */
private val QUICK_MINUTES = listOf(1, 5, 10, 15, 30)

/** The longest timer that can be typed in: a day. */
private const val MAX_CUSTOM_MINUTES = 24 * 60
private const val MAX_CUSTOM_DIGITS = 4

/** The form for a new timer, and below it the timers that run, the one that ends first on top. */
@Composable
internal fun TimerList(timers: List<KioTimer>, now: Long, center: TimerCenter, sleep: SleepTimer, modifier: Modifier = Modifier) {
    ToolsColumn(modifier) {
        Text(stringResource(R.string.timers), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        NewTimer(onStart = { name, minutes -> center.set(null, name, minutes * MINUTE_MS) })
        for (timer in timers.sortedBy { it.left(now) }) {
            TimerRow(
                timer = timer,
                now = now,
                onPause = { center.pause(timer.id) },
                onResume = { center.resume(timer.id) },
                onPlus = { center.add(timer.id, MINUTE_MS) },
                onCancel = { center.cancel(timer.id) },
            )
        }
        SleepTimerCard(sleep, now)
    }
}

@Composable
private fun NewTimer(onStart: (name: String, minutes: Int) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf("") }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(KioTimer.MAX_NAME) },
                singleLine = true,
                label = { Text(stringResource(R.string.timer_name)) },
                modifier = Modifier.fillMaxWidth(),
            )
            QuickTimerButtons(onStart = {
                onStart(name.trim(), it)
                name = ""
            })
            CustomTimerRow(minutes = minutes, onMinutes = { minutes = it }, onStart = {
                onStart(name.trim(), it)
                name = ""
                minutes = ""
            })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickTimerButtons(onStart: (minutes: Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (quick in QUICK_MINUTES) {
            FilledTonalButton(onClick = { onStart(quick) }, modifier = Modifier.heightIn(min = 60.dp)) {
                Text(stringResource(R.string.timer_minutes, quick), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** A field for a length of one's own choosing and the button that starts it. */
@Composable
private fun CustomTimerRow(minutes: String, onMinutes: (String) -> Unit, onStart: (minutes: Int) -> Unit) {
    val custom = minutes.trim().toIntOrNull()?.takeIf { it in 1..MAX_CUSTOM_MINUTES }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = minutes,
            onValueChange = { onMinutes(it.filter(Char::isDigit).take(MAX_CUSTOM_DIGITS)) },
            singleLine = true,
            label = { Text(stringResource(R.string.timer_custom_minutes)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Button(
            enabled = custom != null,
            onClick = { if (custom != null) onStart(custom) },
            modifier = Modifier.heightIn(min = 60.dp),
        ) { Text(stringResource(R.string.timer_start), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun TimerRow(timer: KioTimer, now: Long, onPause: () -> Unit, onResume: () -> Unit, onPlus: () -> Unit, onCancel: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // Time and name on lines of their own: beside the buttons a long name left no room for the time.
            TimerTimeAndName(timer, now, Modifier.weight(1f))
            if (!timer.ringing) {
                TimerRowButton(if (timer.paused) R.string.timer_resume else R.string.timer_pause, if (timer.paused) onResume else onPause)
            }
            TimerRowButton(R.string.timer_plus_minute, onPlus)
            TimerRowButton(if (timer.ringing) R.string.timer_stop else R.string.timer_cancel, onCancel)
        }
    }
}

@Composable
private fun TimerTimeAndName(timer: KioTimer, now: Long, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            TimerJson.clock(timer.left(now)),
            fontSize = 26.sp,
            color = if (timer.ringing) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            // "(paused)" goes in front, where a long name cannot push it out.
            (if (timer.paused) stringResource(R.string.timer_paused_label, "", "").trim() + " " else "") +
                timer.name.ifBlank { stringResource(R.string.timer) },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TimerRowButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(label), style = MaterialTheme.typography.titleMedium) }
}
