// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import io.github.oneandonlybaka.kiolauncher.data.replaceWith
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What `alarm/command` asks for. */
internal sealed interface AlarmCommand {
    /** Without [id] for what rings, whichever it is; without [minutes] for as long as is set in the alarm. */
    data class Snooze(val id: String?, val minutes: Int? = null) : AlarmCommand

    /** Without [id] for what rings or, if nothing does, for every snoozed alarm, see [AlarmEnds.dismissed]. */
    data class Dismiss(val id: String?) : AlarmCommand

    companion object {
        /**
         * `{"command":"snooze"}`, `{"command":"dismiss"}` or `{"command":"dismiss","id":"weekdays"}`; a plain word
         * works too. "snooze" takes an id as well, and "minutes" from 1 to 60. Null if it is none of them.
         */
        fun parse(payload: String): AlarmCommand? {
            val json = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            val command = (json?.get("command") as? JsonPrimitive)?.content ?: payload.trim()
            val minutes = json?.get("minutes")?.takeIf { it != JsonNull }?.let {
                (it as? JsonPrimitive)?.content?.toIntOrNull()?.takeIf { value -> value in 1..60 } ?: return null
            }
            val make: (String?) -> AlarmCommand = when (command.lowercase()) {
                "snooze" -> { id -> Snooze(id, minutes) }
                "dismiss", "stop", "off" -> ::Dismiss
                else -> return null
            }
            // An id that cannot be one is refused and not passed over: the command would stop another alarm.
            return when (val id = json?.get("id")) {
                null, JsonNull -> make(null)
                else -> (id as? JsonPrimitive)?.takeIf { it.isString && Alarm.isValidId(it.content) }?.let { make(it.content) }
            }
        }
    }
}

/** The alarm that rings next and when. [snoozed] marks a snoozed alarm coming back. */
data class NextAlarm(val alarm: Alarm, val at: LocalDateTime, val snoozed: Boolean) {
    /** Whether the head line and the clock show it: an alarm days away only distracts there. */
    fun isNear(now: LocalDateTime): Boolean = !at.isAfter(now.plusHours(SHOWN_HOURS_AHEAD))

    private companion object {
        const val SHOWN_HOURS_AHEAD = 24L
    }
}

/**
 * When each alarm was last changed by somebody, and which were deleted when, in epoch milliseconds. Whoever keeps an
 * alarm the same on several tablets needs both: which change was the last one, and whether an alarm that is missing
 * was deleted or only lost, as on a tablet that was set up anew. What belongs to the tablet alone, its tone and how loud
 * its music gets, does not count as a change.
 */
data class AlarmMarks(val changed: Map<String, Long> = emptyMap(), val deleted: Map<String, Long> = emptyMap()) {
    /**
     * What is known after the alarms went from [before] to [after] at [now]. Later than what was known in any case, also
     * while the clock is behind: somebody has done it after that.
     */
    fun after(before: List<Alarm>, after: List<Alarm>, now: Long): AlarmMarks {
        val old = before.associateBy { it.id }
        val touched = after.filter { alarm -> old[alarm.id]?.let(::shared) != shared(alarm) }.map { it.id }
        val ids = after.map { it.id }.toSet()
        val gone = old.keys - ids
        fun next(id: String) = maxOf(now, (changed[id] ?: 0) + 1, (deleted[id] ?: 0) + 1)
        return AlarmMarks(
            changed = changed.filterKeys { it in ids } + touched.associateWith(::next),
            deleted = ((deleted - ids) + gone.associateWith(::next)).entries
                .sortedByDescending { it.value }.take(MAX_DELETED).associate { it.toPair() },
        )
    }

    /** [id] was changed at [at], which is known better than by when this tablet heard of it; never later than [now]. */
    fun changedAt(id: String, at: Long, now: Long) = copy(changed = changed + (id to at.coerceIn(0, now)))

    /**
     * Without anything later than [now]: what somebody did while the clock was ahead would otherwise win over every
     * change until that time has come. Only for a clock that is known to be right.
     */
    fun until(now: Long): AlarmMarks =
        if ((changed.values + deleted.values).none { it > now }) this
        else AlarmMarks(changed.mapValues { minOf(it.value, now) }, deleted.mapValues { minOf(it.value, now) })

