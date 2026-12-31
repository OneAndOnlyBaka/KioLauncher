// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.ring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.ui.CardAction
import io.github.oneandonlybaka.kiolauncher.ui.CardButtons
import io.github.oneandonlybaka.kiolauncher.ui.CardText
import io.github.oneandonlybaka.kiolauncher.ui.cardPadding
import io.github.oneandonlybaka.kiolauncher.ui.cardSpacing
import io.github.oneandonlybaka.kiolauncher.ui.lowDisplay
import io.github.oneandonlybaka.kiolauncher.ui.TileLook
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
    Column(modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (alarm != null) {
            RingCard(
                of = alarm.id,
                title = TimeFormat.text(alarm.hour, alarm.minute),
                subtitle = alarm.name.ifBlank { stringResource(R.string.alarm) },
                later = CardAction("later", stringResource(R.string.alarm_snooze, alarm.snoozeMinutes), "mdi:alarm-snooze", onClick = onSnooze),
                off = CardAction("off", stringResource(R.string.alarm_off), "mdi:alarm-off", TileLook.Prominent, onClick = onDismiss),
            )
        }
        for (timer in timers) {
            RingCard(
                of = timer.id,
                title = timer.name.ifBlank { stringResource(R.string.timer) },
                subtitle = stringResource(R.string.timer_finished),
                later = CardAction("later", stringResource(R.string.timer_plus_minute), "mdi:timer-plus-outline") { onTimerPlus(timer.id) },
                off = CardAction("off", stringResource(R.string.timer_stop), "mdi:timer-off-outline", TileLook.Prominent) { onTimerStop(timer.id) },
            )
        }
    }
}

/** [later] puts the ringing off, [off] ends it; the one that ends it stands out. */
@Composable
private fun RingCard(of: String, title: String, subtitle: String, later: CardAction, off: CardAction) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (lowDisplay()) {
            LowRingCard(of, title, subtitle, later, off)
            return@Surface
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 56.sp),
            )
            Text(subtitle, style = CardText.state, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CardButtons(listOf(later, off), of = of, Modifier.padding(top = 12.dp))
        }
    }
}

/** With everything it says in one line, so that it has room below a call. */
@Composable
private fun LowRingCard(of: Any, title: String, subtitle: String, later: CardAction, off: CardAction) {
    Column(Modifier.padding(cardPadding()), verticalArrangement = Arrangement.spacedBy(cardSpacing())) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, Modifier.weight(1f, fill = false), style = CardText.name, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = CardText.state, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CardButtons(listOf(later, off), of = of)
    }
}
