// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.announce

import io.github.oneandonlybaka.kiolauncher.data.HaPath
import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Something Home Assistant wants to be heard on the panel: a sentence to speak, a sound to play,
 * or both (the sound first, as a chime). Plain text is a sentence; JSON may carry
 * `message`, `url`, `volume` (0–100), `language`, `engine`, `wake`, `stop`, and an `id` to be told what became of it.
 */
data class Announcement(
    val message: String = "",
    /** A sound: `http(s)://…`, or a path on the Home Assistant server such as `/local/ding.mp3`. */
    val url: String = "",
    /** Media volume in percent for as long as it plays; null leaves the volume alone. */
    val volume: Int? = null,
    val language: String = "",
    /** The speech engine in Home Assistant, e.g. `tts.piper`; empty takes the voice assistant's. */
    val engine: String = "",
    /** Also switch the display on. */
    val wake: Boolean = false,
    /** Stops what is playing and drops what waits. */
    val stop: Boolean = false,
    /** Whoever gives one is told what became of it. */
    val id: String = "",
) {
    /** What became of it: [problem] is empty if it was heard. */
    fun result(problem: String): String = buildJsonObject {
        put("id", id)
        put("heard", problem.isEmpty())
        if (problem.isNotEmpty()) put("problem", problem)
    }.toString()

    companion object {
        private const val MAX_MESSAGE = 1000
        private val ID = Regex("[A-Za-z0-9_-]{0,64}")

        /** A language tag, or the id of a speech engine. */
        private const val MAX_NAME = 100

        /** Where Home Assistant keeps sounds; some of it is handed out only with the token. */
        private val SOUND_PATHS = listOf("/local/", "/media/", "/api/tts_proxy/")

        fun parse(payload: String): Announcement? {
            val text = payload.trim()
            if (text.isEmpty()) return null
            if (!text.startsWith("{")) return Announcement(message = text.take(MAX_MESSAGE))
            val json = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            fun string(key: String) = json.text(key)?.trim().orEmpty()
            val url = string("url")
            if (url.isNotEmpty() && !HaPath.isAddress(url)) return null
            if (string("language").length > MAX_NAME || string("engine").length > MAX_NAME) return null
            if ("id" in json && json.text("id")?.matches(ID) != true) return null
            val result = Announcement(
                message = string("message").take(MAX_MESSAGE),
                url = url,
                volume = (json["volume"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 100),
                language = string("language"),
                engine = string("engine"),
                wake = (json["wake"] as? JsonPrimitive)?.booleanOrNull ?: false,
                stop = (json["stop"] as? JsonPrimitive)?.booleanOrNull ?: false,
                id = string("id"),
            )
            return result.takeIf { it.stop || it.message.isNotEmpty() || it.url.isNotEmpty() }
        }

        /** Whether the access token may go along when the sound at [url] is fetched. */
        fun tokenAllowed(url: String): Boolean = HaPath.tokenAllowed(url, SOUND_PATHS)

        fun resolve(base: String, url: String): String = HaPath.resolve(base, url)
    }
}
