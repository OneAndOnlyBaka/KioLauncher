// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import io.github.oneandonlybaka.kiolauncher.data.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * A [Backup] locked with a password: nobody reads it without, and one that was changed does not
 * open any more. The password is all there is; whoever loses it has lost the file.
 */
object SealedBackup {
    /** The longest file; what is inside grows by a third when it is written as text. */
    const val MAX_FILE = Backup.MAX_LENGTH * 4 / 3 + 1_000
    const val MIN_PASSWORD = 8
    const val MAX_PASSWORD = 256

    fun isPassword(password: String) = password.length in MIN_PASSWORD..MAX_PASSWORD

    fun seal(text: String, password: String): String {
        require(isPassword(password))
        val random = SecureRandom()
        val salt = ByteArray(SALT_LENGTH).also(random::nextBytes)
        val iv = ByteArray(IV_LENGTH).also(random::nextBytes)
        val data = cipher(Cipher.ENCRYPT_MODE, password, salt, iv, ROUNDS).doFinal(text.toByteArray())
        val encoder = Base64.getEncoder()
        return buildJsonObject {
            put(Backup.MARK, VERSION)
            put("rounds", ROUNDS)
            put("salt", encoder.encodeToString(salt))
            put("iv", encoder.encodeToString(iv))
            put("data", encoder.encodeToString(data))
        }.toString()
    }

    /** Whether [text] says of itself that it needs a password. */
    fun isSealed(text: String): Boolean = fields(text) != null

    /** Null if the password is wrong or the file is not as it was written. */
    fun open(text: String, password: String): String? = runCatching {
        val fields = fields(text) ?: return null
        val rounds = (fields["rounds"] as? JsonPrimitive)?.intOrNull?.takeIf { it in ALLOWED_ROUNDS } ?: return null
        fun bytes(name: String) = Base64.getDecoder().decode(fields[name].textOrNull() ?: "")
        val salt = bytes("salt").takeIf { it.size == SALT_LENGTH } ?: return null
        val iv = bytes("iv").takeIf { it.size == IV_LENGTH } ?: return null
        String(cipher(Cipher.DECRYPT_MODE, password.take(MAX_PASSWORD), salt, iv, rounds).doFinal(bytes("data")), Charsets.UTF_8)
    }.getOrNull()

    private fun fields(text: String): JsonObject? {
        // A flat object of a few texts. Looked at before it is parsed: nesting without end would break the parser.
        if (text.length > MAX_FILE || text.count { it == '{' || it == '[' } != 1) return null
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        return root.takeIf { (it[Backup.MARK] as? JsonPrimitive)?.intOrNull == VERSION }
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray, rounds: Int): Cipher {
        // The same letters can be typed in two ways, depending on the keyboard.
        val typed = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray()
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(typed, salt, rounds, KEY_BITS)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv)) }
    }

    private const val VERSION = 2
    private const val ROUNDS = 600_000

    /** A file may not ask for so few that it is no protection, nor for so many that the tablet is busy for minutes. */
    private val ALLOWED_ROUNDS = 100_000..1_000_000
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
}
