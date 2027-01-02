// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.intercom.IntercomJson
import io.github.oneandonlybaka.kiolauncher.intercom.IntercomCommand
import io.github.oneandonlybaka.kiolauncher.LauncherEvent
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmCenter
import io.github.oneandonlybaka.kiolauncher.alarm.AlarmSounds
import io.github.oneandonlybaka.kiolauncher.announce.Announcement
import io.github.oneandonlybaka.kiolauncher.board.ClockItemCommand
import io.github.oneandonlybaka.kiolauncher.board.ClockItemJson
import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.LightCommand
import io.github.oneandonlybaka.kiolauncher.device.Volumes
import io.github.oneandonlybaka.kiolauncher.notify.NotifyCommand
import io.github.oneandonlybaka.kiolauncher.notify.NotifyJson
import io.github.oneandonlybaka.kiolauncher.sip.NumberProposal
import io.github.oneandonlybaka.kiolauncher.sleep.SleepTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerCommand
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What a command from Home Assistant can set going at the tablet. Whether it may is decided before, in [HaCommands],
 * with two exceptions that are decided behind this interface: [call] and [assist].
 */
internal interface Panel {
    /** Whether the pattern lock holds the panel, or is not decided yet. */
    val closed: Boolean

    fun notify(command: NotifyCommand)
    fun announce(announcement: Announcement)

    /** Returns what was wrong with it, for example an icon nobody knows, or null. */
    fun clockItem(command: ClockItemCommand): String?

    /** An announcement that is not played, and why. */
    fun announceRefused(announcement: Announcement?, problem: String)
    fun timer(command: TimerCommand)

    /** Checks itself whether calls are allowed over MQTT. Returns what is wrong with the command, null, or [HaCommands.UNTOLD]. */
    fun call(payload: String): String?

    /** Returns what is wrong with it, or null. */
    fun intercom(command: IntercomCommand): String?

    fun propose(numbers: NumberProposal)

    /** Checks itself whether the assistant is switched on and may listen now. Returns whether it does. */
    fun assist(): Boolean
    fun player(on: Boolean)
    fun sleepTimer(minutes: Int)

    /** Returns false if the tablet does not let the launcher do that. */
    fun display(command: LightCommand): Boolean
    fun night(on: Boolean)
    fun volume(kind: Volumes.Kind, percent: Int)
    fun lock()
    fun unlock()
    fun tell(event: LauncherEvent)
}

/** Keeps the time of the last signed command that was taken, so that none of before a restart is taken again. */
internal interface LatestSigned {
    fun read(): Long
    fun write(time: Long)
}

/**
 * Decides what becomes of a message from the broker: whether it counts at all, what it asks for, whether the
 * tablet allows that, and what is reported back. Without Android, so that every gate is tested without a tablet.
 */
