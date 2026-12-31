// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import io.github.oneandonlybaka.kiolauncher.mqtt.Topics
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * How Home Assistant and the tablet find out that they talk to each other and to nobody in between, by a code
 * that somebody reads at the tablet and types into Home Assistant. The code itself is never sent.
 *
 * Both prove that they know it with an HMAC over a random number of each side, the certificate and the id of the
 * tablet. Home Assistant puts in the certificate it was really shown: with another device in between that is
 * another one, and the proofs do not fit. The tablet proves itself first, so that whoever pretends to be the
 * tablet learns nothing at all. Anybody may ask the tablet for its proof and try codes on it at home; hence
 * a code of 60 random bits, and a key that is slow to derive from it.
 *
 * Afterwards both compute the token that Home Assistant shows with every request; it is not sent back, so that
 * whoever got hold of a proof on its way would still not have it. For the same reason Home Assistant has to insist on
 * the same certificate from the first connection on, not only once it has the token.
 *
 * One object belongs to one code. That is good for one pairing, and no longer than the setup page is on.
 */
internal class Pairing(
    /** Asked for each time: a restored backup can bring another one. */
    private val deviceId: () -> String,
    val code: String = newCode(),
    private val random: SecureRandom = SecureRandom(),
    private val clock: () -> Long = System::nanoTime,
) {
    /** What the tablet answers to the first message. */
    class Hello(val deviceId: String, val salt: String, val tabletNonce: String, val proof: String)

    private class Open(val deviceId: String, val clientNonce: String, val fingerprint: String, val since: Long)

    private val salt = nonce()

    /** Takes a moment. */
    private val key by lazy { derive(code, salt) }

    private val open = LinkedHashMap<String, Open>()
    private var used = false

    /** Does the slow part ahead, so that nobody has to wait for it. */
    fun prepare() {
        key
    }

    /** The tablet's half. Null if [clientNonce] is none. [fingerprint] is that of the certificate now in use. */
    fun hello(clientNonce: String, fingerprint: String): Hello? {
        val id = deviceId()
        if (!isNonce(clientNonce) || !FINGERPRINT.matches(fingerprint) || !Topics.isValidDeviceId(id)) return null
        val tabletNonce = nonce()
        val proof = proof(key, Side.Tablet, clientNonce, tabletNonce, fingerprint, id)
        synchronized(open) {
            dropOld()
            while (open.size >= MAX_OPEN) open.remove(open.keys.first())
            open[tabletNonce] = Open(id, clientNonce, fingerprint, clock())
        }
        return Hello(id, salt, tabletNonce, proof)
    }

    /**
     * The token, if [proof] is Home Assistant's half to the [hello] that gave out [tabletNonce]. Each may be answered
     * once, and after the first that fits there is no other.
     */
    fun finish(tabletNonce: String, proof: String): String? {
        val asked = synchronized(open) {
            dropOld()
            open.remove(tabletNonce)
        } ?: return null
        fun made(side: Side) = proof(key, side, asked.clientNonce, tabletNonce, asked.fingerprint, asked.deviceId)
        if (!MessageDigest.isEqual(made(Side.HomeAssistant).toByteArray(), proof.toByteArray())) return null
        // Two may have been right at the same moment.
        if (synchronized(open) { used.also { used = true } }) return null
        return made(Side.Session)
    }

    private fun dropOld() {
        val now = clock()
        open.values.removeAll { now - it.since > MAX_AGE_NANOS }
    }

    private fun nonce() = hex(ByteArray(NONCE_BYTES).also(random::nextBytes))

    /** Who proves something. Named in the proof, so that nobody can send one back as their own. The token is made alike. */
    enum class Side(val id: String) { Tablet("tablet"), HomeAssistant("home-assistant"), Session("session") }

    companion object {
        /** Digits and letters without I, L, O and U, which are taken for others or make words. */
        private const val LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val CODE_LENGTH = 12
        private const val GROUP = 4
        private const val NONCE_BYTES = 32
        private const val ROUNDS = 200_000
        private const val KEY_BITS = 256
        private const val MAX_OPEN = 256
        private const val MAX_AGE_NANOS = 60L * 1_000_000_000
        private const val PURPOSE = "kiolauncher-pairing-1"
        private val FINGERPRINT = Regex("[0-9A-F]{2}(:[0-9A-F]{2}){31}")
        private val NONCE = Regex("[0-9a-f]{${2 * NONCE_BYTES}}")

        fun newCode(random: SecureRandom = SecureRandom()): String =
            String(CharArray(CODE_LENGTH) { LETTERS[random.nextInt(LETTERS.length)] })

        /** As the tablet shows it: in groups. */
        fun shown(code: String): String = code.chunked(GROUP).joinToString("-")

        fun isNonce(text: String) = NONCE.matches(text)

        /** What both sides compute from the code; also what the integration has to do. */
        fun derive(code: String, salt: String): ByteArray =
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(PBEKeySpec(code.toCharArray(), salt.toByteArray(), ROUNDS, KEY_BITS)).encoded

        /** None of the parts can hold a line break, so none can pass for two. */
        fun proof(key: ByteArray, side: Side, clientNonce: String, tabletNonce: String, fingerprint: String, deviceId: String): String {
            val text = listOf(PURPOSE, side.id, clientNonce, tabletNonce, fingerprint, deviceId).joinToString("\n")
            return hex(Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(text.toByteArray()))
        }

        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }
}
