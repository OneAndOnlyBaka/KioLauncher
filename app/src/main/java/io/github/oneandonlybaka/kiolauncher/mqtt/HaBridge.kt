// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.content.Context
import android.os.Build
import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmJson
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.announce.Announcement
import io.github.oneandonlybaka.kiolauncher.announce.Announcer
import io.github.oneandonlybaka.kiolauncher.assist.AssistController
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.Dimmer
import io.github.oneandonlybaka.kiolauncher.device.DisplayControl
import io.github.oneandonlybaka.kiolauncher.device.KioAccessibilityService
import io.github.oneandonlybaka.kiolauncher.device.LightCommand
import io.github.oneandonlybaka.kiolauncher.device.Volumes
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.notify.NotificationCenter
import io.github.oneandonlybaka.kiolauncher.notify.NotifyJson
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import io.github.oneandonlybaka.kiolauncher.sensors.AudioMeter
import io.github.oneandonlybaka.kiolauncher.sensors.MotionWatch
import io.github.oneandonlybaka.kiolauncher.sensors.SensorPublisher
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerCenter
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Late-bound access, because the bridge and the notification centre refer to each other. */
fun interface NotificationCenterRef {
    fun get(): NotificationCenter
}

/**
 * Connects the launcher to Home Assistant over MQTT: announces the tablet as a device,
 * keeps the entity states current and applies commands coming from Home Assistant.
 */
