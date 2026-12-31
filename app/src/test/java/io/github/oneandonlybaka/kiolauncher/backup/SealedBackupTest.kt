// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

import io.github.oneandonlybaka.kiolauncher.sip.DoorStation
import io.github.oneandonlybaka.kiolauncher.data.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SealedBackupTest {
    private val password = "correct horse"
    private val text = Backup.encode(Config(mqttHost = "broker.example", sipDoorButtons = listOf("Door=#1")), emptyList())
    private val sealed = SealedBackup.seal(text, password)

    @Test
    fun comesBackWithThePasswordOnly() {
        assertTrue(SealedBackup.isSealed(sealed))
        assertEquals(text, SealedBackup.open(sealed, password))
        assertNull(SealedBackup.open(sealed, "correct horsf"))
        assertNull(SealedBackup.open(sealed, ""))
        // ü as one letter and as u with dots
        assertEquals(text, SealedBackup.open(SealedBackup.seal(text, "k\u00fcchent\u00fcr"), "ku\u0308chentu\u0308r"))
    }

    @Test
    fun nothingCanBeReadInIt() {
        assertFalse("broker.example" in sealed || "Door" in sealed)
        assertNotEquals(sealed, SealedBackup.seal(text, password))
    }

    @Test
    fun aChangedFileDoesNotOpen() {
        val data = sealed.substringAfter("\"data\":\"").substringBefore('"')
        val other = if (data[20] == 'A') 'B' else 'A'
        assertNull(SealedBackup.open(sealed.replace(data, data.replaceRange(20, 21, other.toString())), password))
        assertNull(SealedBackup.open(sealed.replace(data, data.take(40)), password))
        assertNull(SealedBackup.open(sealed.replace("600000", "1"), password))
        assertNull(SealedBackup.open(sealed.replace("600000", "2000000000"), password))
    }

    @Test
    fun otherFilesAreNotTakenForOne() {
        for (other in listOf("", "{}", "[]", "no", text, "[".repeat(100_000), sealed.replace(":2", ":3"))) {
            assertFalse(SealedBackup.isSealed(other))
            assertNull(SealedBackup.open(other, password))
        }
        // A version that knows no passwords says that the file is from a later one.
        assertNull(Backup.parse(sealed))
    }

    @Test
    fun shortPasswordsAreRefused() {
        assertFalse(SealedBackup.isPassword("1234567"))
        assertTrue(SealedBackup.isPassword("12345678"))
    }

    @Test
    fun aSecretGoesWithItsServer() {
        val before = Config(mqttHost = "a", mqttPort = 1883, mqttTls = false, haUrl = "http://ha.example", sipServer = "pbx", sipTransport = "udp", doorCamera = "http://cam.example/x")
        fun lost(after: Config, from: Config = before) = Forgotten.between(from, after)
        assertEquals(emptySet<Forgotten>(), lost(before.copy(deviceName = "x", mqttTls = true, sipTransport = "tls")))
        assertEquals(setOf(Forgotten.MqttPassword), lost(before.copy(mqttPort = 1884)))
        assertEquals(setOf(Forgotten.HaToken), lost(before.copy(haUrl = "http://ha.example:8123")))
        assertEquals(setOf(Forgotten.HaToken), lost(before.copy(haUrl = "")))
        val pinned = before.copy(mqttTls = true, mqttCertPin = "AA")
        assertEquals(setOf(Forgotten.MqttPassword), lost(pinned))
        assertEquals(setOf(Forgotten.MqttPassword), lost(pinned.copy(mqttCertPin = "BB"), from = pinned))
        assertEquals(emptySet<Forgotten>(), lost(pinned.copy(mqttCertPin = ""), from = pinned))
        assertEquals(setOf(Forgotten.SipPassword), lost(before.copy(sipServer = "other")))
        val trusting = before.copy(sipTransport = "tls", sipCert = "AAAA")
        assertEquals(setOf(Forgotten.SipPassword), lost(trusting))
        assertEquals(setOf(Forgotten.SipPassword), lost(trusting.copy(sipCert = "BBBB"), from = trusting))
        assertEquals(emptySet<Forgotten>(), lost(trusting.copy(sipCert = ""), from = trusting))
        val safe = before.copy(mqttTls = true, haUrl = "https://ha.example", sipTransport = "tls", doorCamera = "https://cam.example/x", moreDoors = (2..6).map { DoorStation(it, camera = "https://cam$it.example/x") })
        assertEquals(setOf(Forgotten.Door3CameraPassword), lost(safe.copy(moreDoors = safe.moreDoors.filter { it.slot != 3 }), from = safe))
        assertEquals(Forgotten.entries.toSet(), lost(before, from = safe))
        assertEquals(emptySet<Forgotten>(), lost(Config(deviceName = "x"), from = Config()))
    }

    @Test
    fun aFileSaysHowItIsLockedOnlyWithinLimits() {
        fun with(name: String, value: String) = sealed.replace(Regex("\"$name\":(\"[^\"]*\"|\\d+)"), "\"$name\":$value")
        assertEquals(text, SealedBackup.open(with("rounds", "600000"), password))
        // None of these gets as far as working on the password.
        for (rounds in listOf("99999", "1000001", "0", "-600000", "\"many\"", "null")) assertNull(rounds, SealedBackup.open(with("rounds", rounds), password))
        for (name in listOf("salt", "iv")) {
            assertNull(SealedBackup.open(with(name, "\"\""), password))
            assertNull(SealedBackup.open(with(name, "\"AAAA\""), password))
            assertNull(SealedBackup.open(with(name, "\"not base64 !\""), password))
            assertNull(SealedBackup.open(with(name, "7"), password))
            assertNull(SealedBackup.open(sealed.replace("\"$name\"", "\"x$name\""), password))
        }
        assertNull(SealedBackup.open(with("data", "\"\""), password))
        assertNull(SealedBackup.open(with("data", "\"not base64 !\""), password))
        assertNull(SealedBackup.open(sealed.replace("\"data\"", "\"xdata\""), password))
    }

    @Test
    fun anotherSaltOrStartDoesNotOpenIt() {
        for (name in listOf("salt", "iv")) {
            val value = sealed.substringAfter("\"$name\":\"").substringBefore('"')
            val other = (if (value[0] == 'A') "B" else "A") + value.drop(1)
            assertNull(name, SealedBackup.open(sealed.replace(value, other), password))
        }
    }

    @Test
    fun aSealedFileIsFlatAndHasAnEnd() {
        assertFalse(SealedBackup.isSealed(sealed.dropLast(1)))
        assertFalse(SealedBackup.isSealed(sealed.dropLast(1) + ",\"more\":{}}"))
        assertFalse(SealedBackup.isSealed(sealed.dropLast(1) + ",\"more\":[]}"))
        assertTrue(SealedBackup.isSealed(sealed.dropLast(1) + ",\"more\":1}"))
        val long = sealed.dropLast(1) + ",\"more\":\"" + "x".repeat(SealedBackup.MAX_FILE) + "\"}"
        assertFalse(SealedBackup.isSealed(long))
        assertNull(SealedBackup.open(long, password))
        for (length in sealed.indices step 11) assertNull("$length", SealedBackup.open(sealed.take(length), password))
    }

    @Test
    fun aPasswordHasALongestLengthToo() {
        assertTrue(SealedBackup.isPassword("p".repeat(256)))
        assertFalse(SealedBackup.isPassword("p".repeat(257)))
        assertFalse(SealedBackup.isPassword(""))
        for (bad in listOf("", "1234567", "p".repeat(257))) {
            assertTrue(runCatching { SealedBackup.seal(text, bad) }.isFailure)
        }
    }
}
