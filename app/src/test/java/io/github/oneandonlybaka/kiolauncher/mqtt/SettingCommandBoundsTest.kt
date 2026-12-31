// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingCommandBoundsTest {
    private val stored = Config(idleSeconds = 300, idleDimSeconds = 60, screenTimeoutSeconds = 120, clockLines = listOf("one", "two", "three"))

    private fun applied(key: String, value: String): Config? = SettingCommand.parse(key, value)?.invoke(stored)

    private val times = listOf("screen_timeout", "idle_dim", "idle_rest")

    /** "NaN" is a number to the parser, and would otherwise become 0, which stands for "never". */
    @Test
    fun whatIsNoNumberOfSecondsNeverSwitchesATimeOff() {
        for (key in times) {
            for (value in listOf("NaN", "-NaN", "Infinity", "-Infinity", "1e999", "-1e999", "", " ", "0x", "ten", "1,5", "1 0", "--1", "null", "true")) {
                assertNull("$key=$value", applied(key, value))
            }
        }
    }

    @Test
    fun aNegativeFractionIsNotRoundedToNever() {
        for (key in times) {
            assertNull(key, applied(key, "-0.5"))
            assertNull(key, applied(key, "-0.0001"))
            assertNull(key, applied(key, "-1"))
            assertNull(key, applied(key, Int.MIN_VALUE.toString()))
        }
    }

    @Test
    fun numbersBeyondTheRangeAreRefusedAndDoNotWrapAround() {
        for (key in times) {
            assertNull(key, applied(key, "86401"))
            assertNull(key, applied(key, "2147483648"))
            // 2^32 + 60 would be 60 if it were cut to 32 bits.
            assertNull(key, applied(key, "4294967356"))
            assertNull(key, applied(key, "9".repeat(400)))
        }
        assertEquals(86_400, applied("screen_timeout", "86400")?.screenTimeoutSeconds)
        assertEquals(86_400, applied("idle_dim", "86400.0")?.idleDimSeconds)
    }

    @Test
    fun theDisplayTimeoutIsNeverOrAtLeastTenSeconds() {
        assertEquals(0, applied("screen_timeout", "0.0")?.screenTimeoutSeconds)
        assertEquals(10, applied("screen_timeout", "10")?.screenTimeoutSeconds)
        for (value in listOf("1", "9", "9.99")) assertNull(value, applied("screen_timeout", value))
        // The other two have no such floor.
        assertEquals(1, applied("idle_dim", "1")?.idleDimSeconds)
        assertEquals(1, applied("idle_rest", "1")?.idleSeconds)
    }

    /** What Java reads as a number besides: none of it is what a number entity sends. */
    @Test
    fun secondsArePlainDecimalNumbers() {
        for (key in times) {
            for (value in listOf(
                "0x1p4", "0x10", "0X1P4", "30d", "30D", "30f", "30F", "30L", "1e1", "3E1", "30e0", "300e-1", "+30", "+30.0", "-0", "-0.0", ".5", "30.", "30.0.0", "3_0",
                "3 0", "30,0", "30s", "٣٠", "３０", "30\u0000", "1e", "e1",
            )) {
                assertNull("$key=$value", applied(key, value))
            }
        }
        assertEquals(30, applied("idle_rest", "30")?.idleSeconds)
        assertEquals(30, applied("idle_rest", "30.0")?.idleSeconds)
        assertEquals(30, applied("idle_rest", "0030.000")?.idleSeconds)
        assertEquals(30, applied("idle_rest", "30.9")?.idleSeconds)
        assertEquals(0, applied("idle_dim", "0")?.idleDimSeconds)
        assertEquals(0, applied("idle_dim", "0.0")?.idleDimSeconds)
    }

    @Test
    fun spaceAroundANumberDoesNotMatter() {
        assertEquals(45, applied("idle_rest", " 45.0\n")?.idleSeconds)
    }

    @Test
    fun aChoiceIsItsIdExactly() {
        for (value in listOf("WALL", " wall", "wall ", "wall\n", "Wall", "wall\u0000", "wall,desk", "0", "")) assertNull(value, applied("mode", value))
        assertEquals(Mode.Wall, applied("mode", "wall")?.mode)
    }

    /** In Turkish an upper-case I is lowered to a letter without a dot; no id and no key may depend on that. */
    @Test
    fun choicesAndKeysDoNotDependOnTheLanguageOfTheTablet() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            assertEquals("digital", applied("clock_style", "digital")?.clockStyle?.id)
            assertEquals("minimal", applied("clock_style", "minimal")?.clockStyle?.id)
            assertEquals("white", applied("clock_color", "white")?.clockColor?.id)
            assertEquals("graphite", applied("color_theme", "graphite")?.colorTheme?.id)
            assertEquals(30, applied("idle_dim", "30")?.idleDimSeconds)
            assertNull(applied("clock_style", "DIGITAL"))
            assertNull(applied("IDLE_DIM", "30"))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun aClockLineKeepsItsLengthAndIsOneLine() {
        val longest = "ä".repeat(Config.MAX_CLOCK_LINE)
        assertEquals(longest, applied("clock_line_1", longest)?.clockLines?.first())
        assertNull(applied("clock_line_1", "$longest!"))
        assertNull(applied("clock_line_2", "a\nb"))
        assertEquals(listOf("one", "two", "🌡 21 °C"), applied("clock_line_3", " 🌡 21 °C ")?.clockLines)
        // Emptying the last ones shortens the list, emptying all leaves none.
        val empty = listOf("clock_line_1", "clock_line_2", "clock_line_3").fold(stored) { config, key -> SettingCommand.parse(key, "")!!(config) }
        assertEquals(emptyList<String>(), empty.clockLines)
    }

    @Test
    fun onlyTheThreeLinesHaveAKey() {
        for (key in listOf("clock_line_0", "clock_line_4", "clock_line_-1", "clock_line_01", "clock_line_1 ", "clock_line_١", "clock_line_2147483648", "clock_line_", "clock_line")) {
            assertNull(key, applied(key, "x"))
        }
    }

    /** More lines stored than there are entities, as an older version or a restored backup may have left them. */
    @Test
    fun aLineIsSetEvenIfMoreAreStoredThanThereAreKeys() {
        val crowded = Config(clockLines = listOf("1", "2", "3", "4", "5"))
        assertEquals(listOf("1", "x", "3"), SettingCommand.parse("clock_line_2", "x")?.invoke(crowded)?.clockLines)
    }

    @Test
    fun aBackgroundIsAColourThePictureOfTheTabletOrAnAddress() {
        assertEquals("#1a2B3c", applied("background", "#1a2B3c")?.background)
        assertEquals("local", applied("background", "local")?.background)
        assertEquals("https://example.org/a.jpg", applied("background", "https://example.org/a.jpg")?.background)
        for (value in listOf("#12345", "#1234567", "#12345g", "LOCAL", "example.org/a.jpg", "file:///sdcard/a.jpg", "content://media/1", "javascript://x", "data://x", "http://", "http:// example.org", "https://exa mple.org/a.jpg")) {
            assertNull(value, applied("background", value))
        }
    }

    @Test
    fun anEntityIsOneOfItsKindAndNothingMore() {
        for (value in listOf("media_player.Kitchen", "media_player.", "media_player.a b", "media_player.a\nweather.b", "media_player.ä", "media_player.a.b", "media_player.a-b", "light.kitchen", "media_player.a{{1}}")) {
            assertNull(value, applied("player_entity", value))
        }
        for (value in listOf("weather.Home", "weather.", "weather.a;b", "weather.home'", "sensor.weather")) assertNull(value, applied("weather_entity", value))
        assertEquals("media_player." + "a".repeat(80), applied("player_entity", "media_player." + "a".repeat(80))?.playerEntity)
        assertNull(applied("player_entity", "media_player." + "a".repeat(81)))
    }

    @Test
    fun aChangeIsMadeToWhatIsStoredThenNotToWhatWasStoredBefore() {
        val change = SettingCommand.parse("clock_line_1", "new")!!
        assertEquals(listOf("new", "later"), change(Config(clockLines = listOf("old", "later"))).clockLines)
        assertEquals(Mode.Wall, SettingCommand.parse("idle_dim", "5")!!(Config(mode = Mode.Wall)).mode)
    }
}