    private fun shared(alarm: Alarm) = alarm.copy(tone = "", musicVolume = Alarm.DEFAULT_MUSIC_VOLUME)

    companion object {
        private const val MAX_DELETED = 50
    }
}

/** How an alarm that rings ends without anybody having answered it, and the event that reports it. */
internal enum class AlarmEnd(val event: String) { COMES_BACK("snoozed"), GIVES_UP("dismissed") }

/** What [AlarmCenter] decides about alarms that end; apart from it, so that it can be tested without a tablet. */
internal object AlarmEnds {
    /** Not for ever: perhaps nobody is at home. */
    const val MAX_RETURNS = 2

    /**
     * The alarms a "dismiss" ends, of the one that rings ([ringing]) and those waiting to come back ([snoozed]).
     * Without [id] it is for what rings; only if nothing does, for every snooze: a snoozed alarm is not always the
     * next one, and would come back although it was switched off. Alarms that have not rung are never among them.
     */
    fun dismissed(id: String?, ringing: String?, snoozed: Set<String>): Set<String> = when {
        id != null -> setOfNotNull(id.takeIf { it == ringing || it in snoozed })
        ringing != null -> setOf(ringing)
        else -> snoozed
    }

    /** What becomes of [alarm] when nobody answered it, having come back [returns] times for that reason already. */
    fun unanswered(alarm: Alarm, returns: Int): AlarmEnd =
        if (alarm.insist && returns < MAX_RETURNS) AlarmEnd.COMES_BACK else AlarmEnd.GIVES_UP

    /**
     * What becomes of the alarm that rings as [due] starts to: it makes way as if nobody had answered it to the
     * end, so that Home Assistant hears of its end and oversleep protection is not lost. Null if nothing rings, or
     * if it is the same alarm, which just rings on.
     */
    fun displaced(ringing: Alarm?, due: Alarm, returns: Int): AlarmEnd? =
        ringing?.takeIf { it.id != due.id }?.let { unanswered(it, returns) }
}

/**
 * The launcher's own alarm clock. Alarms live in a file on the tablet and are scheduled with
 * Android's alarm service, so they ring without Home Assistant, without Wi-Fi and after a restart.
 *
 * An alarm nobody answers falls silent after a while. One with [Alarm.insist] first gets [insisting],
 * and then comes back a few times as if it had been snoozed. One that still rings when another becomes due
 * ends the same way, see [AlarmEnds.displaced].
 *
 * [onEvent] reports "ringing", "unanswered", "snoozed" and "dismissed", the last two with whether somebody did it or
 * nobody answered; [onRing] is called when an alarm starts.
 */
