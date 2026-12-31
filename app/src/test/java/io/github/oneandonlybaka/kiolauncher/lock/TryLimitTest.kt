// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import org.junit.Assert.assertEquals
import org.junit.Test

class TryLimitTest {
    private fun wrong(limit: TryLimit, times: Int, now: Long) = (1..times).fold(limit) { it, _ -> it.after(ok = false, now = now) }

    @Test
    fun `four wrong tries do not block`() {
        assertEquals(0, wrong(TryLimit(), 4, now = 1_000).blockedFor(1_000))
    }

    @Test
    fun `the fifth wrong try blocks for half a minute`() {
        val limit = wrong(TryLimit(), 5, now = 1_000)
        assertEquals(30_000, limit.blockedFor(1_000))
        assertEquals(0, limit.blockedFor(31_000))
    }

    @Test
    fun `every block is longer, up to ten minutes`() {
        var limit = TryLimit()
        val pauses = (1..7).map {
            limit = wrong(limit, 5, now = 0)
            limit.blockedFor(0)
        }
        assertEquals(listOf(30_000L, 60_000L, 120_000L, 300_000L, 600_000L, 600_000L, 600_000L), pauses)
    }

    @Test
    fun `the right try forgets everything`() {
        val limit = wrong(TryLimit(), 14, now = 0).after(ok = true, now = 0)
        assertEquals(TryLimit(), limit)
    }

    @Test
    fun `a clock set back does not make the pause longer than it began`() {
        val limit = wrong(TryLimit(), 5, now = 1_000_000_000)
        assertEquals(30_000, limit.blockedFor(0))
        assertEquals(120_000, wrong(wrong(limit, 5, now = 1_000_000_000), 5, now = 1_000_000_000).blockedFor(0))
    }

    @Test
    fun `a clock set forward ends the pause and keeps the count of blocks`() {
        val limit = wrong(TryLimit(), 5, now = 0)
        assertEquals(0, limit.blockedFor(40_000))
        assertEquals(60_000, wrong(limit, 5, now = 40_000).blockedFor(40_000))
    }

    @Test
    fun `the tries before a block are counted over any length of time`() {
        var limit = TryLimit()
        for (day in 1..4L) limit = limit.after(ok = false, now = day * 86_400_000)
        assertEquals(0, limit.blockedFor(5 * 86_400_000L))
        assertEquals(30_000, limit.after(ok = false, now = 5 * 86_400_000L).blockedFor(5 * 86_400_000L))
    }

    @Test
    fun `after a pause there are four tries again before the next, longer one`() {
        val first = wrong(TryLimit(), 5, now = 0)
        val four = wrong(first, 4, now = 30_000)
        assertEquals(0, four.blockedFor(30_000))
        assertEquals(60_000, four.after(ok = false, now = 30_000).blockedFor(30_000))
    }

    @Test
    fun `a pause ends at its last millisecond and not before`() {
        val limit = wrong(TryLimit(), 5, now = 1_000)
        assertEquals(1, limit.blockedFor(30_999))
        assertEquals(0, limit.blockedFor(31_000))
        assertEquals(0, limit.blockedFor(4_000_000_000_000))
    }

    @Test
    fun `the right try after pauses begins with the short pause again`() {
        val limit = wrong(TryLimit(), 25, now = 0).after(ok = true, now = 600_000)
        assertEquals(30_000, wrong(limit, 5, now = 600_000).blockedFor(600_000))
    }

    @Test
    fun `a stored end far in the future blocks no longer than the longest pause`() {
        assertEquals(30_000, TryLimit(blocks = 1, blockedUntil = Long.MAX_VALUE).blockedFor(1_000))
        assertEquals(600_000, TryLimit(blocks = Int.MAX_VALUE, blockedUntil = Long.MAX_VALUE).blockedFor(1_000))
        assertEquals(30_000, TryLimit(blocks = 0, blockedUntil = Long.MAX_VALUE).blockedFor(1_000))
        assertEquals(30_000, TryLimit(blocks = -7, blockedUntil = Long.MAX_VALUE).blockedFor(1_000))
    }

    @Test
    fun `guessing as fast as the pauses allow gives a few hundred tries a day`() {
        var limit = TryLimit()
        var now = 0L
        var tries = 0
        while (now < 86_400_000) {
            now += limit.blockedFor(now)
            limit = limit.after(ok = false, now = now)
            tries++
        }
        // Five every ten minutes once the pauses are at their longest; a pattern has some 390 000 possibilities.
        assertEquals(true, tries in 700..750)
    }
}
