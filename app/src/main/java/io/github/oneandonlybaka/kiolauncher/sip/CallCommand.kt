// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What Home Assistant can ask of the phone over MQTT. */
sealed interface CallCommand {
    data object Answer : CallCommand
    data object HangUp : CallCommand
    /** Turns away whoever rings: the caller who knocks during a call, else the call that rings. */
    data object Decline : CallCommand
    data object Hold : CallCommand
    data object Resume : CallCommand
    /** Changes between the call spoken in and the one on hold. */
    data object Swap : CallCommand
    /** Presses the door button called [button], or the first one there is, at the door called [door] or at any. */
    data class Door(val button: String? = null, val door: String? = null) : CallCommand
    data class Dial(val number: String) : CallCommand
    data class Keys(val keys: String) : CallCommand

    companion object {
        /** The most key tones one command sends. */
        private const val MAX_KEYS = 32

        /**
         * Whether [command] may be carried out when it comes over MQTT. Starting and answering a
         * call open the microphone, so they need the consent given at the tablet ([callsAllowed]).
         * Everything else ends a call, changes one that somebody at the tablet took, or sends door
         * codes with the microphone off.
         */
        fun allowedOverMqtt(command: CallCommand, callsAllowed: Boolean): Boolean =
            callsAllowed || (command !is Dial && command != Answer)

        /**
         * Either a bare word (`answer`, `hangup`, `decline`, `hold`, `resume`, `swap`, `door`) or JSON such as
         * `{"command":"dial","number":"600"}` or `{"command":"keys","keys":"#"}`. Null if it is neither.
         */
        fun parse(payload: String): CallCommand? {
            val text = payload.trim()
            if (!text.startsWith("{")) return simple(text)
            val json = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            fun field(name: String) = (json[name] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            return when (field("command").lowercase()) {
                "dial" -> field("number").takeIf(::dialable)?.let(::Dial)
                "door" -> Door(field("button").takeIf { it.isNotEmpty() }, field("door").takeIf { it.isNotEmpty() })
                "keys" -> field("keys").takeIf { it.isNotEmpty() && it.length <= MAX_KEYS && it.all(::isKey) }?.let(::Keys)
                else -> simple(field("command"))
            }
        }

        private fun simple(word: String) = when (word.lowercase()) {
            "answer" -> Answer
            "hangup", "hang_up" -> HangUp
            "decline" -> Decline
            "hold" -> Hold
            "resume" -> Resume
            "swap" -> Swap
            "door" -> Door()
            else -> null
        }

        /** A key of the telephone keypad. */
        fun isKey(c: Char) = PhoneRules.isKey(c)

        /** A number or name a call can go to: no blanks or signs that would change where it goes. */
        fun dialable(number: String) = PhoneRules.dialable(number)
    }
}

/** A line of the settings, `Name=Number`, as somebody to call. */
data class CallTarget(val name: String, val number: String) {
    companion object {
        fun parse(lines: List<String>): List<CallTarget> = lines.mapNotNull { line ->
            val name = line.substringBefore('=').trim()
            val number = line.substringAfter('=', "").trim()
            if (name.isNotEmpty() && CallCommand.dialable(number)) CallTarget(name, number) else null
        }
    }
}

/** A line of the settings, `Name=Keys`: a button that sends key tones to the door intercom. */
data class DoorButton(val name: String, val keys: String) {
    companion object {
        private const val MAX_KEYS = 16

        fun parse(lines: List<String>): List<DoorButton> = lines.mapNotNull { line ->
            // The keys may hold "#" and "*", the name may hold anything but "=": split at the last one.
            val name = line.substringBeforeLast('=', "").trim()
            val keys = line.substringAfterLast('=').trim().uppercase()
            val usable = name.isNotEmpty() && keys.isNotEmpty() && keys.length <= MAX_KEYS && keys.all(CallCommand::isKey)
            if (usable) DoorButton(name, keys) else null
        }
    }
}
