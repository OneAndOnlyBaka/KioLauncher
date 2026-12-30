// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.media

import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Servers that help two sides of a stream to find each other. */
internal object IceServers {
    /**
     * What Home Assistant says about the connection, without the STUN servers. Those stand in the internet, and all
     * they do is tell the tablet its public address, which no camera at home needs. A relay (TURN) was set up on purpose
     * and stays.
     */
    fun needed(configuration: JsonElement?): JsonObject {
        val given = configuration as? JsonObject ?: return JsonObject(emptyMap())
        val servers = (given["iceServers"] as? JsonArray).orEmpty().mapNotNull { server ->
            val fields = server as? JsonObject ?: return@mapNotNull null
            val urls = (fields["urls"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: listOfNotNull(fields.text("urls"))
            val relays = urls.filter { it.startsWith("turn", ignoreCase = true) }
            if (relays.isEmpty()) null else JsonObject(fields + ("urls" to JsonArray(relays.map(::JsonPrimitive))))
        }
        return JsonObject(given + ("iceServers" to JsonArray(servers)))
    }
}
