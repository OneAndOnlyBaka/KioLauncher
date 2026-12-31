// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import java.net.URI
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShowCommandBoundsTest {
    private val dashboard = "https://ha.example:8123/lovelace/0"

    @Test
    fun aPageIsNamedInAnyCaseAndInAnyLanguageOfTheTablet() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        try {
            for (page in ShowPage.entries) {
                assertEquals(ShowCommand(page), ShowCommand.parse(page.id.uppercase(Locale.ROOT)))
                assertEquals(ShowCommand(page), ShowCommand.parse(" ${page.id}\n"))
                assertEquals(ShowCommand(page), ShowCommand.parse("""{"page":"${page.id.uppercase(Locale.ROOT)}"}"""))
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun whatIsNoPageIsNothing() {
        for (payload in listOf("", " ", "dashboards", "dash board", "dashboard,apps", "0", "null", "\"dashboard\"", "[\"dashboard\"]", "settings", "other", "app", "off", "{", "{}}", "{\"page\"}")) {
            assertNull(payload, ShowCommand.parse(payload))
        }
        for (page in listOf("1", "true", "[\"apps\"]", "[]", "{\"id\":\"apps\"}", "{}", "\"\"", "\"settings\"", "\"null\"")) {
            assertNull(page, ShowCommand.parse("""{"page":$page}"""))
        }
    }

    @Test
    fun jsonWithoutAPageMeansTheDashboard() {
        assertEquals(ShowCommand(ShowPage.Dashboard), ShowCommand.parse("{}"))
        assertEquals(ShowCommand(ShowPage.Dashboard, "/lovelace/door"), ShowCommand.parse("""  {"path":"/lovelace/door"}"""))
        assertEquals(ShowCommand(ShowPage.Dashboard), ShowCommand.parse("""{"something":"else"}"""))
    }

    /** A template in Home Assistant writes `null` where it has no path. */
    @Test
    fun aPathThatIsNullIsNoPath() {
        assertEquals(ShowCommand(ShowPage.Dashboard), ShowCommand.parse("""{"page":"dashboard","path":null}"""))
        assertEquals(ShowCommand(ShowPage.Clock), ShowCommand.parse("""{"page":"clock","path":null}"""))
        assertEquals(ShowCommand(ShowPage.Dashboard, "/lovelace/door"), ShowCommand.parse("""{"page":null,"path":"/lovelace/door"}"""))
        assertEquals(ShowCommand(ShowPage.Apps), ShowCommand.parse("""{"page":"apps","path":""}"""))
        assertEquals(ShowCommand(ShowPage.Apps), ShowCommand.parse("""{"page":"apps","path":"  "}"""))
    }

    @Test
    fun aPathIsATextAndBelongsToTheDashboardOnly() {
        for (path in listOf("1", "true", "[\"/a\"]", "{\"a\":\"/a\"}", "\"null\"", "\"a\"")) {
            assertNull(path, ShowCommand.parse("""{"page":"dashboard","path":$path}"""))
        }
        for (page in listOf("apps", "clock", "back")) assertNull(page, ShowCommand.parse("""{"page":"$page","path":"/lovelace/door"}"""))
    }

    private val elsewhere = listOf(
        "//evil.example/x", "///evil.example", "http://evil.example/", "https://ha.example:8123/x", "evil.example", "lovelace/door",
        "/\\evil.example", "\\\\evil.example", "/a\\b", "/a b", "/a\tb", "/a\nb", "/a\rb", "/\u0000", "/a\u007f", "/a\u0085b", "/a\u00a0b",
        "/a\u2028b", "/a\u3000b", "javascript:alert(1)", "/" + "a".repeat(500), "@evil.example/", "?x", "#x",
    )

    @Test
    fun aPathNamesNoOtherServerAndHidesNothing() {
        for (path in elsewhere) {
            val json = """{"path":"${path.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r").replace("\u0000", "\\u0000")}"}"""
            assertNull(path, ShowCommand.parse(json))
            assertNull(path, ShowCommand.view(path))
        }
    }

    @Test
    fun aPathMayBeAsLongAsFiveHundredCharactersAndCarryAQuestion() {
        val longest = "/" + "a".repeat(499)
        assertEquals(ShowCommand(ShowPage.Dashboard, longest), ShowCommand.view(longest))
        for (path in listOf("/", "/lovelace/door?kiosk#top", "/dashboard-tür/0", "/a@b", "/a:b", "/%2f%2fevil.example", "/..//evil.example", "/a/../b")) {
            assertEquals(path, ShowCommand(ShowPage.Dashboard, path), ShowCommand.view(" $path "))
        }
    }

    /** Whatever a path that passed looks like, the address made of it is on the dashboard's server. */
    @Test
    fun theAddressOfAnyPathThatIsTakenIsOnTheDashboardsServer() {
        val taken = listOf("/", "/x", "/a@b", "/@evil.example/", "/:80/", "/a:b@evil.example", "/..//evil.example", "/%2f%2fevil.example", "/.evil.example", "/x?y=//evil.example", "/x#@evil.example")
        for (base in listOf(dashboard, "http://ha.example", "http://user@ha.example:8123/a?b#c", "https://[2001:db8::1]:8123/x", "HTTP://HA.example:8123")) {
            for (path in taken) {
                val command = ShowCommand.view(path) ?: throw AssertionError("refused $path")
                val address = URI(ShowCommand.url(base, command.path))
                assertEquals("$base $path", URI(base).host, address.host)
                assertEquals("$base $path", URI(base).port, address.port)
                assertEquals("$base $path", URI(base).scheme, address.scheme)
            }
        }
    }

    @Test
    fun withoutADashboardThereIsNoAddressToMake() {
        assertEquals("", ShowCommand.url("", "/lovelace/door"))
        assertEquals(dashboard, ShowCommand.url(dashboard, null))
        for (broken in listOf("not an address", "mailto:someone", "/only/a/path", "http://")) assertEquals(broken, ShowCommand.url(broken, "/x"))
    }

    @Test
    fun whatIsNestedDeeplyOrLongIsRefusedWithoutHarm() {
        assertNull(ShowCommand.parse("{\"page\":" + "[".repeat(60_000)))
        assertNull(ShowCommand.parse("{\"path\":" + "{\"a\":".repeat(20_000) + "1" + "}".repeat(20_000) + "}"))
        assertNull(ShowCommand.parse("{\"path\":\"/" + "a".repeat(60_000) + "\"}"))
        assertNull(ShowCommand.parse("d".repeat(60_000)))
    }

    @Test
    fun theViewThatIsReportedIsThePathAndNothingElse() {
        assertEquals("/lovelace/door", ShownInside.view("http://ha.example:8123/lovelace/door?token=secret#secret", dashboard))
        assertEquals("/lovelace/door", ShownInside.view("http://user:secret@ha.example:8123/lovelace/door", dashboard))
        assertEquals("", ShownInside.view("https://ha.example.evil.example:8123/lovelace/door", dashboard))
        assertEquals("", ShownInside.view("https://evil.example/ha.example:8123/lovelace", dashboard))
        assertEquals("", ShownInside.view("https://ha.example:8124/lovelace/door", dashboard))
        assertEquals("", ShownInside.view("https://ha.example:8123/lovelace/door", ""))
        assertEquals("", ShownInside.view("https://ha.example:8123", dashboard))
        assertEquals("/" + "x".repeat(254), ShownInside.view("https://ha.example:8123/" + "x".repeat(254), dashboard))
        for (broken in listOf("https://ha.example:8123/a b", "ha.example:8123/x", "data:text/html,x", "file:///sdcard/x")) {
            assertEquals(broken, "", ShownInside.view(broken, dashboard))
        }
    }

    /** A server may read `%61` as `a` and take several strokes for one; the check reads an address as leniently as that. */
    @Test
    fun theSignInAndTheInterfaceAreNotReportedHoweverTheyAreWritten() {
        val server = "https://ha.example:8123"
        for (path in listOf(
            "/auth", "/auth/", "/auth/authorize", "/api", "/api/", "/api/hassio_ingress/secret/x", "/%61uth/authorize", "/%61%75%74%68/x",
            "/a%70i/hassio_ingress/secret", "//api/hassio_ingress/secret", "///auth/authorize", "/api%2Fhassio_ingress/secret", "/%2Fapi/x",
        )) {
            assertEquals(path, "", ShownInside.view(server + path, dashboard))
        }
        for (path in listOf("/authors", "/apiary/0", "/lovelace/auth", "/lovelace/api/x", "/dashboard-auth/0")) assertEquals(path, ShownInside.view(server + path, dashboard))
    }

    @Test
    fun whatIsSeenIsOffBeforeItIsAnotherApp() {
        for (page in ShownPage.entries) {
            val inside = ShownInside(page)
            assertEquals(page, inside.seen(displayOn = true, launcherInFront = true))
            assertEquals(ShownPage.App, inside.seen(displayOn = true, launcherInFront = false))
            assertEquals(ShownPage.Off, inside.seen(displayOn = false, launcherInFront = true))
            assertEquals(ShownPage.Off, inside.seen(displayOn = false, launcherInFront = false))
        }
        assertEquals(ShownInside(ShownPage.Other, ""), ShownInside())
    }
}
