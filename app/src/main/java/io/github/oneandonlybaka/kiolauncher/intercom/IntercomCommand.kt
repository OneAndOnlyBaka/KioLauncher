// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import io.github.oneandonlybaka.kiolauncher.data.text
import io.github.oneandonlybaka.kiolauncher.notify.Media
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction
import io.github.oneandonlybaka.kiolauncher.notify.NotifyJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Somebody the panel can call: a room, or all of them. What the id stands for only Home Assistant knows. */
data class IntercomTarget(val id: String, val name: String)

/** What one panel tells the other about how it can be reached, in the words of WebRTC (SDP). */
data class TalkDescription(val kind: Kind, val sdp: String) {
    enum class Kind(val id: String) { Offer("offer"), Answer("answer") }
}

/** Why Home Assistant ends a call. [open]: such a one is still waiting for somebody, so this does not concern a conversation. */
enum class EndReason(val id: String, val open: Boolean = true) {
    Unanswered("unanswered"),
    Declined("declined"),
    Busy("busy"),

    /** Another panel was faster. */
    Taken("taken"),
    Failed("failed", open = false),
}

/**
 * What Home Assistant can ask of the intercom. Nothing here answers a call or starts one: both open the microphone, and
 * that takes a touch at the panel.
 */
sealed interface IntercomCommand {
    /**
     * Someone rings: a door, whose picture and sound come from [camera] in Home Assistant, or another panel. With
     * neither there is nobody to talk to, only the buttons. [media] is what else there is to see, without sound.
     */
    data class Ring(
        val id: String,
        val name: String,
        val camera: String?,
        val panel: Boolean,
        val timeoutSeconds: Int,
        val actions: List<NotifyAction>,
        val media: List<Media> = emptyList(),
        /** Home Assistant's name for the panel that calls. */
        val from: String? = null,
    ) : IntercomCommand

    /** With [from] it is over only for whoever speaks with that one: of several that were called, not all took the call. */
    data class End(val id: String, val reason: EndReason?, val from: String? = null) : IntercomCommand

    /** Says something about the door of the call [id] on its card for a moment: whether it has really opened. */
    data class Note(val id: String, val text: String) : IntercomCommand
    data class Targets(val targets: List<IntercomTarget>) : IntercomCommand

    /** It rings where this panel has called, and does so for [timeoutSeconds]. */
    data class Reached(val id: String, val timeoutSeconds: Int) : IntercomCommand

    /** [from], the other side of the call [id], has put it on hold, or taken it back, and that [at] a time by its own clock. */
    data class Hold(val id: String, val on: Boolean, val from: String, val at: Long) : IntercomCommand

    /**
     * [from], with whom this panel speaks in the call [id], has brought somebody in: another panel, [peer], or a door through
     * its [camera]. The two get a connection of their own, [leg]; the one that is [outgoing] waits for the other's offer.
     */
    data class Join(
        val id: String,
        val from: String,
        val leg: String,
        val name: String,
        val peer: String?,
        val camera: String?,
        val outgoing: Boolean,
    ) : IntercomCommand

    /**
     * [from] is Home Assistant's name for who says it, so that the answer finds its way back there. [target] is whom
     * that one takes the call to be for; who called compares it with whom it has called.
     */
    data class Signal(val id: String, val description: TalkDescription, val from: String? = null, val target: String? = null) : IntercomCommand
}

object IntercomJson {
    const val MAX_TARGETS = 12
    const val MAX_SDP = 16 * 1024
    const val DEFAULT_TIMEOUT_SECONDS = 45
    private const val MAX_NAME = 60
    private const val MAX_CANDIDATES = 40
    private val TIMEOUT_SECONDS = 5..300
    private val ID = Regex("[A-Za-z0-9_.-]{1,64}")

