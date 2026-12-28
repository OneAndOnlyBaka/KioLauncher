// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The password that removes a forgotten pattern. It is asked for whenever a pattern is set, and only a salted,
 * slow hash of it is stored.
 *
 * It is typed on the locked screen with keys the launcher draws itself: Android's keyboard is another app's window,
 * which the lock guard keeps fingers off, and which is not to see this password. So it is made of what those keys have.
 */
object RecoveryPassword {
    const val MIN_LENGTH = 8
    const val MAX_LENGTH = 64

    const val LETTERS = "abcdefghijklmnopqrstuvwxyz"
    const val DIGITS = "0123456789"
    const val SIGNS = "-_.!?@#+*"

    private const val VERSION = "r1"

    /** Slow enough to make guessing from a stolen hash cost something, and about a second on a weak tablet. */
    private const val ROUNDS = 200_000
    private const val ALLOWED = LETTERS + DIGITS + SIGNS

    fun isValid(password: String): Boolean =
        password.length in MIN_LENGTH..MAX_LENGTH && password.all { it.lowercaseChar() in ALLOWED && it.code < 128 }

    fun hash(password: String): String {
        require(isValid(password))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val encoder = Base64.getEncoder()
        return "$VERSION:${encoder.encodeToString(salt)}:${encoder.encodeToString(derive(password, salt))}"
    }

    fun verify(password: String, stored: String): Boolean {
        val parts = stored.split(':')
        if (parts.size != 3 || parts[0] != VERSION || !isValid(password)) return false
        return runCatching {
            val decoder = Base64.getDecoder()
            MessageDigest.isEqual(derive(password, decoder.decode(parts[1])), decoder.decode(parts[2]))
        }.getOrDefault(false)
    }

    private fun derive(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded
}
