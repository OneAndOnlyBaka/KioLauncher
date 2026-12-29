// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

/** Templates that Home Assistant renders, and renders again whenever what they show changes. */
object HaTemplate {
    /**
     * Connects to Home Assistant and hands every rendering of [template] to [onResult],
     * until Home Assistant refuses the template or the connection ends.
     */
    suspend fun watch(home: HomeAccess, template: String, onResult: (JsonElement) -> Unit) {
        val socket = HaSocket.connect(home)
        try {
            watch(socket, template, onResult)
        } finally {
            socket.close()
        }
    }

    /** The same over a connection that is there already and stays open afterwards. */
    suspend fun watch(socket: HaSocket, template: String, onResult: (JsonElement) -> Unit) {
        val channel = socket.command("render_template") { put("template", template) }
        try {
            for (message in channel) {
                if ((message["success"] as? JsonPrimitive)?.content == "false") return
                val result = (message["event"] as? JsonObject)?.get("result") ?: continue
                onResult(result)
            }
        } finally {
            socket.release(channel)
        }
    }

    /**
     * The [size] texts of a list rendered with `to_json`: a list, or a list written out as text.
     * What is `null` in it becomes an empty text. Null if it is anything else.
     */
    fun texts(result: JsonElement, size: Int): List<String>? {
        val list = when (result) {
            is JsonArray -> result
            is JsonPrimitive -> runCatching { Json.parseToJsonElement(result.content) as? JsonArray }.getOrNull()
            else -> null
        } ?: return null
        if (list.size != size) return null
        return list.map { if (it is JsonNull) "" else (it as? JsonPrimitive)?.content.orEmpty() }
    }
}
