// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import kotlin.math.abs

/**
 * Decides whether a touch was meant for the button it hit. Cards appear by themselves, and their buttons change and
 * move while somebody reaches for them: a finger already on its way would then answer a call or open a door nobody
 * wanted opened. So a touch counts only if it began a moment after the buttons came to stand where they are. All
 * times are in milliseconds of the same clock.
 */
class TapGuard {
    private var settledAt = 0L
    private var touchedAt: Long? = null
    private var x = 0f
    private var y = 0f

    /** The buttons have just appeared, or others have taken their place. */
    fun changed(now: Long) {
        settledAt = now + SETTLE_MS
    }

    /** The buttons now stand at [x], [y]. A shift of up to [slack] is too small to bring another one under the finger. */
    fun placed(x: Float, y: Float, slack: Float, now: Long) {
        if (abs(x - this.x) <= slack && abs(y - this.y) <= slack) return
        this.x = x
        this.y = y
        changed(now)
    }

    /** A finger came down on one of the buttons. */
    fun touched(at: Long) {
        touchedAt = at
    }

    /** Whether the press just made counts. One without a finger, by a keyboard or a screen reader, always does. */
    fun allows(): Boolean {
        val began = touchedAt ?: return true
        touchedAt = null
        return began >= settledAt
    }

    companion object {
        /** Shorter than anybody needs to see new buttons and touch one of them on purpose. */
        const val SETTLE_MS = 400L
    }
}
