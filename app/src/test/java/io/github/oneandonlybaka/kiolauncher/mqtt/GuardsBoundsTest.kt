// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.setup.SelfSigned
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GuardsBoundsTest {
    /** A certificate nobody vouches for, as a broker at home has. */
    private fun homeMade(name: String): X509Certificate {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val encoded = SelfSigned.create(pair.public.encoded, name, emptyList(), Instant.now().minusSeconds(60), BigInteger.TEN) {
            java.security.Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(it); sign() }
        }
        return CertificateFactory.getInstance("X.509").generateCertificate(encoded.inputStream()) as X509Certificate
    }

    private val broker = homeMade("broker.example")
    private val other = homeMade("broker.example")

    private fun manager(pin: String, unknown: MutableList<String> = ArrayList()) =
        CertPin.trust(pin) { unknown += it }.trustManagers.single() as X509TrustManager

    private fun refused(manager: X509TrustManager, vararg chain: X509Certificate) {
        try {
            manager.checkServerTrusted(chain, "ECDHE_ECDSA")
            fail("trusted")
        } catch (expected: CertificateException) {
            // As it should be.
        }
    }

    @Test
    fun theAcceptedCertificateIsTrustedThoughNobodyVouchesForIt() {
        val unknown = ArrayList<String>()
        manager(CertPin.fingerprint(broker.encoded), unknown).checkServerTrusted(arrayOf(broker), "ECDHE_ECDSA")
        assertEquals(emptyList<String>(), unknown)
    }

    @Test
    fun withoutAnAcceptedOneAHomeMadeCertificateIsRefusedAndItsFingerprintHandedOut() {
        val unknown = ArrayList<String>()
        refused(manager("", unknown), broker)
        assertEquals(listOf(CertPin.fingerprint(broker.encoded)), unknown)
    }

    @Test
    fun onceOneIsAcceptedNoOtherWillDoWhereverItStandsInTheChain() {
        val unknown = ArrayList<String>()
        val pinned = manager(CertPin.fingerprint(broker.encoded), unknown)
        refused(pinned, other)
        // The accepted one is not the one the broker shows, only one it sends along.
        refused(pinned, other, broker)
        assertEquals(listOf(CertPin.fingerprint(other.encoded), CertPin.fingerprint(other.encoded)), unknown)
        pinned.checkServerTrusted(arrayOf(broker, other), "ECDHE_ECDSA")
    }

    @Test
    fun aBrokerThatShowsNothingAndAClientAreNeverTrusted() {
        for (pin in listOf("", CertPin.fingerprint(broker.encoded))) {
            val unknown = ArrayList<String>()
            refused(manager(pin, unknown))
            assertEquals(emptyList<String>(), unknown)
            try {
                manager(pin).checkClientTrusted(arrayOf(broker), "ECDHE_ECDSA")
                fail("trusted a client")
            } catch (expected: CertificateException) {
                // As it should be.
            }
        }
    }

    @Test
    fun aFingerprintMatchesOnlyAsItWasHandedOut() {
        val print = CertPin.fingerprint(broker.encoded)
        assertTrue(Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}").matches(print))
        assertNotEquals(print, CertPin.fingerprint(other.encoded))
        assertTrue(CertPin.matches(print, broker.encoded))
        for (pin in listOf("", " ", print.lowercase(), " $print", "$print ", print.replace(":", ""), print.dropLast(1), print + ":00", print.take(2), "*", print.replace(':', '-'))) {
            assertFalse(pin, CertPin.matches(pin, broker.encoded))
        }
        assertFalse(CertPin.matches(print, ByteArray(0)))
        assertFalse(CertPin.matches(CertPin.fingerprint(ByteArray(0)), broker.encoded))
    }

    @Test
    fun theShortFormShowsFourBytesOfEachEnd() {
        val print = CertPin.fingerprint(byteArrayOf(1, 2, 3))
        assertEquals("03:90:58:C6 … 01:1C:FB:81", CertPin.short(print))
        assertEquals("", CertPin.short(""))
        assertEquals("AB:CD", CertPin.short("AB:CD"))
        assertEquals("x".repeat(26), CertPin.short("x".repeat(26)))
    }

    @Test
    fun aLimitOfNoneLetsNothingThroughAndOneOfOneOnePerWindow() {
        val none = RateLimit(0, 1_000)
        assertFalse(none.allow(0) || none.allow(5_000))
        val one = RateLimit(1, 1_000)
        assertTrue(one.allow(100))
        assertFalse(one.allow(100) || one.allow(1_099))
        assertTrue(one.allow(1_100))
    }

    @Test
    fun whatWasRefusedDoesNotCountAgainstTheNextWindow() {
        val limit = RateLimit(2, 1_000)
        assertTrue(limit.allow(0) && limit.allow(1))
        for (time in 2L..999L) assertFalse(limit.allow(time))
        assertTrue(limit.allow(1_000))
        assertTrue(limit.allow(1_001))
        assertFalse(limit.allow(1_002))
    }

    @Test
    fun aClockThatGoesBackOrStartsBelowZeroGivesNoMoreRoom() {
        val limit = RateLimit(2, 1_000)
        assertTrue(limit.allow(-5_000) && limit.allow(-4_500))
        assertFalse(limit.allow(-4_400))
        assertFalse(limit.allow(-9_000))
        assertTrue(limit.allow(-3_999))
        val late = RateLimit(1, 1_000)
        assertTrue(late.allow(Long.MAX_VALUE - 10))
        assertFalse(late.allow(Long.MAX_VALUE))
    }

    @Test
    fun aFloodFromManyThreadsGetsThroughAsOftenAsFromOne() {
        val limit = RateLimit(100, 60_000)
        val passed = AtomicInteger()
        val start = CountDownLatch(1)
        val threads = (1..8).map {
            thread {
                start.await()
                repeat(5_000) { if (limit.allow(it.toLong() % 50)) passed.incrementAndGet() }
            }
        }
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(100, passed.get())
    }

    @Test
    fun thePauseBeforeTheNextTryNeverShrinksAndNeverRunsOver() {
        val pauses = (-3..80).map(MqttLink::reconnectDelayMs)
        assertEquals(pauses, pauses.sorted())
        assertTrue(pauses.all { it in 1_000L..30_000L })
        for (attempts in listOf(31, 32, 62, 63, 64, 65, Int.MAX_VALUE, Int.MIN_VALUE)) assertTrue(MqttLink.reconnectDelayMs(attempts) in 1_000L..30_000L)
    }

    @Test
    fun whatIsLeftOnABrokerNamesEveryTopicOnce() {
        val left = MqttLink.farewell("a/availability", listOf("a/state/x", "a/state/x", "homeassistant/sensor/a/x/config"))
        assertEquals(mapOf("a/availability" to "offline", "a/state/x" to "", "homeassistant/sensor/a/x/config" to ""), left)
        assertEquals("a/availability", left.keys.first())
    }

    @Test
    fun onlyTheTwoConnectedStatesCountAsConnected() {
        assertTrue(MqttStatus.Connected.connected && MqttStatus.ConnectedOld.connected)
        for (status in listOf(MqttStatus.Off, MqttStatus.Connecting, MqttStatus.Unprotected, MqttStatus.Failed("x"), MqttStatus.Failed("x", "AB:CD"))) assertFalse(status.toString(), status.connected)
    }
}