internal class HaCommands(
    private val panel: Panel,
    private val alarms: AlarmCenter,
    private val sounds: StateFlow<AlarmSounds>,
    private val settings: Settings,
    private val signatureKey: () -> String,
    private val topics: () -> Topics?,
    private val outbox: Outbox,
    private val setState: (key: String, value: String) -> Unit,
    private val onHomeAssistantStarted: () -> Unit,
    /** Somebody said on the tablet's behalf that it is gone. */
    private val onSaidOffline: () -> Unit,
    /** Somebody who has the key has just begun to use it, and waits for what the tablet signs. */
    private val onKeyFits: () -> Unit,
    private val signedBefore: LatestSigned,
    private val scope: CoroutineScope,
    /** The time of day, and a clock that is never set, both in milliseconds. */
    private val clock: () -> Long,
    private val uptime: () -> Long,
) {
    // A time from the future is not believed: the clock was wrong then, and would shut out everything until it is reached.
    private var latestSigned = signedBefore.read().takeIf { it <= clock() + Signature.WINDOW_MS } ?: Long.MIN_VALUE
    private val gate = SignatureGate(latestSigned)
    private val gateSince = uptime()
    private val _signatureCheck = MutableStateFlow<SignatureCheck?>(null)

    /** How the last press of "Check signature" in Home Assistant ended; null if there was none since the launcher started. */
    val signatureCheck: StateFlow<SignatureCheck?> = _signatureCheck

    // Closed until the stored settings arrive, so that nothing depends on the order of what happens before.
    @Volatile private var remoteConfig = false
    @Volatile private var remoteUnlock = false
    @Volatile private var signedOnly = true
    @Volatile private var signatureChecked = false
    @Volatile private var intercom = false

    /** The key the entities were last announced for. */
    private var announcedKey: String? = null

    /** What the topics begin with that a check of the signature has to be for. */
    private var checkedBase: String? = null

    /** Whether something is on record at [Topics.commandError] that the next good command clears. */
    @Volatile private var commandFailed = false

    // Home Assistant sends these one at a time. A flood of them is somebody else, or a loop.
    private val notifyLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** Apart from the messages: cameras that change places must not keep the question from the door away. */
    private val updateLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)
    private val announceLimit = RateLimit(ANNOUNCEMENTS_PER_WINDOW, LIMIT_WINDOW_MS)
    private val reportLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** For checks of the signature that fail, apart from the reports: rubbish must not use up what a real check needs to be answered. */
    private val checkLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)
    private val clockLimit = RateLimit(CLOCK_ITEMS_PER_WINDOW, LIMIT_WINDOW_MS)

    /** For what does not report progress: a washing machine that tells each percent must not keep an alarm away, nor its end. */
    private val clockOtherLimit = RateLimit(CLOCK_ITEMS_PER_WINDOW, LIMIT_WINDOW_MS)
    private val intercomLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** Apart: whatever else came, the end of a call has to get through. */
    private val intercomEndLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** What passes between panels can be repeated by somebody at the broker; that must not keep a door away. */
    private val intercomDoorLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** Home Assistant sends the list whenever somebody says this tablet is online; that must not keep a ring away. */
    private val intercomListLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)
    private val numbersLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)
    private val timerLimit = RateLimit(MESSAGES_PER_WINDOW, LIMIT_WINDOW_MS)

    /** Takes over the switches of the tablet, and the key that is in use with them. */
    fun configure(config: Config, key: String) {
        signedOnly = config.signedOnly
        signatureChecked = config.signatureChecked
        if (key != announcedKey) {
            // The answer to the last check was signed with the old key: Home Assistant is to see that it no longer fits.
            if (announcedKey != null) {
                if (key.isNotEmpty()) setState(Keys.SIGNATURE, checkAnswer(config, key, CHECK_NEW_KEY))
                synchronized(_signatureCheck) { _signatureCheck.value = null }
            }
            announcedKey = key
        }
        // The signature covers the topic: with other topics Home Assistant's file has to be changed and tried again.
        val base = Topics(config.deviceId, config.mqttTopic).base
        synchronized(_signatureCheck) {
            if (base != checkedBase) {
                checkedBase = base
                _signatureCheck.value = null
            }
        }
        remoteConfig = config.remoteConfig
        intercom = config.intercomEnabled
        remoteUnlock = config.lockRemoteUnlock
    }

    /** Hands what arrived to whoever is in charge of its topic. */
    fun onMessage(topic: String, received: String, retained: Boolean) {
        if (topic == Topics.HA_STATUS) {
            // Unsigned on purpose: it is Home Assistant's own message, and all it does is have the entities announced again.
            if (received == Topics.ONLINE) onHomeAssistantStarted()
            return
        }
        // Not the tablet's own word, or no longer true: it is here and listening.
        if (topic == topics()?.availability) {
            if (!retained && received != Topics.ONLINE) onSaidOffline()
            return
        }
        // A command is for now. One the broker has kept would be carried out again with every connection,
        // long after whoever sent it has lost the right to.
        if (retained) return
        val t = topics() ?: return
        // The one place where it is decided whether a message counts, before anybody looks at what it says.
        val verdict = gate.check(
            signatureKey(), topic, received, clock(), uptime() - gateSince,
        )
        if (verdict is Verdict.Good) alarms.clockIsRight()
        if (verdict is Verdict.Good && verdict.time > latestSigned) {
            latestSigned = verdict.time
            signedBefore.write(verdict.time)
        }
        if (topic == t.command(Keys.CHECK_SIGNATURE)) return onSignatureCheck(verdict, t.base)
        val payload = when (verdict) {
            is Verdict.Good -> verdict.text
            // As long as signatures are not asked for, what comes without one is taken as before.
            Verdict.Unsigned -> if (signedOnly) return refuse(t, topic, UNSIGNED) else received
            Verdict.Forged -> return refuse(t, topic, FORGED)
            is Verdict.OffTime -> return refuse(t, topic, "signed ${verdict.seconds} s ago, at most ${Signature.WINDOW_MS / SECOND_MS} s count")
            Verdict.Repeated -> return refuse(t, topic, REPEATED)
        }
        when (topic) {
            t.notify -> report(t, "notify", onNotify(payload))
            t.clockItem -> report(t, "clock/item", onClockItem(payload))
            t.announce -> onAnnouncement(payload)
            t.configSet -> onConfigSet(t, payload)
            t.alarmSet -> changeAlarms(t) { alarms.handleSet(payload) }
            t.alarmVacation -> changeAlarms(t) { alarms.handleVacation(payload) }
            t.alarmCommand -> report(t, "alarm/command", if (alarms.handleCommand(payload)) null else "expected snooze or dismiss")
            t.timerSet -> report(t, "timer/set", onTimerSet(payload))
            t.timerCommand -> report(t, "timer/command", TimerJson.parseCommand(payload).carryOut(NOT_UNDERSTOOD, panel::timer))
            t.intercomCommand -> report(t, "intercom/command", onIntercom(payload, verdict is Verdict.Good))
            t.numbersPropose -> report(t, "numbers/propose", onNumbers(payload, verdict is Verdict.Good))
            t.callCommand -> report(t, "call/command", panel.call(payload))
            else -> t.commandKey(topic)?.let { key -> report(t, "set/$key", onCommand(t, key, payload)) }
        }
    }

    private fun refuse(t: Topics, topic: String, problem: String) = report(t, topic.removePrefix(t.base + "/"), problem)

    /**
     * Somebody pressed "Check signature" in Home Assistant. What became of it is shown in the settings; if it was
     * good, the tablet answers with its own signature, and from then on signatures may be asked for.
     */
    private fun onSignatureCheck(verdict: Verdict, base: String) {
        val key = signatureKey()
        if (key.isEmpty()) return
        val (check, answer) = when (verdict) {
            is Verdict.Good -> SignatureCheck.Fine(clock()) to CHECK_OK
            Verdict.Unsigned -> SignatureCheck.Unsigned to "not signed"
            Verdict.Forged -> SignatureCheck.WrongKey to "wrong key"
            is Verdict.OffTime -> SignatureCheck.ClockOff(verdict.seconds) to "clocks differ"
            Verdict.Repeated -> return
        }
        if (verdict !is Verdict.Good) {
            // Anybody at the broker can send a check that fails. Once the key has been found good, such a one says
            // nothing about it, and must not talk the owner into switching signatures off.
            if (signatureChecked || _signatureCheck.value is SignatureCheck.Fine || !checkLimit.allow(uptime())) return
        }
        synchronized(_signatureCheck) {
            // The topics or the key may have changed since the message came: it says nothing about the new ones.
            if (base != checkedBase || signatureKey() != key) return
            _signatureCheck.value = check
        }
        scope.launch {
            // The answer tells Home Assistant how its message fared, signed, so that it can tell whether the tablet's key is its own.
            setState(Keys.SIGNATURE, checkAnswer(settings.config.first(), key, answer))
            // Only for the key and the topics that were tried: they may have been replaced in the meantime.
            if (verdict is Verdict.Good) settings.update { if (signatureKey() == key && Topics(it.deviceId, it.mqttTopic).base == base) it.copy(signatureChecked = true) else it }
            if (verdict is Verdict.Good) onKeyFits()
        }
    }

    private fun checkAnswer(config: Config, key: String, state: String): String {
        val topic = Topics(config.deviceId, config.mqttTopic).state(Keys.SIGNATURE)
        return Signature.sealed(key, topic, buildJsonObject { put("state", state) }.toString(), clock())
    }

    /** Says on [Topics.commandError] what was wrong with a message to [topic], and clears that after the next good one. */
    private fun report(t: Topics, topic: String, problem: String?) {
        if (problem == UNTOLD || (problem == null && !commandFailed)) return
        if (!reportLimit.allow(uptime())) return
        commandFailed = problem != null
        outbox.publish(t.commandError, if (problem == null) "" else "${topic.take(MAX_REPORTED_TOPIC)}: $problem", retain = false)
    }

    /** Runs [action] on a parsed command; returns null, or [problem] if there was nothing to run. */
    private inline fun <T : Any> T?.carryOut(problem: String, action: (T) -> Unit): String? {
        action(this ?: return problem)
        return null
    }

    private fun onNotify(payload: String): String? {
        // Counted after parsing: rubbish must not use up the room of real messages.
        val message = NotifyJson.parse(payload) ?: return NOT_UNDERSTOOD
        if (!(if (message is NotifyCommand.Update) updateLimit else notifyLimit).allow(uptime())) return TOO_MANY
        panel.notify(message)
        return null
    }

    private fun onClockItem(payload: String): String? {
        val command = ClockItemJson.parse(payload) ?: return NOT_UNDERSTOOD
        val progress = command is ClockItemCommand.Show && command.item.gauge != null && !command.item.tone.urgent
        if (!(if (progress) clockLimit else clockOtherLimit).allow(uptime())) return TOO_MANY
        return panel.clockItem(command)
    }

    /**
     * Only signed, whatever the tablet takes otherwise: whoever could ring under the name of the kitchen would be
     * listened to by a touch. Whether the intercom is switched on is not told, as with calls.
     */
    private fun onIntercom(payload: String, signed: Boolean): String? {
        if (!signed || !signedOnly || !intercom) return UNTOLD
        val command = IntercomJson.parse(payload) ?: return NOT_UNDERSTOOD
        val limit = when (command) {
            is IntercomCommand.End -> intercomEndLimit
            is IntercomCommand.Targets -> intercomListLimit
            is IntercomCommand.Ring -> if (command.panel) intercomLimit else intercomDoorLimit
            else -> intercomLimit
        }
        if (!limit.allow(uptime())) return TOO_MANY
        return panel.intercom(command)
    }

    /** Only signed, whatever the tablet takes otherwise: a familiar name with another number is easily accepted. */
    private fun onNumbers(payload: String, signed: Boolean): String? {
        if (!signed || !signedOnly) return "taken only where the tablet asks for signatures"
        val proposal = NumberProposal.parse(payload) ?: return NOT_UNDERSTOOD
        if (!numbersLimit.allow(uptime())) return TOO_MANY
        panel.propose(proposal)
        return null
    }

    private fun onAnnouncement(payload: String) {
        val announcement = Announcement.parse(payload)
        when {
            announcement == null -> panel.announceRefused(null, NOT_UNDERSTOOD)
            announceLimit.allow(uptime()) -> panel.announce(announcement)
            else -> panel.announceRefused(announcement, TOO_MANY)
        }
    }

    private fun onTimerSet(payload: String): String? {
        val command = TimerJson.parseSet(payload) ?: return NOT_UNDERSTOOD
        if (!timerLimit.allow(uptime())) return TOO_MANY
        panel.timer(command)
        return null
    }

    private fun onConfigSet(t: Topics, payload: String) {
        if (!remoteConfig) {
            outbox.publish(t.configError, REMOTE_CONFIG_OFF, retain = false)
            return
        }
        scope.launch {
            var errors = emptyList<String>()
            settings.update { current ->
                val result = ConfigJson.apply(current, payload)
                errors = result.errors
                result.config
            }
            outbox.publish(t.configError, errors.joinToString("; "), retain = false)
        }
    }

    /** Carries out [change] if remote settings are allowed, and reports what was wrong. */
    private fun changeAlarms(t: Topics, change: () -> List<String>) {
        val errors = if (remoteConfig) change() else listOf(REMOTE_CONFIG_OFF)
        outbox.publish(t.alarmError, errors.joinToString("; "), retain = false)
    }

    /** A message on `set/<key>`: the command of one entity. Returns what is wrong with it, or null. */
    private fun onCommand(t: Topics, key: String, payload: String): String? {
        val value = payload.trim()
        val volume = Volumes.byKey(key)
        return when {
            key.startsWith(Keys.ALARM_PREFIX) -> onAlarmSwitch(key.removePrefix(Keys.ALARM_PREFIX), value)
            key.startsWith(Keys.WAKE_SOUND_PREFIX) -> onAlarmSound(key.removePrefix(Keys.WAKE_SOUND_PREFIX), value)
            volume != null -> Volumes.parse(value).carryOut("expected a number from 0 to 100") { panel.volume(volume, it) }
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
            Keys.RELOAD_DASHBOARD -> panel.tell(LauncherEvent.ReloadDashboard)
            Keys.RELOAD_BACKGROUND -> panel.tell(LauncherEvent.ReloadBackground)
            Keys.SHOW -> return show(ShowCommand.parse(payload) ?: return "expected dashboard, apps, clock, back or JSON; $PATH_RULE")
            Keys.DASHBOARD_VIEW -> return show(ShowCommand.view(value) ?: return PATH_RULE)
        }
        return null
    }

    /** Home Assistant puts a page in front. What is really showing then is reported by the launcher itself. */
    private fun show(command: ShowCommand): String? {
        if (command.page == ShowPage.Apps && panel.closed) return "the panel is locked"
        panel.tell(LauncherEvent.Show(command))
        return null
    }

    /** The voice assistant, the music player and the end of all music. */
    private fun onSoundCommand(key: String, value: String): String? {
        when (key) {
            Keys.ASSIST -> if (!panel.assist()) return "the voice assistant is switched off, not allowed while locked, or the tablet is sounding"
            Keys.PLAYER_START -> panel.player(on = true)
            Keys.PLAYER_STOP -> panel.player(on = false)
            Keys.SLEEP_TIMER -> return SleepTimer.parse(value).carryOut("expected 0 to ${SleepTimer.MAX_MINUTES} minutes", panel::sleepTimer)
        }
        return null
    }

    /** Display, night mode and the pattern lock. */
    private fun onPanelCommand(key: String, payload: String, value: String): String? = when (key) {
        Keys.DISPLAY -> onDisplayCommand(payload)
        Keys.NIGHT -> switchValue(value).carryOut(EXPECTED_SWITCH, panel::night)
        else -> onLockCommand(value)
    }

    /** An entity in Home Assistant would only jump back, so it is said why. */
    private fun onDisplayCommand(payload: String): String? {
        val command = LightCommand.parse(payload) ?: return "expected ON, OFF or JSON with state and brightness"
        return when {
            panel.display(command) -> null
            command.on == false -> "the accessibility service of the launcher is off, without it the display cannot be switched off"
            else -> "the launcher is not allowed to change the brightness"
        }
    }

    private fun onLockCommand(value: String): String? {
        when (value.uppercase()) {
            "LOCK" -> panel.lock()
            // Only if somebody at the tablet has left this allowed.
            "UNLOCK" -> {
                if (remoteUnlock) panel.unlock()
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
            if (refused) outbox.publish(t.configError, "'dashboard_url' can only be given another server, user name or password at the tablet or on its setup page", retain = false)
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

        private const val ON = "ON"
        private const val OFF = "OFF"
        private const val LIMIT_WINDOW_MS = 60_000L
        private const val MESSAGES_PER_WINDOW = 30

        /** More than messages: several bars may move at once. */
        private const val CLOCK_ITEMS_PER_WINDOW = 60
        private const val ANNOUNCEMENTS_PER_WINDOW = 12
        private const val MAX_REPORTED_TOPIC = 64
        private const val NOT_UNDERSTOOD = "not understood"
        private const val UNSIGNED = "not signed"
        private const val FORGED = "signature does not fit"
        private const val REPEATED = "sent before, or signed before the launcher started"
        private const val CHECK_OK = "OK"
        private const val CHECK_NEW_KEY = "new key"
        private const val SECOND_MS = 1000L
        private const val TOO_MANY = "too many within a minute"
        private const val EXPECTED_SWITCH = "expected ON or OFF"
        private const val PATH_RULE = "a path starts with / and stays on the dashboard's server"
        private val PAGE_KEYS = setOf(Keys.RELOAD_DASHBOARD, Keys.SHOW, Keys.DASHBOARD_VIEW, Keys.RELOAD_BACKGROUND)
        private val SOUND_KEYS = setOf(Keys.ASSIST, Keys.PLAYER_START, Keys.PLAYER_STOP, Keys.SLEEP_TIMER)
        private val PANEL_KEYS = setOf(Keys.DISPLAY, Keys.NIGHT, Keys.LOCK)
        private const val REMOTE_CONFIG_OFF = "remote configuration is switched off on the tablet"
    }
}
