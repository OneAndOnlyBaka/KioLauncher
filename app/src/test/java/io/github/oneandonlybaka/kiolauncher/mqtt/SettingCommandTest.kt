// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingCommandTest {
    private val stored = Config(clockLines = listOf("one", "two"))

    private fun applied(key: String, value: String): Config? = SettingCommand.parse(key, value)?.invoke(stored)

    @Test
    fun choicesAreTakenByTheirId() {
        assertEquals(Mode.Wall, applied("mode", "wall")?.mode)
        assertEquals(ClockStyle.Flip, applied("clock_style", "flip")?.clockStyle)
        assertEquals(ClockColor.Amber, applied("clock_color", "amber")?.clockColor)
        assertEquals(ClockColor.Blue, applied("forest_color", "blue")?.forestColor)
        assertEquals(ColorTheme.Rose, applied("color_theme", "rose")?.colorTheme)
        assertEquals(RestDisplay.Dashboard, applied("rest_display", "dashboard")?.restDisplay)
        assertNull(applied("mode", "Wall"))
        assertNull(applied("clock_style", ""))
        assertNull(applied("clock_color", "pink"))
    }

    @Test
    fun timesComeAsNumbersWithADecimalPointAndHaveRanges() {
        assertEquals(30, applied("screen_timeout", "30.0")?.screenTimeoutSeconds)
        assertEquals(0, applied("screen_timeout", "0")?.screenTimeoutSeconds)
        assertNull(applied("screen_timeout", "5"))
        assertNull(applied("screen_timeout", "soon"))
        assertEquals(120, applied("idle_dim", "120.0")?.idleDimSeconds)
        assertEquals(Config.MAX_IDLE_SECONDS, applied("idle_rest", Config.MAX_IDLE_SECONDS.toString())?.idleSeconds)
        assertNull(applied("idle_dim", "-1"))
        assertNull(applied("idle_rest", (Config.MAX_IDLE_SECONDS + 1).toString()))
    }

    @Test
    fun aClockLineChangesOnlyItsOwnLine() {
        assertEquals(listOf("one", "two", "three"), applied("clock_line_3", "three")?.clockLines)
        assertEquals(listOf("one"), applied("clock_line_2", "")?.clockLines)
        assertEquals(listOf("", "two"), applied("clock_line_1", "")?.clockLines)
        assertEquals(listOf("one", "two"), applied("clock_line_3", "")?.clockLines)
        assertNull(applied("clock_line_1", "x".repeat(Config.MAX_CLOCK_LINE + 1)))
        assertNull(applied("clock_line_1", "two\nlines"))
        assertNull(applied("clock_line_4", "four"))
        assertNull(applied("clock_line_", "none"))
    }

    @Test
    fun aBackgroundMustBeOneTheLauncherUnderstands() {
        assertEquals("", applied("background", "")?.background)
        assertNull(applied("background", "ftp://example.org/picture.png"))
    }

    /** What may be set at the tablet only has no command, and the dashboard address is not decided here. */
    @Test
    fun nothingElseIsASetting() {
        for (key in listOf(
            "remote_config", "lock_enabled", "lock_remote_unlock", "sip_remote_calls", "intercom_enabled", "mqtt_cert_pin", "sip_cert", "ha_url",
            "sip_door_number", "sip_door_buttons", "mqtt_host", "mqtt_user", "device_id", "dashboard_url", "lock", "",
        )) {
            assertNull(key, SettingCommand.parse(key, "true"))
            assertNull(key, SettingCommand.parse(key, "http://example.org"))
        }
    }

    @Test
    fun entitiesOfHomeAssistant() {
        assertEquals("media_player.kitchen", applied("player_entity", " media_player.kitchen ")?.playerEntity)
        assertEquals("weather.home", applied("weather_entity", "weather.home")?.weatherEntity)
        assertEquals("", SettingCommand.parse("weather_entity", "")?.invoke(Config(weatherEntity = "weather.home"))?.weatherEntity)
        assertNull(applied("player_entity", "weather.home"))
        assertNull(applied("weather_entity", "media_player.kitchen"))
        assertNull(applied("player_entity", "media_player.x') }}"))
        assertNull(applied("player_entity", "media_player." + "x".repeat(300)))
        assertNull(applied("weather_entity", "weather." + "x".repeat(300)))
    }
}
