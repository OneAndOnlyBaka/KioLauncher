// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import io.github.oneandonlybaka.kiolauncher.data.text
import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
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
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * One alarm of the launcher's own alarm clock.
 *
 * [days] empty means a one-off alarm: it rings on [date] (or at the next occurrence of the time
 * if no date is given) and switches itself off afterwards. [skip] is one date of a repeating alarm
 * that is left out ("not tomorrow"), [pause] a whole stretch of days (a vacation). [tone] is the URI of the sound; empty means the system's
 * default alarm tone. With [music] set the alarm plays that through Music Assistant instead, getting
 * louder up to [musicVolume] percent; the tone is then what rings if the music does not come.
 * With [insist] it does not give up when nobody answers, see [AlarmCenter].
 */
data class Alarm(
    val id: String,
    val name: String = "",
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    val days: Set<DayOfWeek> = emptySet(),
    val date: LocalDate? = null,
    val skip: LocalDate? = null,
    val pause: AlarmPause? = null,
    val tone: String = "",
    val snoozeMinutes: Int = DEFAULT_SNOOZE,
    val music: AlarmMusic? = null,
    val musicVolume: Int = DEFAULT_MUSIC_VOLUME,
    val shuffle: Boolean = false,
    val insist: Boolean = false,
) {
    val time: LocalTime get() = LocalTime.of(hour, minute)
    val repeating: Boolean get() = days.isNotEmpty()

    companion object {
        const val DEFAULT_SNOOZE = 9
        const val MAX_SNOOZE = 60
        const val DEFAULT_MUSIC_VOLUME = 40
        const val MIN_MUSIC_VOLUME = 5
        const val MAX_NAME = 40
        const val MAX_ALARMS = 50

        /** Ids become part of MQTT topics and Home Assistant entity ids. */
        fun isValidId(id: String) = id.matches(Regex("[a-z0-9_]{1,24}"))
    }
}

/**
 * The days on which a repeating alarm stays silent, first and last included. Without [from] it has
 * begun already. It belongs to one alarm: an alarm made during a vacation knows nothing of it.
 */
data class AlarmPause(val from: LocalDate?, val until: LocalDate) {
    operator fun contains(day: LocalDate) = (from == null || !day.isBefore(from)) && !day.isAfter(until)
}

/** A radio station or playlist of Music Assistant: its address there, what to call it, and which of the two it is. */
data class AlarmMusic(val uri: String, val name: String, val type: String) {
    companion object {
        const val RADIO = "radio"
        const val PLAYLIST = "playlist"
        val TYPES = setOf(RADIO, PLAYLIST)
        const val MAX_URI = 300
        const val MAX_NAME = 80
    }
}

object AlarmSchedule {
    /** When [alarm] rings next after [now], or null if it is off or its one-off date has passed. */
    fun next(alarm: Alarm, now: LocalDateTime): LocalDateTime? = next(alarm, now.toLocalDate()) { it.isAfter(now) }

    /**
     * The same, counted in moments on the clock of [zone], where one day of the year lacks an hour and another has
     * one twice. It is the time on the alarm that is returned; [moment] says when that is. Comparing clock times
     * instead goes wrong in those hours: a time in the hour that comes twice would be due again and again, and
     * never ring, if the alarm was set during it.
     */
    fun next(alarm: Alarm, after: Instant, zone: ZoneId): LocalDateTime? =
        next(alarm, after.atZone(zone).toLocalDate()) { moment(it, zone).isAfter(after) }

    /**
     * The moment at which the clock of [zone] shows [time]. A time it skips, as it is put forward, counts as the
     * moment of the jump: the alarm rings no later than asked for, and one set after the jump is for the next day.
     * Of a time that comes twice it is the first.
     */
    fun moment(time: LocalDateTime, zone: ZoneId): Instant =
        zone.rules.getTransition(time)?.takeIf { it.isGap }?.instant ?: time.atZone(zone).toInstant()

    private fun next(alarm: Alarm, today: LocalDate, toCome: (LocalDateTime) -> Boolean): LocalDateTime? {
        if (!alarm.enabled) return null
        if (!alarm.repeating) {
            val date = alarm.date
            if (date != null) return date.atTime(alarm.time).takeIf(toCome)
            val sameDay = today.atTime(alarm.time)
            return if (toCome(sameDay)) sameDay else sameDay.plusDays(1)
        }
        // A pause can be longer than the days searched: look on from its end.
        val afterPause = alarm.pause?.until?.plusDays(1)?.takeIf { it.isAfter(today) }
        return listOfNotNull(today, afterPause).firstNotNullOfOrNull { firstFrom(it, alarm, toCome) }
    }

