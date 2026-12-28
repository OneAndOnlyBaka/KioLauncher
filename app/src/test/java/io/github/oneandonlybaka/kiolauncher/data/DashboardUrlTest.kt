// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardUrlTest {
    @Test
    fun blankStaysBlank() {
        assertEquals("", DashboardUrl.normalize("   "))
    }

    @Test
    fun addsSchemeWhenMissing() {
        assertEquals("http://ha.local:8123/lovelace/tablet", DashboardUrl.normalize(" ha.local:8123/lovelace/tablet "))
    }

    @Test
    fun keepsHttpAndHttps() {
        assertEquals("https://ha.example/dash?kiosk", DashboardUrl.normalize("https://ha.example/dash?kiosk"))
        assertEquals("http://192.168.1.5:8123", DashboardUrl.normalize("http://192.168.1.5:8123"))
    }

    @Test
    fun rejectsOtherSchemesAndGarbage() {
        assertNull(DashboardUrl.normalize("file:///etc/passwd"))
        assertNull(DashboardUrl.normalize("javascript://alert(1)"))
        assertNull(DashboardUrl.normalize("http://"))
        assertNull(DashboardUrl.normalize("ha local"))
    }

    @Test
    fun anotherViewIsNotTheOneAskedFor() {
        val server = "http://ha.local:8123"
        assertTrue(DashboardUrl.isShowing("$server/home/flat", "$server/home/flat"))
        assertTrue(DashboardUrl.isShowing("$server/home/flat", "$server/home/flat?edit=0"))
        assertFalse(DashboardUrl.isShowing("$server/home/flat", "$server/home/news"))
        assertFalse(DashboardUrl.isShowing("$server/home/flat?kiosk", "$server/home/flat"))
        // No view named: Home Assistant opens the first one.
        assertTrue(DashboardUrl.isShowing("$server/home", "$server/home/0"))
        assertFalse(DashboardUrl.isShowing("$server/home", "$server/homestead/0"))
        assertFalse(DashboardUrl.isShowing("$server/", "$server/home/0"))
        assertFalse(DashboardUrl.isShowing("$server/home/flat", ""))
        assertFalse(DashboardUrl.isShowing("$server/home/flat", "http://other:8123/home/flat"))
    }

    @Test
    fun aDashboardFromOutsideNeverBecomesHomeAssistantByItself() {
        val foreign = "https://foreign.example"
        fun left(dashboard: String, before: Config) = DashboardUrl.homeAssistant("", dashboard, before)
        // Known from a dashboard only, whatever the page, and also from that of the rest screen.
        assertEquals("", left("$foreign/x", Config(dashboardUrl = "$foreign/x")))
        assertEquals("", left("$foreign/y", Config(dashboardUrl = "$foreign/x")))
        assertEquals("", left("$foreign:812", Config(dashboardUrl = "$foreign:8123/x")))
        assertEquals("", left("$foreign/x", Config(restDashboardUrl = "$foreign/x")))
        // Nor when the address of Home Assistant is emptied later.
        assertEquals("", left("$foreign/x", Config(dashboardUrl = "$foreign/x", haUrl = "https://own.example")))
        // A dashboard entered just now does, and one on the server that was Home Assistant already.
        assertEquals("https://own.example", left("https://own.example/x", Config(dashboardUrl = "$foreign/x")))
        assertEquals("https://own.example", left("https://own.example/y", Config(dashboardUrl = "https://own.example/x", haUrl = "https://own.example")))
        assertEquals(foreign, DashboardUrl.homeAssistant(foreign, "", Config(dashboardUrl = "$foreign/x")))
    }
}
