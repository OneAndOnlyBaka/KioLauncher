// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.mqtt.MqttStatus
import io.github.oneandonlybaka.kiolauncher.ui.clock.TimeFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

private const val MINUTE_MS = 60_000L

/** How long after the full minute the clock looks again, so that the minute has surely turned. */
private const val AFTER_THE_MINUTE_MS = 50L

/** The line above the tiles: time and date, what [status] has to say, and the ways to the other pages. */
@Composable
internal fun TopBar(
    editing: Boolean,
    mqttStatus: MqttStatus,
    onEditMode: (Boolean) -> Unit,
    onSettings: () -> Unit,
    onRest: () -> Unit,
    onClock: () -> Unit,
    onDashboard: () -> Unit,
    onPhone: (() -> Unit)?,
    status: @Composable () -> Unit,
) {
    val now by rememberMinute()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The clock keeps its width whatever else wants room in this row.
        TimeAndDate(now)
        // Timers, next alarm and the assistant: whatever fits between clock and buttons (see [EndFitRow]).
        Box(Modifier.weight(1f).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
            if (!editing) status()
        }
        if (!editing) {
            PageButtons(mqttStatus = mqttStatus, onPhone = onPhone, onDashboard = onDashboard, onRest = onRest, onClock = onClock, onSettings = onSettings)
        }
        BarButton(if (editing) R.string.done else R.string.edit) { onEditMode(!editing) }
    }
}

/** The time of day, renewed at every full minute. */
@Composable
private fun rememberMinute(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val t = LocalDateTime.now()
        value = t
        delay(MINUTE_MS - (t.second * 1000L + t.nano / 1_000_000L) + AFTER_THE_MINUTE_MS)
    }
}

@Composable
private fun TimeAndDate(now: LocalDateTime) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                TimeFormat.digits(now.hour, now.minute),
                fontSize = 44.sp,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.alignByBaseline(),
            )
            // "AM" or "PM" small beside it, so that twelve hours cost the row little room.
            val half = TimeFormat.suffix(now.hour)
            if (half.isNotEmpty()) {
                Text(
                    half,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Text(
            now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(TimeFormat.locale)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.runningOnBeyondItsWidth(),
        )
    }
}

/**
 * Takes no width of its own and lets the text run on past it. So the date runs on below what
 * stands beside the time: only the time takes room from that row.
 */
private fun Modifier.runningOnBeyondItsWidth(): Modifier = layout { measurable, constraints ->
    val text = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    // Towards the end of the line: to the right, or to the left where writing runs from the right.
    val rtl = layoutDirection == LayoutDirection.Rtl
    layout(0, text.height) { text.place(if (rtl) -text.width else 0, 0) }
}

/** The warning about the broker and the buttons to the other pages; left out while tiles are being arranged. */
@Composable
private fun PageButtons(
    mqttStatus: MqttStatus,
    onPhone: (() -> Unit)?,
    onDashboard: () -> Unit,
    onRest: () -> Unit,
    onClock: () -> Unit,
    onSettings: () -> Unit,
) {
    // Only worth a glance when something is wrong.
    if (mqttStatus is MqttStatus.Failed || mqttStatus == MqttStatus.Connecting || mqttStatus == MqttStatus.Unprotected) {
        Text(
            stringResource(R.string.mqtt_status_short_offline),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(end = 12.dp),
        )
    }
    if (onPhone != null) BarButton(R.string.phone_call, onPhone)
    // The dashboard is the page beside this one; the button saves knowing about the swipe.
    BarButton(R.string.dashboard, onDashboard)
    BarButton(R.string.show_clock, onRest)
    BarButton(R.string.alarm, onClock)
    BarButton(R.string.settings, onSettings)
}

@Composable
private fun BarButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    }
}