    private fun firstFrom(start: LocalDate, alarm: Alarm, toCome: (LocalDateTime) -> Boolean): LocalDateTime? =
        (0L..DAYS_SEARCHED).asSequence().map(start::plusDays)
            .filter { it.dayOfWeek in alarm.days && it != alarm.skip && alarm.pause?.contains(it) != true }
            .map { it.atTime(alarm.time) }
            .firstOrNull(toCome)

    /** The moment at which [alarm] became due after [from] and not later than [now]; null if it did not. */
    fun dueAt(alarm: Alarm, from: Instant, now: Instant, zone: ZoneId): Instant? =
        next(alarm, from, zone)?.let { moment(it, zone) }?.takeIf { !it.isAfter(now) }

    /** The last day of the pause that is on at [today], the latest if alarms differ; null if none is paused. */
    fun pausedUntil(alarms: List<Alarm>, today: LocalDate): LocalDate? =
        alarms.filter { it.enabled && it.repeating }.mapNotNull { it.pause }.filter { today in it }.maxOfOrNull { it.until }

    /** The alarm that rings first, with its time. */
    fun next(alarms: List<Alarm>, now: LocalDateTime): Pair<Alarm, LocalDateTime>? =
        alarms.mapNotNull { alarm -> next(alarm, now)?.let { alarm to it } }.minByOrNull { it.second }

    /** The alarm that rings first after [after] on the clock of [zone], with the moment it does. */
    fun next(alarms: List<Alarm>, after: Instant, zone: ZoneId): Pair<Alarm, Instant>? =
        alarms.mapNotNull { alarm -> next(alarm, after, zone)?.let { alarm to moment(it, zone) } }.minByOrNull { it.second }

    /**
     * Tidies an alarm at [now]: a one-off alarm whose time has passed is switched off,
     * and a skipped date or a pause that lies in the past is forgotten.
     */
    fun settle(alarm: Alarm, now: LocalDateTime): Alarm = settle(alarm, now.toLocalDate()) { it.isAfter(now) }

    /** The same on the clock of [zone], see [next]. */
    fun settle(alarm: Alarm, now: Instant, zone: ZoneId): Alarm =
        settle(alarm, now.atZone(zone).toLocalDate()) { moment(it, zone).isAfter(now) }

    private fun settle(alarm: Alarm, today: LocalDate, toCome: (LocalDateTime) -> Boolean): Alarm {
        var result = alarm
        val skip = alarm.skip
        if (skip != null && !toCome(skip.atTime(alarm.time))) result = result.copy(skip = null)
        val pause = alarm.pause
        if (pause != null && (!alarm.repeating || today.isAfter(pause.until))) result = result.copy(pause = null)
        if (!alarm.repeating && alarm.enabled && alarm.date != null && next(alarm, today, toCome) == null) {
            result = result.copy(enabled = false)
        }
        return result
    }

    private const val DAYS_SEARCHED = 14L
}

/** Alarms as JSON: for the file on the tablet, the retained MQTT state and commands from Home Assistant. */
object AlarmJson {
    private val dayIds = mapOf(
        "mon" to DayOfWeek.MONDAY, "tue" to DayOfWeek.TUESDAY, "wed" to DayOfWeek.WEDNESDAY,
        "thu" to DayOfWeek.THURSDAY, "fri" to DayOfWeek.FRIDAY, "sat" to DayOfWeek.SATURDAY, "sun" to DayOfWeek.SUNDAY,
    )

    fun dayId(day: DayOfWeek): String = dayIds.entries.first { it.value == day }.key

