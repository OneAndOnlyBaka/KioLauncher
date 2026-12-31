// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import io.github.oneandonlybaka.kiolauncher.data.HaPath
import io.github.oneandonlybaka.kiolauncher.data.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** A picture or a camera's stream that goes with a message. */
data class Media(
    val kind: Kind,
    /** For a stream a camera of Home Assistant; for a picture also an image entity, a path there or a web address. */
    val source: String,
    val label: String = "",
    /** The higher, the further to the front. */
    val priority: Int = 0,
) {
    enum class Kind { Camera, Image }

    /** What stays the same when only the label or the priority changes, so that a stream can go on. */
    val key: String get() = "${kind.name}:$source"

    companion object {
        const val MAX_MEDIA = 12
        private const val MAX_LABEL = 60
        private const val MAX_ENTITY = 255
        private val CAMERA = Regex("camera\\.[a-z0-9_]+")
        private val PICTURE = Regex("(camera|image)\\.[a-z0-9_]+")

        fun isEntity(source: String) = source.length <= MAX_ENTITY && PICTURE.matches(source)

        /** The entries of `media`; none if the field is missing, null if one of them cannot be used. */
        fun parse(raw: JsonElement?): List<Media>? {
            if (raw == null || raw is JsonNull) return emptyList()
            if (raw !is JsonArray || raw.size > MAX_MEDIA) return null
            return raw.map { item -> (item as? JsonObject)?.let(::entry) ?: return null }
        }

        private fun entry(item: JsonObject): Media? {
            val camera = item.text("camera")?.trim()
            val image = item.text("image")?.trim()
            val priority = when (val value = item["priority"]) {
                null, JsonNull -> 0
                else -> (value as? JsonPrimitive)?.intOrNull ?: return null
            }
            val label = item.text("label")?.trim().orEmpty().take(MAX_LABEL)
            return when {
                camera != null && image == null -> camera.takeIf { it.length <= MAX_ENTITY && CAMERA.matches(it) }?.let { Media(Kind.Camera, it, label, priority) }
                image != null && camera == null -> image.takeIf { isEntity(it) || HaPath.isAddress(it) }?.let { Media(Kind.Image, it, label, priority) }
                else -> null
            }
        }

        fun store(media: List<Media>): JsonArray = buildJsonArray {
            for (entry in media) add(
                buildJsonObject {
                    put(if (entry.kind == Kind.Camera) "camera" else "image", entry.source)
                    put("label", entry.label)
                    put("priority", entry.priority)
                },
            )
        }
    }
}

/** Whether a message is shown together with a call. */
enum class CallUse {
    /** Its pictures wait until the call is over. */
    Never,

    /** Shown at once, and with a call while there is one. */
    Also,

    /** Shown with a call only; gone when the call ends. */
    Only,
}

/** Which of the waiting messages are shown where, and in which order their pictures come. */
object Gallery {
    /** What there is to see without a call. */
    fun outsideCall(messages: List<NotifyMessage>) = messages.filter { it.call != CallUse.Only }

    /**
     * The small cards. During a call, what belongs to it is shown beside it instead. Those older than the pictures in
     * front wait beneath them, or they would cover the pictures and their buttons.
     */
    fun cards(messages: List<NotifyMessage>, inCall: Boolean): List<NotifyMessage> {
        val shown = outsideCall(messages)
        val covered = front(messages, inCall)?.let(shown::indexOf) ?: -1
        return shown.drop(covered + 1).filter { it.media.isEmpty() && !(inCall && it.call == CallUse.Also) }
    }

    /** The message with pictures that lies in front, the newest. */
    fun front(messages: List<NotifyMessage>, inCall: Boolean): NotifyMessage? =
        if (inCall) null else outsideCall(messages).lastOrNull { it.media.isNotEmpty() }

    /** What Home Assistant meant for a call, newest first. */
    fun atCall(messages: List<NotifyMessage>) = messages.filter { it.call != CallUse.Never }.asReversed()

    /** What Home Assistant says or asks during a call: only the newest, or the card would not fit beside the pictures. */
    fun question(messages: List<NotifyMessage>): NotifyMessage? =
        atCall(messages).firstOrNull { it.title.isNotEmpty() || it.message.isNotEmpty() || it.actions.isNotEmpty() || it.gauge != null }

    /** The pictures of [messages] by priority; equal ones as they were sent. The same one is shown once. */
    fun inOrder(messages: List<NotifyMessage>): List<Media> = sorted(messages.flatMap { it.media })

    /** What goes with a call through the intercom beside the pictures of its [cameras], which are shown anyway. */
    fun beside(cameras: List<String>, media: List<Media>): List<Media> =
        sorted(media).filterNot { it.kind == Media.Kind.Camera && it.source in cameras }

    private fun sorted(media: List<Media>) = media.sortedByDescending { it.priority }.distinctBy { it.key }
}