class AlarmCenter(
    /** Where the alarms are kept. */
    private val file: File,
    private val scope: CoroutineScope,
    private val wakeups: Wakeups,
    private val onEvent: (type: String, alarm: Alarm, answered: Boolean) -> Unit,
    private val onRing: (Alarm) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneNow: () -> ZoneId = ZoneId::systemDefault,
) {
    private val zone get() = zoneNow()

    private val _alarms = MutableStateFlow<List<Alarm>>(emptyList())
    val alarms: StateFlow<List<Alarm>> = _alarms

    /**
     * The alarms with what is known of their changes, always of the same moment. Whoever reports them listens to this one:
     * the times can change while the alarms stay as they are. Changed before [alarms].
     */
    val known: StateFlow<Pair<List<Alarm>, AlarmMarks>> get() = _known
    private val _known = MutableStateFlow(emptyList<Alarm>() to AlarmMarks())

    /** See [AlarmMarks]. */
    val marks get() = _known.value.second

    private fun take(list: List<Alarm>, marks: AlarmMarks) {
        _known.value = list to marks
        _alarms.value = list
    }

    private val _ringing = MutableStateFlow<Alarm?>(null)
    val ringing: StateFlow<Alarm?> = _ringing

    private val _insisting = MutableStateFlow(false)

    /** The alarm that rings has to wake by all means: nobody answered it for a while, or it has come back for that reason. */
    val insisting: StateFlow<Boolean> = _insisting

    /** How often an alarm has come back because nobody answered it. */
    private var returns = emptyMap<String, Int>()

    private val _next = MutableStateFlow<NextAlarm?>(null)
    val next: StateFlow<NextAlarm?> = _next

    private val _pausedUntil = MutableStateFlow<LocalDate?>(null)

    /** The last day of the vacation that is on for at least one alarm; null if there is none. */
    val pausedUntil: StateFlow<LocalDate?> = _pausedUntil

    /** Alarm id to the time (epoch ms) at which a snoozed alarm comes back. */
    private var snoozed = emptyMap<String, Long>()

    /** Everything due up to this moment has been dealt with. */
    private var checkedUntil = clock()
    private var silence: Job? = null

    // Loaded right away: Android may call check() through the receiver before anything else ran.
    init {
        load()
    }

    fun start() = check()

    /**
     * Home Assistant has just signed something with the time this tablet has. Not done without that: after a start without
     * a network the clock may be months behind, and would take the times of all changes along.
     */
    @Synchronized
    fun clockIsRight() {
        val right = marks.until(clock())
        if (right == marks) return
        take(_alarms.value, right)
        save()
    }

    /** Rings whatever became due since the last check, then schedules the next wake-up. */
    @Synchronized
    fun check() {
        val nowMillis = clock()
        // In moments, not in clock times: those jump when summer time begins or ends, see [AlarmSchedule.next].
        val now = Instant.ofEpochMilli(nowMillis)
        val from = Instant.ofEpochMilli(checkedUntil)
        var due: Alarm? = null
        var dueAt = Long.MIN_VALUE

        for (alarm in _alarms.value) {
            val millis = AlarmSchedule.dueAt(alarm, from, now, zone)?.toEpochMilli() ?: continue
            if (millis > dueAt) {
                due = alarm
                dueAt = millis
            }
        }
        for ((id, at) in snoozed) {
            if (at > nowMillis) continue
            val alarm = _alarms.value.firstOrNull { it.id == id } ?: continue
            if (at > dueAt) {
                due = alarm
                dueAt = at
            }
        }
        snoozed = snoozed.filterValues { it > nowMillis }
        checkedUntil = nowMillis

        // One-off alarms that just rang switch themselves off; old skip dates are forgotten.
        val rang = _alarms.value.map { alarm ->
            if (!alarm.repeating && AlarmSchedule.dueAt(alarm, from, now, zone) != null) alarm.copy(enabled = false) else alarm
        }
        put(rang)
        // Tidying up is no change that somebody made.
        take(rang.map { AlarmSchedule.settle(it, now, zone) }, marks)

        // An alarm missed by more than a few minutes (tablet was off) is not rung late.
        if (due != null && nowMillis - dueAt <= MISSED_AFTER_MS) ring(due)
        save()
        schedule()
    }

    /** One alarm makes way for another: whoever looks on is not to believe in between that it is quiet. */
    private var givingWay = false

    private fun ring(alarm: Alarm) {
        val before = _ringing.value
        givingWay = true
        try {
            AlarmEnds.displaced(before, alarm, returns[before?.id] ?: 0)?.let { end(before!!, it) }
        } finally {
            givingWay = false
        }
        // Before the alarm itself, so that music is not started only to be cut off.
        _insisting.value = alarm.insist && alarm.id in returns
        _ringing.value = alarm
        silence?.cancel()
        silence = scope.launch {
            delay(UNANSWERED_AFTER_MS)
            unanswered(alarm)
            delay(SILENCE_AFTER_MS - UNANSWERED_AFTER_MS)
            giveUp(alarm)
        }
        onEvent("ringing", alarm, true)
        onRing(alarm)
    }

    @Synchronized
    private fun unanswered(alarm: Alarm) {
        if (_ringing.value !== alarm) return
        if (alarm.insist) _insisting.value = true
        onEvent("unanswered", alarm, false)
    }

    @Synchronized
    private fun giveUp(alarm: Alarm) {
        if (_ringing.value !== alarm) return
        end(alarm, AlarmEnds.unanswered(alarm, returns[alarm.id] ?: 0))
    }

    private fun end(alarm: Alarm, end: AlarmEnd) {
        when (end) {
            AlarmEnd.COMES_BACK -> {
                val before = returns[alarm.id] ?: 0
                comeBack(alarm, answered = false)
                returns = returns + (alarm.id to before + 1)
            }
            AlarmEnd.GIVES_UP -> dismiss(alarm.id, answered = false)
        }
    }

    @Synchronized
    fun snooze(id: String? = null, minutes: Int? = null) {
        val alarm = _ringing.value?.takeIf { id == null || it.id == id } ?: return
        returns = returns - alarm.id
        comeBack(alarm, answered = true, minutes = minutes ?: alarm.snoozeMinutes)
    }

    private fun fallSilent() {
        if (givingWay) return
        _ringing.value = null
        _insisting.value = false
        silence?.cancel()
    }

    private fun comeBack(alarm: Alarm, answered: Boolean, minutes: Int = alarm.snoozeMinutes) {
        fallSilent()
        snoozed = snoozed + (alarm.id to clock() + minutes * MINUTE_MS)
        onEvent("snoozed", alarm.copy(snoozeMinutes = minutes), answered)
        save()
        schedule()
    }

    /**
     * Stops the ringing alarm; if none rings, every snoozed one that is waiting to come back. With [id] that
     * alarm only, see [AlarmEnds.dismissed].
     */
    fun dismiss(id: String? = null) = dismiss(id, answered = true)

    @Synchronized
    private fun dismiss(id: String?, answered: Boolean) {
        val rang = _ringing.value
        val ids = AlarmEnds.dismissed(id, rang?.id, snoozed.keys)
        if (ids.isEmpty()) return
        val ended = ids.mapNotNull { one -> rang?.takeIf { it.id == one } ?: _alarms.value.firstOrNull { it.id == one } }
        if (rang?.id in ids) fallSilent()
        snoozed = snoozed - ids
        returns = returns - ids
        ended.forEach { onEvent("dismissed", it, answered) }
        save()
        schedule()
    }

    /**
     * Adds the alarm or replaces the one with the same id. Returns false if there are too many. [changed] is when
     * somebody made the change, if that was not just now.
     */
    @Synchronized
    fun upsert(alarm: Alarm, changed: Long? = null): Boolean {
        check()
        val list = _alarms.value
        val index = list.indexOfFirst { it.id == alarm.id }
        if (index < 0 && list.size >= Alarm.MAX_ALARMS) return false
        put((if (index < 0) list + alarm else list.toMutableList().also { it[index] = alarm }).sortedWith(BY_TIME)) { now ->
            if (changed == null) this else changedAt(alarm.id, changed, now)
        }
        snoozed = snoozed - alarm.id
        returns = returns - alarm.id
        save()
        schedule()
        return true
    }

    @Synchronized
    fun delete(id: String) {
        check()
        if (_ringing.value?.id == id) {
            _ringing.value = null
            _insisting.value = false
        }
        put(_alarms.value.filterNot { it.id == id })
        snoozed = snoozed - id
        returns = returns - id
        save()
        schedule()
    }

    /** Puts [alarms] in the place of all there are, as a backup is restored. What rings goes on. */
    @Synchronized
    fun replaceAll(alarms: List<Alarm>) {
        check()
        // From some time ago: what other tablets have by now counts as newer, and what is missing was not deleted.
        take(alarms.distinctBy { it.id }.take(Alarm.MAX_ALARMS).sortedWith(BY_TIME), AlarmMarks())
        snoozed = emptyMap()
        returns = emptyMap()
        save()
        schedule()
    }

    fun setEnabled(id: String, enabled: Boolean) = edit(id) { it.copy(enabled = enabled) }

    /**
     * What the alarm wakes with. Music leaves the tone as it is: that rings if the music does not come.
     * A snoozed alarm comes back all the same, unlike after a change of its time.
     */
    @Synchronized
    fun setSound(id: String, sound: AlarmSound) {
        check()
        put(
            _alarms.value.map {
                when {
                    it.id != id -> it
                    sound is AlarmSound.OfMusic -> it.copy(music = sound.music)
                    sound is AlarmSound.OfTablet -> it.copy(tone = sound.uri, music = null)
                    else -> it
                }
            },
        )
        save()
        schedule()
    }

    /** Leaves out the next occurrence of a repeating alarm, or takes that back. */
    fun skipNext(id: String, skip: Boolean) = edit(id) { skipping(it, skip) }

    private fun skipping(alarm: Alarm, skip: Boolean) =
        if (!skip) alarm.copy(skip = null)
        else alarm.copy(skip = AlarmSchedule.next(alarm.copy(enabled = true, skip = null), Instant.ofEpochMilli(clock()), zone)?.toLocalDate())

    /** The repeating alarms [ids] stay silent during [pause], and no others do. */
    @Synchronized
    fun setPause(ids: Set<String>, pause: AlarmPause?) {
        check()
        put(_alarms.value.map { it.copy(pause = pause?.takeIf { _ -> it.repeating && it.id in ids }) })
        save()
        schedule()
    }

    /** Takes [list] over as changed by somebody just now, unless [corrected] knows better. All before anybody hears of it. */
    private fun put(list: List<Alarm>, corrected: AlarmMarks.(now: Long) -> AlarmMarks = { this }) {
        val now = clock()
        take(list, marks.after(_alarms.value, list, now).corrected(now))
    }

    @Synchronized
    private fun edit(id: String, change: (Alarm) -> Alarm) {
        val alarm = _alarms.value.firstOrNull { it.id == id } ?: return
        upsert(change(alarm))
    }

    /** A free id for an alarm created on the tablet. Not one that was deleted, or the new one would be taken for that. */
    @Synchronized
    fun newId(): String = generateSequence(1) { it + 1 }.map { "$NEW_ID_PREFIX$it" }.first { id -> id !in marks.deleted && _alarms.value.none { it.id == id } }

    /**
     * An alarm from Home Assistant: `{"id":"weekdays","time":"06:30","days":["mon","tue"]}` creates or
     * changes it, `{"id":"weekdays","delete":true}` removes it, `"skip_next":true` leaves out the next
     * occurrence. `"changed"` says when somebody made the change, for one handed on from another tablet, see [AlarmMarks].
     * Returns what was wrong with the message.
     */
    @Synchronized
    fun handleSet(payload: String): List<String> {
        val json = runCatching { Json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
            ?: return listOf("expected a JSON object")
        val id = (json["id"] as? JsonPrimitive)?.content
        if (AlarmJson.deletes(json)) {
            if (id == null) return listOf("id: missing")
            delete(id)
            return emptyList()
        }
        val changed = (json["changed"] as? JsonPrimitive)?.longOrNull
        // Taken for a change of just now it would win over a later one.
        if (changed == null && "changed" in json) return listOf("changed: expected a time in milliseconds")
        check()
        // Somebody has changed or deleted it here while the older state was on its way. This tablet reports its own, which counts.
        if (changed != null && id != null && (changed < (marks.changed[id] ?: changed) || changed <= (marks.deleted[id] ?: -1))) return emptyList()
        val skip = (json["skip_next"] as? JsonPrimitive)?.booleanOrNull
        val base = _alarms.value.firstOrNull { it.id == id }
        val result = AlarmJson.merge(base, JsonObject(json - "skip_next" - "changed"))
        val merged = result.alarm ?: return result.errors
        // Decided here and not in [AlarmJson]: the stored alarms and a backup are read with it too, and may name a file.
        val toneAllowed = RemoteTone.allowed(merged.tone, stored = base?.tone.orEmpty())
        val sounding = if (toneAllowed) merged else merged.copy(tone = base?.tone.orEmpty())
        val alarm = if (skip == null) sounding else skipping(sounding, skip)
        if (!upsert(alarm, changed)) return listOf("too many alarms")
        return if (toneAllowed) result.errors else result.errors + "tone: only a sound of the tablet's own, see the alarm's sound in Home Assistant"
    }

    /** A vacation from Home Assistant, see [VacationCommand.parse]. Returns what was wrong with the message. */
    @Synchronized
    fun handleVacation(payload: String): List<String> {
        when (val command = VacationCommand.parse(payload)) {
            null -> return listOf(VacationCommand.EXPECTED)
            VacationCommand.End -> setPause(emptySet(), null)
            is VacationCommand.Enter -> {
                // It would take the place of the one that is on, and nobody would be told.
                if (command.pause.until.isBefore(local(clock()).toLocalDate())) return listOf("until: is over already")
                val repeating = _alarms.value.filter { it.repeating }
                val unknown = command.ids.orEmpty() - repeating.map { it.id }.toSet()
                // Nothing is changed then: a vacation that misses an alarm would go unnoticed until it rings.
                if (unknown.isNotEmpty()) return listOf("no repeating alarm: ${unknown.joinToString()}")
                val ids = command.ids ?: repeating.filter { it.enabled }.map { it.id }.toSet()
                if (ids.isEmpty()) return listOf("no repeating alarm is switched on")
                setPause(ids, command.pause)
            }
        }
        return emptyList()
    }

    /** See [AlarmCommand.parse]. Returns whether it was a command. */
    fun handleCommand(payload: String): Boolean {
        when (val command = AlarmCommand.parse(payload) ?: return false) {
            is AlarmCommand.Snooze -> snooze(command.id, command.minutes)
            is AlarmCommand.Dismiss -> dismiss(command.id)
        }
        return true
    }

    private fun schedule() {
        val now = clock()
        val regular = AlarmSchedule.next(_alarms.value, Instant.ofEpochMilli(now), zone)
            ?.let { (alarm, at) -> NextAlarm(alarm, local(at.toEpochMilli()), snoozed = false) to at.toEpochMilli() }
        val back = snoozed.minByOrNull { it.value }?.let { (id, at) ->
            _alarms.value.firstOrNull { it.id == id }?.let { NextAlarm(it, local(at), snoozed = true) to at }
        }
        val next = listOfNotNull(regular, back).minByOrNull { it.second }
        _next.value = next?.first
        _pausedUntil.value = AlarmSchedule.pausedUntil(_alarms.value, local(now).toLocalDate())
        wakeups.set(Wakeups.SLOT_ALARM, next?.second, asAlarmClock = true)
    }

    private fun local(millis: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    private fun load() {
        val json = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull() ?: return
        val list = (json["alarms"] as? JsonArray)?.let { AlarmJson.decodeList(it.toString()) }.orEmpty()
        snoozed = times(json["snoozed"])
        take(list, AlarmMarks(times(json["changed"]), times(json["deleted"])))
        // Never look back further than a day, and never into the future (clock was set back).
        val stored = (json["checked_until"] as? JsonPrimitive)?.longOrNull ?: clock()
        checkedUntil = stored.coerceIn(clock() - LOOK_BACK_MS, clock())
    }

    private fun times(json: JsonElement?): Map<String, Long> =
        (json as? JsonObject)?.mapNotNull { (id, at) -> (at as? JsonPrimitive)?.longOrNull?.let { id to it } }?.toMap().orEmpty()

    private fun save() {
        val text = buildJsonObject {
            put("alarms", Json.parseToJsonElement(AlarmJson.encode(_alarms.value)))
            put("snoozed", AlarmJson.encode(snoozed))
            put("changed", AlarmJson.encode(marks.changed))
            put("deleted", AlarmJson.encode(marks.deleted))
            put("checked_until", checkedUntil)
        }.toString()
        runCatching { file.replaceWith(text) }
    }

    private companion object {
        /** For alarms made on the tablet. Stored, and part of the entity id in Home Assistant. */
        const val NEW_ID_PREFIX = "alarm_"
        const val MINUTE_MS = 60_000L
        const val MISSED_AFTER_MS = 10 * MINUTE_MS
        const val SILENCE_AFTER_MS = 10 * MINUTE_MS
        const val UNANSWERED_AFTER_MS = 3 * MINUTE_MS
        val BY_TIME = compareBy<Alarm>({ it.hour }, { it.minute }, { it.id })
        const val LOOK_BACK_MS = 24 * 60 * MINUTE_MS
    }
}
