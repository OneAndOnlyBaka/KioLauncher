// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.lock

import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnInTest {
    @Test
    fun theClockStandsAtEightPlacesAroundTheMiddle() {
        val places = (0 until 8).map { burnInPlace(it) }
        assertEquals(8, places.toSet().size)
        assertEquals(0f, places.sumOf { it.x.value.toDouble() }.toFloat())
        assertEquals(0f, places.sumOf { it.y.value.toDouble() }.toFloat())
    }

    @Test
    fun theNextPlaceIsAlwaysBesideTheLastOneAlsoAtTheFullHourAndAtMidnight() {
        for (minute in 0 until 24 * 60) {
            val here = burnInPlace(minute)
            val next = burnInPlace((minute + 1) % (24 * 60))
            val far = abs((next.x - here.x).value) + abs((next.y - here.y).value)
            assertTrue("$minute", far == 6f || far == 8f)
        }
    }

    @Test
    fun itCreepsPixelByPixelAndArrives() {
        val target = IntOffset(-3, 2)
        val way = generateSequence(IntOffset(1, 1)) { if (it == target) null else it.towards(target) }.toList()
        assertEquals(listOf(IntOffset(1, 1), IntOffset(0, 2), IntOffset(-1, 2), IntOffset(-2, 2), IntOffset(-3, 2)), way)
        assertEquals(target, target.towards(target))
    }
}
