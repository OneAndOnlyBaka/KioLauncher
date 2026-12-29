// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import io.github.oneandonlybaka.kiolauncher.backup.Forgotten
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The server in an address: which names are taken, and that no way of writing one leads to another server. */
class DashboardUrlServerTest {
    private val server = "http://home_assistant:8123"
    private val stored = Config(dashboardUrl = "$server/lovelace/0", haUrl = server)

    @Test
    fun aNameWithAnUnderscoreIsAServer() {
        for (address in listOf(server, "$server/lovelace/0?kiosk#top", "https://home_assistant", "http://ha_1.my_net.example:8123/x", "http://_ha:8123", "http://ha_")) {
            assertEquals(address, DashboardUrl.normalize(address))
        }
        assertEquals("http://home_assistant:8123/x", DashboardUrl.normalize(" home_assistant:8123/x "))
        assertEquals(server, DashboardUrl.origin("$server/lovelace/0?x#y"))
        assertEquals(BackgroundSpec.Remote("$server/local/wall.jpg"), BackgroundSpec.parse("$server/local/wall.jpg"))
        assertNull(BackgroundSpec.parse("home_assistant:8123/local/wall.jpg"))
    }

    @Test
    fun aServerWithAnUnderscoreIsPinnedLikeAnyOther() {
        for (rest in listOf(false, true)) {
            for (same in listOf(server, "$server/", "$server/lovelace/door?kiosk", "HTTP://Home_Assistant:8123/x", "$server#@evil.example", "$server?@evil.example")) {
                assertTrue(same, DashboardUrl.remoteAllowed(same, stored, rest))
                assertTrue(same, DashboardUrl.sameServer(same, server))
            }
        }
        assertTrue(DashboardUrl.sameHost("https://HOME_ASSISTANT/x", server))
        assertTrue(DashboardUrl.isShowing("$server/lovelace", "$server/lovelace/0"))
        assertFalse(DashboardUrl.isShowing("$server/lovelace", "http://home_assistant_2:8123/lovelace/0"))
        assertEquals(server, DashboardUrl.homeAssistant("", "$server/lovelace/0", Config()))
        assertEquals("", DashboardUrl.homeAssistant("", "$server/lovelace/1", Config(dashboardUrl = "$server/lovelace/0")))
    }

    @Test
    fun theTokenGoesToAServerWithAnUnderscoreUnderTheSameRules() {
        assertEquals(setOf(Plaintext.HomeAssistant, Plaintext.Dashboard), Plaintext.wanted(stored))
        assertEquals("", HomeAccess.of(stored, "token.sentinel").token)
        val allowed = HomeAccess.of(stored.copy(allowPlain = true), "token.sentinel")
        assertEquals(server, allowed.url)
        assertEquals("token.sentinel", allowed.token)
        assertEquals("token.sentinel", HomeAccess.of(Config(haUrl = "https://home_assistant"), "token.sentinel").token)
    }

