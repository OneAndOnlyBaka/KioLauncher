// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.board.ClockBoard
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson

/** How many timers the tile page shows as pills, and how many the rest screen lists; the others are counted. */
private const val MAX_CHIPS = 2
private const val MAX_BOARD_LINES = 5

/** Name and remaining time of a timer, e.g. "Pasta 8:59". */
@Composable
fun timerLabel(timer: KioTimer, now: Long): String {
    val name = timer.name.ifBlank { stringResource(R.string.timer) }
    val left = TimerJson.clock(timer.left(now))
    return if (timer.paused) stringResource(R.string.timer_paused_label, name, left) else "$name  $left"
}

/**
 * A timer on one line. A name too long for it is cut short with dots; the time behind it always
 * stays whole, since that is what one looks for.
 */
@Composable
private fun TimerLine(timer: KioTimer, now: Long, style: TextStyle) {
    val name = timer.name.ifBlank { stringResource(R.string.timer) }
    val label = timerLabel(timer, now)
    if (!label.startsWith(name)) {
        Text(label, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        return
    }
    Row {
        Text(name, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text(label.removePrefix(name), style = style, maxLines = 1, softWrap = false)
    }
}

/** Running timers in a row of small pills; for the tile page. Counts down by itself. */
@Composable
fun TimerChips(timers: List<KioTimer>, modifier: Modifier = Modifier) {
    if (timers.isEmpty()) return
    val tick by rememberNow()
    val now = remember(tick) { System.currentTimeMillis() }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (timer in timers.sortedBy { it.left(now) }.take(MAX_CHIPS)) {
            Text(
                timerLabel(timer, now),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        if (timers.size > MAX_CHIPS) {
            Text("+${timers.size - MAX_CHIPS}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WithPicture(color: Color, high: Dp, line: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.35f)) {
        ItemPicture(ClockBoard.TIMER_ICON, ItemSkin.of(ClockStyle.Digital), color, high)
        line()
    }
}

/**
 * Timers on the rest screen: the one that runs out first in large type, the others listed below.
 * Sits on a dark plate so it stays readable above a dashboard as well.
 */
@Composable
fun TimerBoard(timers: List<KioTimer>, now: Long, color: Color, modifier: Modifier = Modifier) {
    if (timers.isEmpty()) return
    val sorted = timers.sortedBy { it.left(now) }
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WithPicture(color, 44.dp) { TimerLine(sorted.first(), now, TextStyle(fontSize = 44.sp, fontWeight = FontWeight.Light, color = color)) }
        for (timer in sorted.drop(1).take(MAX_BOARD_LINES - 1)) {
            val dimmed = color.copy(alpha = color.alpha * 0.7f)
            WithPicture(dimmed, 22.dp) { TimerLine(timer, now, MaterialTheme.typography.titleLarge.copy(color = dimmed)) }
        }
        if (sorted.size > MAX_BOARD_LINES) Text("+${sorted.size - MAX_BOARD_LINES}", style = MaterialTheme.typography.titleMedium, color = color.copy(alpha = 0.6f))
    }
}
