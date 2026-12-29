// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.setup

import kotlin.concurrent.thread
import javax.net.ssl.X509TrustManager
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLContext
import java.net.InetAddress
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

    @Test
    fun namesManyAddressesOfBothKinds() {
        val six = ByteArray(16).also { it[0] = 0xfd.toByte(); it[15] = 1 }
        val addresses = (1..40).map { byteArrayOf(192.toByte(), 0, 2, it.toByte()) } + six
        val got = certificate(Instant.parse("2026-12-28T10:00:00Z"), addresses)
        got.verify(pair.public)
        val named = got.subjectAlternativeNames.filter { it[0] == 7 }.map { it[1] as String }
        assertEquals(41, named.size)
        assertTrue("192.0.2.40" in named && named.any { ':' in it })
    }

    @Test
    fun answersAnEncryptedConnectionWithItsCertificateAndComesBackFromStorage() {
        val from = Instant.now().minusSeconds(60)
        val made = Identity(pair.private, listOf(certificate(from)))
        val stored = Identity.decode(made.encode())!!
        assertEquals(made.fingerprint, stored.fingerprint)
        assertTrue(Regex("[0-9A-F]{2}(:[0-9A-F]{2}){31}").matches(stored.fingerprint))
        assertEquals(1, stored.length)

        val seen = ArrayList<X509Certificate>()
        val anyone = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, type: String) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>, type: String) { seen += chain }
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        val client = SSLContext.getInstance("TLS").apply { init(null, arrayOf(anyone), null) }.socketFactory
        (stored.sslContext().serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket).use { server ->
            val answering = thread {
                repeat(2) { server.accept().use { it.getOutputStream().apply { write("ok".toByteArray()); flush() } } }
            }
            for (version in listOf("TLSv1.2", "TLSv1.3")) {
                (client.createSocket(InetAddress.getLoopbackAddress(), server.localPort) as SSLSocket).use { socket ->
                    socket.enabledProtocols = arrayOf(version)
                    socket.soTimeout = 10_000
                    assertEquals(version, "ok", String(socket.getInputStream().readBytes()))
                    assertEquals(version, socket.session.protocol)
                }
            }
            answering.join(10_000)
        }
        assertEquals(listOf(made.certificate, made.certificate), seen)
    }
}
