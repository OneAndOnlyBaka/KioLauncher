// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.graphics.Color
import io.github.oneandonlybaka.kiolauncher.board.Tone
import io.github.oneandonlybaka.kiolauncher.data.ClockColor

/**
 * The colours of what Home Assistant puts on the clock. Each goes with the colour of the clock and stands out from it:
 * an alarm on the red clock is not red. A test holds them to that.
 */
object ToneColors {
    private class Set(val alarm: Long, val warning: Long, val info: Long, val done: Long)

    private val sets = mapOf(
        ClockColor.White to Set(alarm = 0xFFFF5A4D, warning = 0xFFFFB431, info = 0xFF62B0FF, done = 0xFF4FDB86),
        ClockColor.Red to Set(alarm = 0xFFFFF04D, warning = 0xFFFF9A30, info = 0xFF6CB8FF, done = 0xFF5FE08A),
        ClockColor.Amber to Set(alarm = 0xFFFF5A4D, warning = 0xFFF4F06A, info = 0xFF6CB8FF, done = 0xFF5BE38F),
        ClockColor.Green to Set(alarm = 0xFFFF5F57, warning = 0xFFFFB431, info = 0xFF6CB8FF, done = 0xFFD5F25C),
        ClockColor.Blue to Set(alarm = 0xFFFF5F57, warning = 0xFFFFB431, info = 0xFFC9A2FF, done = 0xFF4FDB86),
    )

    /** In the ink of the newspaper, which is printed on light paper and knows no clock colour. */
    private val printed = Set(alarm = 0xFF9E1B12, warning = 0xFF7A4300, info = 0xFF1D4E89, done = 0xFF23602A)

    fun rgb(tone: Tone, clock: ClockColor): Long = sets.getValue(clock).of(tone) ?: clock.rgb

    /** Null for the neutral tone, which is printed in ordinary ink. */
    fun ink(tone: Tone): Long? = printed.of(tone)

    /** [clock] is the colour the clock is drawn in; one that is no [ClockColor] counts as white. */
    fun of(tone: Tone, clock: Color): Color {
        if (tone == Tone.Neutral) return clock
        val known = ClockColor.entries.find { Color(it.rgb) == clock.copy(alpha = 1f) } ?: ClockColor.White
        return Color(rgb(tone, known))
    }

    private fun Set.of(tone: Tone): Long? = when (tone) {
        Tone.Alarm -> alarm
        Tone.Warning -> warning
        Tone.Info -> info
        Tone.Done -> done
        Tone.Neutral -> null
    }
}
