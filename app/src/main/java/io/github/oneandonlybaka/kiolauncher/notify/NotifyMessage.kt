// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import io.github.oneandonlybaka.kiolauncher.board.Gauge
import io.github.oneandonlybaka.kiolauncher.board.GaugeJson
import io.github.oneandonlybaka.kiolauncher.board.GaugeJson.store
import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class NotifyAction(val id: String, val label: String)

/**
 * A message from Home Assistant, sent as JSON to `kiolauncher/<id>/notify`:
 * `{"id":"door","title":"Front door","message":"Someone rang","actions":[{"id":"open","label":"Open"}],"timeout":60,"wake":true}`
 */
data class NotifyMessage(
    /** Messages with the same id replace each other. */
    val id: String,
    val title: String,
    val message: String,
    val actions: List<NotifyAction>,
    /** Seconds until the message disappears on its own; 0 = stays until answered. */
    val timeoutSeconds: Int,
    /** Switch the display on for this message. */
    val wake: Boolean,
    val media: List<Media> = emptyList(),
    val call: CallUse = CallUse.Never,
    /** How far something is, below the text. */
    val gauge: Gauge? = null,
    /** When a countdown began, as a time of day: that is what still holds after a restart. 0 without one. */
    val since: Long = 0,
) {
    /** Nothing to read and nothing to see. */
    val isEmpty get() = title.isEmpty() && message.isEmpty() && media.isEmpty()
}

/** A waiting message as it is kept over a restart; [expiresAt] is 0 if it stays until answered. */
data class StoredMessage(val message: NotifyMessage, val expiresAt: Long) {
    /**
     * Milliseconds until it ends, at [now]. Never more than its own timeout: a tablet that starts with its clock
     * behind, as one without network does, would otherwise show it for as long as the clock was behind.
     */
    fun left(now: Long): Long {
        val longest = (message.timeoutSeconds.takeIf { it > 0 } ?: NotifyJson.MAX_TIMEOUT_SECONDS) * 1000L
        if (expiresAt <= now) return 0
        // Out of range also where the difference is too big for a number.
        return (expiresAt - now).takeIf { it in 1..longest } ?: longest
    }
}

sealed interface NotifyCommand {
    data class Show(val message: NotifyMessage) : NotifyCommand

    /** Other pictures, another order or another gauge for a message that is still waiting. What is null stays, as everything else does. */
    data class Update(val id: String, val media: List<Media>?, val wake: Boolean, val gauge: Gauge? = null) : NotifyCommand

    /** Neither text nor pictures: take the message with this id away again. */
    data class Remove(val id: String) : NotifyCommand
}

object NotifyJson {
    const val DEFAULT_ID = "default"
    const val MAX_ACTIONS = 4
    const val MAX_TIMEOUT_SECONDS = 24 * 3600

    /** How long a message that is meant for a call only waits for one, unless it says so itself. */
    const val CALL_WAIT_SECONDS = 60
    private const val MAX_TEXT = 500
    private const val MAX_ID = 64
    private const val MAX_LABEL = 40
    private const val ONLY = "only"

    /** Returns null if the payload is not usable. A plain text payload is shown as a message without buttons. */
    fun parse(payload: String): NotifyCommand? {
        val text = payload.trim()
        if (text.isEmpty()) return NotifyCommand.Remove(DEFAULT_ID)
        if (!text.startsWith("{")) {
            return NotifyCommand.Show(NotifyMessage(DEFAULT_ID, "", text.take(MAX_TEXT), emptyList(), 0, false))
        }
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        val id = root.text("id")?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_ID) ?: DEFAULT_ID
        val title = root.text("title")?.trim().orEmpty().take(MAX_TEXT)
        val message = root.text("message")?.trim().orEmpty().take(MAX_TEXT)
        val media = Media.parse(root["media"]) ?: return null
        val gauge = GaugeJson.parse(root) { return null }
        val wake = (root["wake"] as? JsonPrimitive)?.booleanOrNull ?: false
        if ((root["update"] as? JsonPrimitive)?.booleanOrNull == true) {
            val pictures = media.takeIf { root["media"] is JsonArray }
            return if (pictures != null || gauge != null) NotifyCommand.Update(id, pictures, wake, gauge) else null
        }
        if (title.isEmpty() && message.isEmpty() && media.isEmpty()) return NotifyCommand.Remove(id)

