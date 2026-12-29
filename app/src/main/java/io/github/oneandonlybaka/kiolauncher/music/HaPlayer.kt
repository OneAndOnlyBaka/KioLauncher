// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The tablet's own music player as Home Assistant sees it: a `media_player` entity, usually the
 * Squeezelite player provided by the Music Assistant integration.
 */
class HaPlayer(private val socket: HaSocket, val entity: String) {
    /** State of the player. [available] is false while Home Assistant does not see it. */
    data class State(val state: String, val volume: Double?) {
        val playing get() = state == "playing"
        val available get() = state != "unavailable" && state != "unknown"
    }

    val valid: Boolean get() = isEntity(entity)

    suspend fun read(): State? {
        if (!valid) return null
        val channel = socket.command("render_template") {
            put("template", "{{ states('$entity') }}|{{ state_attr('$entity', 'volume_level') }}")
        }
        return try {
            withTimeoutOrNull(READ_TIMEOUT_MS) {
                for (message in channel) {
                    val result = ((message["event"] as? JsonObject)?.get("result") as? JsonPrimitive)?.content
                    if (result != null) return@withTimeoutOrNull parse(result)
                    if ((message["success"] as? JsonPrimitive)?.content == "false") return@withTimeoutOrNull null
                }
                null
            }
        } finally {
            channel.close()
        }
    }

    suspend fun setVolume(level: Double): Boolean = service("media_player", "volume_set") { put("volume_level", level) }

    /** Calls a service on this player; [data] adds to the entity id. */
    suspend fun service(domain: String, name: String, data: JsonObjectBuilder.() -> Unit = {}): Boolean {
        if (!valid) return false
        val result = socket.call("call_service", SERVICE_TIMEOUT_MS) {
            put("domain", domain)
            put("service", name)
            putJsonObject("service_data") {
                put("entity_id", entity)
                data()
            }
        }
        return (result?.get("success") as? JsonPrimitive)?.content == "true"
    }

    companion object {
        private const val READ_TIMEOUT_MS = 3_000L
        private const val SERVICE_TIMEOUT_MS = 8_000L
        private val ENTITY = Regex("media_player\\.[a-z0-9_]{1,80}")

        fun isEntity(value: String): Boolean = ENTITY.matches(value)

        /** `playing|0.6` as rendered by the template in [read]. */
        fun parse(rendered: String): State? {
            val parts = rendered.trim().split('|')
            if (parts.size != 2) return null
            // "nan" and "inf" are numbers to the parser; calculated with, they would be sent back as a volume.
            return State(parts[0].trim(), parts[1].trim().toDoubleOrNull()?.takeIf { it in 0.0..1.0 })
        }
    }
}
