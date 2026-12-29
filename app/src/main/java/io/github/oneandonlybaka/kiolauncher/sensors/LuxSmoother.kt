// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import kotlin.math.exp
import kotlin.math.ln

/**
 * Evens out the light sensor: a flicker does not count, a lasting change does. Light sensors only
 * report when the light changes, so the value has to settle by the clock, not by the next report;
 * otherwise one step in the light would stay half taken for as long as the light then holds still.
 *
 * Some tablets have a sensor that reports nothing but 0. Darkness counts only from a sensor that has
 * seen light before; until then there is no value.
 */
class LuxSmoother(private val settleMs: Double = 1500.0) {
    // Kept as logarithms: the eye judges light by ratios, and so getting darker settles as fast as getting brighter.
    @Volatile private var target: Double? = null
    @Volatile private var from = 0.0
    @Volatile private var at = 0L
    @Volatile private var hasSeenLight = false

    /** A report from the sensor at [now] (milliseconds, any steady clock). */
    fun report(value: Float, now: Long) {
        // Taken in, a value that is no number would stay in every value after it.
        if (!value.isFinite()) return
        if (value > 0f) hasSeenLight = true
        val goal = ln(value.coerceAtLeast(0f) + 1.0)
        from = level(now) ?: goal
        at = now
        target = goal
    }

    /** The settled light at [now]; null until the sensor has reported light. */
    fun value(now: Long): Float? = if (hasSeenLight) level(now)?.let { (exp(it) - 1.0).toFloat() } else null

    private fun level(now: Long): Double? {
        val goal = target ?: return null
        val age = (now - at).coerceAtLeast(0)
        return goal + (from - goal) * exp(-age / settleMs)
    }
}
