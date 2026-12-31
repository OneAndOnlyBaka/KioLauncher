// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The numbers of display and volume at their ends and beyond, and what is no number at all. */
class DisplayNumbersTest {
    @Test
    fun aBrightnessThatIsNoNumberIsNoCommand() {
        for (value in listOf("\"NaN\"", "\"Infinity\"", "\"-Infinity\"", "1e400", "\"\"", "\"bright\"", "true", "null")) {
            assertNull(value, LightCommand.parse("""{"state":"ON","brightness":$value}"""))
        }
    }

    @Test
    fun aTransitionThatIsNoNumberIsNoCommand() {
        for (value in listOf("\"NaN\"", "\"Infinity\"", "-0.1", "3600.1", "\"soon\"", "1e400")) {
            assertNull(value, LightCommand.parse("""{"state":"ON","transition":$value}"""))
        }
        assertEquals(LightCommand(true, null, 3600.0), LightCommand.parse("""{"state":"ON","transition":3600}"""))
    }

    @Test
    fun brightnessIsTakenAtItsEndsAndAsText() {
        assertEquals(LightCommand(null, 0, 0.0), LightCommand.parse("""{"brightness":0}"""))
        assertEquals(LightCommand(null, 100, 0.0), LightCommand.parse("""{"brightness":100}"""))
        assertEquals(LightCommand(null, 40, 0.0), LightCommand.parse("""{"brightness":"40"}"""))
        assertNull(LightCommand.parse("""{"brightness":101}"""))
        assertNull(LightCommand.parse("""{"brightness":-1}"""))
        assertNull(LightCommand.parse("""{"brightness":2147483648}"""))
    }

    @Test
    fun aPartOfTheWrongKindIsNoCommandEvenBesideAGoodOne() {
        // Left out, each of them would let the rest through: on at the old brightness, or at once instead of slowly.
        for (wrong in listOf("[50]", "[]", "{}", """{"value":50}""", "[[50]]")) {
            assertNull(wrong, LightCommand.parse("""{"state":"ON","brightness":$wrong}"""))
            assertNull(wrong, LightCommand.parse("""{"brightness":$wrong}"""))
            assertNull(wrong, LightCommand.parse("""{"state":"ON","transition":$wrong}"""))
            assertNull(wrong, LightCommand.parse("""{"state":$wrong,"brightness":50}"""))
        }
        assertNull(LightCommand.parse("""{"state":["OFF"],"brightness":50}"""))
    }

    @Test
    fun aBrightnessJustOutsideTheScaleIsNotRoundedIntoIt() {
        for (outside in listOf("-0.9", "-0.0001", "100.9", "100.0001", "\"-0.5\"", "\"100.5\"", "-1e-9", "1e3")) {
            assertNull(outside, LightCommand.parse("""{"state":"ON","brightness":$outside}"""))
        }
        assertEquals(LightCommand(null, 0, 0.0), LightCommand.parse("""{"brightness":0.0}"""))
        assertEquals(LightCommand(null, 0, 0.0), LightCommand.parse("""{"brightness":-0.0}"""))
        assertEquals(LightCommand(null, 0, 0.0), LightCommand.parse("""{"brightness":0.9}"""))
        assertEquals(LightCommand(null, 99, 0.0), LightCommand.parse("""{"brightness":99.9}"""))
        assertEquals(LightCommand(null, 100, 0.0), LightCommand.parse("""{"brightness":100.0}"""))
        assertEquals(LightCommand(null, 100, 0.0), LightCommand.parse("""{"brightness":1e2}"""))
    }

    @Test
    fun whatIsNoLightCommandIsTurnedAway() {
        for (payload in listOf("", " ", "ONN", "{", "[]", "\"ON\"", "{}", """{"state":null}""", """{"state":"TOGGLE"}""", """{"state":["ON"]}""", "ON\u0000")) {
            assertNull(payload, LightCommand.parse(payload))
        }
        assertEquals(LightCommand(false, null, 0.0), LightCommand.parse("  off\n"))
    }

