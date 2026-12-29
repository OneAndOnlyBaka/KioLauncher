// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.abs

/** Brightness below what the panel can do: the lowest percent of the scale add a dark layer on top. */
object Shade {
    /** Below this brightness (percent) the launcher darkens its own picture as well. */
    const val ZONE = 5
    private const val DARKEST = 0.85f

    /** Opacity of the black layer for a brightness in percent. */
    fun alpha(percent: Int): Float =
        if (percent >= ZONE) 0f else DARKEST * (ZONE - percent.coerceAtLeast(0)) / ZONE
}

object NightSchedule {
    /** `22:00`, `6:30`; null if it is not a time of day. */
    fun parse(text: String): LocalTime? {
        // Not \d: on Android that takes the digits of every script.
        val match = Regex("([0-9]{1,2}):([0-9]{2})").matchEntire(text.trim()) ?: return null
        val (hour, minute) = match.destructured
        return if (hour.toInt() in 0..23 && minute.toInt() in 0..59) LocalTime.of(hour.toInt(), minute.toInt()) else null
    }

    /** Whether [now] lies in the night from [start] to [end]; the night may run past midnight. */
    fun active(start: LocalTime, end: LocalTime, now: LocalTime): Boolean = when {
        start == end -> false
        start < end -> now >= start && now < end
        else -> now >= start || now < end
    }

    fun active(config: Config, now: LocalTime): Boolean {
        if (!config.nightSchedule) return false
        return active(parse(config.nightStart) ?: return false, parse(config.nightEnd) ?: return false, now)
    }
}

/** What the [Dimmer] needs of the display, so that it can be tried without one. */
interface Dimmable {
    val state: StateFlow<DisplayState>
    val canSetBrightness: Boolean

    /** True while a brightness transition is running. */
    val fading: Boolean

    fun setBrightness(percent: Int, transitionSeconds: Double = 0.0): Boolean
}

/**
 * The automatic part of the brightness: darker after a while without a touch, and darker at night.
 *
 * Night mode follows the schedule; switching it by hand (quick panel, Home Assistant) holds until the
 * schedule changes sides the next time. Both automatics only ever lower the brightness and give back
 * what was set before - unless somebody changed it in the meantime, then that stays.
 */
class Dimmer(
    private val settings: Settings,
    private val display: Dimmable,
    private val inFront: StateFlow<Boolean>,
    private val scope: CoroutineScope,
    /** While this is true the automatic keeps its hands off, e.g. while an alarm brightens the display. */
    private val paused: () -> Boolean = { false },
    /** Keeps the brightness from before a lowering, so it can be put back after the launcher was restarted meanwhile. */
    private val remember: (Int?) -> Unit = {},
    private val remembered: () -> Int? = { null },
    private val clock: () -> LocalTime = { LocalTime.now() },
    /** Light in the room in lux, if the tablet has a sensor for it. */
    private val lux: () -> Float? = { null },
    /** Milliseconds that only ever go forward, to count the time without a touch. */
    private val uptime: () -> Long = SystemClock::elapsedRealtime,
) {
    /** What the light automatic last set; a different brightness then means somebody changed it by hand. */
    private var autoSet: Int? = null

    /** Light at the moment somebody set the brightness by hand; the automatic waits until it changes clearly. */
    private var autoHold: Float? = null

    private val _night = MutableStateFlow(false)
    val night: StateFlow<Boolean> = _night

    @Volatile private var lastTouch = uptime()
    @Volatile private var override: Boolean? = null
    private var scheduled = false

    /** What the automatic set, and what was there before, while it has lowered the brightness. */
    private var lowered: Int? = null
    private var before: Int? = null

    /** Night and idleness as they were when somebody set the brightness against the automatic. */
    private var held: Pair<Boolean, Boolean>? = null

    fun start() {
        scope.launch {
            // The launcher ended while it had the display dimmed: give back what was set before.
            remembered()?.let {
                remember(null)
                if (display.canSetBrightness) display.setBrightness(it)
            }
            var config = Config()
            launch { settings.config.collect { config = it } }
            while (isActive) {
                step(config)
                delay(TICK_MS)
            }
        }
    }

    /** Any touch on the launcher: bright again at once. */
    fun touched() {
        lastTouch = uptime()
    }

    /** Night mode by hand; holds until the schedule next switches. */
    fun setNight(on: Boolean) {
        override = on
        _night.value = on
    }

    /** One look at the clock, the light and the display, and what follows from it; [start] takes one every half second. */
    internal fun step(config: Config) {
        val night = updateNight(config)
        val state = display.state.value
        if (!state.on || !display.canSetBrightness || paused()) return
        val light = lux()
        val auto = lightLevel(config, light)
        val idle = config.idleDimSeconds > 0 && inFront.value &&
            uptime() - lastTouch >= config.idleDimSeconds * 1000L
        val reasons = night to idle
        val wanted = listOfNotNull(
            config.nightBrightness.takeIf { night },
            config.idleDimBrightness.takeIf { idle },
        ).minOrNull()

        val was = lowered
        if (was != null && state.brightness != was && !display.fading) {
            // Changed by hand or from Home Assistant while lowered: that is the brightness now,
            // and it is left alone until night or idleness begin or end the next time.
            forgetLowering()
            held = reasons
            autoHold = light
        }
        if (held != null) {
            if (held == reasons) return
            held = null
        }
        // While lowered, the brightness to go back to keeps following the light.
        if (auto != null && lowered != null && autoHold == null && before != auto) {
            before = auto
            remember(auto)
        }
        val base = before ?: state.brightness
        when {
            wanted != null && wanted < base && lowered != wanted -> {
                before = base
                lowered = wanted
                remember(base)
                display.setBrightness(wanted, FADE_SECONDS)
            }
            (wanted == null || wanted >= base) && lowered != null -> {
                forgetLowering()
                display.setBrightness(base, RESTORE_SECONDS)
                if (auto != null) autoSet = base
            }
            auto != null && light != null && lowered == null -> follow(auto, light, state.brightness)
        }
    }

    /** Night by the schedule, or as set by hand since the schedule last changed sides. */
    private fun updateNight(config: Config): Boolean {
        val byClock = NightSchedule.active(config, clock())
        if (byClock != scheduled) {
            scheduled = byClock
            override = null
        }
        val night = override ?: byClock
        _night.value = night
        return night
    }

    /** The brightness that suits the [light] in the room; null, and nothing held over, while that automatic is off. */
    private fun lightLevel(config: Config, light: Float?): Int? {
        if (config.autoBrightness && light != null) {
            return AutoBrightness.percent(light, config.autoBrightnessMin, config.autoBrightnessMax)
        }
        autoSet = null
        autoHold = null
        return null
    }

    private fun forgetLowering() {
        lowered = null
        before = null
        remember(null)
    }

    /** Brightness by the light in the room; a setting made by hand stays until the light changes clearly. */
    private fun follow(auto: Int, light: Float, current: Int) {
        if (display.fading) return
        val set = autoSet
        if (set != null && current != set) {
            autoSet = null
            autoHold = light
        }
        val hold = autoHold
        if (hold != null) {
            if (!AutoBrightness.differs(hold, light)) return
            autoHold = null
        }
        if (autoSet == null || abs(auto - current) >= AutoBrightness.STEP) {
            autoSet = auto
            if (auto != current) display.setBrightness(auto, FOLLOW_SECONDS)
        }
    }

    private companion object {
        const val TICK_MS = 500L
        const val FADE_SECONDS = 1.5
        const val RESTORE_SECONDS = 0.3
        const val FOLLOW_SECONDS = 1.0
    }
}
