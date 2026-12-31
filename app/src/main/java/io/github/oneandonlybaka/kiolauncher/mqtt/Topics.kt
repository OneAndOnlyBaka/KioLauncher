// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

/**
 * MQTT topic scheme of one launcher instance: everything lives below `kiolauncher/<deviceId>`, or
 * below [prefix] where the broker's access rules ask for a name of their own.
 */
class Topics(val deviceId: String, prefix: String = "") {
    val base = prefix.ifEmpty { "kiolauncher/$deviceId" }

    /** The level that stands for this tablet in Home Assistant's discovery topics. */
    val node = prefix.ifEmpty { "kiolauncher_$deviceId" }

    /** "online"/"offline", retained; "offline" is also the last will. */
    val availability = "$base/availability"

    /** Retained current value of one entity. */
    fun state(key: String) = "$base/state/$key"

    /** The same with the tablet's signature, for the states in [Keys.SIGNED_STATES]. */
    fun signedState(key: String) = "$base/signed/$key"

    /** Retained list of all alarms and of all timers with the tablet's signature, for a program that carries them to other tablets. */
    val signedAlarms = "$base/signed/alarms"
    val signedTimers = "$base/signed/timers"

    /** Command for one entity. */
    fun command(key: String) = "$base/set/$key"

    val commandFilter = "$base/set/#"

    /** What was wrong with the last command that has no error topic of its own; empty once one was carried out. */
    val commandError = "$base/command/error"

    /** Messages from Home Assistant, see NotifyJson. */
    val notify = "$base/notify"

    /** One item for the clock, see ClockItemJson. */
    val clockItem = "$base/clock/item"

    /** Something to speak or play, see Announcement. */
    val announce = "$base/announce"

    /** What went wrong with the last announcement; empty if it was heard. */
    val announceError = "$base/announce/error"

    /** Whether an announcement that came with an id was heard, signed; see Announcement.result. */
    val announceResult = "$base/announce/result"

    /** The user's answer to a message, as JSON. Also feeds the event entity. */
    val notifyResponse = "$base/notify/response"

    /** Retained JSON with all remotely readable settings. */
    val config = "$base/config"

    /** Partial JSON to change settings. */
    val configSet = "$base/config/set"

    /** What was wrong with the last message on [configSet]; empty if nothing. */
    val configError = "$base/config/error"

    /** One alarm as JSON to create, change or delete it; see AlarmCenter.handleSet. */
    val alarmSet = "$base/alarm/set"

    /** A vacation for several alarms at once; see VacationCommand.parse. */
    val alarmVacation = "$base/alarm/vacation"

    /** "snooze" or "dismiss" for the alarm that is ringing; "dismiss" also for snoozed ones. */
    val alarmCommand = "$base/alarm/command"

    /** What was wrong with the last message on [alarmSet] or [alarmVacation]; empty if nothing. */
    val alarmError = "$base/alarm/error"

    /** JSON events: an alarm rings, was snoozed or dismissed. Feeds an event entity. */
    val alarmEvent = "$base/alarm/event"

    /** Retained JSON list of all alarms. */
    val alarms = "$base/alarms"

    /** Starts a timer, see TimerJson.parseSet. */
    val timerSet = "$base/timer/set"

    /** pause, resume, cancel, add, stop, cancel_all; see TimerJson.parseCommand. */
    val timerCommand = "$base/timer/command"

    /** JSON events: a timer started, finished, was stopped or cancelled. */
    val timerEvent = "$base/timer/event"

    /** answer, hangup, door, or JSON to dial or send key tones; see CallCommand.parse. */
    val callCommand = "$base/call/command"

    /** Numbers Home Assistant would like the tablet to have, see NumberProposal; somebody at the tablet accepts them or not. */
    val numbersPropose = "$base/numbers/propose"

    /** What became of a proposal, signed. */
    val numbersResult = "$base/numbers/result"

    /** Rings, ends, whom to call, and what panels say to each other; see IntercomJson.parse. */
    val intercomCommand = "$base/intercom/command"

    /** JSON events of the intercom: somebody answered, pressed a button or calls. Feeds an event entity. */
    val intercomEvent = "$base/intercom/event"

    /** What this panel says to the other about how to reach it, for Home Assistant to pass on. */
    val intercomSignal = "$base/intercom/signal"

    /** Retained JSON with the list of timers; attributes of the "active timers" sensor. */
    val timers = "$base/timers"

    /** Everything the launcher listens to. */
    val subscriptions = listOf(
        commandFilter, configSet, notify, HA_STATUS, availability,
        alarmSet, alarmVacation, alarmCommand, timerSet, timerCommand, announce, callCommand, clockItem, intercomCommand, numbersPropose,
    )

    /** Returns the entity key if [topic] is a command topic of this device. */
    fun commandKey(topic: String): String? {
        val prefix = "$base/set/"
        return if (topic.startsWith(prefix) && topic.length > prefix.length) topic.substring(prefix.length) else null
    }

    companion object {
        /** Home Assistant announces its own (re)start here. */
        const val HA_STATUS = "homeassistant/status"
        const val ONLINE = "online"
        const val OFFLINE = "offline"

        private val DEVICE_ID = Regex("[a-z0-9]{4,32}")

        // One level, and only what Home Assistant takes in a discovery topic.
        private val PREFIX = Regex("[A-Za-z0-9_-]{1,64}")

        private val TAKEN = setOf("homeassistant", "kiolauncher")

        fun isValidDeviceId(id: String) = id.matches(DEVICE_ID)

        /** Empty stands for the launcher's own scheme. Below the taken ones live others. */
        fun isValidPrefix(prefix: String) = prefix.isEmpty() || (prefix.matches(PREFIX) && prefix !in TAKEN)
    }
}