    @Test
    fun theReportedStateStaysWithinTheScale() {
        assertEquals("""{"state":"ON","brightness":100}""", LightCommand.state(true, 250))
        assertEquals("""{"state":"OFF","brightness":0}""", LightCommand.state(false, -3))
    }

    @Test
    fun theScaleOfAndroidIsNeverLeft() {
        assertEquals(1, BrightnessScale.toSystem(0))
        assertEquals(255, BrightnessScale.toSystem(100))
        assertEquals(1, BrightnessScale.toSystem(Int.MIN_VALUE))
        assertEquals(255, BrightnessScale.toSystem(Int.MAX_VALUE))
        assertEquals(0, BrightnessScale.toPercent(Int.MIN_VALUE))
        assertEquals(0, BrightnessScale.toPercent(0))
        assertEquals(100, BrightnessScale.toPercent(Int.MAX_VALUE))
        for (percent in 0..100) assertEquals(percent, BrightnessScale.toPercent(BrightnessScale.toSystem(percent)))
        for (percent in 1..100) assertTrue(BrightnessScale.toSystem(percent) >= BrightnessScale.toSystem(percent - 1))
    }

    @Test
    fun theDarkLayerIsNeverMoreThanItsDarkest() {
        assertEquals(0.85f, Shade.alpha(0), 0.0001f)
        assertEquals(0.85f, Shade.alpha(-50), 0.0001f)
        assertEquals(0.85f, Shade.alpha(Int.MIN_VALUE), 0.0001f)
        assertEquals(0f, Shade.alpha(Shade.ZONE), 0f)
        assertEquals(0f, Shade.alpha(Int.MAX_VALUE), 0f)
        for (percent in 1..Shade.ZONE) assertTrue(Shade.alpha(percent) < Shade.alpha(percent - 1))
    }

    @Test
    fun lightThatIsNoNumberNeverLeavesTheLimits() {
        for (lux in listOf(Float.NaN, Float.NEGATIVE_INFINITY, -5f, 0f)) {
            assertEquals(lux.toString(), 20, AutoBrightness.percent(lux, 20, 80))
        }
        for (lux in listOf(1000f, 1e9f, Float.MAX_VALUE, Float.POSITIVE_INFINITY)) {
            assertEquals(lux.toString(), 80, AutoBrightness.percent(lux, 20, 80))
        }
    }

    @Test
    fun limitsBeyondTheScaleAreDrawnIn() {
        assertEquals(0, AutoBrightness.percent(0f, -40, 300))
        assertEquals(100, AutoBrightness.percent(1e6f, -40, 300))
        assertEquals(100, AutoBrightness.percent(0f, 500, 600))
        assertEquals(0, AutoBrightness.percent(1e6f, -9, -3))
    }

    @Test
    fun brightnessRisesWithTheLight() {
        var before = AutoBrightness.percent(0f, 5, 95)
        for (lux in generateSequence(0.5f) { it * 1.3f }.takeWhile { it < 5000f }) {
            val now = AutoBrightness.percent(lux, 5, 95)
            assertTrue("$lux lx", now in before..95)
            before = now
        }
    }

    @Test
    fun lightThatIsNoNumberIsNoClearChange() {
        assertFalse(AutoBrightness.differs(100f, Float.NaN))
        assertFalse(AutoBrightness.differs(Float.NaN, 100f))
        assertFalse(AutoBrightness.differs(0f, 0f))
        assertTrue(AutoBrightness.differs(0f, 6f))
        assertTrue(AutoBrightness.differs(6f, 0f))
    }

    @Test
    fun volumesStayWithinTheStepsAndroidHas() {
        assertEquals(1, Volumes.toIndex(-20, 1, 7))
        assertEquals(7, Volumes.toIndex(900, 1, 7))
        assertEquals(1, Volumes.toIndex(Int.MIN_VALUE, 1, 7))
        assertEquals(7, Volumes.toIndex(Int.MAX_VALUE, 1, 7))
        assertEquals(0, Volumes.toPercent(-3, 1, 7))
        assertEquals(100, Volumes.toPercent(40, 1, 7))
        // A stream with a single step, or one that Android describes wrongly.
        assertEquals(3, Volumes.toIndex(50, 3, 3))
        assertEquals(5, Volumes.toIndex(50, 5, 2))
        assertEquals(0, Volumes.toPercent(3, 3, 3))
        assertEquals(0, Volumes.toPercent(3, 5, 2))
        for (percent in 0..100) assertTrue(Volumes.toIndex(percent, 0, 15) in 0..15)
    }