    fun encode(alarm: Alarm): JsonObject = buildJsonObject {
        put("id", alarm.id)
        put("name", alarm.name)
        put("time", "%02d:%02d".format(Locale.ROOT, alarm.hour, alarm.minute))
        put("enabled", alarm.enabled)
        putJsonArray("days") { alarm.days.sorted().forEach { add(JsonPrimitive(dayId(it))) } }
        alarm.date?.let { put("date", it.toString()) }
        alarm.skip?.let { put("skip", it.toString()) }
        alarm.pause?.let { pause ->
            putJsonObject("pause") {
                pause.from?.let { put("from", it.toString()) }
                put("until", pause.until.toString())
            }
        }
        put("tone", alarm.tone)
        put("snooze_minutes", alarm.snoozeMinutes)
        alarm.music?.let {
            putJsonObject("music") {
                put("uri", it.uri)
                put("name", it.name)
                put("type", it.type)
            }
        }
        put("music_volume", alarm.musicVolume)
        put("shuffle", alarm.shuffle)
        put("insist", alarm.insist)
    }

    fun encode(alarms: List<Alarm>): String = buildJsonArray { alarms.forEach { add(encode(it)) } }.toString()

    /** Moments by the ids of alarms. */
    fun encode(times: Map<String, Long>): JsonObject = buildJsonObject { times.forEach { (id, at) -> put(id, at) } }

    fun decodeList(text: String): List<Alarm> = runCatching {
        (Json.parseToJsonElement(text) as JsonArray).mapNotNull { (it as? JsonObject)?.let { o -> merge(null, o).alarm } }
    }.getOrDefault(emptyList())

    class Result(val alarm: Alarm?, val errors: List<String>)

    /**
     * Applies the fields of [json] to [base] (or to a new alarm). Unknown keys and invalid values are
     * reported; a new alarm needs at least a valid time.
     */
    fun merge(base: Alarm?, json: JsonObject): Result {
        val id = json.text("id") ?: base?.id
        if (id == null || !Alarm.isValidId(id)) return Result(null, listOf("id: use 1-24 characters of a-z, 0-9 and _"))

        val errors = ArrayList<String>()
        var hour = base?.hour
        var minute = base?.minute
        if ("time" in json) {
            val time = json.text("time")?.let(::parseTime)
            if (time == null) errors += "time: expected HH:MM" else {
                hour = time.hour
                minute = time.minute
            }
        }
        if (hour == null || minute == null) return Result(null, errors.ifEmpty { listOf("time: missing") })

        var alarm = (base ?: Alarm(id = id, hour = hour, minute = minute)).copy(id = id, hour = hour, minute = minute)
        for ((key, value) in json) {
            val changed = withField(alarm, key, value)
            if (changed == null) errors += problem(key) else alarm = changed
        }
        return Result(alarm, errors)
    }

    /** Whether [json] asks for its alarm to be removed. Takes `"true"` as text too, as `enabled` does. */
    fun deletes(json: JsonObject): Boolean = (json["delete"] as? JsonPrimitive)?.booleanOrNull == true

    /** `06:30`, or a time with seconds, of which only hour and minute are used. */
    private fun parseTime(text: String): LocalTime? =
        runCatching { LocalTime.parse(if (text.length == TIME_LENGTH) text else text.take(TIME_WITH_SECONDS_LENGTH)) }.getOrNull()

    /** [alarm] with the field [key] set to [value]; null if the key is unknown or the value is not one it takes. */
    private fun withField(alarm: Alarm, key: String, value: JsonElement): Alarm? = when (key) {
        // Dealt with before the other fields, or by the caller.
        "id", "time", "delete" -> alarm
        "name" -> value.textOrNull()?.let { alarm.copy(name = it.trim().take(Alarm.MAX_NAME)) }
        "enabled" -> (value as? JsonPrimitive)?.booleanOrNull?.let { alarm.copy(enabled = it) }
        "days" -> parseDays(value)?.let { alarm.copy(days = it) }
        "date", "skip" -> withDate(alarm, key, value)
        "pause" -> withPause(alarm, value)
        "tone" -> value.textOrNull()?.let { alarm.copy(tone = it) }
        "snooze_minutes" -> (value as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..Alarm.MAX_SNOOZE }
            ?.let { alarm.copy(snoozeMinutes = it) }
        "music" -> withMusic(alarm, value)
        "music_volume" -> (value as? JsonPrimitive)?.intOrNull?.takeIf { it in Alarm.MIN_MUSIC_VOLUME..100 }
            ?.let { alarm.copy(musicVolume = it) }
        "shuffle" -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull?.let { alarm.copy(shuffle = it) }
        "insist" -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull?.let { alarm.copy(insist = it) }
        else -> null
    }

