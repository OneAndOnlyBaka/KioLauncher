// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.home

import androidx.annotation.StringRes
import io.github.oneandonlybaka.kiolauncher.ui.clock.iconOutline
import io.github.oneandonlybaka.kiolauncher.ui.clock.icon
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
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
import io.github.oneandonlybaka.kiolauncher.apps.BuiltIn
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
    /** What has a tile on the page below and so needs no word here. */
    asTiles: Set<BuiltIn>,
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
        if (editing) {
            BarButton(R.string.done) { onEditMode(false) }
        } else {
            PageButtons(
                asTiles = asTiles, mqttStatus = mqttStatus, onPhone = onPhone, onDashboard = onDashboard, onRest = onRest, onClock = onClock,
                onSettings = onSettings, onEdit = { onEditMode(true) },
            )
        }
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

/** A way to another page: its name, what it does, and how soon it gives way when the line is full (the highest first). */
private class PageButton(val which: BuiltIn, val rank: Int, val onClick: () -> Unit) {
    @get:StringRes val label get() = which.label
}

/**
 * The warning about the broker and the buttons to the other pages; left out while tiles are being arranged.
 *
 * Settings and arranging the tiles are icons everybody knows, and always there. The others are words, as a clock and
 * an alarm clock look alike: as many as fit whole, the rest in a menu. Long words of another language, the button
 * for calls and the warning would otherwise squeeze the last ones until nothing of them could be read.
 */
@Composable
private fun PageButtons(
    asTiles: Set<BuiltIn>,
    mqttStatus: MqttStatus,
    onPhone: (() -> Unit)?,
    onDashboard: () -> Unit,
    onRest: () -> Unit,
    onClock: () -> Unit,
    onSettings: () -> Unit,
    onEdit: () -> Unit,
) {
    // Only worth a glance when something is wrong.
    val warns = mqttStatus is MqttStatus.Failed || mqttStatus == MqttStatus.Connecting || mqttStatus == MqttStatus.Unprotected
    val words = listOfNotNull(
        onPhone?.let { PageButton(BuiltIn.Call, 0, it) },
        // The dashboard is the page beside this one; the button saves knowing about the swipe.
        PageButton(BuiltIn.Dashboard, 1, onDashboard),
        PageButton(BuiltIn.Clock, 3, onRest),
        PageButton(BuiltIn.Alarm, 2, onClock),
    ).filter { it.which !in asTiles }
    SubcomposeLayout { constraints ->
        val any = Constraints()
        val before = subcompose("warning") {
            if (warns) {
                Text(
                    stringResource(R.string.mqtt_status_short_offline),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        }.map { it.measure(any) }
        val after = subcompose("icons") {
            IconBarButton("mdi:cog", R.string.settings, onSettings)
            IconBarButton("mdi:pencil", R.string.edit, onEdit)
        }.map { it.measure(any) }
        val buttons = subcompose("words") { words.forEach { BarButton(it.label, it.onClick) } }.map { it.measure(any) }
        val probe = subcompose("probe") { BarButton(R.string.more) {} }.single().measure(any)
        val room = constraints.maxWidth - (before + after).sumOf { it.width }
        val shown = shownInBar(buttons.map { it.width }, words.map { it.rank }, probe.width, room)
        val hidden = words.filterIndexed { index, _ -> index !in shown }
        val more = if (hidden.isEmpty()) emptyList() else subcompose("more") { MoreButton(hidden) }.map { it.measure(any) }
        val placed = before + buttons.filterIndexed { index, _ -> index in shown } + more + after
        val height = placed.maxOf { it.height }.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(placed.sumOf { it.width }.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
            var x = 0
            for (one in placed) {
                one.placeRelative(x, (height - one.height) / 2)
                x += one.width
            }
        }
    }
}

/** Opens the buttons that found no room as a menu. */
@Composable
private fun MoreButton(hidden: List<PageButton>) {
    var open by remember { mutableStateOf(false) }
    Box {
        BarButton(R.string.more) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (button in hidden) {
                DropdownMenuItem(
                    text = { Text(stringResource(button.label), style = MaterialTheme.typography.titleMedium) },
                    onClick = {
                        open = false
                        button.onClick()
                    },
                    // As high as a finger needs.
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
    }
}

@Composable
private fun BarButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false)
    }
}

/** A button that is a picture, called [label] for those who have the screen read to them. */
@Composable
private fun IconBarButton(icon: String, @StringRes label: Int, onClick: () -> Unit) {
    val name = stringResource(label)
    val outline = iconOutline(icon)
    val color = MaterialTheme.colorScheme.primary
    IconButton(onClick = onClick, modifier = Modifier.size(56.dp).semantics { contentDescription = name }) {
        Canvas(Modifier.size(28.dp)) { if (outline != null) icon(outline, color, Offset.Zero, size.minDimension) }
    }
}
