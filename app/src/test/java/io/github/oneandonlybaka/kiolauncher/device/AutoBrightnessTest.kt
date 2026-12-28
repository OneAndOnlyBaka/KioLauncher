// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBrightnessTest {
    @Test
    fun darkIsMinimumDaylightIsMaximum() {
        assertEquals(5, AutoBrightness.percent(0f, 5, 90))
        assertEquals(90, AutoBrightness.percent(1000f, 5, 90))
        assertEquals(90, AutoBrightness.percent(30000f, 5, 90))
        val room = AutoBrightness.percent(100f, 5, 90)
        assertTrue(room in 55..70)
        assertTrue(AutoBrightness.percent(10f, 5, 90) < room)
    }

    @Test
    fun swappedLimitsDoNotBreak() {
        assertEquals(80, AutoBrightness.percent(0f, 80, 20))
        assertEquals(80, AutoBrightness.percent(1000f, 80, 20))
    }

    @Test
    fun onlyClearChangesCount() {
        assertFalse(AutoBrightness.differs(100f, 130f))
        assertTrue(AutoBrightness.differs(100f, 300f))
        assertTrue(AutoBrightness.differs(100f, 20f))
        assertFalse(AutoBrightness.differs(0f, 3f))
    }
}
