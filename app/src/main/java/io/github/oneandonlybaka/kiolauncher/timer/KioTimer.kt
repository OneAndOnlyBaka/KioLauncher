// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.timer

import io.github.oneandonlybaka.kiolauncher.data.text
import java.time.Instant
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * One countdown. While it runs, [endsAt] (epoch milliseconds) is what counts; while it is paused,
 * [pausedLeft] holds the remaining milliseconds. [ringing] is set once it has run out and until
 * somebody stops it.
 */
data class KioTimer(
    val id: String,
    val name: String = "",
    val duration: Long,
    val endsAt: Long,
    val pausedLeft: Long? = null,
    val ringing: Boolean = false,
) {
    val paused: Boolean get() = pausedLeft != null
    fun left(now: Long): Long = (pausedLeft ?: (endsAt - now)).coerceAtLeast(0)

    /** Held at [now] with what is left; one that is held already or rings stays as it is. */
    fun pausedAt(now: Long): KioTimer = if (paused || ringing) this else copy(pausedLeft = left(now))

    /** Running again from [now] with what was left; one that was not held stays as it is. */
    fun resumedAt(now: Long): KioTimer = pausedLeft?.let { copy(endsAt = now + it, pausedLeft = null) } ?: this

    /**
     * [extra] milliseconds longer. One that rings starts again with just that. Never more is left than the
     * longest timer has: adding again and again is no way around [MAX_DURATION].
     */
    fun extendedAt(extra: Long, now: Long): KioTimer {
        val added = extra.coerceIn(0, MAX_DURATION)
        return when {
            ringing -> copy(endsAt = now + added, ringing = false)
            pausedLeft != null -> copy(pausedLeft = (pausedLeft + added).coerceAtMost(MAX_DURATION))
            else -> copy(endsAt = (endsAt + added).coerceAtMost(now + MAX_DURATION))
        }
    }

    companion object {
        const val MIN_DURATION = 1000L
        const val MAX_DURATION = 24 * 3600 * 1000L
        const val MAX_TIMERS = 20
        const val MAX_NAME = 40
        fun isValidId(id: String) = id.matches(Regex("[a-z0-9_]{1,24}"))

        /** A timer started at [now]. It runs as long as it says: [duration] is brought within the limits for both. */
        fun started(id: String, name: String, duration: Long, now: Long): KioTimer {
            val length = duration.coerceIn(MIN_DURATION, MAX_DURATION)
            return KioTimer(id, name, length, now + length)
        }
    }
}

sealed interface TimerCommand {
    data class Set(val id: String?, val name: String, val duration: Long) : TimerCommand
    data class Pause(val id: String) : TimerCommand
    data class Resume(val id: String) : TimerCommand
    data class Cancel(val id: String) : TimerCommand
    data class Add(val id: String, val duration: Long) : TimerCommand
    /** Silences a timer that has run out. */
    data class Stop(val id: String) : TimerCommand
    data object CancelAll : TimerCommand
}

object TimerJson {
    /** "HH:MM:SS", "MM:SS" or a number of seconds, to milliseconds. */
    fun parseDuration(value: JsonPrimitive?): Long? {
        value ?: return null
        val seconds = if (value.isString) {
            val parts = value.content.trim().split(":").map(::part).map { it ?: return null }
            when (parts.size) {
                1 -> parts[0]
                2 -> parts[0] * MINUTE + parts[1]
                3 -> parts[0] * HOUR + parts[1] * MINUTE + parts[2]
                else -> return null
            }
        } else {
            value.longOrNull ?: return null
        }
        // Looked at before it is multiplied: a number big enough would come out small again.
        return seconds.takeIf { it in KioTimer.MIN_DURATION / 1000..KioTimer.MAX_DURATION / 1000 }?.times(1000)
    }

    /** One part of "HH:MM:SS": figures only, so that "1:-30" is no half minute, and few enough to be added up. */
    private fun part(text: String): Long? = text.takeIf { it.length in 1..MAX_PART_DIGITS && it.all { c -> c in '0'..'9' } }?.toLong()

