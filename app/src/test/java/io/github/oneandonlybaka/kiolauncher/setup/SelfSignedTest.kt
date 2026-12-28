// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfSignedTest {
    private val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    private fun certificate(from: Instant, addresses: List<ByteArray> = emptyList()): X509Certificate {
        val encoded = SelfSigned.create(pair.public.encoded, "kiolauncher-1", addresses, from, BigInteger("123456789012345678901234567890")) {
            Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(it); sign() }
        }
        return CertificateFactory.getInstance("X.509").generateCertificate(encoded.inputStream()) as X509Certificate
    }

    @Test
    fun isACertificateBrowsersCanUse() {
        val from = Instant.parse("2026-12-28T10:00:00Z")
        val got = certificate(from, listOf(byteArrayOf(192.toByte(), 0, 2, 7), byteArrayOf(10, 0, 0, 1)))
        got.verify(pair.public)
        assertEquals(3, got.version)
        assertEquals("CN=kiolauncher-1", got.subjectX500Principal.name)
        assertEquals(got.subjectX500Principal, got.issuerX500Principal)
        assertEquals(listOf("1.3.6.1.5.5.7.3.1"), got.extendedKeyUsage)
        assertEquals(-1, got.basicConstraints)
        assertTrue(got.keyUsage[0])
        assertEquals("SHA256withECDSA", got.sigAlgName)
        // 2 is a name, 7 an address.
        assertEquals(
            listOf(2 to "kiolauncher-1", 7 to "192.0.2.7", 7 to "10.0.0.1"),
            got.subjectAlternativeNames.map { it[0] to it[1] }.sortedBy { listOf("kiolauncher-1", "192.0.2.7", "10.0.0.1").indexOf(it.second) },
        )
    }

    @Test
    fun livesAsLongAsApplesSystemsAccept() {
        // The second one passes 2050, where the way of writing a date changes.
        for (from in listOf("2026-12-28T10:00:00Z", "2049-06-01T00:00:00Z", "2051-01-01T00:00:00Z").map(Instant::parse)) {
            val got = certificate(from)
            assertEquals(from, got.notBefore.toInstant())
            assertEquals(Duration.ofDays(825), Duration.between(from, got.notAfter.toInstant()).plusSeconds(1))
        }
    }

    @Test
    fun isReplacedOnlyOnceItHasExpired() {
        val from = Instant.parse("2026-12-28T10:00:00Z")
        val got = certificate(from)
        fun worthless(after: Duration) = SetupCertificate.worthless(got, from.plus(after))
        assertFalse(worthless(Duration.ZERO))
        assertFalse(worthless(Duration.ofDays(825).minusSeconds(1)))
        assertTrue(worthless(Duration.ofDays(825)))
        // Made while the clock was ahead.
        assertTrue(worthless(Duration.ofSeconds(-1)))
    }
}
