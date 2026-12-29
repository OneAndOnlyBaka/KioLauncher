// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardsTest {
    @Test
    fun aFloodIsCutOffAndTheLimitRecovers() {
        val limit = RateLimit(3, 1000)
        assertTrue(limit.allow(0) && limit.allow(10) && limit.allow(20))
        assertFalse(limit.allow(30))
        assertFalse(limit.allow(999))
        assertTrue(limit.allow(1000))
        assertFalse(limit.allow(1005))
        assertTrue(limit.allow(1010))
    }

    @Test
    fun onlyTheAcceptedCertificateMatchesItsFingerprint() {
        val certificate = byteArrayOf(1, 2, 3)
        val print = CertPin.fingerprint(certificate)
        assertEquals(95, print.length)
        assertEquals("03:90:58:C6:F2:C0:CB:49:2C:53:3B:0A:4D:14:EF:77:CC:0F:78:AB:CC:CE:D5:28:7D:84:A1:A2:01:1C:FB:81", print)
        assertTrue(CertPin.matches(print, certificate))
        assertFalse(CertPin.matches(print, byteArrayOf(1, 2, 4)))
        assertFalse(CertPin.matches("", certificate))
    }

    @Test
    fun homeAssistantChoosesThePageButNotTheServer() {
        val stored = Config(dashboardUrl = "http://ha.example:8123/lovelace/0", haUrl = "http://ha.example:8123")
        val page = ConfigJson.apply(stored, """{"dashboard_url":"http://ha.example:8123/lovelace/door","rest_dashboard_url":"http://HA.example:8123/lovelace/night"}""")
        assertTrue(page.errors.isEmpty())
        assertEquals("http://ha.example:8123/lovelace/door", page.config.dashboardUrl)
        val moved = ConfigJson.apply(stored, """{"dashboard_url":"http://elsewhere.example/login","rest_dashboard_url":"http://ha.example:9999/x"}""")
        assertEquals(stored, moved.config)
        assertEquals(
            listOf(
                "'dashboard_url' can only be given another server, user name or password at the tablet or on its setup page",
                "'rest_dashboard_url' can only be given another server, user name or password at the tablet or on its setup page",
            ),
            moved.errors,
        )
        assertEquals(listOf("invalid value for 'dashboard_url'"), ConfigJson.apply(stored, """{"dashboard_url":"ftp://x"}""").errors)
        // Emptying is allowed while another address still names the server.
        assertTrue(ConfigJson.apply(stored, """{"dashboard_url":""}""").errors.isEmpty())
        // A tablet without any address takes the first one from afar, and then the server stays:
        // emptying the last address and setting another is no way around it.
        val fresh = ConfigJson.apply(Config(), """{"dashboard_url":"http://new.example:8123"}""")
        assertTrue(fresh.errors.isEmpty())
        val around = ConfigJson.apply(fresh.config, """{"dashboard_url":"","rest_dashboard_url":"","dashboard_url":"http://elsewhere.example/"}""")
        assertEquals(fresh.config, around.config)
        val restOnly = Config(restDashboardUrl = "http://ha.example:8123/night")
        val viaRest = ConfigJson.apply(restOnly, """{"rest_dashboard_url":"","dashboard_url":"http://elsewhere.example/"}""")
        assertEquals(restOnly, viaRest.config)
    }

    @Test
    fun theDashboardStaysOnItsHost() {
        assertTrue(DashboardUrl.sameHost("http://ha.example:8123/a", "https://HA.example/b"))
        assertFalse(DashboardUrl.sameHost("http://ha.example.evil.example/a", "http://ha.example:8123"))
        assertFalse(DashboardUrl.sameHost("intent://x", "http://ha.example:8123"))
        assertFalse(DashboardUrl.sameHost("http://ha.example", ""))
    }
}
