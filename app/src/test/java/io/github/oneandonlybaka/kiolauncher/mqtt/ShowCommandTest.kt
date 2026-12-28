// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShowCommandTest {
    @Test
    fun plainWords() {
        assertEquals(ShowCommand(ShowPage.Dashboard), ShowCommand.parse("dashboard"))
        assertEquals(ShowCommand(ShowPage.Apps), ShowCommand.parse(" Apps\n"))
        assertEquals(ShowCommand(ShowPage.Clock), ShowCommand.parse("clock"))
        assertEquals(ShowCommand(ShowPage.Back), ShowCommand.parse("back"))
        assertNull(ShowCommand.parse("""{"page":"back","path":"/x"}"""))
        assertNull(ShowCommand.parse("settings"))
        assertNull(ShowCommand.parse(""))
    }

    @Test
    fun jsonWithPath() {
        assertEquals(ShowCommand(ShowPage.Dashboard, "/lovelace/door"), ShowCommand.parse("""{"page":"dashboard","path":"/lovelace/door"}"""))
        assertEquals(ShowCommand(ShowPage.Dashboard, "/lovelace/door?kiosk"), ShowCommand.parse("""{"path":"/lovelace/door?kiosk"}"""))
        assertEquals(ShowCommand(ShowPage.Apps), ShowCommand.parse("""{"page":"apps"}"""))
        assertEquals(ShowCommand(ShowPage.Dashboard), ShowCommand.parse("""{"page":"dashboard","path":""}"""))
    }

    @Test
    fun rejectsOtherHostsAndNonsense() {
        assertNull(ShowCommand.parse("""{"path":"//evil.example/x"}"""))
        assertNull(ShowCommand.parse("""{"path":"https://evil.example/x"}"""))
        assertNull(ShowCommand.parse("""{"path":"/a b"}"""))
        assertNull(ShowCommand.parse("""{"path":"/\\evil.example"}"""))
        assertNull(ShowCommand.parse("""{"page":"apps","path":"/lovelace/door"}"""))
        assertNull(ShowCommand.parse("""{"path":["/x"]}"""))
        assertNull(ShowCommand.parse("{broken"))
    }

    @Test
    fun viewEntity() {
        assertEquals(ShowCommand(ShowPage.Dashboard), ShowCommand.view(""))
        assertEquals(ShowCommand(ShowPage.Dashboard, "/lovelace/door"), ShowCommand.view(" /lovelace/door "))
        assertNull(ShowCommand.view("lovelace/door"))
        assertNull(ShowCommand.view("//evil.example"))
    }

    @Test
    fun urlStaysOnTheDashboardServer() {
        assertEquals("http://ha.local:8123/lovelace/door", ShowCommand.url("http://ha.local:8123/lovelace/tablet?kiosk", "/lovelace/door"))
        assertEquals("https://ha.example/x?y=1", ShowCommand.url("https://ha.example", "/x?y=1"))
        assertEquals("http://ha.local:8123/lovelace/tablet", ShowCommand.url("http://ha.local:8123/lovelace/tablet", null))
        assertEquals("", ShowCommand.url("", "/lovelace/door"))
    }
}