    /** Written so that a reader of addresses could find `evil.example` or another port in it, or nothing at all. */
    private val elsewhere = listOf(
        // A name and a password before the server.
        "http://home_assistant:8123@evil.example/", "http://home_assistant@evil.example:8123/", "http://home_assistant:8123:x@evil.example:8123/",
        "http://home_assistant:8123%40evil.example/", "http://home_assistant%40evil.example:8123/", "http://evil.example\\@home_assistant:8123/",
        "http://home_assistant:8123\\@evil.example/", "http://home_assistant:8123 @evil.example/", "http://home_assistant:8123;@evil.example:8123/",
        // Another name that begins or ends the same.
        "http://evil.example:8123/", "http://home_assistant_evil.example:8123/", "http://home_assistant.evil.example:8123/", "http://home_assistant-evil:8123/",
        "http://home_assistan:8123/", "http://xhome_assistant:8123/", "http://home-assistant:8123/", "http://homeassistant:8123/", "http://home_assistant.:8123/",
        "http://home_assistant_:8123/", "http://_home_assistant:8123/", "http://HOME_ASSISTANT.EVIL.EXAMPLE:8123/", "http://home_assistant:8123.evil.example/",
        "http://home_assistant,evil.example:8123/", "http://home_assistant&evil.example:8123/", "http://home_assistant..evil.example:8123/",
        // The server only after the stroke, the question mark or the hash.
        "http://evil.example#@home_assistant:8123/", "http://evil.example?@home_assistant:8123/", "http://evil.example/@home_assistant:8123/",
        "http://evil.example:8123/home_assistant:8123/", "http://evil.example:8123/?http://home_assistant:8123/", "http://evil.example:8123#http://home_assistant:8123/",
        // Encoded, and characters that some readers drop or turn into others.
        "http://home_assistant%2eevil.example:8123/", "http://home_assistant%00.evil.example:8123/", "http://home_assistant%2fevil.example:8123/",
        "http://%68ome_assistant.evil.example:8123/", "http://home_assistant\t.evil.example:8123/", "http://home_assistant\n.evil.example:8123/",
        "http://home_assistant .evil.example:8123/", "http://home_assistant\u0000.evil.example:8123/", "http://home_assistant\u3002evil.example:8123/",
        "http://home_assistant\u200b.evil.example:8123/", "http://home_assistаnt:8123/", "http://home_assistant\u00ad.evil.example:8123/",
        // Another port, or none that is a number.
        "http://home_assistant:8124/", "http://home_assistant:812/", "http://home_assistant:81230/", "http://home_assistant/", "http://home_assistant:/",
        "http://home_assistant:0/", "http://home_assistant:65536/", "http://home_assistant:4294975419/", "http://home_assistant:8123x/", "http://home_assistant:0x1fbb/",
        "http://home_assistant:-8123/", "http://home_assistant:+8123/", "http://home_assistant:８１２３/", "http://home_assistant:8123:8123/", "http://home_assistant:8123.0/",
        // IPv6, whole and broken.
        "http://[::1]:8123/", "http://[2001:db8::1]:8123/", "http://[::ffff:192.0.2.1]:8123/", "http://[home_assistant]:8123/", "http://[::1]home_assistant:8123/",
        "http://[::1", "http://[::1]:8123@home_assistant:8123/", "http://[fe80::1%25home_assistant]:8123/", "http://home_assistant:8123[::1]/",
        // Strokes that are missing, too many or the wrong way round.
        "http:/\\evil.example:8123/", "http:\\\\evil.example\\@home_assistant:8123/", "//evil.example:8123/", "http:///evil.example:8123/", "http:evil.example:8123",
    )

    @Test
    fun noWayOfWritingAnAddressLeadsFromOutsideToAnotherServer() {
        assertTrue(elsewhere.size >= 30)
        for (address in elsewhere) {
            for (rest in listOf(false, true)) assertFalse(address, DashboardUrl.remoteAllowed(address, stored, rest))
            assertFalse(address, DashboardUrl.sameServer(address, server))
            assertFalse(address, DashboardUrl.sameServer(server, address))
            assertFalse(address, DashboardUrl.isShowing("$server/", address))
            // What the launcher would take as it is: then through both doors, as a message would bring it.
            val taken = DashboardUrl.normalize(address) ?: continue
            for (key in listOf("dashboard_url", "rest_dashboard_url")) {
                val result = ConfigJson.apply(stored, """{"$key":${kotlinx.serialization.json.JsonPrimitive(taken)}}""")
                assertEquals(address, stored, result.config)
                assertEquals(address, 1, result.errors.size)
            }
        }
    }

