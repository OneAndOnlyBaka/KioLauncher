// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import kotlin.math.log10

/** Brightness that follows the light in the room. */
object AutoBrightness {
    /** Light at and above which the display is at its brightest, in lux. */
    private const val FULL_LUX = 1000.0

    /** Smallest change in percent that is worth a new setting; keeps the display from flickering. */
    const val STEP = 3

    /**
     * Brightness in percent for [lux], between [min] (dark room) and [max] (daylight). The eye
     * judges light by ratios, so each tenfold of light adds the same amount.
     */
    fun percent(lux: Float, min: Int, max: Int): Int {
        val low = min.coerceIn(0, 100)
        val high = max.coerceIn(low, 100)
        // A sensor value that is no number counts as darkness; calculated with, it would lead below the lower limit.
        val light = if (lux.isNaN()) 0f else lux.coerceAtLeast(0f)
        val share = (log10(light + 1.0) / log10(FULL_LUX + 1.0)).coerceIn(0.0, 1.0)
        return (low + (high - low) * share).toInt()
    }

    /** Whether the light has changed clearly since [before]: about twice or half as bright. */
    fun differs(before: Float, now: Float): Boolean {
        val ratio = (now + 5f) / (before + 5f)
        return ratio > 2f || ratio < 0.5f
    }
}
