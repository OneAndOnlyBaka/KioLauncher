// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.graphics.Color
import io.github.oneandonlybaka.kiolauncher.board.Tone
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneColorsTest {
    private fun parts(rgb: Long) = listOf(16, 8, 0).map { (rgb shr it and 0xFF).toDouble() }
    private fun light(rgb: Long) = parts(rgb).map { (it / 255).let { c -> if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) } }
        .let { (r, g, b) -> 0.2126 * r + 0.7152 * g + 0.0722 * b }
    private fun contrast(a: Long, b: Long) = listOf(light(a), light(b)).sorted().let { (dark, bright) -> (bright + 0.05) / (dark + 0.05) }
    private fun distance(a: Long, b: Long) = sqrt(parts(a).zip(parts(b)).sumOf { (x, y) -> (x - y) * (x - y) })

    private val spoken = Tone.entries - Tone.Neutral

    @Test
    fun `every colour can be read on black and stands out from its clock`() {
        for (clock in ClockColor.entries) for (tone in spoken) {
            val rgb = ToneColors.rgb(tone, clock)
            assertTrue("$tone on $clock", contrast(rgb, 0xFF000000) >= 6)
            assertTrue("$tone from $clock", distance(rgb, clock.rgb) >= 90)
        }
    }

    @Test
    fun `no two tones look alike on one clock`() {
        for (clock in ClockColor.entries) for (a in spoken) for (b in spoken) if (a < b) {
            assertTrue("$a and $b on $clock", distance(ToneColors.rgb(a, clock), ToneColors.rgb(b, clock)) >= 80)
        }
    }

    @Test
    fun `ink can be read on the paper`() {
        for (tone in spoken) assertTrue("$tone", contrast(checkNotNull(ToneColors.ink(tone)), 0xFFD9CFB8) >= 4.5)
    }

    @Test
    fun `the neutral tone is the colour of the clock`() {
        for (clock in ClockColor.entries) assertEquals(clock.rgb, ToneColors.rgb(Tone.Neutral, clock))
        assertEquals(Color(ToneColors.rgb(Tone.Alarm, ClockColor.Red)), ToneColors.of(Tone.Alarm, Color(ClockColor.Red.rgb).copy(alpha = 0.5f)))
    }
}
