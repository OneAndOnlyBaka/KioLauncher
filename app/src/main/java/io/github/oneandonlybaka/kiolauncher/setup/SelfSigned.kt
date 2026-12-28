// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Writes the certificate of the setup page, signed with its own key. Android can create
 * certificates only together with a key in its keystore, and those name neither an address nor
 * the purpose browsers ask for; hence the few lines of DER here.
 */
internal object SelfSigned {
    /** The longest time Apple's systems accept for a server certificate (support.apple.com/en-us/103769). */
    val LIFETIME: Duration = Duration.ofDays(825)

    /**
     * @param publicKey an EC key as `SubjectPublicKeyInfo`, the way `PublicKey.encoded` gives it.
     * @param addresses the IP addresses the page is reached at, four or sixteen bytes each.
     * @param sign signs with SHA256withECDSA and the key that belongs to [publicKey].
     */
    fun create(
        publicKey: ByteArray,
        name: String,
        addresses: List<ByteArray>,
        notBefore: Instant,
        serial: BigInteger,
        sign: (ByteArray) -> ByteArray,
    ): ByteArray {
        val subject = sequence(set(sequence(oid(COMMON_NAME), der(UTF8_STRING, name.toByteArray(Charsets.UTF_8)))))
        // Both ends belong to the time of validity, so the last second is one less.
        val validity = sequence(time(notBefore), time(notBefore.plus(LIFETIME).minusSeconds(1)))
        val body = sequence(
            der(CONTEXT_0, integer(BigInteger.valueOf(2))), // version 3
            integer(serial),
            SIGNATURE_ALGORITHM,
            subject,
            validity,
            subject,
            publicKey,
            der(CONTEXT_3, extensions(name, addresses)),
        )
        return sequence(body, SIGNATURE_ALGORITHM, bits(sign(body)))
    }

    /** A private key as PKCS#8: [algorithm] says what kind the bare [key] is. */
    fun pkcs8(algorithm: ByteArray, key: ByteArray): ByteArray =
        sequence(integer(BigInteger.ZERO), algorithm, der(OCTET_STRING, key))

    private fun extensions(name: String, addresses: List<ByteArray>): ByteArray = sequence(
        // No authority: whoever trusts this certificate trusts this page and nothing else.
        extension(BASIC_CONSTRAINTS, critical = true, sequence()),
        extension(KEY_USAGE, critical = true, der(BIT_STRING, byteArrayOf(7, 0x80.toByte()))), // digitalSignature
        extension(EXTENDED_KEY_USAGE, critical = false, sequence(oid(SERVER_AUTH))),
        extension(
            SUBJECT_ALT_NAME,
            critical = false,
            sequence(der(DNS_NAME, name.toByteArray(Charsets.US_ASCII)), *addresses.map { der(IP_ADDRESS, it) }.toTypedArray()),
        ),
    )

    private fun extension(id: String, critical: Boolean, value: ByteArray): ByteArray =
        if (critical) sequence(oid(id), der(BOOLEAN, byteArrayOf(-1)), der(OCTET_STRING, value))
        else sequence(oid(id), der(OCTET_STRING, value))

    /** Two digits for the year up to 2049, four from then on, as RFC 5280 asks for. */
    private fun time(at: Instant): ByteArray {
        val utc = at.atOffset(ZoneOffset.UTC)
        val short = utc.year < 2050
        val text = DateTimeFormatter.ofPattern(if (short) "yyMMddHHmmss'Z'" else "yyyyMMddHHmmss'Z'", Locale.ROOT).format(utc)
        return der(if (short) UTC_TIME else GENERALIZED_TIME, text.toByteArray(Charsets.US_ASCII))
    }

    private fun integer(value: BigInteger) = der(INTEGER, value.toByteArray())

    private fun bits(value: ByteArray) = der(BIT_STRING, byteArrayOf(0) + value)

    private fun sequence(vararg parts: ByteArray) = der(SEQUENCE, joined(parts))

    private fun set(vararg parts: ByteArray) = der(SET, joined(parts))

    private fun joined(parts: Array<out ByteArray>) =
        ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()

    private fun oid(dotted: String): ByteArray {
        val numbers = dotted.split('.').map { it.toInt() }
        val out = ByteArrayOutputStream()
        for (number in listOf(numbers[0] * 40 + numbers[1]) + numbers.drop(2)) {
            val groups = generateSequence(number) { it ushr 7 }.takeWhile { it > 0 }.map { it and 0x7f }.toList().ifEmpty { listOf(0) }
            for (index in groups.indices.reversed()) out.write(if (index > 0) groups[index] or 0x80 else groups[index])
        }
        return der(OBJECT_ID, out.toByteArray())
    }

    /** One DER element. */
    private fun der(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        if (content.size < 0x80) {
            out.write(content.size)
        } else {
            val length = BigInteger.valueOf(content.size.toLong()).toByteArray().dropWhile { it.toInt() == 0 }.toByteArray()
            out.write(0x80 or length.size)
            out.write(length)
        }
        out.write(content)
        return out.toByteArray()
    }

    private const val BOOLEAN = 0x01
    private const val INTEGER = 0x02
    private const val BIT_STRING = 0x03
    private const val OCTET_STRING = 0x04
    private const val OBJECT_ID = 0x06
    private const val UTF8_STRING = 0x0c
    private const val UTC_TIME = 0x17
    private const val GENERALIZED_TIME = 0x18
    private const val SEQUENCE = 0x30
    private const val SET = 0x31
    private const val DNS_NAME = 0x82
    private const val IP_ADDRESS = 0x87
    private const val CONTEXT_0 = 0xa0
    private const val CONTEXT_3 = 0xa3

    private const val COMMON_NAME = "2.5.4.3"
    private const val KEY_USAGE = "2.5.29.15"
    private const val SUBJECT_ALT_NAME = "2.5.29.17"
    private const val BASIC_CONSTRAINTS = "2.5.29.19"
    private const val EXTENDED_KEY_USAGE = "2.5.29.37"
    private const val SERVER_AUTH = "1.3.6.1.5.5.7.3.1"
    private const val ECDSA_WITH_SHA256 = "1.2.840.10045.4.3.2"

    private val SIGNATURE_ALGORITHM = sequence(oid(ECDSA_WITH_SHA256))
}
