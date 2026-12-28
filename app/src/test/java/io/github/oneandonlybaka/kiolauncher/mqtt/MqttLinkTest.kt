// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import org.junit.Assert.assertEquals
import org.junit.Test

class MqttLinkTest {
    @Test
    fun aBrokerThatIsLeftHearsThatTheTabletIsOffline() {
        assertEquals(mapOf("kio/a/availability" to "offline"), MqttLink.farewell("kio/a/availability", emptyList()))
    }

    @Test
    fun aLostBrokerIsTriedAgainLaterEachTimeUpToHalfAMinute() {
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (0..6).map(MqttLink::reconnectDelayMs))
        assertEquals(30_000L, MqttLink.reconnectDelayMs(Int.MAX_VALUE))
        assertEquals(1_000L, MqttLink.reconnectDelayMs(-1))
    }

    @Test
    fun nothingStaysUnderAnOldPrefix() {
        assertEquals(
            mapOf("kio/a/availability" to "", "kio/a/state/page" to ""),
            MqttLink.farewell("kio/a/availability", listOf("kio/a/availability", "kio/a/state/page")),
        )
    }
}
