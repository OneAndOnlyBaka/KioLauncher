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
}
