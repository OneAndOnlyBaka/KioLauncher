// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class IceServersTest {
    private fun needed(json: String) = IceServers.needed(Json.parseToJsonElement(json)).toString()

    @Test
    fun nobodyInTheInternetIsAsked() {
        assertEquals("""{"iceServers":[]}""", needed("""{"iceServers":[{"urls":["stun:stun.example:3478","stun:stun.example:80"]},{"urls":"STUNS:x"}]}"""))
        assertEquals("""{"iceServers":[]}""", needed("{}"))
        assertEquals("{}", IceServers.needed(null).toString())
        assertEquals("{}", IceServers.needed(JsonPrimitive("x")).toString())
    }

    @Test
    fun aRelayStays() {
        assertEquals(
            """{"iceTransportPolicy":"relay","iceServers":[{"urls":["turn:relay.example"],"username":"u","credential":"c"}]}""",
            needed("""{"iceTransportPolicy":"relay","iceServers":[{"urls":["stun:relay.example","turn:relay.example"],"username":"u","credential":"c"}]}"""),
        )
        assertEquals("""{"iceServers":[{"urls":["turns:relay.example"]}]}""", needed("""{"iceServers":[{"urls":"turns:relay.example"}, 5]}"""))
    }
}
