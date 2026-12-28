// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * An unlock pattern is the sequence of dots (0..8, row by row) the finger passed over.
 * Only a salted, slow hash of it is stored.
 */
object PatternHash {
    const val MIN_DOTS = 4
    private const val VERSION = "v2"

    /**
     * Rounds of the hash by version. A pattern has fewer than 400 000 possibilities, so no number
     * of rounds protects a stolen hash for long; the rounds only have to make the hash more than a
     * plain lookup. The first version took seconds on a weak tablet with every unlock.
     */
    private val ROUNDS = mapOf("v1" to 120_000, "v2" to 10_000)

    fun isValid(pattern: List<Int>): Boolean =
        pattern.size in MIN_DOTS..9 && pattern.all { it in 0..8 } && pattern.toSet().size == pattern.size

    fun hash(pattern: List<Int>): String {
        require(isValid(pattern))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val encoder = Base64.getEncoder()
        return "$VERSION:${encoder.encodeToString(salt)}:${encoder.encodeToString(derive(pattern, salt, ROUNDS.getValue(VERSION)))}"
    }

    fun verify(pattern: List<Int>, stored: String): Boolean {
        val parts = stored.split(':')
        val rounds = ROUNDS[parts[0]]
        if (parts.size != 3 || rounds == null || !isValid(pattern)) return false
        return runCatching {
            val decoder = Base64.getDecoder()
            MessageDigest.isEqual(derive(pattern, decoder.decode(parts[1]), rounds), decoder.decode(parts[2]))
        }.getOrDefault(false)
    }

    /** Whether [stored] was made by an older version and should be written anew once the pattern is known. */
    fun outdated(stored: String): Boolean = stored.isNotEmpty() && !stored.startsWith("$VERSION:")

    private fun derive(pattern: List<Int>, salt: ByteArray, rounds: Int): ByteArray {
        val spec = PBEKeySpec(pattern.joinToString("").toCharArray(), salt, rounds, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}
