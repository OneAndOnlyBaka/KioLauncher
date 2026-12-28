// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.backup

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
        val before = Config(mqttHost = "a", mqttPort = 1883, mqttTls = false, haUrl = "http://ha.example", sipServer = "pbx", sipTransport = "udp")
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
        val safe = before.copy(mqttTls = true, haUrl = "https://ha.example", sipTransport = "tls")
        assertEquals(Forgotten.entries.toSet(), lost(before, from = safe))
        assertEquals(emptySet<Forgotten>(), lost(Config(deviceName = "x"), from = Config()))
    }
}
