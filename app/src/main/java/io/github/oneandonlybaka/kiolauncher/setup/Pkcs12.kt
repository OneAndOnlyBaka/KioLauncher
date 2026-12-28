// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.math.BigInteger
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Reads PKCS#12 files as today's tools write them (AES, PBKDF2), which older Android versions
 * cannot: Android 11 knows only the former kinds of encryption. Those are left to the system.
 *
 * The file's checksum is not verified. A wrong password shows in the decrypted text, and whether
 * key and certificate belong together is checked by whoever uses them.
 */
internal object Pkcs12 {
    private const val PREFIX = "1.2.840.113549.1."
    private const val DATA = PREFIX + "7.1"
    private const val ENCRYPTED_DATA = PREFIX + "7.6"
    private const val KEY_BAG = PREFIX + "12.10.1.1"
    private const val SHROUDED_KEY_BAG = PREFIX + "12.10.1.2"
    private const val CERTIFICATE_BAG = PREFIX + "12.10.1.3"
    private const val PBES2 = PREFIX + "5.13"
    private const val PBKDF2 = PREFIX + "5.12"
    private const val HMAC_SHA1 = "1.2.840.113549.2.7"
    private val HMACS = mapOf(
        HMAC_SHA1 to "PBKDF2WithHmacSHA1",
        "1.2.840.113549.2.9" to "PBKDF2WithHmacSHA256",
        "1.2.840.113549.2.10" to "PBKDF2WithHmacSHA384",
        "1.2.840.113549.2.11" to "PBKDF2WithHmacSHA512",
    )

    /** AES in CBC mode and the length of its key in bits. */
    private val CIPHERS = mapOf("2.16.840.1.101.3.4.1.2" to 128, "2.16.840.1.101.3.4.1.22" to 192, "2.16.840.1.101.3.4.1.42" to 256)

    /** For a whole file. Tools use a few thousand to some hundred thousand rounds; more would only keep the tablet busy. */
    private const val MAX_ROUNDS = 1_000_000
    private const val MAX_PARTS = 40

    /** The keys as PKCS#8 and the certificates. Throws whatever a broken file or a wrong password leads to. */
    fun read(file: ByteArray, password: CharArray): Pair<List<ByteArray>, List<X509Certificate>> = Reader(password).read(file)

    private class Reader(private val password: CharArray) {
        private var roundsLeft = MAX_ROUNDS

        fun read(file: ByteArray): Pair<List<ByteArray>, List<X509Certificate>> {
            val keys = ArrayList<ByteArray>()
            val certificates = ArrayList<X509Certificate>()
            val content = Der.parse(file).child(1)
            require(content.child(0).oid() == DATA)
            for (part in Der.parse(content.child(1).child(0).content).children()) {
                for (bag in Der.parse(safe(part)).children()) {
                    val value = bag.child(1).child(0)
                    when (bag.child(0).oid()) {
                        KEY_BAG -> keys += value.encoded
                        SHROUDED_KEY_BAG -> keys += decrypt(value.child(0), value.child(1).content)
                        CERTIFICATE_BAG -> certificates += CertificateUpload.certificate(value.child(1).child(0).content)
                    }
                }
            }
            return keys to certificates
        }

        private fun safe(part: Der): ByteArray = when (part.child(0).oid()) {
            DATA -> part.child(1).child(0).content
            ENCRYPTED_DATA -> part.child(1).child(0).child(1).let { decrypt(it.child(1), it.child(2).content) }
            else -> error("unknown part")
        }

        private fun decrypt(algorithm: Der, data: ByteArray): ByteArray {
            require(algorithm.child(0).oid() == PBES2)
            val (derivation, encryption) = algorithm.child(1).children()
            require(derivation.child(0).oid() == PBKDF2)
            val settings = derivation.child(1).children()
            val rounds = settings[1].number()
            roundsLeft -= rounds
            require(roundsLeft >= 0) { "too much work" }
            val hmac = HMACS.getValue(settings.drop(2).firstOrNull { it.tag == Der.SEQUENCE }?.child(0)?.oid() ?: HMAC_SHA1)
            val bits = CIPHERS.getValue(encryption.child(0).oid())
            val key = SecretKeyFactory.getInstance(hmac).generateSecret(PBEKeySpec(password, settings[0].content, rounds, bits)).encoded
            return Cipher.getInstance("AES/CBC/PKCS5Padding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(encryption.child(1).content))
                doFinal(data)
            }
        }
    }

    /** One element of a DER file. Lengths are checked against what is there. */
    private class Der(val tag: Int, val encoded: ByteArray, private val start: Int) {
        val content: ByteArray get() = encoded.copyOfRange(start, encoded.size)

        fun child(index: Int): Der = children()[index]

        fun children(): List<Der> {
            val parts = ArrayList<Der>()
            var at = start
            while (at < encoded.size) {
                require(parts.size < MAX_PARTS)
                parts += at(encoded, at).also { at += it.encoded.size }
            }
            return parts
        }

        fun number(): Int = BigInteger(content).let { value ->
            require(value.signum() > 0 && value <= BigInteger.valueOf(MAX_ROUNDS.toLong()))
            value.toInt()
        }

        fun oid(): String {
            val numbers = ArrayList<Long>()
            var number = 0L
            for (byte in content) {
                number = number shl 7 or (byte.toLong() and 0x7f)
                if (byte >= 0) {
                    numbers += number
                    number = 0
                }
            }
            val first = numbers.first().coerceAtMost(80) / 40
            return (listOf(first, numbers.first() - first * 40) + numbers.drop(1)).joinToString(".")
        }

        companion object {
            const val SEQUENCE = 0x30

            fun parse(bytes: ByteArray): Der = at(bytes, 0)

            private fun at(bytes: ByteArray, from: Int): Der {
                val first = bytes[from + 1].toInt() and 0xff
                val more = if (first > 0x80) first - 0x80 else 0
                require(first != 0x80 && more <= 3) { "length" }
                val length = if (more == 0) first else (1..more).fold(0) { sum, i -> sum shl 8 or (bytes[from + 1 + i].toInt() and 0xff) }
                val start = 2 + more
                require(from + start + length <= bytes.size) { "cut off" }
                return Der(bytes[from].toInt() and 0xff, bytes.copyOfRange(from, from + start + length), start)
            }
        }
    }
}