    @Test
    fun aVolumeThatIsNoPercentageIsTurnedAway() {
        for (payload in listOf("", " ", "NaN", "Infinity", "-0.1", "100.1", "1e3", "forty", "40%", "4 0", "0x10", "--1")) {
            assertNull(payload, Volumes.parse(payload))
        }
        assertEquals(0, Volumes.parse("0"))
        assertEquals(0, Volumes.parse("-0"))
        assertEquals(100, Volumes.parse(" 100.0 "))
        assertEquals(40, Volumes.parse("39.5"))
        assertNull(Volumes.byKey(null))
        assertNull(Volumes.byKey("volume_ring"))
        assertEquals(Volumes.Kind.Alarm, Volumes.byKey("volume_alarm"))
    }

    @Test
    fun whatIsNoTimeOfDayIsNone() {
        for (text in listOf("", "24:00", "23:60", "7", "7:5", "07:005", "-1:00", "7.30", "7:30:00", "7:30 pm", "٧:٣٠", "007:30", "7 :30", "ab:cd")) {
            assertNull(text, NightSchedule.parse(text))
        }
        assertEquals(LocalTime.of(0, 0), NightSchedule.parse("0:00"))
        assertEquals(LocalTime.of(23, 59), NightSchedule.parse(" 23:59\n"))
    }

    @Test
    fun aNightWithoutLengthNeverBegins() {
        val midnight = LocalTime.MIDNIGHT
        assertFalse(NightSchedule.active(midnight, midnight, midnight))
        assertFalse(NightSchedule.active(LocalTime.NOON, LocalTime.NOON, LocalTime.NOON))
        // The end itself is day already, the start is night, also at midnight.
        assertTrue(NightSchedule.active(LocalTime.of(22, 0), midnight, LocalTime.of(23, 59, 59)))
        assertFalse(NightSchedule.active(LocalTime.of(22, 0), midnight, midnight))
        assertTrue(NightSchedule.active(midnight, LocalTime.of(6, 0), midnight))
        assertFalse(NightSchedule.active(midnight, LocalTime.of(6, 0), LocalTime.of(6, 0)))
        assertTrue(NightSchedule.active(LocalTime.of(22, 0), LocalTime.of(6, 0), LocalTime.MAX))
    }

    @Test
    fun onlyNewsOfOtherAppsIsCounted() {
        fun seen(name: String, ongoing: Boolean = false, summary: Boolean = false) = AppNotifications.Seen(name, ongoing, summary)
        assertEquals(emptyMap<String, Int>(), AppNotifications.tally(emptyList(), "own"))
        assertEquals(emptyMap<String, Int>(), AppNotifications.tally(listOf(seen("own"), seen("a", ongoing = true)), "own"))
        // Only headings: one. A heading that is running does not count at all.
        assertEquals(mapOf("a" to 1), AppNotifications.tally(listOf(seen("a", summary = true), seen("a", summary = true)), "own"))
        assertEquals(emptyMap<String, Int>(), AppNotifications.tally(listOf(seen("a", ongoing = true, summary = true)), "own"))
        assertEquals(mapOf("a" to 3, "" to 1), AppNotifications.tally(List(3) { seen("a") } + seen("a", summary = true) + seen(""), "own"))
        assertNull(AppNotifications.line(mapOf("a" to 0, "b" to -1), listOf("a" to "A", "b" to "B")))
        assertNull(AppNotifications.line(mapOf("a" to 2), emptyList()))
        assertEquals("A 2 · A 2", AppNotifications.line(mapOf("a" to 2), listOf("a" to "A", "a" to "A")))
    }
}
