// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

/**
 * How many wrong patterns and passwords there were, and until when the pad is blocked for them.
 * Kept across restarts, so that starting the launcher anew is no way to more tries.
 *
 * [blockedUntil] is a time of day in milliseconds: the count of seconds since the start of the
 * tablet begins anew with every restart.
 */
data class TryLimit(val failures: Int = 0, val blocks: Int = 0, val blockedUntil: Long = 0) {

    /** Milliseconds the pad stays blocked at [now]; 0 if it can be used. */
    fun blockedFor(now: Long): Long {
        // A clock that was set back must not turn a pause into days: it is never longer than it was when it began.
        val until = blockedUntil.coerceAtMost(now + PAUSES_MS[(blocks - 1).coerceIn(0, PAUSES_MS.lastIndex)])
        return (until - now).coerceAtLeast(0)
    }

    /** After a try at [now]. The right one forgets everything; every fifth wrong one blocks, each time longer. */
    fun after(ok: Boolean, now: Long): TryLimit = when {
        ok -> TryLimit()
        failures + 1 < MAX_FAILURES -> copy(failures = failures + 1)
        else -> TryLimit(failures = 0, blocks = blocks + 1, blockedUntil = now + PAUSES_MS[blocks.coerceIn(0, PAUSES_MS.lastIndex)])
    }

    companion object {
        const val MAX_FAILURES = 5

        /**
         * Half a minute at first, ten minutes in the end. No longer: a child at a wall panel must not
         * lock the household out for hours.
         */
        val PAUSES_MS = listOf(30_000L, 60_000L, 120_000L, 300_000L, 600_000L)
    }
}
