// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaintextBoundsTest {
    private val readable = listOf(
        "http://ha.example", "HTTP://ha.example", "ha.example", "ha.example:8123", "https:/ha.example", "https:ha.example", "https//ha.example", "httpss://ha.example",
        "xhttps://ha.example", "http://https://ha.example", "ws://ha.example", "//ha.example", "https ://ha.example", "h\u0074tps:\\\\ha.example", "ｈttps://ha.example",
    )

    @Test
    fun onlyAnAddressThatBeginsWithHttpsIsEncrypted() {
        for (address in readable) assertTrue(address, Plaintext.isPlain(address))
        for (address in listOf("https://ha.example", "HTTPS://HA.EXAMPLE:8123/x", "hTtPs://ha.example", " https://ha.example ", "\thttps://ha.example\n")) assertFalse(address, Plaintext.isPlain(address))
        for (none in listOf("", " ", "\n\t")) assertFalse(Plaintext.isPlain(none))
    }

    @Test
    fun theTokenGoesToNoAddressThatIsReadableUnlessThatWasAllowed() {
        for (address in readable) {
            val closed = HomeAccess.of(Config(haUrl = address), "token.sentinel")
            assertEquals(address, "", closed.token)
            assertTrue(address, closed.withheld)
            assertFalse(address, closed.toString().contains("sentinel"))
            val open = HomeAccess.of(Config(haUrl = address, allowPlain = true), "token.sentinel")
            assertEquals(address, "token.sentinel", open.token)
            assertFalse(address, open.withheld)
        }
    }

    @Test
    fun theWayInIsTheAddressWithoutSpaceAndLastStroke() {
        assertEquals("https://ha.example:8123", HomeAccess.of(Config(haUrl = " https://ha.example:8123// "), "t").url)
        assertEquals("", HomeAccess.of(Config(), "t").url)
        // Without an address nothing is withheld, and nothing is sent either: there is nowhere to send it.
        assertFalse(HomeAccess.of(Config(), "t").withheld)
        val one = HomeAccess.of(Config(haUrl = "https://ha.example"), "t")
        assertEquals(one, HomeAccess.of(Config(haUrl = "https://ha.example/"), "t"))
        assertEquals(one.hashCode(), HomeAccess.of(Config(haUrl = "https://ha.example/"), "t").hashCode())
        assertFalse(one == HomeAccess.of(Config(haUrl = "https://ha.example"), "u"))
        assertFalse(one == HomeAccess.of(Config(haUrl = "https://other.example"), "t"))
    }

    @Test
    fun eachServerIsNamedByItself() {
        assertEquals(setOf(Plaintext.Broker), Plaintext.wanted(Config(mqttHost = "broker.example", mqttTls = false)))
        assertEquals(emptySet<Plaintext>(), Plaintext.wanted(Config(mqttHost = " ", mqttTls = false)))
        assertEquals(setOf(Plaintext.HomeAssistant), Plaintext.wanted(Config(haUrl = "http://ha.example")))
        assertEquals(setOf(Plaintext.Dashboard), Plaintext.wanted(Config(dashboardUrl = "https://ha.example", restDashboardUrl = "http://ha.example")))
        assertEquals(setOf(Plaintext.Dashboard), Plaintext.wanted(Config(dashboardUrl = "http://ha.example", haUrl = "https://ha.example")))
        // The switch itself says nothing about what is wanted.
        assertEquals(Plaintext.wanted(Config(haUrl = "http://ha.example")), Plaintext.wanted(Config(haUrl = "http://ha.example", allowPlain = true)))
    }

    @Test
    fun anOlderInstallationIsAllowedExactlyWhatItUses() {
        for (config in listOf(
            Config(mqttHost = "broker.example", mqttTls = false, mqttPort = 1883), Config(haUrl = "http://ha.example"), Config(dashboardUrl = "http://ha.example"),
            Config(restDashboardUrl = "http://ha.example"),
        )) {
            assertEquals(config.copy(allowPlain = true), Plaintext.fromBefore(config))
        }
        for (config in listOf(Config(mqttHost = "broker.example", mqttPort = 1883), Config(haUrl = "https://ha.example", dashboardUrl = "https://ha.example/x"), Config(mqttPort = 1884))) {
            assertFalse(Plaintext.fromBefore(config).allowPlain)
        }
        // A port and a switch without a broker were never entered by anybody.
        assertEquals(Config(haUrl = "https://ha.example"), Plaintext.fromBefore(Config(haUrl = "https://ha.example", mqttPort = 1883, mqttTls = false)))
        assertEquals(1883, Plaintext.fromBefore(Config(mqttHost = "broker.example", mqttPort = 1883)).mqttPort)
        // What was allowed before is not taken back by reading it again.
        assertTrue(Plaintext.fromBefore(Plaintext.fromBefore(Config(haUrl = "http://ha.example"))).allowPlain)
    }

    @Test
    fun aBackgroundIsOneOfFourKinds() {
        assertEquals(BackgroundSpec.Default, BackgroundSpec.parse(""))
        assertEquals(BackgroundSpec.Default, BackgroundSpec.parse("\n \t"))
        assertEquals(BackgroundSpec.Local, BackgroundSpec.parse(" local "))
        assertEquals(BackgroundSpec.Solid(0), BackgroundSpec.parse("#000000"))
        assertEquals(BackgroundSpec.Solid(0xFFFFFF), BackgroundSpec.parse("#FFFFFF"))
        assertEquals(BackgroundSpec.Solid(0xABCDEF), BackgroundSpec.parse(" #aBcDeF "))
        assertEquals(BackgroundSpec.Remote("HTTP://example.org/a.jpg?x=1#y"), BackgroundSpec.parse("HTTP://example.org/a.jpg?x=1#y"))
        for (none in listOf(
            "#", "#fff", "#ffff", "#fffff", "#fffffff", "#ffffff00", "#gggggg", "# ffffff", "#ff ff ff", "＃ffffff", "ffffff", "0xffffff", "Local", "LOCAL", "local.jpg",
            "example.org/a.jpg", "example.org/a.jpg?from=http://example.org", "file:///sdcard/a.jpg", "content://media/external/images/1", "data://image/png;base64,AAAA",
            "http://", "http://exa mple.org/a.jpg", "ftp://example.org/a.jpg", "javascript://example.org/%0Aalert(1)", "://", "x://",
        )) {
            assertNull(none, BackgroundSpec.parse(none))
        }
    }
}
