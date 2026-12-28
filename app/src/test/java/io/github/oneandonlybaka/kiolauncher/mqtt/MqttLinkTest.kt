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
    fun nothingStaysUnderAnOldPrefix() {
        assertEquals(
            mapOf("kio/a/availability" to "", "kio/a/state/page" to ""),
            MqttLink.farewell("kio/a/availability", listOf("kio/a/availability", "kio/a/state/page")),
        )
    }
}
