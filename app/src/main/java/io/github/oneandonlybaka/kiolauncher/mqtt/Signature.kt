// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Signed messages: the tablet and Home Assistant share a key, and whoever does not have it can neither
 * make a command up nor change one, pass it on to another topic or send it again.
 *
 * Home Assistant signs in a template, which knows SHA-256 but no HMAC and no bytes. So the
 * signature is built like an HMAC, out of texts: the inner hash is taken over as its 64 digits.
 * The template that belongs to it is made by [SignatureFile].
 *
 * The parts are divided by line breaks, with the time, a number, in front of the topic. A topic has no line break
 * (the template refuses one), so only the text, which comes last, can hold any: no part can pass for another.
 */
object Signature {
    /** How far the clocks of both sides may be apart, and how long a message is good for. */
    const val WINDOW_MS = 60_000L

    /** What came in an envelope: `{"p": text, "t": milliseconds, "s": signature}`. */
    class Envelope(val text: String, val time: Long, val mac: String)

    /** 256 random bits as 64 digits. */
    fun newKey(): String = hex(ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes))

    fun mac(key: String, topic: String, time: Long, text: String): String =
        sha256("$key\n2\n" + sha256("$key\n1\n$time\n$topic\n$text"))

    /** Null if [payload] is no signed message, but one as it was before there were signatures, or rubbish. */
    fun open(payload: String): Envelope? {
        if (payload.length > MAX_LENGTH || !payload.trimStart().startsWith('{')) return null
        val fields = runCatching { Json.parseToJsonElement(payload) }.getOrNull() as? JsonObject ?: return null
        if (fields.keys != FIELDS) return null
        val time = (fields["t"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
        return Envelope(fields["p"].textOrNull() ?: return null, time, fields["s"].textOrNull() ?: return null)
    }

    /**
     * [json], an object, with the time and the signature as its last two fields. What is signed is the text up to
     * the signature, exactly as it is sent, so that the other side need not write it anew.
     */
    fun sealed(key: String, topic: String, json: String, now: Long): String {
        val fields = json.trimEnd().removeSuffix("}")
        val text = fields + (if (fields.trim() == "{") "" else ",") + "\"t\":$now"
        return text + ",\"s\":\"${mac(key, topic, now, text)}\"}"
    }

    fun same(a: String, b: String): Boolean = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun sha256(text: String): String = hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (byte in bytes) {
            append(DIGITS[byte.toInt() shr 4 and 0xF])
            append(DIGITS[byte.toInt() and 0xF])
        }
    }

    /** More than any command is long. What is longer is not looked at as an envelope. */
    private const val MAX_LENGTH = 65_536
    private const val KEY_BYTES = 32
    private const val DIGITS = "0123456789abcdef"
    private val FIELDS = setOf("p", "t", "s")
}

/** What became of a message at the [SignatureGate]. */
sealed interface Verdict {
    /** Signed, on time and not seen before; [text] is what it says, [time] when it was signed. */
    data class Good(val text: String, val time: Long) : Verdict

    data object Unsigned : Verdict

    /** Signed with another key, for another topic, or changed on the way. */
    data object Forged : Verdict

    /** Signed with the right key, but [seconds] ago; negative if it is from the future. */
    data class OffTime(val seconds: Long) : Verdict

    /** Was here already, or may have been: from before the launcher was started. */
    data object Repeated : Verdict
}

/** How the last try of the key ended, for the settings. */
sealed interface SignatureCheck {
    /** Home Assistant signed with the tablet's key, at this time of day in milliseconds. */
    data class Fine(val at: Long) : SignatureCheck

    data object WrongKey : SignatureCheck

    /** The key fits, but the clocks of both sides are this many seconds apart. */
    data class ClockOff(val seconds: Long) : SignatureCheck

    /** Something arrived, but unsigned: the file in Home Assistant has no key for this tablet. */
    data object Unsigned : SignatureCheck
}

/**
 * Lets every signed message through once. Remembers those of the last minute, for that long they could be sent again.
 *
 * @param latest the time of the last message that an earlier gate let through, so that none from before a restart
 * comes in again where Home Assistant's clock is ahead.
 */
class SignatureGate(latest: Long = Long.MIN_VALUE) {
    private val seen = HashMap<String, Long>()

    /** The latest of the messages that are no longer remembered: nothing as old as that comes in any more, even if the clock is set back. */
    private var forgotten = latest

    /**
     * @param now the time of day in milliseconds.
     * @param running for how long this gate has been there: what is older may have been here before.
     */
    @Synchronized
    fun check(key: String, topic: String, payload: String, now: Long, running: Long): Verdict {
        val envelope = Signature.open(payload) ?: return Verdict.Unsigned
        if (key.isEmpty() || !Signature.same(Signature.mac(key, topic, envelope.time, envelope.text), envelope.mac)) return Verdict.Forged
        // Not by subtracting first: the time is any number at all.
        if (envelope.time !in now - Signature.WINDOW_MS..now + Signature.WINDOW_MS) return Verdict.OffTime(apart(now, envelope.time) / MS)
        seen.entries.removeAll { (_, time) -> (time < now - Signature.WINDOW_MS).also { if (it) forgotten = maxOf(forgotten, time) } }
        if (envelope.time < now - running || envelope.time <= forgotten || envelope.mac in seen) return Verdict.Repeated
        seen[envelope.mac] = envelope.time
        return Verdict.Good(envelope.text, envelope.time)
    }

    private companion object {
        /** [now] minus [time], stopping at the largest and the smallest number: wrapped round, a time long past would be reported as one to come. */
        fun apart(now: Long, time: Long): Long {
            val apart = now - time
            return if ((now xor time) < 0 && (now xor apart) < 0) (if (now < 0) Long.MIN_VALUE else Long.MAX_VALUE) else apart
        }

        const val MS = 1000L
    }
}
