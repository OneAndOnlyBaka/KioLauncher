// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LightCommandTest {
    @Test
    fun plainOnOff() {
        assertEquals(LightCommand(true, null, 0.0), LightCommand.parse("ON"))
        assertEquals(LightCommand(false, null, 0.0), LightCommand.parse(" off "))
    }

    @Test
    fun jsonWithBrightnessAndTransition() {
        assertEquals(LightCommand(true, 40, 2.0), LightCommand.parse("""{"state":"ON","brightness":40,"transition":2}"""))
        assertEquals(LightCommand(null, 5, 0.0), LightCommand.parse("""{"brightness":5}"""))
        assertEquals(LightCommand(false, null, 0.5), LightCommand.parse("""{"state":"OFF","transition":0.5}"""))
    }

    @Test
    fun rejectsOutOfRangeAndGarbage() {
        assertNull(LightCommand.parse("""{"state":"ON","brightness":101}"""))
        assertNull(LightCommand.parse("""{"state":"ON","brightness":-1}"""))
        assertNull(LightCommand.parse("""{"state":"MAYBE"}"""))
        assertNull(LightCommand.parse("""{"state":"ON","transition":-3}"""))
        assertNull(LightCommand.parse("""{}"""))
        assertNull(LightCommand.parse("toggle"))
    }

    @Test
    fun stateJson() {
        assertEquals("""{"state":"ON","brightness":40}""", LightCommand.state(true, 40))
        assertEquals("""{"state":"OFF","brightness":100}""", LightCommand.state(false, 250))
    }

    @Test
    fun brightnessScaleRoundTrips() {
        assertEquals(1, BrightnessScale.toSystem(0))
        assertEquals(255, BrightnessScale.toSystem(100))
        for (p in 0..100) assertEquals(p, BrightnessScale.toPercent(BrightnessScale.toSystem(p)))
        assertEquals(0, BrightnessScale.toPercent(0))
        assertEquals(100, BrightnessScale.toPercent(9999))
    }
}
