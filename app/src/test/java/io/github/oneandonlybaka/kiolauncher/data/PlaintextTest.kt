// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaintextTest {
    private val plain = Config(mqttHost = "broker", mqttTls = false, haUrl = "http://ha.example:8123", restDashboardUrl = "HTTP://ha.example")
    private val safe = Config(mqttHost = "broker", haUrl = "https://ha.example", dashboardUrl = "HTTPS://ha.example/x")

    @Test
    fun namesWhatIsNotEncrypted() {
        assertEquals(Plaintext.entries.toSet(), Plaintext.wanted(plain))
        assertEquals(emptySet<Plaintext>(), Plaintext.wanted(safe))
        assertEquals(emptySet<Plaintext>(), Plaintext.wanted(Config()))
        assertEquals(emptySet<Plaintext>(), Plaintext.wanted(Config(mqttTls = false)))
        assertEquals(setOf(Plaintext.Dashboard), Plaintext.wanted(safe.copy(dashboardUrl = " http://ha.example")))
        assertFalse(Plaintext.isPlain(""))
        assertTrue(Plaintext.isPlain("httpsx://ha.example"))
    }

    @Test
    fun theTokenStaysAwayFromAnAddressThatIsNotAllowed() {
        val refused = HomeAccess.of(plain, "secret")
        assertTrue(refused.withheld)
        assertEquals("", refused.token)
        assertEquals("secret", HomeAccess.of(plain.copy(allowPlain = true), "secret").token)
        assertNotEquals(refused, HomeAccess.of(plain.copy(allowPlain = true), "secret"))
        val access = HomeAccess.of(safe.copy(haUrl = "https://ha.example/"), "secret")
        assertEquals("https://ha.example" to "secret", access.url to access.token)
        assertFalse(access.withheld)
        assertFalse("secret" in access.toString())
    }

    @Test
    fun anOlderInstallationKeepsWhatItUses() {
        assertEquals(plain.copy(allowPlain = true), Plaintext.fromBefore(plain))
        assertEquals(safe, Plaintext.fromBefore(safe))
        // Nothing was entered yet: it gets the defaults of today, and whatever comes later has to be allowed.
        assertEquals(Config(), Plaintext.fromBefore(Config(mqttPort = 1883, mqttTls = false)))
        assertFalse(Config().allowPlain)
        assertTrue(Config().mqttTls)
    }

    @Test
    fun cannotBeReadOrSetOverMqtt() {
        assertFalse(Json.parseToJsonElement(ConfigJson.encode(plain.copy(allowPlain = true))).jsonObject.keys.any { "plain" in it })
        val result = ConfigJson.apply(plain, """{"allow_plain": true, "allowPlain": true}""")
        assertFalse(result.config.allowPlain)
        assertEquals(2, result.errors.size)
    }
}
