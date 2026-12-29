// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class DimmerTest {
    @Test
    fun shadeOnlyBelowTheZone() {
        assertEquals(0f, Shade.alpha(100), 0f)
        assertEquals(0f, Shade.alpha(5), 0f)
        assertTrue(Shade.alpha(4) > 0f)
        assertTrue(Shade.alpha(0) > Shade.alpha(3))
        assertTrue(Shade.alpha(0) < 1f)
    }

    @Test
    fun nightAcrossMidnight() {
        val start = LocalTime.of(22, 0)
        val end = LocalTime.of(6, 30)
        assertTrue(NightSchedule.active(start, end, LocalTime.of(23, 0)))
        assertTrue(NightSchedule.active(start, end, LocalTime.of(3, 0)))
        assertTrue(NightSchedule.active(start, end, LocalTime.of(22, 0)))
        assertFalse(NightSchedule.active(start, end, LocalTime.of(6, 30)))
        assertFalse(NightSchedule.active(start, end, LocalTime.of(12, 0)))
    }

    @Test
    fun nightWithinOneDay() {
        val start = LocalTime.of(1, 0)
        val end = LocalTime.of(5, 0)
        assertTrue(NightSchedule.active(start, end, LocalTime.of(2, 0)))
        assertFalse(NightSchedule.active(start, end, LocalTime.of(0, 30)))
        assertFalse(NightSchedule.active(start, start, LocalTime.of(1, 0)))
    }

    @Test
    fun scheduleNeedsToBeSwitchedOn() {
        val night = LocalTime.of(23, 0)
        assertFalse(NightSchedule.active(Config(), night))
        assertTrue(NightSchedule.active(Config(nightSchedule = true), night))
        assertFalse(NightSchedule.active(Config(nightSchedule = true, nightStart = "x"), night))
    }

    @Test
    fun parsesTimes() {
        assertEquals(LocalTime.of(6, 5), NightSchedule.parse("6:05"))
        assertEquals(LocalTime.of(22, 0), NightSchedule.parse(" 22:00 "))
        assertNull(NightSchedule.parse("24:00"))
        assertNull(NightSchedule.parse("7"))
    }

    @Test
    fun timesAreWrittenWithAsciiDigitsOnly() {
        // Android's \d and toInt() take the digits of every script; the stored time must not depend on that.
        assertNull(NightSchedule.parse("\u0662\u0662:\u0660\u0660"))
        assertNull(NightSchedule.parse("2\u0662:00"))
        assertNull(NightSchedule.parse("22:0\uFF10"))
        assertNull(NightSchedule.parse("-1:00"))
        assertNull(NightSchedule.parse("22:60"))
        assertEquals(LocalTime.of(23, 59), NightSchedule.parse("23:59"))
        assertEquals(LocalTime.of(0, 0), NightSchedule.parse("0:00"))
    }

    @Test
    fun remoteSettings() {
        val result = ConfigJson.apply(
            Config(),
            """{"idle_dim_seconds":120,"idle_dim_brightness":4,"night_schedule":true,"night_start":"21:30","night_end":"7:00",
               "night_brightness":1,"night_clock_style":"same","night_clock_color":"amber"}""",
        )
        assertEquals(emptyList<String>(), result.errors)
        val config = result.config
        assertEquals(120, config.idleDimSeconds)
        assertEquals(4, config.idleDimBrightness)
        assertEquals("21:30", config.nightStart)
        assertEquals("07:00", config.nightEnd)
        assertEquals(1, config.nightBrightness)
        assertNull(config.nightClockStyle)
        assertEquals("amber", config.nightClockColor?.id)
        assertEquals(listOf("invalid value for 'night_start'"), ConfigJson.apply(Config(), """{"night_start":"25:00"}""").errors)
    }
}
