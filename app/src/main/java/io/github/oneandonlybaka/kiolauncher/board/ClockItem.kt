// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.text
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * What an item means. The colour follows from it and from the colour of the clock; [icon] stands
 * beside an item that names none, so that nothing important is told by its colour alone.
 */
enum class Tone(val id: String, val icon: String?) {
    Alarm("alarm", "mdi:alarm-light"),
    Warning("warning", "mdi:alert"),
    Info("info", "mdi:information"),
    Done("done", "mdi:check-circle"),
    Neutral("neutral", null);

    /** Who comes first where there is not room for all; everything that is not urgent counts the same. */
    val level: Int get() = if (urgent) ordinal else Info.ordinal
    val urgent: Boolean get() = this == Alarm || this == Warning
}

/** How far something is. */
sealed interface Gauge {
    data class Percent(val value: Int) : Gauge

    /** It goes on, and nobody knows for how long. */
    data object Spinner : Gauge

    /** Runs down on the tablet, silently; [duration] in milliseconds from the moment the item came. */
    data class Countdown(val duration: Long) : Gauge
}

/** One thing Home Assistant wants to be seen on the clock. */
data class ClockItem(
    /** Items with the same id replace each other. */
    val id: String,
    val text: String,
    /** Items of one category share a line. */
    val category: String? = null,
    val tone: Tone = Tone.Neutral,
    /** As Home Assistant names it, `mdi:washing-machine`. */
    val icon: String? = null,
    val gauge: Gauge? = null,
    val timeoutSeconds: Int = ClockItemJson.DEFAULT_TIMEOUT_SECONDS,
) {
    /** How long it is shown, in milliseconds: a countdown not much longer than it runs. */
    val lifetime: Long
        get() {
            val timeout = timeoutSeconds * 1000L
            return if (gauge is Gauge.Countdown) minOf(timeout, gauge.duration + ClockItemJson.AFTER_COUNTDOWN_MS) else timeout
        }
}

/** An item and when it came, as a time of day: that is what still holds after a restart. */
data class PlacedItem(val item: ClockItem, val since: Long) {
    /**
     * Milliseconds until it goes, at [now]. Never more than it has altogether: a tablet that starts without network
     * may have its clock behind for a while, and the item then seems to come from the future.
     */
    fun left(now: Long): Long = minOf(since + item.lifetime - now, item.lifetime)
}

sealed interface ClockItemCommand {
    data class Show(val item: ClockItem) : ClockItemCommand
    data class Remove(val id: String) : ClockItemCommand
}

/** The JSON of `kiolauncher/<id>/clock/item`, and of the file that outlasts a restart. */
object ClockItemJson {
    const val DEFAULT_TIMEOUT_SECONDS = 24 * 3600
    const val MAX_TIMEOUT_SECONDS = 7 * 24 * 3600

    /** A countdown that is over stays this long at zero. */
    const val AFTER_COUNTDOWN_MS = 60_000L
    private const val MAX_ICON = 100
    private const val SPINNER = "spinner"
    private val NAME = Regex("[A-Za-z0-9_.-]{1,64}")

    /** Blanks and breaks, control characters, and those that turn the writing direction. */
    private val BLANKS = Regex("[\\s\\p{Cc}\u2028\u2029\u202A-\u202E\u2066-\u2069]+")

    /** More marks on one letter than any language needs would paint over the neighbouring lines. */
    private val HEAPED = Regex("(\\p{M}{4})[\\p{M}\\u200C\\u200D]+")
    private val KEYS = setOf("id", "text", "category", "tone", "icon", "progress", "countdown", "timeout")

    /** Returns null if the payload is not usable. */
    fun parse(payload: String): ClockItemCommand? {
        val root = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
        // A template in Home Assistant that has nothing to say often says null.
        val json = JsonObject(root.filterValues { it !is JsonNull })
        // A key nobody knows is a typing error: an alarm must not become an ordinary line because of it.
        if (!KEYS.containsAll(json.keys)) return null
        val id = json.text("id")?.takeIf { it.matches(NAME) } ?: return null
        if (json.keys == setOf("id")) return ClockItemCommand.Remove(id)
        // Only an empty text takes the item away. One that was forgotten is a mistake.
        val text = json.text("text")?.replace(BLANKS, " ")?.replace(HEAPED, "$1")?.trim() ?: return null
        if (text.isEmpty()) return ClockItemCommand.Remove(id)
        return item(json, id, shortened(text))?.let(ClockItemCommand::Show)
    }

    private fun item(json: JsonObject, id: String, text: String): ClockItem? {
        val category = if ("category" in json) json.text("category")?.takeIf { it.matches(NAME) } ?: return null else null
        val tone = if ("tone" in json) Tone.entries.find { it.id == json.text("tone") } ?: return null else Tone.Neutral
        val icon = if ("icon" in json) json.text("icon")?.trim()?.takeIf { it.length <= MAX_ICON } ?: return null else null
        if ("progress" in json && "countdown" in json) return null
        val gauge = when {
            "progress" in json -> progress(json["progress"]) ?: return null
            "countdown" in json -> Gauge.Countdown(TimerJson.parseDuration(json["countdown"] as? JsonPrimitive) ?: return null)
            else -> null
        }
        val timeout = if ("timeout" in json) (json["timeout"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..MAX_TIMEOUT_SECONDS } ?: return null else DEFAULT_TIMEOUT_SECONDS
        return ClockItem(id, text, category, tone, icon?.ifEmpty { null }, gauge, timeout)
    }

    /** A number, also one written as a text or with a fraction, as templates in Home Assistant make them. */
    private fun progress(raw: JsonElement?): Gauge? {
        val value = raw as? JsonPrimitive ?: return null
        if (value.isString && value.content == SPINNER) return Gauge.Spinner
        val number = value.content.trim().toDoubleOrNull() ?: value.doubleOrNull ?: return null
        return if (number in 0.0..100.0) Gauge.Percent(number.roundToInt()) else null
    }

    /** Ends between two words, unless the last one is so long that much would be lost. */
    private fun shortened(text: String): String {
        if (text.length <= Config.MAX_CLOCK_LINE) return text
        val room = Config.MAX_CLOCK_LINE - 1
        val blank = text.lastIndexOf(' ', room)
        val end = if (blank > room / 2) blank else room
        return text.take(end).dropLastWhile { it.isHighSurrogate() }.trimEnd() + "…"
    }

    fun store(items: List<PlacedItem>): String = buildJsonArray {
        for ((item, since) in items) add(
            buildJsonObject {
                put("id", item.id)
                put("text", item.text)
                item.category?.let { put("category", it) }
                put("tone", item.tone.id)
                item.icon?.let { put("icon", it) }
                when (val gauge = item.gauge) {
                    is Gauge.Percent -> put("progress", gauge.value)
                    Gauge.Spinner -> put("progress", SPINNER)
                    is Gauge.Countdown -> put("countdown", gauge.duration / 1000)
                    null -> Unit
                }
                put("timeout", item.timeoutSeconds)
                put("since", since)
            },
        )
    }.toString()

    /** What cannot be read is left out. */
    fun restore(text: String): List<PlacedItem> {
        val list = runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return emptyList()
        return list.mapNotNull { entry ->
            val json = entry as? JsonObject ?: return@mapNotNull null
            val since = (json["since"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            (parse(JsonObject(json - "since").toString()) as? ClockItemCommand.Show)?.let { PlacedItem(it.item, since) }
        }
    }
}
