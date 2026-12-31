// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.BackgroundSpec
import io.github.oneandonlybaka.kiolauncher.data.ClockColor
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Mode
import io.github.oneandonlybaka.kiolauncher.data.RestDisplay
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import io.github.oneandonlybaka.kiolauncher.weather.Weather

/** What a remote setting does to the stored configuration. */
typealias ConfigChange = (Config) -> Config

/**
 * The settings that have an entity of their own in Home Assistant and arrive on `set/<key>`.
 * Whether remote settings are allowed at all is decided by the caller. The dashboard address is
 * not among them: it is checked against what is stored, see [HaCommands].
 */
object SettingCommand {
    private val CLOCK_LINE_KEYS = (1..Keys.CLOCK_LINES).map(Keys::clockLine).toSet()
    private val PLAIN_NUMBER = Regex("[0-9]+(\\.[0-9]+)?")

    /** The change [value] makes; null if [key] is no such setting or the value is not accepted. */
    fun parse(key: String, value: String): ConfigChange? = when (key) {
        Keys.MODE -> choice(Mode.entries, Mode::id, value) { copy(mode = it) }
        Keys.CLOCK_STYLE -> choice(ClockStyle.entries, ClockStyle::id, value) { copy(clockStyle = it) }
        Keys.CLOCK_COLOR -> choice(ClockColor.entries, ClockColor::id, value) { copy(clockColor = it) }
        Keys.FOREST_COLOR -> choice(ClockColor.entries, ClockColor::id, value) { copy(forestColor = it) }
        Keys.COLOR_THEME -> choice(ColorTheme.entries, ColorTheme::id, value) { copy(colorTheme = it) }
        Keys.REST_DISPLAY -> choice(RestDisplay.entries, RestDisplay::id, value) { copy(restDisplay = it) }
        Keys.SCREEN_TIMEOUT -> seconds(value)?.takeIf(Config::screenTimeoutValid)?.let { change { copy(screenTimeoutSeconds = it) } }
        Keys.IDLE_DIM -> idleSeconds(value)?.let { change { copy(idleDimSeconds = it) } }
        Keys.IDLE_REST -> idleSeconds(value)?.let { change { copy(idleSeconds = it) } }
        Keys.BACKGROUND -> value.takeIf { BackgroundSpec.parse(it) != null }?.let { change { copy(background = it) } }
        Keys.PLAYER_ENTITY -> entity(value, HaPlayer::isEntity)?.let { change { copy(playerEntity = it) } }
        Keys.WEATHER_ENTITY -> entity(value, Weather::isEntity)?.let { change { copy(weatherEntity = it) } }
        in CLOCK_LINE_KEYS -> clockLine(key.removePrefix(Keys.CLOCK_LINE_PREFIX).toInt(), value)
        else -> null
    }

    private fun change(block: Config.() -> Config): ConfigChange = { it.block() }

    private fun <T> choice(entries: List<T>, id: (T) -> String, value: String, set: Config.(T) -> Config): ConfigChange? =
        entries.firstOrNull { id(it) == value }?.let { chosen -> change { set(chosen) } }

    /**
     * Home Assistant sends the value of a number entity with a decimal point. "NaN" and what is just below zero
     * are no times: cut to a whole number they would be 0, which stands for "never". Figures and one point only:
     * Java would read `0x1p4`, `30d` and `1e1` as numbers too.
     */
    private fun seconds(value: String): Int? = value.trim().takeIf(PLAIN_NUMBER::matches)?.toDoubleOrNull()?.toInt()

    private fun idleSeconds(value: String): Int? = seconds(value)?.takeIf { it in 0..Config.MAX_IDLE_SECONDS }

    /** The id of an entity in Home Assistant, or empty for none. */
    private fun entity(value: String, valid: (String) -> Boolean): String? = value.trim().takeIf { it.isEmpty() || valid(it) }

    private fun clockLine(number: Int, value: String): ConfigChange? {
        if (value.length > Config.MAX_CLOCK_LINE || '\n' in value) return null
        return change {
            val lines = MutableList(Keys.CLOCK_LINES) { clockLines.getOrNull(it).orEmpty() }
            lines[number - 1] = value.trim()
            copy(clockLines = lines.dropLastWhile { it.isEmpty() })
        }
    }
}