        val actions = parseActions(root["actions"]) ?: return null
        if (actions.size > MAX_ACTIONS) return null
        val timeout = when (val raw = root["timeout"]) {
            null, JsonNull -> 0
            else -> (raw as? JsonPrimitive)?.intOrNull?.takeIf { it in 0..MAX_TIMEOUT_SECONDS } ?: return null
        }
        val call = parseCall(root["call"]) ?: return null
        val wait = if (call == CallUse.Only && timeout == 0) CALL_WAIT_SECONDS else timeout
        return NotifyCommand.Show(NotifyMessage(id, title, message, actions, wait, wake, media, call, gauge))
    }

    private fun parseCall(raw: JsonElement?): CallUse? {
        if (raw == null || raw is JsonNull) return CallUse.Never
        val value = raw as? JsonPrimitive ?: return null
        return when {
            value.isString -> CallUse.Only.takeIf { value.content == ONLY }
            else -> value.booleanOrNull?.let { if (it) CallUse.Also else CallUse.Never }
        }
    }

    /** The buttons of a message; none if the field is missing, null if it is not a list of buttons with an id each. */
    internal fun parseActions(raw: JsonElement?): List<NotifyAction>? {
        if (raw == null) return emptyList()
        if (raw !is JsonArray) return null
        return raw.map { item ->
            val button = item as? JsonObject ?: return null
            val id = button.text("id")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val label = button.text("label")?.trim()?.takeIf { it.isNotEmpty() } ?: id
            NotifyAction(id.take(MAX_ID), label.take(MAX_LABEL))
        }
    }

    /** Payload for `notify/response` and the event entity. [type] is "action", "dismissed", "timeout" or "dropped". */
    fun response(type: String, id: String, action: String?): String = buildJsonObject {
        put("event_type", type)
        put("id", id)
        if (action != null) put("action", action)
    }.toString()

    /** The waiting messages as one JSON text, for the file that outlasts a restart. */
    fun store(entries: List<StoredMessage>): String = buildJsonArray {
        for ((message, expiresAt) in entries) {
            val media = Media.store(message.media)
            add(
                buildJsonObject {
                    put("id", message.id)
                    put("title", message.title)
                    put("message", message.message)
                    put("timeout", message.timeoutSeconds)
                    put("wake", message.wake)
                    put("expires_at", expiresAt)
                    put("media", media)
                    store(message.gauge)
                    if (message.since > 0) put("since", message.since)
                    if (message.call == CallUse.Only) put("call", ONLY) else put("call", message.call == CallUse.Also)
                    putJsonArray("actions") {
                        for (action in message.actions) {
                            add(buildJsonObject { put("id", action.id); put("label", action.label) })
                        }
                    }
                },
            )
        }
    }.toString()

    /** Reads what [store] wrote; entries that cannot be read are left out. */
    fun restore(text: String): List<StoredMessage> {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonArray ?: return emptyList()
        return root.mapNotNull { item ->
            if (item !is JsonObject) return@mapNotNull null
            val show = parse(item.toString()) as? NotifyCommand.Show ?: return@mapNotNull null
            val expiresAt = (item["expires_at"] as? JsonPrimitive)?.longOrNull ?: 0
            val since = (item["since"] as? JsonPrimitive)?.longOrNull ?: 0
            StoredMessage(show.message.copy(since = since.coerceAtLeast(0)), expiresAt.coerceAtLeast(0))
        }
    }
}
