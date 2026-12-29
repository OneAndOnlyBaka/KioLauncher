// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardUrlBoundsTest {
    private val server = "http://ha.example:8123"
    private val stored = Config(dashboardUrl = "$server/lovelace/0", haUrl = server)

    @Test
    fun anAddressIsTakenAsItWasEnteredOnceItHasASchemeAndAHost() {
        for (address in listOf(
            "http://ha.example", "https://ha.example/", "HTTP://HA.example:8123/x", "https://192.0.2.7:8123/lovelace/0?kiosk#top",
            "http://[2001:db8::1]:8123/x", "http://ha_example", "http://ha.example/a%20b", "http://localhost", "https://ha.example:443",
        )) {
            assertEquals(address, DashboardUrl.normalize("  $address\n"))
        }
        assertEquals("http://ha.example:8123/x", DashboardUrl.normalize("ha.example:8123/x"))
        assertEquals("http://192.0.2.7", DashboardUrl.normalize("192.0.2.7"))
        assertEquals("http://localhost:8123", DashboardUrl.normalize("localhost:8123"))
    }

    /** An address without a scheme stays one when a later part of it names another address. */
    @Test
    fun anAddressInsideAnAddressIsNotItsScheme() {
        assertEquals("http://ha.example:8123/redirect?to=http://ha.example/x", DashboardUrl.normalize("ha.example:8123/redirect?to=http://ha.example/x"))
        assertEquals("http://ha.example/x#a://b", DashboardUrl.normalize("ha.example/x#a://b"))
        assertEquals("https://ha.example/redirect?to=http://ha.example/x", DashboardUrl.normalize("https://ha.example/redirect?to=http://ha.example/x"))
    }

    @Test
    fun whatIsNoPageOnAServerIsNoAddress() {
        for (address in listOf(
            "file:///sdcard/x.html", "file://ha.example/x", "content://media/1", "intent://ha.example#Intent;scheme=http;end", "javascript:alert(1)",
            "javascript://ha.example/%0aalert(1)", "data:text/html,x", "data://text/html,x", "about:blank", "ftp://ha.example", "ws://ha.example", "chrome://settings",
            "http://", "http:///x", "https://:8123", "://ha.example", "//ha.example/x", "http:ha.example",
            "ha.example/a b", "ha exa mple", "http://ha.example\\@evil.example", "http://ha.example/\\x", "http://ha.exa\tmple", "http://ha.example\n.evil.example",
            "http://ha.example:port", "http://ha.example:8123:80", "http://ha.example:-1", "http://user:word@ha.example/x", "http://hа.example", "http://a@b@c", "http://[::1", "x://y://z",
            "view-source:http://ha.example", "blob:http://ha.example/1", "http://%68a.example", "<http://ha.example>", "\"http://ha.example\"",
        )) {
            assertNull(address, DashboardUrl.normalize(address))
        }
        assertEquals("", DashboardUrl.normalize(""))
        assertEquals("", DashboardUrl.normalize(" \t\n"))
    }

    @Test
    fun theServerIsSchemeHostAndPort() {
        assertEquals(server, DashboardUrl.origin("$server/lovelace/0?x#y"))
        assertEquals("http://[2001:db8::1]:8123", DashboardUrl.origin("http://[2001:db8::1]:8123/x"))
        for (none in listOf("", " ", "ha.example", "/x", "mailto:someone", "http://", "not an address", "http://ha.example/a b", "https://user:word@ha.example/x")) assertEquals(none, "", DashboardUrl.origin(none))
    }

    @Test
    fun theSameServerIsTheSameHostAndPortWhateverTheRest() {
        assertTrue(DashboardUrl.sameServer("$server/a?x", "HTTP://HA.EXAMPLE:8123/b#y"))
        assertTrue(DashboardUrl.sameServer("http://ha.example", "http://ha.example:80/x"))
        assertTrue(DashboardUrl.sameServer("https://ha.example:443", "https://ha.example"))
        assertTrue(DashboardUrl.sameServer("http://ha.example", "https://ha.example"))
        for (other in listOf(
            "http://ha.example:8124", "http://ha.example", "http://ha.example.evil.example:8123", "http://evil.example/ha.example:8123",
            "http://ha.example:8123@evil.example", "http://evil.example#@ha.example:8123", "http://evil.example?@ha.example:8123", "http://xha.example:8123",
            "http://ha.example.:8123", "", "ha.example:8123",
        )) {
            assertFalse(other, DashboardUrl.sameServer(server, other))
            assertFalse(other, DashboardUrl.sameServer(other, server))
        }
    }

    private val elsewhere = listOf(
        "http://evil.example", "http://evil.example:8123/lovelace/0", "http://ha.example:8123@evil.example/", "http://ha.example:8123.evil.example/",
        "http://evil.example/http://ha.example:8123/", "http://evil.example#@ha.example:8123/", "http://evil.example?http://ha.example:8123/",
        "http://ha.example@evil.example:8123/", "http://ha.example:8124/", "http://ha.example/", "https://ha.example:8123/", "http://ha.example.:8123/",
        "http://xha.example:8123/", "http://ha.example.evil.example:8123/", "http://ha.exampl:8123/", "http://[2001:db8::1]:8123/",
        // The server itself, but with a name before it: no reader of addresses is asked what that means.
        "http://user@ha.example:8123/x",
    )

    @Test
    fun fromOutsideAnAddressStaysOnAServerThatIsKnown() {
        for (rest in listOf(false, true)) {
            for (address in elsewhere) assertFalse(address, DashboardUrl.remoteAllowed(address, stored, rest))
            for (address in listOf(server, "$server/", "$server/lovelace/door?kiosk", "HTTP://HA.Example:8123/x", "http://ha.example:08123/x")) {
                assertTrue(address, DashboardUrl.remoteAllowed(address, stored, rest))
            }
        }
    }

    /** Whichever of the three addresses names the server, it is the only one the other two may move to. */
    @Test
    fun everyKnownServerAndNoOtherIsOpenToBothDashboards() {
        val a = "http://a.example"
        val b = "https://b.example:8443"
        val c = "http://c.example:8123"
        val config = Config(dashboardUrl = "$a/x", restDashboardUrl = "$b/y", haUrl = c)
        for (rest in listOf(false, true)) {
            for (known in listOf(a, b, c)) assertTrue(known, DashboardUrl.remoteAllowed("$known/z", config, rest))
            assertFalse(DashboardUrl.remoteAllowed("http://d.example/z", config, rest))
            assertFalse(DashboardUrl.remoteAllowed("https://a.example/z", config, rest))
        }
    }

    @Test
    fun theLastAddressThatNamesTheServerCannotBeEmptiedFromOutside() {
        assertFalse(DashboardUrl.remoteAllowed("", Config(dashboardUrl = "$server/x"), rest = false))
        assertFalse(DashboardUrl.remoteAllowed("", Config(restDashboardUrl = "$server/x"), rest = true))
        assertTrue(DashboardUrl.remoteAllowed("", Config(dashboardUrl = "$server/x", restDashboardUrl = "$server/y"), rest = false))
        assertTrue(DashboardUrl.remoteAllowed("", Config(dashboardUrl = "$server/x", haUrl = server), rest = false))
        assertTrue(DashboardUrl.remoteAllowed("", Config(restDashboardUrl = "$server/x", haUrl = server), rest = true))
        // Emptying what is empty changes nothing.
        assertTrue(DashboardUrl.remoteAllowed("", Config(), rest = false))
        assertTrue(DashboardUrl.remoteAllowed("", Config(dashboardUrl = "$server/x"), rest = true))
    }

    @Test
    fun onlyATabletWithoutAnyAddressTakesTheFirstFromOutside() {
        assertTrue(DashboardUrl.remoteAllowed("http://new.example", Config(), rest = false))
        assertTrue(DashboardUrl.remoteAllowed("http://new.example", Config(), rest = true))
        for (one in listOf(Config(dashboardUrl = server), Config(restDashboardUrl = server), Config(haUrl = server))) {
            for (rest in listOf(false, true)) assertFalse(DashboardUrl.remoteAllowed("http://new.example", one, rest))
        }
    }

    /** Any run of messages that are each allowed leaves both dashboards on the server they started on, or empty. */
    @Test
    fun noRunOfAllowedChangesLeavesTheServer() {
        val wanted = listOf("", "$server/a", "http://evil.example/", "", "http://evil.example:8123/x", "$server/b", "", "")
        for (start in listOf(Config(dashboardUrl = "$server/0"), Config(restDashboardUrl = "$server/0"), Config(dashboardUrl = "$server/0", restDashboardUrl = "$server/1"))) {
            var config = start
            val random = java.util.Random(7)
            repeat(2_000) {
                val address = wanted[random.nextInt(wanted.size)]
                val rest = random.nextBoolean()
                if (DashboardUrl.remoteAllowed(address, config, rest)) config = if (rest) config.copy(restDashboardUrl = address) else config.copy(dashboardUrl = address)
                for (now in listOf(config.dashboardUrl, config.restDashboardUrl)) assertTrue(now, now.isEmpty() || now.startsWith("$server/"))
                assertTrue(config.dashboardUrl.isNotEmpty() || config.restDashboardUrl.isNotEmpty())
            }
        }
    }

    @Test
    fun anAddressOfHomeAssistantThatWasEnteredIsKept() {
        assertEquals("https://own.example", DashboardUrl.homeAssistant("https://own.example", "http://other.example/x", Config(dashboardUrl = "http://other.example/x")))
        assertEquals("", DashboardUrl.homeAssistant("", "", Config()))
        assertEquals("", DashboardUrl.homeAssistant(" ", "not an address", Config()))
        assertEquals("http://new.example:8123", DashboardUrl.homeAssistant("", "http://new.example:8123/lovelace/0", Config()))
        // Known from a dashboard only, also when that names it in other letters or by another scheme.
        assertEquals("", DashboardUrl.homeAssistant("", "http://FOREIGN.example/x", Config(dashboardUrl = "http://foreign.example/x")))
        assertEquals("", DashboardUrl.homeAssistant("", "https://foreign.example/x", Config(restDashboardUrl = "http://foreign.example:8123/x")))
    }

    @Test
    fun aPageIsShowingIfServerPathAndQuestionAreThoseAskedFor() {
        assertTrue(DashboardUrl.isShowing("$server/lovelace/0/", "$server/lovelace/0"))
        assertTrue(DashboardUrl.isShowing("$server/lovelace/0?kiosk", "http://HA.example:8123/lovelace/0?kiosk#x"))
        assertTrue(DashboardUrl.isShowing(server, "$server/"))
        assertFalse(DashboardUrl.isShowing(server, "$server/lovelace"))
        assertFalse(DashboardUrl.isShowing("$server/lovelace/0?kiosk", "$server/lovelace/0?edit=1"))
        assertFalse(DashboardUrl.isShowing("$server/lovelace/0", "http://ha.example:8124/lovelace/0"))
        assertFalse(DashboardUrl.isShowing("$server/lovelace", "$server/lovelace2/0"))
        assertFalse(DashboardUrl.isShowing("", ""))
        assertFalse(DashboardUrl.isShowing("not an address", "not an address"))
    }
}