    private fun obj(payload: String) = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull()

    /** `{"id":"pasta","name":"Pasta","duration":"00:09:00"}`; id and name are optional. */
    fun parseSet(payload: String): TimerCommand.Set? {
        val json = obj(payload) ?: return null
        val duration = parseDuration(json["duration"] as? JsonPrimitive) ?: return null
        val id = json.text("id")
        if (id != null && !KioTimer.isValidId(id)) return null
        return TimerCommand.Set(id, json.text("name").orEmpty().trim().take(KioTimer.MAX_NAME), duration)
    }

    /** `{"command":"pause","id":"pasta"}`; "add" also takes a duration, "cancel_all" needs no id. */
    fun parseCommand(payload: String): TimerCommand? {
        val json = obj(payload) ?: return null
        val command = json.text("command") ?: return null
        if (command == "cancel_all") return TimerCommand.CancelAll
        val id = json.text("id") ?: return null
        return when (command) {
            "pause" -> TimerCommand.Pause(id)
            "resume" -> TimerCommand.Resume(id)
            "cancel" -> TimerCommand.Cancel(id)
            "stop" -> TimerCommand.Stop(id)
            "add" -> parseDuration(json["duration"] as? JsonPrimitive)?.let { TimerCommand.Add(id, it) }
            else -> null
        }
    }

    fun encodeStore(timers: List<KioTimer>): String = buildJsonArray {
        for (timer in timers) add(buildJsonObject {
            put("id", timer.id)
            put("name", timer.name)
            put("duration", timer.duration)
            put("ends_at", timer.endsAt)
            timer.pausedLeft?.let { put("paused_left", it) }
            put("ringing", timer.ringing)
        })
    }.toString()

    fun decodeStore(text: String): List<KioTimer> = runCatching {
        (Json.parseToJsonElement(text) as JsonArray).mapNotNull { element ->
            val stored = element as? JsonObject ?: return@mapNotNull null
            fun long(key: String) = (stored[key] as? JsonPrimitive)?.longOrNull
            KioTimer(
                id = stored.text("id") ?: return@mapNotNull null,
                name = stored.text("name").orEmpty(),
                duration = long("duration") ?: return@mapNotNull null,
                endsAt = long("ends_at") ?: return@mapNotNull null,
                pausedLeft = long("paused_left"),
                ringing = (stored["ringing"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
        }
    }.getOrDefault(emptyList())

    /** Attributes of the "active timers" sensor in Home Assistant. */
    fun attributes(timers: List<KioTimer>, now: Long): String = buildJsonObject {
        put("timers", buildJsonArray {
            for (timer in timers.sortedBy { it.left(now) }) add(buildJsonObject {
                put("id", timer.id)
                put("name", timer.name)
                put("remaining", clock(timer.left(now)))
                put("paused", timer.paused)
                put("ringing", timer.ringing)
                if (!timer.paused) put("ends_at", Instant.ofEpochMilli(timer.endsAt).toString())
            })
        })
    }.toString()

    /** With what is left in milliseconds, as another tablet that shows the same timer needs it. */
    fun event(type: String, timer: KioTimer, now: Long): String = buildJsonObject {
        put("event_type", type)
        put("id", timer.id)
        put("name", timer.name)
        put("left", if (timer.ringing) 0 else timer.left(now))
    }.toString()

    /** Remaining time as shown to people: 9:05 or 1:02:03, rounded up to the full second. */
    fun clock(millis: Long): String {
        val seconds = (millis + 999) / 1000
        return if (seconds >= HOUR) {
            "%d:%02d:%02d".format(Locale.ROOT, seconds / HOUR, seconds % HOUR / MINUTE, seconds % MINUTE)
        } else {
            "%d:%02d".format(Locale.ROOT, seconds / MINUTE, seconds % MINUTE)
        }
    }

    /** Seconds in a minute and in an hour. */
    private const val MINUTE = 60
    private const val HOUR = 3600
    private const val MAX_PART_DIGITS = 6
}
