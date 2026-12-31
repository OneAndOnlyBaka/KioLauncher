// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitTest {
    /** Repeats until nothing changes, as the column does, with something [natural] high at its usual size. */
    private fun settle(natural: (Float) -> Int, room: Int, from: Float = 1f): Float {
        var scale = from
        repeat(10) {
            val next = Fit.next(scale, (natural(scale) * scale).toInt(), room)
            if (next == scale) return scale
            scale = next
        }
        throw AssertionError("never settles")
    }

    @Test
    fun `what fits keeps its size`() {
        assertEquals(1f, settle({ 300 }, 400))
        assertEquals(1f, settle({ 400 }, 400))
        assertEquals(1f, Fit.next(1f, 500, 0))
    }

    @Test
    fun `what is too high shrinks until it fits, but not without end`() {
        for (natural in 401..660) assertTrue(settle({ natural }, 400) * natural <= 400)
        assertEquals(Fit.SMALLEST, settle({ 2000 }, 400))
    }

    @Test
    fun `it grows again when there is much less to show`() {
        val small = settle({ 600 }, 400)
        assertEquals(1f, settle({ 300 }, 400, from = small))
        // Not for a little, which would only be restless.
        assertEquals(small, settle({ 560 }, 400, from = small))
    }

    @Test
    fun `a line that breaks only at the larger size does not make it flicker`() {
        for (room in 300..480) settle({ scale -> if (scale > 0.9f) 480 else 440 }, room)
    }
}
