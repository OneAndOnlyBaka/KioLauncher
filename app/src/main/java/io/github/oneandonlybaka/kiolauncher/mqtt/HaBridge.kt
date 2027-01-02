// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.intercom.Partner
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposal
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposals
import io.github.oneandonlybaka.kiolauncher.sip.ProposalResult
import io.github.oneandonlybaka.kiolauncher.intercom.TalkDescription
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomEvent
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCommand
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import io.github.oneandonlybaka.kiolauncher.alarm.Alarm
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.announce.Announcement
import io.github.oneandonlybaka.kiolauncher.announce.Announcer
import io.github.oneandonlybaka.kiolauncher.assist.AssistController
import io.github.oneandonlybaka.kiolauncher.board.ClockItemCenter
import io.github.oneandonlybaka.kiolauncher.board.ClockItemCommand
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.Dimmer
import io.github.oneandonlybaka.kiolauncher.device.DisplayControl
import io.github.oneandonlybaka.kiolauncher.device.KioAccessibilityService
import io.github.oneandonlybaka.kiolauncher.device.LightCommand
import io.github.oneandonlybaka.kiolauncher.device.Volumes
import io.github.oneandonlybaka.kiolauncher.lock.LockController
import io.github.oneandonlybaka.kiolauncher.notify.NotificationCenter
import io.github.oneandonlybaka.kiolauncher.notify.NotifyCommand
import io.github.oneandonlybaka.kiolauncher.notify.NotifyJson
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import io.github.oneandonlybaka.kiolauncher.sensors.AudioMeter
import io.github.oneandonlybaka.kiolauncher.sensors.MotionWatch
import io.github.oneandonlybaka.kiolauncher.sensors.SensorPublisher
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerCenter
import io.github.oneandonlybaka.kiolauncher.timer.TimerCommand
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Late-bound access, because the bridge and the notification centre refer to each other. */
fun interface NotificationCenterRef {
    fun get(): NotificationCenter
}

/**
 * Connects the launcher to Home Assistant over MQTT: feeds what happens on the tablet to [HaEntities], what the
 * broker sends to [HaCommands], and carries out what that lets through.
 */