    /** The scheme only: one host and port, so the same server to look at, but nothing a message may move a dashboard to. */
    @Test
    fun theOtherSchemeIsNoKnownServer() {
        for (address in listOf("https://home_assistant:8123/", "ws://home_assistant:8123/", "ftp://home_assistant:8123/", "file://home_assistant:8123/x")) {
            for (rest in listOf(false, true)) assertFalse(address, DashboardUrl.remoteAllowed(address, stored, rest))
        }
    }

    @Test
    fun theTokenStaysWhereItIsWhateverArrives() {
        val allowed = stored.copy(allowPlain = true)
        for (address in elsewhere) {
            var config = allowed
            for (key in listOf("dashboard_url", "rest_dashboard_url", "ha_url", "background")) {
                config = ConfigJson.apply(config, """{"$key":${kotlinx.serialization.json.JsonPrimitive(address)}}""").config
            }
            val home = HomeAccess.of(config, "token.sentinel")
            assertEquals(address, server, home.url)
            assertEquals(address, server, config.haUrl)
            // Brought by a backup, which may change the address, the token is dropped.
            assertTrue(address, Forgotten.HaToken in Forgotten.between(allowed, allowed.copy(haUrl = address)))
            assertTrue(address, Forgotten.HaToken in Forgotten.between(allowed.copy(haUrl = address), allowed))
        }
    }

    /** What is compared here is what the client for Home Assistant connects to. */
    @Test
    fun theClientFindsTheSameServerInEveryAddressThatIsTaken() {
        val taken = elsewhere.mapNotNull(DashboardUrl::normalize) + listOf(
            server, "$server/x?y#z", "HTTPS://Home_Assistant/x", "http://ha.example", "https://ha.example:443/", "http://ha.example:08123/x", "http://192.0.2.7:8123",
            "http://ha.example.:8123/", "http://ha.example#@evil.example", "http://ha.example?@evil.example", "http://ha.example/@evil.example", "http://ha.example:65535",
        )
        assertTrue(taken.size > 20)
        for (address in taken) {
            val client = address.toHttpUrlOrNull()
            assertNotNull(address, client)
            val origin = DashboardUrl.origin(address)
            val named = origin.substringAfter("://").substringAfterLast(':', "").toIntOrNull()
            assertEquals(address, client!!.scheme, origin.substringBefore("://").lowercase())
            assertEquals(address, client.port, named ?: if (client.isHttps) 443 else 80)
            // An IPv6 address is written by the client in its shortest form; the launcher compares it as it was written, and so finds fewer the same, never more.
            if ("://[" !in origin) assertEquals(address, client.host, origin.substringAfter("://").substringBefore(':').lowercase())
        }
    }

    @Test
    fun anAddressIsRefusedRatherThanReadInAWayOfItsOwn() {
        for (address in listOf(
            "http://a@b@home_assistant:8123/", "http://us er@home_assistant/", "http://us\\er@home_assistant/", "http://üser@home_assistant/", "http://us[er@home_assistant/", "http://user@",
            "http://home_assistant:/", "http://home_assistant:0", "http://home_assistant:65536", "http://home_assistant:000008123", "http://ｈome_assistant:8123/",
            "http://höme_assistant", "http://home%5fassistant", "http://home_assistant%", "http://.home_assistant", "http://home..assistant", "http://.",
            "http://[::1]x", "http://[::1]:x", "http://[]", "http://[zz::1]", "http://[fe80::1%25eth0]",
        )) {
            assertNull(address, DashboardUrl.normalize(address))
            assertEquals(address, "", DashboardUrl.origin(address))
            assertFalse(address, DashboardUrl.sameHost(address, address))
        }
    }

