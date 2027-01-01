// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmJson
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmMarks
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Where messages for the broker go. */
internal fun interface Outbox {
    fun publish(topic: String, payload: String, retain: Boolean)
}

/** What the tablet has, as far as it decides which entities there are. */
internal data class Equipment(val caps: SensorCaps, val player: Boolean)

/**
 * What Home Assistant sees of the tablet: which entities there are and in which state. Announces them, keeps
 * them current, and takes back what is hidden or gone. Without Android, so that it is tested without a tablet.
 */
internal class HaEntities(
    private val outbox: Outbox,
    private val connected: () -> Boolean,
    private val alarms: StateFlow<List<Alarm>>,
    /** With when they were changed, both of the same moment. */
    private val knownAlarms: () -> Pair<List<Alarm>, AlarmMarks>,
    private val sounds: StateFlow<AlarmSounds>,
    private val names: Names,
    private val equipment: () -> Equipment,
    private val signatureKey: () -> String,
    private val scope: CoroutineScope,
    /** The time of day, and a clock that is never set, both in milliseconds. */
    private val clock: () -> Long,
    private val uptime: () -> Long,
) {
    private val states = ConcurrentHashMap<String, String>()

    /** Null while there is no connection to be had. */
    @Volatile var topics: Topics? = null
        private set
    @Volatile private var device: DeviceInfo? = null
    @Volatile private var signedOnly = true

    /** Whether some states go out signed as well. Not before Home Assistant has shown that it has the key: without it the entities would show nothing. */
    @Volatile private var signStates = false

    /** When a state was last signed. No two have the same time, so that Home Assistant can tell the later one. */
    private var lastSigned = Long.MIN_VALUE

    /** Whether the entities were last announced as signing ones; null before the first time. */
    private var announcedSigned: Boolean? = null
    private val announcing = Paced(::announce)
    private val confirming = Paced(::confirm)

    /** Sensors whose values are not to leave the tablet. */
    @Volatile private var withheld: Set<String> = emptySet()
    @Volatile private var configJson = "{}"
    @Volatile private var alarmsJson = "[]"

    /** What the tablet signs: an older list with the time of a newer one would undo the change on other tablets. */
    @Volatile private var signedAlarmsJson = ""
    @Volatile private var timersJson = "{}"

    /** Discovery topic to message for the entities of all alarms, as last announced to Home Assistant. */
    private var announcedAlarms = emptyMap<String, String>()

    /** Keys of the states that belong to alarms and go with them. */
    private var alarmStates = emptySet<String>()

    /** Topics of deleted alarms, to be cleared once more on connecting: the broker may have been away. */
    private var clearedTopics = emptySet<String>()

    /** What the settings say about the entities: which are hidden, whether they sign, and what may be read. */
    fun configure(config: Config) {
        signedOnly = config.signedOnly
        signStates = config.signedOnly && config.signatureChecked
        synchronized(states) { withheld = Discovery.withheld(config.hiddenEntities, config.motionEnabled) }
        configJson = ConfigJson.encode(config)
    }

    /**
     * From now on everything goes below [newTopics], for [newDevice]. Returns what is retained under the topics
     * used so far, if those are others.
     */
    fun moveTo(newTopics: Topics, newDevice: DeviceInfo): List<String> {
        val retired = if (topics?.base != newTopics.base) announcedTopics() else emptyList()
        topics = newTopics
        device = newDevice
        return retired
    }

    fun disconnect() {
        topics = null
    }

    /** Records an entity state and publishes it (retained) if it changed and may leave the tablet. */
    fun setState(key: String, value: String) {
        if (states.put(key, value) == value) return
        // Not while [withheld] changes, or a value could follow the message that clears its topic.
        synchronized(states) {
            if (key !in withheld) topics?.let { publishState(it, key, value) }
        }
    }

    /** Only while holding [states]. */
    private fun publishState(t: Topics, key: String, value: String) {
        outbox.publish(t.state(key), value, retain = true)
        publishSigned(t, key, value)
    }

    /** Only while holding [states]. */
    private fun publishSigned(t: Topics, key: String, value: String) {
        if (key in Keys.SIGNED_STATES) publishSealed(t.signedState(key), buildJsonObject { put("state", value) }.toString())
    }

    /** [json], an object, with the tablet's signature, if it signs. Only while holding [states]. */
    private fun publishSealed(topic: String, json: String) {
        val secret = signatureKey()
        if (!signs(secret)) return
        val now = clock()
        // Further ahead only after the clock was set back. Home Assistant would refuse such times, and has refused those before.
        lastSigned = if (lastSigned > now + Signature.WINDOW_MS) now else maxOf(now, lastSigned + 1)
        outbox.publish(topic, Signature.sealed(secret, topic, json, lastSigned), retain = true)
    }

    private fun signs(key: String) = signStates && key.isNotEmpty()

    /** The list of timers is the detail of the sensor "Active timers" and goes with it. */
    private fun publishTimerList() = synchronized(states) {
        if (Keys.TIMERS_ACTIVE !in withheld) topics?.let {
            outbox.publish(it.timers, timersJson, retain = true)
            publishSealed(it.signedTimers, timersJson)
        }
    }

    /** Only while holding [states]. */
    private fun publishSignedAlarms(t: Topics) {
        if (signedAlarmsJson.isNotEmpty()) publishSealed(t.signedAlarms, signedAlarmsJson)
    }

    /** Keeps the alarm list and the entities of each alarm in Home Assistant in step with the tablet. */
    @Synchronized
    fun publishAlarms(list: List<Alarm>, sounds: AlarmSounds) {
        // Not [list]: it may be older than what is known of the changes by now.
        val (known, marks) = knownAlarms()
        alarmsJson = AlarmJson.encode(list)
        signedAlarmsJson = "{\"alarms\":${AlarmJson.encode(known)},\"changed\":${AlarmJson.encode(marks.changed)},\"deleted\":${AlarmJson.encode(marks.deleted)}}"
        val t = topics
        val d = device
        if (t != null && d != null) {
            outbox.publish(t.alarms, alarmsJson, retain = true)
            synchronized(states) { publishSignedAlarms(t) }
            val wanted = list.flatMap { alarmEntities(t, d, it, sounds) }.toMap()
            (announcedAlarms.keys - wanted.keys).forEach(::clearOfAlarm)
            for ((topic, payload) in wanted) if (announcedAlarms[topic] != payload) outbox.publish(topic, payload, retain = true)
            announcedAlarms = wanted
        }
        // After the entities: Home Assistant refuses a sound that is not among the options it knows.
        val current = list.associate { Keys.alarm(it.id) to onOff(it.enabled) } + list.associate { Keys.wakeSound(it.id) to sounds.current(it) }
        for (key in alarmStates - current.keys) {
            states.remove(key)
            t?.let { clearOfAlarm(it.state(key)) }
        }
        for ((key, value) in current) setState(key, value)
        alarmStates = current.keys
    }

    private fun clearOfAlarm(topic: String) {
        outbox.publish(topic, "", retain = true)
        clearedTopics += topic
    }

    private fun alarmEntities(t: Topics, d: DeviceInfo, alarm: Alarm, sounds: AlarmSounds): List<Pair<String, String>> {
        val name = alarmName(alarm)
        return listOf(
            Discovery.alarmSwitch(t, d, alarm.id, name, names.alarm(name), signedOnly),
            Discovery.alarmSound(t, d, alarm.id, name, names.alarmSound(name), sounds.options(alarm).keys, signedOnly),
        )
    }

    private fun alarmName(alarm: Alarm) = alarm.name.ifBlank { alarm.id }

    fun publishTimers(list: List<KioTimer>) {
        val now = clock()
        timersJson = TimerJson.attributes(list, now)
        publishTimerList()
        setState(Keys.TIMERS_ACTIVE, list.size.toString())
        val next = list.filter { !it.paused && !it.ringing }.minOfOrNull { it.endsAt }
        setState(Keys.NEXT_TIMER, next?.let { timestamp(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: NONE)
    }

    /** The minutes that are left, counted down while the timer runs. */
    suspend fun publishSleepTimer(endsAt: Long?) {
        while (true) {
            val left = SleepTimer.minutesLeft(endsAt, clock())
            setState(Keys.SLEEP_TIMER, left.toString())
            if (endsAt == null || left == 0) return
            // To the moment when one minute less is left.
            delay((endsAt - (left - 1) * MINUTE_MS - clock()).coerceAtLeast(0) + 1)
        }
    }

    fun publishSettings(config: Config) {
        setState(Keys.MODE, config.mode.id)
        setState(Keys.DASHBOARD_URL, config.dashboardUrl)
        setState(Keys.BACKGROUND, config.background)
        setState(Keys.WEATHER_ENTITY, config.weatherEntity)
        setState(Keys.PLAYER_ENTITY, config.playerEntity)
        setState(Keys.CLOCK_STYLE, config.clockStyle.id)
        setState(Keys.CLOCK_COLOR, config.clockColor.id)
        setState(Keys.FOREST_COLOR, config.forestColor.id)
        // "None" is what Home Assistant reads as "no value": Android's own timeout is in charge.
        setState(Keys.SCREEN_TIMEOUT, config.screenTimeoutSeconds?.toString() ?: NONE)
        setState(Keys.IDLE_DIM, config.idleDimSeconds.toString())
        setState(Keys.IDLE_REST, config.idleSeconds.toString())
        setState(Keys.COLOR_THEME, config.colorTheme.id)
        setState(Keys.REST_DISPLAY, config.restDisplay.id)
        for (number in 1..Keys.CLOCK_LINES) setState(Keys.clockLine(number), config.clockLines.getOrNull(number - 1).orEmpty())
    }

    private fun discovery(t: Topics, d: DeviceInfo) = Discovery.messages(
        t, d, equipment().caps, player = equipment().player,
        hidden = withheld,
        translate = names::of,
        signature = signatureKey().isNotEmpty(),
        signed = signedOnly,
        signedStates = signs(signatureKey()),
    )

    /**
     * What is retained under the topics used so far. It goes before others take their place, or
     * Home Assistant would go on showing the tablet there, with a lock that no longer locks.
     */
    private fun announcedTopics(): List<String> {
        val t = topics ?: return emptyList()
        val d = device ?: return emptyList()
        val alarmEntities = synchronized(this) { announcedAlarms.keys.toList() }
        val kept = listOf(t.availability, t.config, t.alarms, t.timers, t.signedAlarms, t.signedTimers) + states.keys.map(t::state) + Keys.SIGNED_STATES.map(t::signedState)
        return discovery(t, d).map { it.first } + alarmEntities + kept
    }

    /**
     * Home Assistant says it has started: everything is announced again, but not more often than every few
     * seconds. Such a message needs no signature, and each one is answered with some hundred of the tablet's.
     */
    fun announceSoon() = announcing.soon()

    /**
     * Somebody says that the tablet is gone, which makes Home Assistant forget how old the signed states are that
     * it has. Only what that undoes is told again: the entities themselves are still there.
     *
     * @param after wait at least that long, in milliseconds.
     */
    fun confirmSoon(after: Long) = confirming.soon(after)

    /**
     * Tells the signed states again every few minutes. The tablet does not learn of everything that leaves an old
     * one in Home Assistant: an "offline" can be made too large for the broker to deliver it here, and a state
     * can be refused because a clock was wrong for a moment.
     */
    suspend fun keepConfirming() {
        while (true) {
            delay(CONFIRM_EVERY_MS)
            if (connected()) confirm()
        }
    }

    /** Says that the tablet is there, and in which state it is as far as that is signed. */
    private fun confirm() {
        val t = topics ?: return
        confirming.happened()
        outbox.publish(t.availability, Topics.ONLINE, retain = true)
        synchronized(states) {
            for (key in Keys.SIGNED_STATES) if (key !in withheld) states[key]?.let { publishSigned(t, key, it) }
            publishSignedAlarms(t)
            if (Keys.TIMERS_ACTIVE !in withheld) publishSealed(t.signedTimers, timersJson)
        }
    }

    /** Does [act] when asked to, but not more often than every few seconds, however often it is asked. */
    private inner class Paced(private val act: () -> Unit) {
        private var last = Long.MIN_VALUE / 2
        private var due = false

        @Synchronized
        fun happened() {
            last = uptime()
        }

        fun soon(after: Long = 0) {
            val wait = synchronized(this) {
                if (due) return
                (last + ANSWER_EVERY_MS - uptime()).coerceAtLeast(after).also { due = it > 0 }
            }
            if (wait == 0L) return act()
            scope.launch {
                delay(wait)
                synchronized(this@Paced) { due = false }
                if (connected()) act()
            }
        }
    }

    /** Publishes discovery, availability and every known state. Called after each (re)connect. */
    fun announce() {
        val t = topics ?: return
        val d = device ?: return
        announcing.happened()
        for (topic in Discovery.retired(t)) outbox.publish(topic, "", retain = true)
        // The light is another kind of light when it signs, and Home Assistant only takes that for a new entity.
        val signed = signedOnly
        if (announcedSigned != null && announcedSigned != signed) outbox.publish(Discovery.lightTopic(t), "", retain = true)
        announcedSigned = signed
        for ((topic, payload) in discovery(t, d)) outbox.publish(topic, payload, retain = true)
        synchronized(this) {
            announcedAlarms = emptyMap()
            publishAlarms(alarms.value, sounds.value)
            for (topic in clearedTopics - announcedAlarms.keys - alarmStates.map(t::state).toSet()) outbox.publish(topic, "", retain = true)
            clearedTopics = emptySet()
        }
        publishTimerList()
        outbox.publish(t.availability, Topics.ONLINE, retain = true)
        synchronized(states) {
            for ((key, value) in states) if (key !in withheld) publishState(t, key, value)
            // What the broker still keeps from before the sensor was switched off.
            for (key in withheld) outbox.publish(t.state(key), "", retain = true)
            for (key in Keys.SIGNED_STATES) if (key in withheld || !signs(signatureKey())) outbox.publish(t.signedState(key), "", retain = true)
            if (Keys.TIMERS_ACTIVE in withheld) outbox.publish(t.timers, "", retain = true)
            if (!signs(signatureKey())) outbox.publish(t.signedAlarms, "", retain = true)
            if (Keys.TIMERS_ACTIVE in withheld || !signs(signatureKey())) outbox.publish(t.signedTimers, "", retain = true)
        }
        outbox.publish(t.config, configJson, retain = true)
    }

    companion object {
        /** Payload that makes a Home Assistant sensor "unknown". */
        const val NONE = "None"
        private const val ON = "ON"
        private const val OFF = "OFF"
        private const val MINUTE_MS = 60_000L
        private const val ANSWER_EVERY_MS = 10_000L

        /** Each time adds an entry per signed entity to Home Assistant's history, so not more often than it helps. */
        private const val CONFIRM_EVERY_MS = 5 * MINUTE_MS

        fun timestamp(time: ZonedDateTime): String = time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        fun onOff(on: Boolean) = if (on) ON else OFF
    }
}