    /** Null if [payload] is not a command, or one with something in it that does not belong there. */
    fun parse(payload: String): IntercomCommand? {
        // Taken apart, a text needs several times its length.
        if (payload.length > MAX_SDP * 2) return null
        val root = runCatching { Json.parseToJsonElement(payload.trim()) }.getOrNull() as? JsonObject ?: return null
        val command = root.text("command")
        if (command == "targets") return targets(root["targets"])?.let(IntercomCommand::Targets)
        val id = root.text("id")?.takeIf(ID::matches) ?: return null
        val from = root["from"]?.let { root.text("from")?.takeIf(ID::matches) ?: return null }
        return when (command) {
            "ring" -> ring(id, root, from)
            "join" -> join(id, root, from ?: return null)
            "hold" -> {
                val at = (root["at"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
                IntercomCommand.Hold(id, flag(root, "on") ?: return null, from ?: return null, at)
            }
            "note" -> name(root.text("text"))?.let { IntercomCommand.Note(id, it) }
            "reached" -> timeout(root)?.let { IntercomCommand.Reached(id, it) }
            "end" -> {
                val reason = root["reason"]
                if (reason == null || reason is JsonNull) return IntercomCommand.End(id, null, from)
                EndReason.entries.firstOrNull { it.id == root.text("reason") }?.let { IntercomCommand.End(id, it, from) }
            }
            "signal" -> {
                val kind = TalkDescription.Kind.entries.firstOrNull { it.id == root.text("type") } ?: return null
                val sdp = root.text("sdp")?.takeIf(::isSoundOnly) ?: return null
                val target = root["target"]?.let { root.text("target")?.takeIf(ID::matches) ?: return null }
                IntercomCommand.Signal(id, TalkDescription(kind, sdp), from, target)
            }
            else -> null
        }
    }

    private fun ring(id: String, root: JsonObject, from: String?): IntercomCommand.Ring? {
        val name = name(root.text("name")) ?: return null
        val camera = root["camera"].let { if (it == null || it is JsonNull) null else camera(it) ?: return null }
        val panel = when (root["panel"]) {
            null, JsonNull -> false
            else -> flag(root, "panel") ?: return null
        }
        if (panel && camera != null) return null
        val timeout = timeout(root) ?: return null
        val actions = NotifyJson.parseActions(root["actions"])?.takeIf { it.size <= NotifyJson.MAX_ACTIONS } ?: return null
        val media = Media.parse(root["media"]) ?: return null
        return IntercomCommand.Ring(id, name, camera, panel, timeout, actions, media, from)
    }

    private fun join(id: String, root: JsonObject, from: String): IntercomCommand.Join? {
        val leg = root.text("leg")?.takeIf(ID::matches) ?: return null
        val name = name(root.text("name")) ?: return null
        val peer = root["peer"]?.let { root.text("peer")?.takeIf(ID::matches) ?: return null }
        val camera = root["camera"]?.let { camera(it) ?: return null }
        if ((peer == null) == (camera == null)) return null
        return IntercomCommand.Join(id, from, leg, name, peer, camera, outgoing = flag(root, "outgoing") ?: return null)
    }

    private fun camera(raw: JsonElement): String? =
        (raw as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.startsWith("camera.") && Media.isEntity(it) }

    private fun flag(root: JsonObject, name: String): Boolean? = (root[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    private fun timeout(root: JsonObject): Int? = when (val raw = root["timeout"]) {
        null, JsonNull -> DEFAULT_TIMEOUT_SECONDS
        else -> (raw as? JsonPrimitive)?.intOrNull?.takeIf { it in TIMEOUT_SECONDS }
    }

    private fun name(raw: String?): String? = raw?.filterNot(Char::isISOControl)?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() }

    private fun targets(raw: Any?): List<IntercomTarget>? {
        val list = raw as? JsonArray ?: return null
        if (list.size > MAX_TARGETS) return null
        val targets = list.map { item ->
            val fields = item as? JsonObject ?: return null
            IntercomTarget(fields.text("id")?.takeIf(ID::matches) ?: return null, name(fields.text("name")) ?: return null)
        }
        return targets.takeIf { it.distinctBy(IntercomTarget::id).size == it.size }
    }

    /** Whether [sdp] describes one encrypted line for sound and nothing else: no picture, no data. */
    internal fun isSoundOnly(sdp: String): Boolean {
        if (sdp.length > MAX_SDP || !sdp.startsWith("v=0") || sdp.any { it.isISOControl() && it != '\r' && it != '\n' }) return false
        val lines = sdp.lines().map(String::trim)
        val media = lines.filter { it.startsWith("m=") }
        return media.size == 1 && media.single().startsWith("m=audio ") &&
            lines.any { it.startsWith("a=fingerprint:sha-256 ") } && lines.none { it.startsWith("a=crypto:") } &&
            lines.count { it.startsWith("a=candidate:") } <= MAX_CANDIDATES
    }

    /** The list of whom to call as it is kept over a restart; [restore] reads it. */
    fun store(targets: List<IntercomTarget>): String = buildJsonArray {
        for (target in targets) add(buildJsonObject { put("id", target.id); put("name", target.name) })
    }.toString()

    fun restore(text: String): List<IntercomTarget> =
        runCatching { Json.parseToJsonElement(text) }.getOrNull()?.let(::targets).orEmpty()
}

/** What the panel tells Home Assistant; [details] is what else belongs to it, by the names of the fields. */
data class IntercomEvent(val type: String, val id: String, val details: Map<String, String> = emptyMap()) {
    constructor(type: String, id: String, vararg details: Pair<String, String>) : this(type, id, details.toMap())

    fun json(): String = buildJsonObject {
        put("event_type", type)
        put("id", id)
        for ((name, value) in details) put(name, value)
    }.toString()

    companion object {
        const val CALL = "call"
        const val ANSWERED = "answered"
        const val DECLINED = "declined"
        const val ENDED = "ended"
        const val TIMEOUT = "timeout"
        const val BUSY = "busy"
        const val ACTION = "action"
        const val HELD = "held"
        const val RESUMED = "resumed"

        /** Two that this panel speaks with are to speak with each other as well. */
        const val JOIN = "join"
        val TYPES = listOf(CALL, ANSWERED, DECLINED, ENDED, TIMEOUT, BUSY, ACTION, HELD, RESUMED, JOIN)

        /**
         * For [io.github.oneandonlybaka.kiolauncher.mqtt.Topics.intercomSignal]: not an event, as Home
         * Assistant would keep each in its history. [target] and [to] say whom this panel has called and who has answered.
         */
        fun signal(id: String, description: TalkDescription, target: String?, to: String?): String = buildJsonObject {
            put("id", id)
            if (target != null) put("target", target)
            if (to != null) put("to", to)
            put("type", description.kind.id)
            put("sdp", description.sdp)
        }.toString()
    }
}
