// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson

private val SLEEP_MINUTES = listOf(15, 30, 45, 60, 90)
private const val MORE_MINUTES = 15

/** Sets the sleep timer, or shows what is left of it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SleepTimerCard(timer: SleepTimer, now: Long) {
    val endsAt by timer.endsAt.collectAsState()
    Text(
        stringResource(R.string.sleep_timer),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 12.dp),
    )
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val end = endsAt
            if (end == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (minutes in SLEEP_MINUTES) {
                        FilledTonalButton(onClick = { timer.set(minutes) }, modifier = Modifier.heightIn(min = 60.dp)) {
                            Text(stringResource(R.string.timer_minutes, minutes), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(left(end, now), fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    TextButton(onClick = { timer.extend(MORE_MINUTES) }) {
                        Text("+" + stringResource(R.string.timer_minutes, MORE_MINUTES), style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(onClick = { timer.set(0) }) {
                        Text(stringResource(R.string.timer_cancel), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Text(stringResource(R.string.sleep_timer_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The time left of a running sleep timer, for the head line. Counts down by itself. */
@Composable
fun SleepTimerChip(endsAt: Long?) {
    if (endsAt == null) return
    val tick by rememberNow()
    val now = remember(tick) { System.currentTimeMillis() }
    Text(
        stringResource(R.string.sleep_timer_short) + "  " + left(endsAt, now),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

private fun left(endsAt: Long, now: Long): String = TimerJson.clock((endsAt - now).coerceAtLeast(0))
