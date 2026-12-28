// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

/**
 * Lets at most [max] events through within any [windowMs]. For what arrives over MQTT and makes
 * itself heard or seen: nothing an automation sends comes near the limit, a flood does.
 */
class RateLimit(private val max: Int, private val windowMs: Long) {
    private val times = ArrayDeque<Long>()

    /** True if an event at [now] (any steady clock, in milliseconds) may pass; it then counts. */
    @Synchronized
    fun allow(now: Long): Boolean {
        while (times.isNotEmpty() && now - times.first() >= windowMs) times.removeFirst()
        if (times.size >= max) return false
        times.addLast(now)
        return true
    }
}
