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

    @Test
    fun `a part of a minute counts as a whole one and does not switch the timer off`() {
        assertEquals(1, SleepTimer.parse("0.5"))
        assertEquals(1, SleepTimer.parse("0.01"))
        assertEquals(30, SleepTimer.parse("29.2"))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.parse("239.5"))
        assertEquals(0, SleepTimer.parse("0.0"))
        assertEquals(0, SleepTimer.parse("-0"))
    }

    @Test
    fun `only minutes up to four hours are taken`() {
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.parse("240"))
        assertEquals(100, SleepTimer.parse("1e2"))
        for (bad in listOf("", " ", "240.01", "-0.5", "1e9", "Infinity", "-Infinity", "30 min", "3 0", "30,5", "true", "null", "{}", "٣٠")) {
            assertNull(bad, SleepTimer.parse(bad))
        }
    }

    @Test
    fun `the minutes left are counted up to the last begun one`() {
        val minute = 60_000L
        assertEquals(0, SleepTimer.minutesLeft(500, 1_000))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.minutesLeft(SleepTimer.MAX_MINUTES * minute, 0))
        assertEquals(SleepTimer.MAX_MINUTES, SleepTimer.minutesLeft(SleepTimer.MAX_MINUTES * minute, minute - 1))
        assertEquals(SleepTimer.MAX_MINUTES - 1, SleepTimer.minutesLeft(SleepTimer.MAX_MINUTES * minute, minute))
    }
}