class HaBridge(
    context: Context,
    private val settings: Settings,
    private val secrets: Secrets,
    private val events: MutableSharedFlow<LauncherEvent>,
    private val display: DisplayControl,
    private val notifications: NotificationCenterRef,
    private val lock: LockController,
    private val alarms: AlarmCenter,
    private val sounds: StateFlow<AlarmSounds>,
    private val timers: TimerCenter,
    private val sleepTimer: SleepTimer,
    private val assist: AssistController,
    private val dimmer: Dimmer,
    private val motion: MotionWatch,
    private val announcer: Announcer,
    private val scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val states = ConcurrentHashMap<String, String>()
    private val link = MqttLink(onConnected = ::announce, onMessage = ::onMessage)
    private val _near = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val sensors = SensorPublisher(context, scope) { key, value ->
        setState(key, value)
        if (key == Keys.PROXIMITY && value == ON) _near.tryEmit(Unit)
    }
    private val names = EntityNames(context)
    private val volumes = Volumes(context) { key, percent -> setState(key, percent.toString()) }

    /** Something came close to the proximity sensor. */
    val near: SharedFlow<Unit> = _near

    /** Which optional sensors this tablet has. */
    val sensorCaps get() = sensors.caps

    /** Light in the room in lux, if the tablet can tell: null without a sensor, and while that has seen no light yet. */
    val lux: Float? get() = sensors.lux

    val status: StateFlow<MqttStatus> = link.status

    /** Who takes what Home Assistant asks of the telephone; returns what is wrong with it, null, or [UNTOLD]. */
    @Volatile var onCallCommand: ((String) -> String?)? = null

    @Volatile private var topics: Topics? = null
    @Volatile private var device: DeviceInfo? = null
    @Volatile private var remoteConfig = true
    @Volatile private var remoteUnlock = false
    /** Sensors whose values are not to leave the tablet. */
    @Volatile private var withheld: Set<String> = emptySet()
    @Volatile private var lastTouchSent = 0L
    @Volatile private var configJson = "{}"
    @Volatile private var alarmsJson = "[]"
    @Volatile private var timersJson = "{}"

    /** Whether something is on record at [Topics.commandError] that the next good command clears. */
    @Volatile private var commandFailed = false

    // Home Assistant sends these one at a time. A flood of them is somebody else, or a loop.
    private val notifyLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)
    private val announceLimit = RateLimit(ANNOUNCEMENTS_PER_WINDOW, LIMIT_WINDOW_MS)
    private val reportLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)
    private val timerLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** Discovery topic to message for the entities of all alarms, as last announced to Home Assistant. */
    private var announcedAlarms = emptyMap<String, String>()

    /** Keys of the states that belong to alarms and go with them. */
    private var alarmStates = emptySet<String>()

    /** Topics of deleted alarms, to be cleared once more on connecting: the broker may have been away. */
    private var clearedTopics = emptySet<String>()

    fun start() {
        sensors.start()
        volumes.start()
        scope.launch { combine(alarms.alarms, sounds, ::Pair).collect { (list, sounds) -> publishAlarms(list, sounds) } }
        scope.launch { assist.state.collect { setState(Keys.ASSIST_STATE, it.phase.id) } }
        AudioMeter(context, scope) { setState(Keys.AUDIO_PLAYING, onOff(it)) }.start()
        scope.launch {
            alarms.next.collect { next ->
                setState(Keys.NEXT_ALARM, next?.at?.atZone(ZoneId.systemDefault())?.let(::timestamp) ?: NONE)
            }
        }
        scope.launch { alarms.pausedUntil.collect { setState(Keys.ALARMS_PAUSED, it?.toString() ?: NONE) } }
        scope.launch { timers.timers.collect(::publishTimers) }
        scope.launch { sleepTimer.endsAt.collectLatest(::publishSleepTimer) }
        scope.launch { lock.locked.collect { setState(Keys.LOCK, if (it) "LOCKED" else "UNLOCKED") } }
        scope.launch { KioAccessibilityService.connected.collect { setState(Keys.ACCESSIBILITY, onOff(it)) } }
        scope.launch { motion.motion.collect { setState(Keys.MOTION, onOff(it)) } }
        scope.launch { dimmer.night.collect { setState(Keys.NIGHT, onOff(it)) } }
        scope.launch { display.state.collect { setState(Keys.DISPLAY, LightCommand.state(it.on, it.brightness)) } }
        scope.launch {
            combine(settings.config, secrets.mqttPassword) { config, password -> config to password }
                .collect { (config, password) -> apply(config, password) }
        }
    }

    /** The sensors of this tablet that can be switched off one by one: key and name. */
    fun sensorCatalog(): List<Pair<String, String>> = 
        Discovery.catalog(sensors.caps, Squeezelite.isInstalled(context), names::of)

    /** The entities are named in the tablet's language: tell Home Assistant the new names. */
    fun languageChanged() {
        if (link.status.value == MqttStatus.Connected) announce()
    }

    /** A touch on the launcher; passed on as "last touch", but not more often than every few seconds. */
    fun touched() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTouchSent < TOUCH_INTERVAL_MS) return
        lastTouchSent = now
        setState(Keys.LAST_TOUCH, timestamp(ZonedDateTime.now()))
    }

    /** Records an entity state and publishes it (retained) if it changed and may leave the tablet. */
    fun setState(key: String, value: String) {
        if (states.put(key, value) == value) return
        // Not while [withheld] changes, or a value could follow the message that clears its topic.
        synchronized(states) {
            if (key !in withheld) topics?.let { link.publish(it.state(key), value, retain = true) }
        }
    }

    /** The list of timers is the detail of the sensor "Active timers" and goes with it. */
    private fun publishTimerList() = synchronized(states) {
        if (Keys.TIMERS_ACTIVE !in withheld) topics?.let { link.publish(it.timers, timersJson, retain = true) }
    }

    fun publishAnnounceResult(problem: String) {
        topics?.let { link.publish(it.announceError, problem, retain = false) }
    }

    /** Reports what happened to a message: type is "action", "dismissed" or "timeout". */
    fun publishNotifyResult(type: String, id: String, action: String?) {
        topics?.let { link.publish(it.notifyResponse, NotifyJson.response(type, id, action), retain = false) }
    }

    fun publishAlarmEvent(type: String, alarm: Alarm) {
        topics?.let {
            val payload = buildJsonObject {
                put("event_type", type)
                put("id", alarm.id)
                put("name", alarm.name)
            }
            link.publish(it.alarmEvent, payload.toString(), retain = false)
        }
    }

    fun publishTimerEvent(type: String, timer: KioTimer) {
        topics?.let { link.publish(it.timerEvent, TimerJson.event(type, timer), retain = false) }
    }

    /** Keeps the alarm list and the entities of each alarm in Home Assistant in step with the tablet. */
    @Synchronized
    private fun publishAlarms(list: List<Alarm>, sounds: AlarmSounds) {
        alarmsJson = AlarmJson.encode(list)
        val t = topics
        val d = device
        if (t != null && d != null) {
            link.publish(t.alarms, alarmsJson, retain = true)
            val wanted = list.flatMap { alarmEntities(t, d, it, sounds) }.toMap()
            (announcedAlarms.keys - wanted.keys).forEach(::clearOfAlarm)
            for ((topic, payload) in wanted) if (announcedAlarms[topic] != payload) link.publish(topic, payload, retain = true)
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
        link.publish(topic, "", retain = true)
        clearedTopics += topic
    }

    private fun alarmEntities(t: Topics, d: DeviceInfo, alarm: Alarm, sounds: AlarmSounds): List<Pair<String, String>> {
        val name = alarmName(alarm)
        return listOf(
            Discovery.alarmSwitch(t, d, alarm.id, name, names.alarm(name)),
            Discovery.alarmSound(t, d, alarm.id, name, names.alarmSound(name), sounds.options(alarm).keys),
        )
    }

    private fun alarmName(alarm: Alarm) = alarm.name.ifBlank { alarm.id }

    private fun publishTimers(list: List<KioTimer>) {
        val now = System.currentTimeMillis()
        timersJson = TimerJson.attributes(list, now)
        publishTimerList()
        setState(Keys.TIMERS_ACTIVE, list.size.toString())
        val next = list.filter { !it.paused && !it.ringing }.minOfOrNull { it.endsAt }
        setState(Keys.NEXT_TIMER, next?.let { timestamp(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) } ?: NONE)
    }

    /** The minutes that are left, counted down while the timer runs. */
    private suspend fun publishSleepTimer(endsAt: Long?) {
        while (true) {
            val left = SleepTimer.minutesLeft(endsAt, System.currentTimeMillis())
            setState(Keys.SLEEP_TIMER, left.toString())
            if (endsAt == null || left == 0) return
            // To the moment when one minute less is left.
            delay((endsAt - (left - 1) * MINUTE_MS - System.currentTimeMillis()).coerceAtLeast(0) + 1)
        }
    }

    private fun timestamp(time: ZonedDateTime): String = time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    private fun onOff(on: Boolean) = if (on) ON else OFF

    /** Takes over changed settings: the states of their entities, the gates, and the broker connection. */
    private fun apply(config: Config, password: String) {
        publishSettings(config)
        synchronized(states) { withheld = Discovery.withheld(config.hiddenEntities, config.motionEnabled) }
        remoteConfig = config.remoteConfig
        remoteUnlock = config.lockRemoteUnlock
        configJson = ConfigJson.encode(config)

        if (config.mqttHost.isBlank() || !Topics.isValidDeviceId(config.deviceId)) {
            topics = null
            link.configure(null)
            return
        }
        connect(config, password)
        // Same connection, but e.g. the device name changed: tell Home Assistant.
        if (link.status.value == MqttStatus.Connected) announce()
    }

    private fun publishSettings(config: Config) {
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

    private fun connect(config: Config, password: String) {
        val newTopics = Topics(config.deviceId, config.mqttTopic)
        val retired = if (topics?.base != newTopics.base) announcedTopics() else emptyList()
        topics = newTopics
        device = DeviceInfo(
            id = config.deviceId,
            name = config.deviceName.ifBlank { Build.MODEL },
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            swVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        )
        link.configure(
            MqttParams(
                host = config.mqttHost.trim(),
                port = config.mqttPort,
                tls = config.mqttTls,
                certPin = config.mqttCertPin,
                user = config.mqttUser,
                password = password,
                clientId = "kiolauncher-${config.deviceId}",
                willTopic = newTopics.availability,
                subscriptions = newTopics.subscriptions,
            ),
            retired,
        )
    }

    private fun discovery(t: Topics, d: DeviceInfo) = Discovery.messages(
        t, d, sensors.caps.copy(motion = motion.available), player = Squeezelite.isInstalled(context),
        hidden = withheld,
        translate = names::of,
    )

    /**
     * What is retained under the topics used so far. It goes before others take their place, or
     * Home Assistant would go on showing the tablet there, with a lock that no longer locks.
     */
    private fun announcedTopics(): List<String> {
        val t = topics ?: return emptyList()
        val d = device ?: return emptyList()
        val alarmEntities = synchronized(this) { announcedAlarms.keys.toList() }
        val kept = listOf(t.availability, t.config, t.alarms, t.timers) + states.keys.map(t::state)
        return discovery(t, d).map { it.first } + alarmEntities + kept
    }

    /** Publishes discovery, availability and every known state. Called after each (re)connect. */
    private fun announce() {
        val t = topics ?: return
        val d = device ?: return
        for (topic in Discovery.retired(t)) link.publish(topic, "", retain = true)
        for ((topic, payload) in discovery(t, d)) link.publish(topic, payload, retain = true)
        synchronized(this) {
            announcedAlarms = emptyMap()
            publishAlarms(alarms.alarms.value, sounds.value)
            for (topic in clearedTopics - announcedAlarms.keys - alarmStates.map(t::state).toSet()) link.publish(topic, "", retain = true)
            clearedTopics = emptySet()
        }
        publishTimerList()
        link.publish(t.availability, Topics.ONLINE, retain = true)
        synchronized(states) {
            for ((key, value) in states) if (key !in withheld) link.publish(t.state(key), value, retain = true)
            // What the broker still keeps from before the sensor was switched off.
            for (key in withheld) link.publish(t.state(key), "", retain = true)
            if (Keys.TIMERS_ACTIVE in withheld) link.publish(t.timers, "", retain = true)
        }
        link.publish(t.config, configJson, retain = true)
    }

    /** Hands what arrived to whoever is in charge of its topic. */
    private fun onMessage(topic: String, payload: String) {
        if (topic == Topics.HA_STATUS) {
            if (payload == Topics.ONLINE) announce()
            return
        }
        val t = topics ?: return
        when (topic) {
            t.notify -> report(t, "notify", onNotify(payload))
            t.announce -> onAnnouncement(payload)
            t.configSet -> onConfigSet(t, payload)
            t.alarmSet -> changeAlarms(t) { alarms.handleSet(payload) }
            t.alarmVacation -> changeAlarms(t) { alarms.handleVacation(payload) }
            t.alarmCommand -> report(t, "alarm/command", if (alarms.handleCommand(payload)) null else "expected snooze or dismiss")
            t.timerSet -> report(t, "timer/set", onTimerSet(payload))
            t.timerCommand -> report(t, "timer/command", TimerJson.parseCommand(payload).carryOut(NOT_UNDERSTOOD, timers::handle))
            t.callCommand -> report(t, "call/command", onCallCommand?.invoke(payload))
            else -> t.commandKey(topic)?.let { key -> report(t, "set/$key", onCommand(t, key, payload)) }
        }
    }

    /** Says on [Topics.commandError] what was wrong with a message to [topic], and clears that after the next good one. */
    private fun report(t: Topics, topic: String, problem: String?) {
        if (problem == UNTOLD || (problem == null && !commandFailed)) return
        if (!reportLimit.allow(SystemClock.elapsedRealtime())) return
        commandFailed = problem != null
        link.publish(t.commandError, if (problem == null) "" else "${topic.take(MAX_REPORTED_TOPIC)}: $problem", retain = false)
    }

    /** Runs [action] on a parsed command; returns null, or [problem] if there was nothing to run. */
    private inline fun <T : Any> T?.carryOut(problem: String, action: (T) -> Unit): String? {
        action(this ?: return problem)
        return null
    }

    private fun onNotify(payload: String): String? {
        // Counted after parsing: rubbish must not use up the room of real messages.
        val message = NotifyJson.parse(payload) ?: return NOT_UNDERSTOOD
        if (!notifyLimit.allow(SystemClock.elapsedRealtime())) return TOO_MANY
        notifications.get().handle(message)
        return null
    }

    private fun onAnnouncement(payload: String) {
        val announcement = Announcement.parse(payload)
        when {
            announcement == null -> publishAnnounceResult(NOT_UNDERSTOOD)
            announceLimit.allow(SystemClock.elapsedRealtime()) -> announcer.handle(announcement)
            else -> publishAnnounceResult(TOO_MANY)
        }
    }

    private fun onTimerSet(payload: String): String? {
        val command = TimerJson.parseSet(payload) ?: return NOT_UNDERSTOOD
        if (!timerLimit.allow(SystemClock.elapsedRealtime())) return TOO_MANY
        timers.handle(command)
        return null
    }

    private fun onConfigSet(t: Topics, payload: String) {
        if (!remoteConfig) {
            link.publish(t.configError, REMOTE_CONFIG_OFF, retain = false)
            return
        }
        scope.launch {
            var errors = emptyList<String>()
            settings.update { current ->
                val result = ConfigJson.apply(current, payload)
                errors = result.errors
                result.config
            }
            link.publish(t.configError, errors.joinToString("; "), retain = false)
        }
    }

    /** Carries out [change] if remote settings are allowed, and reports what was wrong. */
    private fun changeAlarms(t: Topics, change: () -> List<String>) {
        val errors = if (remoteConfig) change() else listOf(REMOTE_CONFIG_OFF)
        link.publish(t.alarmError, errors.joinToString("; "), retain = false)
    }

    /** A message on `set/<key>`: the command of one entity. Returns what is wrong with it, or null. */
    private fun onCommand(t: Topics, key: String, payload: String): String? {
        val value = payload.trim()
        val volume = Volumes.byKey(key)
        return when {
            key.startsWith(Keys.ALARM_PREFIX) -> onAlarmSwitch(key.removePrefix(Keys.ALARM_PREFIX), value)
            key.startsWith(Keys.WAKE_SOUND_PREFIX) -> onAlarmSound(key.removePrefix(Keys.WAKE_SOUND_PREFIX), value)
            volume != null -> Volumes.parse(value).carryOut("expected a number from 0 to 100") { volumes.set(volume, it) }
            key in PAGE_KEYS -> onPageCommand(key, payload, value)
            key in SOUND_KEYS -> onSoundCommand(key, value)
            key in PANEL_KEYS -> onPanelCommand(key, payload, value)
            else -> onSetting(t, key, value)
        }
    }

    private fun onAlarmSwitch(id: String, value: String): String? {
        if (alarms.alarms.value.none { it.id == id }) return "no such alarm"
        return switchValue(value).carryOut(EXPECTED_SWITCH) { alarms.setEnabled(id, it) }
    }

    private fun onAlarmSound(id: String, value: String): String? {
        if (!remoteConfig) return REMOTE_CONFIG_OFF
        val alarm = alarms.alarms.value.firstOrNull { it.id == id } ?: return "no such alarm"
        return sounds.value.options(alarm)[value].carryOut("not one of the sounds on offer") { alarms.setSound(id, it) }
    }

    /** Which page is in front and what it shows. */
    private fun onPageCommand(key: String, payload: String, value: String): String? {
        when (key) {
            Keys.RELOAD_DASHBOARD -> events.tryEmit(LauncherEvent.ReloadDashboard)
            Keys.RELOAD_BACKGROUND -> events.tryEmit(LauncherEvent.ReloadBackground)
            Keys.SHOW -> return show(ShowCommand.parse(payload) ?: return "expected dashboard, apps, clock, back or JSON; $PATH_RULE")
            Keys.DASHBOARD_VIEW -> return show(ShowCommand.view(value) ?: return PATH_RULE)
        }
        return null
    }

    /** Home Assistant puts a page in front. What is really showing then is reported by the launcher itself. */
    private fun show(command: ShowCommand): String? {
        if (command.page == ShowPage.Apps && lock.locked.value) return "the panel is locked"
        events.tryEmit(LauncherEvent.Show(command))
        return null
    }

    /** The voice assistant, the music player and the end of all music. */
    private fun onSoundCommand(key: String, value: String): String? {
        when (key) {
            Keys.ASSIST -> if (!assist.trigger()) return "the voice assistant is switched off, or not allowed while locked"
            Keys.PLAYER_START -> Squeezelite.start(context)
            Keys.PLAYER_STOP -> Squeezelite.stop(context)
            Keys.SLEEP_TIMER -> return SleepTimer.parse(value).carryOut("expected 0 to ${SleepTimer.MAX_MINUTES} minutes", sleepTimer::set)
        }
        return null
    }

    /** Display, night mode and the pattern lock. */
    private fun onPanelCommand(key: String, payload: String, value: String): String? = when (key) {
        Keys.DISPLAY -> LightCommand.parse(payload).carryOut("expected ON, OFF or JSON with state and brightness", display::apply)
        Keys.NIGHT -> switchValue(value).carryOut(EXPECTED_SWITCH, dimmer::setNight)
        else -> onLockCommand(value)
    }

    private fun onLockCommand(value: String): String? {
        when (value.uppercase()) {
            "LOCK" -> lock.lock()
            // Only if somebody at the tablet has left this allowed.
            "UNLOCK" -> {
                if (remoteUnlock) lock.unlockRemote()
                return UNTOLD
            }
            else -> return "expected LOCK or UNLOCK"
        }
        return null
    }

    /** Whatever else has a key is a setting, and those are taken only while the tablet allows remote configuration. */
    private fun onSetting(t: Topics, key: String, value: String): String? {
        if (!remoteConfig) return REMOTE_CONFIG_OFF
        if (key == Keys.DASHBOARD_URL) return onDashboardUrl(t, value)
        return SettingCommand.parse(key, value).carryOut("no such command, or a value it does not take") { change ->
            scope.launch { settings.update(change) }
        }
    }

    private fun onDashboardUrl(t: Topics, value: String): String? {
        val url = DashboardUrl.normalize(value) ?: return "not an http or https address"
        scope.launch {
            // Decided against what is stored at the moment of writing, not what was
            // stored a moment ago.
            var refused = false
            settings.update {
                refused = !DashboardUrl.remoteAllowed(url, it, rest = false)
                if (refused) it else it.copy(dashboardUrl = url)
            }
            if (refused) link.publish(t.configError, "'dashboard_url' can only be moved to another server at the tablet or on its setup page", retain = false)
        }
        return null
    }

    /** What a switch in Home Assistant sends; null for anything else. */
    private fun switchValue(value: String): Boolean? = when (value.uppercase()) {
        ON -> true
        OFF -> false
        else -> null
    }

    companion object {
        /**
         * Instead of a problem: nothing is said about this command, neither that it was refused nor
         * that it was carried out. Either would give away how a switch stands that nobody may read
         * over MQTT: whether unlocking and calls are allowed.
         */
        const val UNTOLD = "untold"

        /** Payload that makes a Home Assistant sensor "unknown". */
        private const val NONE = "None"
        private const val ON = "ON"
        private const val OFF = "OFF"
        private const val MINUTE_MS = 60_000L
        private const val TOUCH_INTERVAL_MS = 15_000L
        private const val LIMIT_WINDOW_MS = 60_000L
        private const val MESSAGES_PER_WINDOW = 30
        private const val ANNOUNCEMENTS_PER_WINDOW = 12
        private const val MAX_REPORTED_TOPIC = 64
        private const val NOT_UNDERSTOOD = "not understood"
        private const val TOO_MANY = "too many within a minute"
        private const val EXPECTED_SWITCH = "expected ON or OFF"
        private const val PATH_RULE = "a path starts with / and stays on the dashboard's server"
        private val PAGE_KEYS = setOf(Keys.RELOAD_DASHBOARD, Keys.SHOW, Keys.DASHBOARD_VIEW, Keys.RELOAD_BACKGROUND)
        private val SOUND_KEYS = setOf(Keys.ASSIST, Keys.PLAYER_START, Keys.PLAYER_STOP, Keys.SLEEP_TIMER)
        private val PANEL_KEYS = setOf(Keys.DISPLAY, Keys.NIGHT, Keys.LOCK)
        private const val REMOTE_CONFIG_OFF = "remote configuration is switched off on the tablet"
    }
}
