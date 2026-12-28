// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sleep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepTimerTest {
    @Test
    fun countsBegunMinutes() {
        assertEquals(0, SleepTimer.minutesLeft(null, 1_000))
        assertEquals(0, SleepTimer.minutesLeft(1_000, 1_000))
        assertEquals(1, SleepTimer.minutesLeft(1_001, 1_000))
        assertEquals(1, SleepTimer.minutesLeft(61_000, 1_000))
        assertEquals(2, SleepTimer.minutesLeft(61_001, 1_000))
    }

    @Test
    fun minutesFromHomeAssistant() {
        assertEquals(30, SleepTimer.parse("30"))
        assertEquals(30, SleepTimer.parse(" 30.0 "))
        assertEquals(0, SleepTimer.parse("0"))
        assertNull(SleepTimer.parse("-1"))
        assertNull(SleepTimer.parse("241"))
        assertNull(SleepTimer.parse("NaN"))
        assertNull(SleepTimer.parse("soon"))
    }
}