class HaBridge(
    context: Context,
    private val settings: Settings,
    private val secrets: Secrets,
    private val events: MutableSharedFlow<LauncherEvent>,
    private val display: DisplayControl,
    private val notifications: NotificationCenterRef,
    private val clockItems: ClockItemCenter,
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
    private val link: MqttLink = MqttLink(onConnected = { entities.announce() }, onMessage = { topic, text, retained -> commands.onMessage(topic, text, retained) })
    private val outbox = Outbox { topic, payload, retain -> link.publish(topic, payload, retain) }
    private val _near = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val sensors = SensorPublisher(context, scope) { key, value ->
        setState(key, value)
        if (key == Keys.PROXIMITY && value == HaEntities.onOff(true)) _near.tryEmit(Unit)
    }
    private val names = EntityNames(context)
    private val volumes = Volumes(context) { key, percent -> setState(key, percent.toString()) }

    private val entities: HaEntities = HaEntities(
        outbox,
        connected = { link.status.value.connected },
        alarms = alarms.alarms,
        knownAlarms = { alarms.known.value },
        sounds = sounds,
        names = names,
        equipment = { Equipment(sensors.caps.copy(motion = motion.available), player = Squeezelite.isInstalled(this.context)) },
        signatureKey = { secrets.signatureKey.value },
        scope = scope,
        clock = System::currentTimeMillis,
        uptime = SystemClock::elapsedRealtime,
    )

    private val commands: HaCommands = HaCommands(
        TabletPanel(), alarms, sounds, settings,
        signatureKey = { secrets.signatureKey.value },
        topics = entities::topics,
        outbox = outbox,
        setState = ::setState,
        onHomeAssistantStarted = { entities.announceSoon() },
        onSaidOffline = { entities.confirmSoon(after = CONTRADICT_MS) },
        onKeyFits = { entities.confirmSoon(after = 0) },
        signedBefore = StoredLatest(this.context.getSharedPreferences("signed_commands", Context.MODE_PRIVATE)),
        scope = scope,
        clock = System::currentTimeMillis,
        uptime = SystemClock::elapsedRealtime,
    )

    /** Something came close to the proximity sensor. */
    val near: SharedFlow<Unit> = _near

    /** Which optional sensors this tablet has. */
    val sensorCaps get() = sensors.caps

    /** Light in the room in lux, if the tablet can tell: null without a sensor, and while that has seen no light yet. */
    val lux: Float? get() = sensors.lux

    val status: StateFlow<MqttStatus> = link.status

    /** See [HaCommands.signatureCheck]. */
    val signatureCheck: StateFlow<SignatureCheck?> get() = commands.signatureCheck

    /** Who takes what Home Assistant asks of the telephone; returns what is wrong with it, null, or [UNTOLD]. */
    @Volatile var onCallCommand: ((String) -> String?)? = null

    /** Who takes what Home Assistant asks of the intercom; returns what is wrong with it, or null. */
    @Volatile var onIntercomCommand: ((IntercomCommand) -> String?)? = null

    /** Who shows the numbers Home Assistant proposes. */
    @Volatile var onNumbers: ((NumberProposal) -> Unit)? = null

    @Volatile private var lastTouchSent = 0L

    fun start() {
        sensors.start()
        volumes.start()
        scope.launch { combine(alarms.known, sounds, ::Pair).collect { (known, sounds) -> entities.publishAlarms(known.first, sounds) } }
        scope.launch { assist.state.collect { setState(Keys.ASSIST_STATE, it.phase.id) } }
        AudioMeter(context, scope) { setState(Keys.AUDIO_PLAYING, HaEntities.onOff(it)) }.start()
        scope.launch {
            alarms.next.collect { next ->
                setState(Keys.NEXT_ALARM, next?.at?.atZone(ZoneId.systemDefault())?.let(HaEntities::timestamp) ?: HaEntities.NONE)
            }
        }
        scope.launch { alarms.pausedUntil.collect { setState(Keys.ALARMS_PAUSED, it?.toString() ?: HaEntities.NONE) } }
        scope.launch { timers.timers.collect(entities::publishTimers) }
        scope.launch { sleepTimer.endsAt.collectLatest(entities::publishSleepTimer) }
        scope.launch { entities.keepConfirming() }
        scope.launch { lock.closed.collect { setState(Keys.LOCK, if (it) "LOCKED" else "UNLOCKED") } }
        scope.launch { KioAccessibilityService.connected.collect { setState(Keys.ACCESSIBILITY, HaEntities.onOff(it)) } }
        scope.launch { motion.motion.collect { setState(Keys.MOTION, HaEntities.onOff(it)) } }
        scope.launch { dimmer.night.collect { setState(Keys.NIGHT, HaEntities.onOff(it)) } }
        scope.launch { display.state.collect { setState(Keys.DISPLAY, LightCommand.state(it.on, it.brightness)) } }
        scope.launch {
            combine(settings.config, secrets.mqttPassword, secrets.signatureKey) { config, password, key -> Triple(config, password, key) }
                .collect { (config, password, key) -> apply(config, password, key) }
        }
    }

    /** The sensors of this tablet that can be switched off one by one: key and name. */
    fun sensorCatalog(): List<Pair<String, String>> =
        Discovery.catalog(sensors.caps, Squeezelite.isInstalled(context), names::of)

    /** The entities are named in the tablet's language: tell Home Assistant the new names. */
    fun languageChanged() {
        if (link.status.value.connected) entities.announce()
    }

    /** A touch on the launcher; passed on as "last touch", but not more often than every few seconds. */
    fun touched() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTouchSent < TOUCH_INTERVAL_MS) return
        lastTouchSent = now
        setState(Keys.LAST_TOUCH, HaEntities.timestamp(ZonedDateTime.now()))
    }

    /** The tablet's clock was set. What was signed by a wrong one was refused by Home Assistant, so it is told again. */
    fun clockChanged() {
        if (link.status.value.connected) entities.announceSoon()
    }

    /** See [HaEntities.setState]. */
    fun setState(key: String, value: String) = entities.setState(key, value)

    /** Tells what became of [announcement], or of something that was none: [problem] is empty if it was heard. */
    fun publishAnnounceResult(announcement: Announcement?, problem: String) {
        val topics = entities.topics ?: return
        outbox.publish(topics.announceError, problem, retain = false)
        if (announcement != null && announcement.id.isNotEmpty()) {
            outbox.publish(topics.announceResult, sealed(topics.announceResult, announcement.result(problem)), retain = false)
        }
    }

    /** Reports what happened to a message: type is "action", "dismissed", "timeout" or "dropped". */
    fun publishNotifyResult(type: String, id: String, action: String?) {
        entities.topics?.let { outbox.publish(it.notifyResponse, sealed(it.notifyResponse, NotifyJson.response(type, id, action)), retain = false) }
    }

    /**
     * [json] with the tablet's signature, if there is a key: an answer may open a door, so Home Assistant
     * can make sure it is the tablet's (`kio_valid` in [SignatureFile]).
     */
    private fun sealed(topic: String, json: String): String {
        val key = secrets.signatureKey.value
        return if (key.isEmpty()) json else Signature.sealed(key, topic, json, System.currentTimeMillis())
    }

    fun publishIntercomEvent(event: IntercomEvent) {
        entities.topics?.let { outbox.publish(it.intercomEvent, sealed(it.intercomEvent, event.json()), retain = false) }
    }

    fun publishNumbersResult(proposal: NumberProposal, result: ProposalResult) {
        entities.topics?.let { outbox.publish(it.numbersResult, sealed(it.numbersResult, NumberProposals.result(proposal, result)), retain = false) }
    }

    fun publishIntercomSignal(partner: Partner, description: TalkDescription) {
        entities.topics?.let { outbox.publish(it.intercomSignal, sealed(it.intercomSignal, IntercomEvent.signal(partner.id, description, partner.target, partner.peer)), retain = false) }
    }

    /** [answered] is false for an alarm that ended or comes back because nobody answered it. */
    fun publishAlarmEvent(type: String, alarm: Alarm, answered: Boolean) {
        entities.topics?.let {
            val payload = buildJsonObject {
                put("event_type", type)
                put("id", alarm.id)
                put("name", alarm.name)
                if (type == "snoozed" || type == "dismissed") put("answered", answered)
                // For other tablets with the same alarm: how long it sleeps now, which need not be what is set in it.
                if (type == "snoozed") put("minutes", alarm.snoozeMinutes)
            }
            outbox.publish(it.alarmEvent, sealed(it.alarmEvent, payload.toString()), retain = false)
        }
    }

    fun publishTimerEvent(type: String, timer: KioTimer) {
        entities.topics?.let { outbox.publish(it.timerEvent, sealed(it.timerEvent, TimerJson.event(type, timer, System.currentTimeMillis())), retain = false) }
    }

    /** Takes over changed settings: the states of their entities, the gates, and the broker connection. */
    private fun apply(config: Config, password: String, key: String) {
        entities.publishSettings(config)
        commands.configure(config, key)
        entities.configure(config)

        if (config.mqttHost.isBlank() || !Topics.isValidDeviceId(config.deviceId)) {
            entities.disconnect()
            link.configure(null)
            return
        }
        if (!config.mqttTls && !config.allowPlain) {
            entities.disconnect()
            link.configure(null, without = MqttStatus.Unprotected)
            return
        }
        connect(config, password)
        // Same connection, but e.g. the device name changed: tell Home Assistant.
        if (link.status.value.connected) entities.announce()
    }

    private fun connect(config: Config, password: String) {
        val topics = Topics(config.deviceId, config.mqttTopic)
        val device = DeviceInfo(
            id = config.deviceId,
            name = config.deviceName.ifBlank { Build.MODEL },
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            swVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        )
        val retired = entities.moveTo(topics, device)
        link.configure(
            MqttParams(
                host = config.mqttHost.trim(),
                port = config.mqttPort,
                tls = config.mqttTls,
                certPin = config.mqttCertPin,
                user = config.mqttUser,
                password = password,
                clientId = "kiolauncher-${config.deviceId}",
                willTopic = topics.availability,
                subscriptions = topics.subscriptions,
            ),
            retired,
        )
    }

    /** Hands commands that were let through to the parts of the launcher that carry them out. */
    private inner class TabletPanel : Panel {
        override val closed get() = lock.closed.value
        override fun notify(command: NotifyCommand) = notifications.get().handle(command)
        override fun clockItem(command: ClockItemCommand) = clockItems.handle(command)
        override fun announce(announcement: Announcement) = announcer.handle(announcement)
        override fun announceRefused(announcement: Announcement?, problem: String) = publishAnnounceResult(announcement, problem)
        override fun timer(command: TimerCommand) = timers.handle(command)
        override fun call(payload: String) = onCallCommand?.invoke(payload)
        override fun intercom(command: IntercomCommand) = onIntercomCommand?.invoke(command)
        override fun propose(numbers: NumberProposal) { onNumbers?.invoke(numbers) }
        override fun assist() = assist.trigger(remote = true)
        override fun player(on: Boolean) { if (on) Squeezelite.start(context) else Squeezelite.stop(context) }
        override fun sleepTimer(minutes: Int) = sleepTimer.set(minutes)
        // Off already is no reason to complain.
        override fun display(command: LightCommand) = display.apply(command) || (command.on == false && !display.state.value.on)
        override fun night(on: Boolean) = dimmer.setNight(on)
        override fun volume(kind: Volumes.Kind, percent: Int) { volumes.set(kind, percent) }
        override fun lock() { lock.lock() }
        override fun unlock() = lock.unlockRemote()
        override fun tell(event: LauncherEvent) { events.tryEmit(event) }
    }

    private class StoredLatest(private val store: SharedPreferences) : LatestSigned {
        override fun read() = store.getLong(KEY, Long.MIN_VALUE)
        override fun write(time: Long) = store.edit().putLong(KEY, time).apply()

        private companion object {
            const val KEY = "latest"
        }
    }

    companion object {
        /** See [HaCommands.UNTOLD]. */
        const val UNTOLD = HaCommands.UNTOLD

        /** Whoever calls the tablet offline to show an old state sends that right after: the correction is to come last. */
        private const val CONTRADICT_MS = 1_000L
        private const val TOUCH_INTERVAL_MS = 15_000L
    }
}
