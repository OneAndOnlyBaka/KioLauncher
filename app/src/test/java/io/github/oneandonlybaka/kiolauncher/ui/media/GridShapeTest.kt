// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridShapeTest {
    private fun shape(count: Int, width: Int, height: Int) = GridShape.of(count, width.toFloat(), height.toFloat()).let { it.columns to it.rows }

    @Test
    fun `a wide panel shows up to four at once`() {
        assertEquals(1 to 1, shape(1, 1200, 520))
        assertEquals(2 to 1, shape(2, 1200, 520))
        assertEquals(2 to 2, shape(3, 1200, 520))
        assertEquals(2 to 2, shape(4, 1200, 520))
        assertEquals(2 to 2, shape(12, 1200, 520))
    }

    @Test
    fun `an upright one puts them below each other`() {
        assertEquals(1 to 2, shape(2, 750, 900))
        assertEquals(1 to 4, shape(4, 500, 1200))
    }

    @Test
    fun `beside a call there is room for fewer`() {
        assertEquals(1 to 3, shape(4, 620, 700))
        assertEquals(2 to 2, shape(4, 900, 860))
    }

    @Test
    fun `where nothing fits there is still one`() {
        assertEquals(1 to 1, shape(5, 300, 200))
        assertEquals(1 to 1, shape(5, 1, 1))
    }

    @Test
    fun `never more than four, and none narrower than it may be`() {
        for (count in 1..12) for (width in 200..2000 step 90) for (height in 150..1400 step 70) {
            val shape = GridShape.of(count, width.toFloat(), height.toFloat())
            assertTrue(shape.places in 1..4)
            assertTrue(shape.places == 1 || width.toFloat() / shape.columns >= GridShape.MIN_WIDTH)
        }
    }
}
