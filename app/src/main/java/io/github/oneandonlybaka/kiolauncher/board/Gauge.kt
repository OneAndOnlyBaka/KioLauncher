// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

/** How far something is, on the clock or in a message. */
sealed interface Gauge {
    data class Percent(val value: Int) : Gauge

    /** It goes on, and nobody knows for how long. */
    data object Spinner : Gauge

    /** Runs down on the tablet, silently; [duration] in milliseconds from the moment it came. */
    data class Countdown(val duration: Long) : Gauge
}

/** What a gauge shows at one moment. */
sealed interface Reading {
    /** Filled to [part], 0 to 1, with [figures] beside it. */
    data class Bar(val part: Float, val figures: String, val countdown: Boolean) : Reading
    data object Spinner : Reading

    companion object {
        /** What [gauge], which came at [since], shows at [now]. */
        fun of(gauge: Gauge, since: Long, now: Long): Reading = when (gauge) {
            Gauge.Spinner -> Spinner
            is Gauge.Percent -> Bar(gauge.value / 100f, "${gauge.value}\u00A0%", countdown = false)
            is Gauge.Countdown -> {
                val left = (since + gauge.duration - now).coerceIn(0, gauge.duration)
                Bar(1f - left.toFloat() / gauge.duration, TimerJson.clock(left), countdown = true)
            }
        }
    }
}

/** The fields `progress` and `countdown`, of which only one may be there. */
object GaugeJson {
    private const val PROGRESS = "progress"
    private const val COUNTDOWN = "countdown"
    private const val SPINNER = "spinner"
    val KEYS = setOf(PROGRESS, COUNTDOWN)

    /** Null if neither field is there or both say null; runs [wrong] if they cannot be used. */
    inline fun parse(json: JsonObject, wrong: () -> Nothing): Gauge? {
        if (KEYS.none { json[it].let { value -> value != null && value !is JsonNull } }) return null
        return read(json) ?: wrong()
    }

    @PublishedApi
    internal fun read(json: JsonObject): Gauge? {
        val progress = json[PROGRESS]?.takeIf { it !is JsonNull }
        val countdown = json[COUNTDOWN]?.takeIf { it !is JsonNull }
        return when {
            progress != null && countdown != null -> null
            progress != null -> progress(progress)
            else -> TimerJson.parseDuration(countdown as? JsonPrimitive)?.let(Gauge::Countdown)
        }
    }

    /** A number, also one written as a text or with a fraction, as templates in Home Assistant make them. */
    private fun progress(raw: JsonElement): Gauge? {
        val value = raw as? JsonPrimitive ?: return null
        if (value.isString && value.content == SPINNER) return Gauge.Spinner
        val number = value.content.trim().toDoubleOrNull() ?: return null
        return if (number in 0.0..100.0) Gauge.Percent(number.roundToInt()) else null
    }

    fun JsonObjectBuilder.store(gauge: Gauge?) {
        when (gauge) {
            is Gauge.Percent -> put(PROGRESS, gauge.value)
            Gauge.Spinner -> put(PROGRESS, SPINNER)
            is Gauge.Countdown -> put(COUNTDOWN, gauge.duration / 1000)
            null -> Unit
        }
    }
}
