// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumesTest {
    @Test
    fun percentAndStepsRoundTrip() {
        assertEquals(0, Volumes.toIndex(0, 0, 25))
        assertEquals(25, Volumes.toIndex(100, 0, 25))
        assertEquals(10, Volumes.toIndex(40, 0, 25))
        for (index in 0..25) assertEquals(index, Volumes.toIndex(Volumes.toPercent(index, 0, 25), 0, 25))
    }

    @Test
    fun alarmStartsAboveSilence() {
        assertEquals(1, Volumes.toIndex(0, 1, 7))
        assertEquals(7, Volumes.toIndex(100, 1, 7))
        assertEquals(0, Volumes.toPercent(1, 1, 7))
        assertEquals(50, Volumes.toPercent(4, 1, 7))
    }

    @Test
    fun numbersFromHomeAssistant() {
        assertEquals(40, Volumes.parse("40"))
        assertEquals(40, Volumes.parse(" 40.0 "))
        assertNull(Volumes.parse("101"))
        assertNull(Volumes.parse("loud"))
    }
}
