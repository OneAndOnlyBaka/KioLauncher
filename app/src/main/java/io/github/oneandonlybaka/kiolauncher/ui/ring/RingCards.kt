// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.ring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat

/**
 * What is ringing right now, with large buttons: the alarm (snooze / off) and every timer that
 * has run out (stop / one more minute). Used inside the launcher and in the overlay above other apps.
 */
@Composable
fun RingCards(
    alarm: Alarm?,
    timers: List<KioTimer>,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit,
    onTimerStop: (String) -> Unit,
    onTimerPlus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.width(460.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (alarm != null) {
            RingCard(
                title = TimeFormat.text(alarm.hour, alarm.minute),
                subtitle = alarm.name.ifBlank { stringResource(R.string.alarm) },
                later = RingAction(stringResource(R.string.alarm_snooze, alarm.snoozeMinutes), onSnooze),
                off = RingAction(stringResource(R.string.alarm_off), onDismiss),
            )
        }
        for (timer in timers) {
            RingCard(
                title = timer.name.ifBlank { stringResource(R.string.timer) },
                subtitle = stringResource(R.string.timer_finished),
                later = RingAction(stringResource(R.string.timer_plus_minute)) { onTimerPlus(timer.id) },
                off = RingAction(stringResource(R.string.timer_stop)) { onTimerStop(timer.id) },
            )
        }
    }
}

/** One of the two buttons of a card: what it says and what it does. */
private class RingAction(val label: String, val onClick: () -> Unit)

/** [later] puts the ringing off, [off] ends it; the one that ends it stands out. */
@Composable
private fun RingCard(title: String, subtitle: String, later: RingAction, off: RingAction) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 56.sp),
            )
            Text(subtitle, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = later.onClick, modifier = Modifier.weight(1f).heightIn(min = 76.dp)) {
                    RingLabel(later.label)
                }
                Button(onClick = off.onClick, modifier = Modifier.weight(1f).heightIn(min = 76.dp)) {
                    RingLabel(off.label)
                }
            }
        }
    }
}

/** One line that shrinks before it wraps: "Snooze 9 min" is long in some languages and the card is narrow. */
@Composable
private fun RingLabel(text: String) {
    val style = MaterialTheme.typography.titleLarge
    Text(text, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = style.fontSize))
}