    /** As stored by an older version: such an address is not "no address", or the first one from outside would be taken. */
    @Test
    fun aStoredAddressThatNamesNoServerOpensNothingFromOutside() {
        val unread = "http://ha.example:0/x"
        for (config in listOf(Config(dashboardUrl = unread), Config(restDashboardUrl = unread), Config(haUrl = unread), Config(dashboardUrl = unread, restDashboardUrl = unread))) {
            for (rest in listOf(false, true)) {
                for (wanted in listOf("http://evil.example/", "http://ha.example:8123/x", unread)) assertFalse(wanted, DashboardUrl.remoteAllowed(wanted, config, rest))
            }
        }
        // Nor by emptying it first.
        assertFalse(DashboardUrl.remoteAllowed("", Config(dashboardUrl = unread), rest = false))
        assertFalse(DashboardUrl.remoteAllowed("", Config(restDashboardUrl = unread), rest = true))
        // A server that is named by another address still holds.
        val half = Config(dashboardUrl = unread, haUrl = "http://ha.example:8123")
        assertTrue(DashboardUrl.remoteAllowed("http://ha.example:8123/y", half, rest = false))
        assertFalse(DashboardUrl.remoteAllowed("http://evil.example/", half, rest = false))
    }

    @Test
    fun twoAddressesThatNameNoServerAreTheSameOnlyAsTheSameText() {
        assertTrue(DashboardUrl.sameOrigin("", ""))
        assertTrue(DashboardUrl.sameOrigin("http://HA.example:8123/x", "http://ha.example:8123/y"))
        assertTrue(DashboardUrl.sameOrigin("http://ha.example:0", " http://ha.example:0 "))
        assertFalse(DashboardUrl.sameOrigin("http://ha.example:0", "http://evil.example:0"))
        assertFalse(DashboardUrl.sameOrigin("http://ha.example:0", ""))
        assertFalse(DashboardUrl.sameOrigin("http://ha.example", "https://ha.example"))
        assertFalse(DashboardUrl.sameOrigin("http://ha.example", "http://ha.example:8123"))
    }

    /** For a proxy that asks for a name and password. Installations have such addresses stored, and their dashboard is to stay. */
    @Test
    fun aNameAndPasswordBeforeTheServerDoNotChangeWhichServerItIs() {
        val server = "http://ha.example:8123"
        for (before in listOf("user", "user:word", "user:", "", ":", "user:w%40rd%2F", "ha.example:8123", "evil.example", "a!$&'()*+,;=~._-")) {
            val address = "http://$before@ha.example:8123/lovelace/0"
            assertEquals(address, DashboardUrl.normalize(address))
            assertEquals(address, server, DashboardUrl.origin(address))
            assertTrue(address, DashboardUrl.sameServer(address, "$server/x"))
            assertEquals(address, "ha.example", address.toHttpUrlOrNull()!!.host)
            // Stored like this, the page may change, and still not the server.
            val config = Config(dashboardUrl = address)
            assertTrue(DashboardUrl.remoteAllowed("$server/y", config, rest = false))
            for (other in listOf("http://evil.example:8123/", "http://$before@evil.example:8123/", "http://ha.example:8123@evil.example:8123/", "http://ha.example:8124/")) {
                assertFalse(other, DashboardUrl.remoteAllowed(other, config, rest = false))
                assertFalse(other, DashboardUrl.sameHost(address, "http://$before@evil.example/"))
            }
            // The name and password that are there may come back, others may not be put in their place.
            assertTrue(DashboardUrl.remoteAllowed(address, config, rest = false))
            assertTrue(DashboardUrl.remoteAllowed(address, config, rest = true))
            assertFalse(DashboardUrl.remoteAllowed("http://mallory:x@ha.example:8123/", config, rest = false))
            assertEquals(before.isEmpty(), DashboardUrl.remoteAllowed(address, Config(dashboardUrl = "$server/x"), rest = false))
            assertEquals(before.isEmpty(), DashboardUrl.sameLogin(address, server))
            // Not even as the first address of all.
            assertEquals(before.isEmpty(), DashboardUrl.remoteAllowed(address, Config(), rest = false))
            assertEquals(if (before.isEmpty()) "$server/y" else "http://$before@ha.example:8123/y", DashboardUrl.withLoginOf(address, "$server/y"))
            assertEquals("http://evil.example/", DashboardUrl.withLoginOf(address, "http://evil.example/"))
            // The token's address is stored without them.
            assertEquals(server, DashboardUrl.homeAssistant("", address, Config()))
        }
    }

