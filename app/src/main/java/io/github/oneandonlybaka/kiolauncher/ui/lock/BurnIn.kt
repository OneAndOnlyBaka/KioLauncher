// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import kotlin.math.sign
import kotlinx.coroutines.delay

/** The clock stands at one of this many places, in two rows of [COLUMNS], a new one every minute. */
private const val PLACES = 8
private const val COLUMNS = 4

/** The time for one pixel on the way to the next place. */
private const val PIXEL_MS = 300L

/**
 * How far the clock is moved in this [minute] of the day, so that it does not burn into the panel. The places are gone
 * round in a circle, along one row and back along the other, so the next one is always beside the last one.
 */
internal fun burnInPlace(minute: Int): DpOffset {
    val step = minute % PLACES
    val upper = step < COLUMNS
    val column = if (upper) step else PLACES - 1 - step
    return DpOffset((column * 6 - 9).dp, (if (upper) -4 else 4).dp)
}

/** One pixel closer to [target] in each direction. */
internal fun IntOffset.towards(target: IntOffset) = IntOffset(x + (target.x - x).sign, y + (target.y - y).sign)

/**
 * Where the clock stands now. It creeps to its next place pixel by pixel: hardly to be seen, and a few pictures a minute
 * instead of the hundreds of a smooth animation. Read it while placing, so that nothing is composed or measured anew.
 */
@Composable
internal fun burnInShift(now: LocalDateTime): State<IntOffset> {
    val place = burnInPlace(now.hour * 60 + now.minute)
    val target = with(LocalDensity.current) { IntOffset(place.x.roundToPx(), place.y.roundToPx()) }
    val shift = remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        while (shift.value != target) {
            delay(PIXEL_MS)
            shift.value = shift.value.towards(target)
        }
    }
    return shift
}
