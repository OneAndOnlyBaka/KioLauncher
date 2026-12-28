// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.announce

import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Something Home Assistant wants to be heard on the panel: a sentence to speak, a sound to play,
 * or both (the sound first, as a chime). Plain text is a sentence; JSON may carry
 * `message`, `url`, `volume` (0–100), `language`, `engine`, `wake` and `stop`.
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
) {
    companion object {
        private const val MAX_MESSAGE = 1000
        private const val MAX_URL = 1000

        fun parse(payload: String): Announcement? {
            val text = payload.trim()
            if (text.isEmpty()) return null
            if (!text.startsWith("{")) return Announcement(message = text.take(MAX_MESSAGE))
            val json = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            fun string(key: String) = json.text(key)?.trim().orEmpty()
            val url = string("url")
            if (url.isNotEmpty() && !validUrl(url)) return null
            val result = Announcement(
                message = string("message").take(MAX_MESSAGE),
                url = url,
                volume = (json["volume"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 100),
                language = string("language"),
                engine = string("engine"),
                wake = (json["wake"] as? JsonPrimitive)?.booleanOrNull ?: false,
                stop = (json["stop"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
            return result.takeIf { it.stop || it.message.isNotEmpty() || it.url.isNotEmpty() }
        }

        private fun validUrl(url: String): Boolean {
            if (url.length > MAX_URL || url.any { it.isWhitespace() || it.isISOControl() }) return false
            return url.startsWith("http://") || url.startsWith("https://") || (url.startsWith("/") && !url.startsWith("//"))
        }

        /** A path is taken from the Home Assistant server at [base]; a full address stays as it is. */
        fun resolve(base: String, url: String): String = if (url.startsWith("/")) base.trimEnd('/') + url else url
    }
}