    @Test
    fun anAddressHasALimit() {
        assertEquals(2_000, DashboardUrl.normalize("http://ha.example/".padEnd(2_000, 'x'))!!.length)
        assertNull(DashboardUrl.normalize("http://ha.example/".padEnd(2_001, 'x')))
        assertNull(DashboardUrl.normalize("http://" + "a.".repeat(30_000) + "b"))
        // Only what is entered: a page may well go on to a longer one on its server.
        assertTrue(DashboardUrl.sameHost("http://ha.example", "http://ha.example/".padEnd(9_000, 'x')))
        assertEquals("", DashboardUrl.origin("http://" + "a.".repeat(30_000) + "b"))
    }

    /** Not guessed at: with `http://` put before it, `https:/ha.example` would be a server called `https`. */
    @Test
    fun aSchemeWithBrokenStrokesIsNoAddress() {
        for (address in listOf(
            "https:/ha.example", "http:/ha.example", "https:ha.example", "http:ha.example:8123", "https:///ha.example", "http:///ha.example/x", "https:////ha.example",
            "HTTPS:/ha.example", "Http:ha.example", "https:\\\\ha.example", "https:/\\ha.example", "http:8123", "https:8123/x", "https:", "http:", "https:/", "https://",
            "ftp:/ha.example", "ha.example:/x", "ws:ha.example",
        )) {
            assertNull(address, DashboardUrl.normalize(address))
            assertNull(address, BackgroundSpec.parse(address))
        }
        // A name that only begins like a scheme is a name.
        for (name in listOf("http.example:8123", "https.example/x", "httpd:8123", "http-server:8123/x", "https")) assertEquals("http://$name", DashboardUrl.normalize(name))
    }

    @Test
    fun theUsualPortOfTheSchemeIsTheSameAsNone() {
        val pairs = listOf(
            "http://ha.example/" to "http://ha.example:80/x", "https://ha.example/" to "https://ha.example:443/x", "http://home_assistant" to "HTTP://Home_Assistant:080/x",
            "http://[2001:db8::1]/" to "http://[2001:db8::1]:80/x",
        )
        for ((without, with) in pairs) {
            for ((known, wanted) in listOf(without to with, with to without)) {
                for (rest in listOf(false, true)) {
                    assertTrue(wanted, DashboardUrl.remoteAllowed(wanted, Config(dashboardUrl = known), rest))
                    assertTrue(wanted, DashboardUrl.remoteAllowed(wanted, Config(haUrl = known), rest))
                }
                assertTrue(wanted, DashboardUrl.sameServer(known, wanted))
                assertTrue(wanted, DashboardUrl.sameOrigin(known, wanted))
                assertFalse(wanted, Forgotten.HaToken in Forgotten.between(Config(haUrl = known), Config(haUrl = wanted)))
            }
        }
        assertEquals("http://ha.example", DashboardUrl.origin("http://ha.example:80/x"))
        assertEquals("https://ha.example", DashboardUrl.origin("https://ha.example:443"))
        assertEquals("HTTPS://ha.example", DashboardUrl.origin("HTTPS://ha.example:0443/"))
        assertEquals("https://own.example", DashboardUrl.homeAssistant("", "https://own.example:443/y", Config(dashboardUrl = "https://own.example/x", haUrl = "https://own.example")))
    }