    /** What is reported when [withField] could not take the value of [key]. */
    private fun problem(key: String): String = when (key) {
        "name", "tone" -> "$key: expected text"
        "enabled", "shuffle", "insist" -> "$key: expected true or false"
        "days" -> "days: expected a list of mon, tue, wed, thu, fri, sat, sun"
        "date", "skip" -> "$key: expected YYYY-MM-DD"
        "pause" -> "pause: expected {\"from\": \"YYYY-MM-DD\", \"until\": \"YYYY-MM-DD\"} or null"
        "snooze_minutes" -> "snooze_minutes: expected 1-${Alarm.MAX_SNOOZE}"
        "music" -> "music: expected {\"uri\": …, \"type\": \"radio\" or \"playlist\", \"name\": …} or null"
        "music_volume" -> "music_volume: expected ${Alarm.MIN_MUSIC_VOLUME}-100"
        else -> "${key.take(MAX_KEY_ECHOED)}: unknown"
    }

    /** A list of day names, of which the first three letters count; null if one of them is no day. */
    private fun parseDays(value: JsonElement): Set<DayOfWeek>? {
        val days = (value as? JsonArray)?.map { (it as? JsonPrimitive)?.content?.lowercase()?.take(DAY_ID_LENGTH)?.let(dayIds::get) }
        if (days == null || days.any { it == null }) return null
        return days.filterNotNull().toSet()
    }

    /** Sets the date or the skipped date; an empty text or `null` takes it away. */
    private fun withDate(alarm: Alarm, key: String, value: JsonElement): Alarm? {
        val raw = value.textOrNull()
        val cleared = value is JsonPrimitive && (raw == "" || value.content == "null")
        val date = if (cleared) {
            null
        } else {
            raw?.let(::parseDate) ?: return null
        }
        return if (key == "date") alarm.copy(date = date) else alarm.copy(skip = date)
    }

    /** `2026-12-31`. The parser takes years with nine digits as well, whose milliseconds no longer fit a number. */
    private fun parseDate(text: String): LocalDate? =
        runCatching { LocalDate.parse(text) }.getOrNull()?.takeIf { it.year in YEARS }

    /** Sets the days on which the alarm stays silent; `null` or an empty text ends the pause. */
    private fun withPause(alarm: Alarm, value: JsonElement): Alarm? {
        if (value is JsonNull || (value as? JsonPrimitive)?.content == "") return alarm.copy(pause = null)
        val pause = (value as? JsonObject)?.let(::parsePause) ?: return null
        return alarm.copy(pause = pause)
    }

    /** `{"from":"2027-01-01","until":"2027-01-09"}`, the first of them optional; null if it is anything else. */
    fun parsePause(json: JsonObject): AlarmPause? {
        // A misspelt "from" would otherwise silence the alarm at once.
        if (json.keys.any { it != "from" && it != "until" }) return null
        val from = json["from"]?.takeIf { it !is JsonNull }?.let { it.textOrNull()?.let(::parseDate) ?: return null }
        val until = json["until"].textOrNull()?.let(::parseDate) ?: return null
        return AlarmPause(from, until).takeIf { from == null || !until.isBefore(from) }
    }

    /** Sets what the alarm plays; `null` or an empty text makes it ring its tone again. */
    private fun withMusic(alarm: Alarm, value: JsonElement): Alarm? {
        if (value is JsonNull || (value as? JsonPrimitive)?.content == "") return alarm.copy(music = null)
        val music = value as? JsonObject
        fun field(name: String) = music?.get(name).textOrNull()?.trim()
        val uri = field("uri")?.takeIf { it.isNotEmpty() && it.length <= AlarmMusic.MAX_URI } ?: return null
        val type = field("type")?.takeIf { it in AlarmMusic.TYPES } ?: return null
        return alarm.copy(music = AlarmMusic(uri, (field("name") ?: "").take(AlarmMusic.MAX_NAME).ifEmpty { uri }, type))
    }

    private const val MAX_KEY_ECHOED = 24
    private val YEARS = 2000..2199
    private const val TIME_LENGTH = "HH:MM".length
    private const val TIME_WITH_SECONDS_LENGTH = "HH:MM:SS".length
    private const val DAY_ID_LENGTH = 3
}