    @Test
    fun noOtherPortBecomesTheSameAsNone() {
        val pairs = listOf(
            "http://ha.example" to "http://ha.example:443", "https://ha.example" to "https://ha.example:80", "http://ha.example" to "https://ha.example:80",
            "https://ha.example" to "http://ha.example:443", "http://ha.example" to "https://ha.example", "http://ha.example:80" to "https://ha.example:443",
            "http://ha.example" to "http://ha.example:8080", "http://ha.example" to "http://ha.example:8", "http://ha.example" to "http://ha.example:800",
            "https://ha.example" to "https://ha.example:4430", "https://ha.example" to "https://ha.example:8443", "http://ha.example:8123" to "http://ha.example:80",
            "http://ha.example:8123" to "http://ha.example", "http://ha.example" to "http://ha.example:65616", "http://ha.example" to "http://ha.example:",
            "http://ha.example" to "http://ha.example:80@evil.example", "http://ha.example" to "http://evil.example:80",
        )
        for ((known, wanted) in pairs) {
            for ((a, b) in listOf(known to wanted, wanted to known)) {
                for (rest in listOf(false, true)) {
                    assertFalse("$a $b", DashboardUrl.remoteAllowed(b, Config(dashboardUrl = a), rest))
                    assertFalse("$a $b", DashboardUrl.remoteAllowed(b, Config(haUrl = a), rest))
                }
                assertFalse("$a $b", DashboardUrl.sameOrigin(a, b))
                assertTrue("$a $b", Forgotten.HaToken in Forgotten.between(Config(haUrl = a), Config(haUrl = b)))
            }
        }
        // Only the two schemes have a usual port here.
        assertEquals("ws://ha.example:80", DashboardUrl.origin("ws://ha.example:80/x"))
        assertEquals("http://ha.example:443", DashboardUrl.origin("http://ha.example:443/x"))
        assertEquals("https://ha.example:80", DashboardUrl.origin("https://ha.example:80/x"))
    }

    /** A page view reads `0x7f.1` and `192.0.2` as addresses made of numbers, a resolver may read them as names: neither is asked. */
    @Test
    fun aNameThatEndsInANumberIsAnAddressOfFourPartsOrNothing() {
        for (address in listOf(
            "http://0x7f.1", "http://1.2.3", "http://192.0.2:8123", "http://010.0.0.1", "http://2130706433", "http://192.0.2.256", "http://192.0.2.7.", "http://192.0.2.7.8",
            "http://ha.example.0x1", "http://ha.example.7", "http://ha.example.7.", "http://0X7F.0.0.1", "http://192.0.2.07", "http://7",
        )) {
            assertNull(address, DashboardUrl.normalize(address))
            assertEquals(address, "", DashboardUrl.origin(address))
        }
        for (address in listOf("http://192.0.2.7", "http://192.0.2.7:8123/x", "http://0.0.0.0", "http://255.255.255.255", "http://7.example", "http://ha.example.x7", "http://1.2.3.4a")) {
            assertEquals(address, DashboardUrl.normalize(address))
        }
    }

    /** Corrected at the tablet, the server of an address that came from outside and names none in the strict form does not get the token by itself. */
    @Test
    fun aStoredAddressThatNamesNoServerCountsAsFromOutside() {
        for (unread in listOf("http://foreign.example:/a", "http://foreign.example:0/a")) {
            assertEquals(unread, "", DashboardUrl.homeAssistant("", "http://foreign.example/a", Config(dashboardUrl = unread)))
            assertEquals(unread, "", DashboardUrl.homeAssistant("", "http://foreign.example/a", Config(restDashboardUrl = unread)))
            assertEquals(unread, "", DashboardUrl.homeAssistant("", "http://other.example/a", Config(dashboardUrl = unread)))
            // What was Home Assistant already stays it, and what is entered is taken.
            assertEquals("http://own.example", DashboardUrl.homeAssistant("", "http://own.example/a", Config(dashboardUrl = unread, haUrl = "http://own.example")))
            assertEquals("http://own.example", DashboardUrl.homeAssistant("http://own.example", "http://foreign.example/a", Config(dashboardUrl = unread)))
        }
    }
}
