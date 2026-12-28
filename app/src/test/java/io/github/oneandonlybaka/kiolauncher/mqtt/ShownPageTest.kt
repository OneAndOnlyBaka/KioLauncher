// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.mqtt

import org.junit.Assert.assertEquals
import org.junit.Test

class ShownPageTest {
    private val dashboard = "https://ha.example:8123/lovelace/tablet?kiosk"

    @Test
    fun theViewIsThePathOnTheDashboardsServer() {
        assertEquals("/lovelace/door", ShownInside.view("https://ha.example:8123/lovelace/door", dashboard))
        assertEquals("", ShownInside.view("https://evil.example/lovelace/door", dashboard))
        assertEquals("", ShownInside.view("https://ha.example:3000/invite/secret", dashboard))
        assertEquals("/x", ShownInside.view("https://ha.example/x", "http://ha.example:80"))
        assertEquals("", ShownInside.view("about:blank", dashboard))
        assertEquals("", ShownInside.view("", ""))
        assertEquals("", ShownInside.view("https://ha.example:8123/" + "x".repeat(255), dashboard))
    }

    @Test
    fun nothingOfTheSignInGetsOut() {
        assertEquals("/lovelace/door", ShownInside.view("https://ha.example:8123/lovelace/door?auth_callback=1&code=secret#token", dashboard))
        assertEquals("", ShownInside.view("https://ha.example:8123/auth/authorize?code=secret", dashboard))
        assertEquals("", ShownInside.view("https://ha.example:8123/api/hassio_ingress/secret/", dashboard))
        assertEquals("/authors", ShownInside.view("https://ha.example:8123/authors", dashboard))
    }

    @Test
    fun aDarkDisplayAndAnotherAppHideTheLauncher() {
        val inside = ShownInside(ShownPage.Dashboard, "/lovelace/door")
        assertEquals(ShownPage.Dashboard, inside.seen(displayOn = true, launcherInFront = true))
        assertEquals(ShownPage.App, inside.seen(displayOn = true, launcherInFront = false))
        assertEquals(ShownPage.Off, inside.seen(displayOn = false, launcherInFront = false))
    }
}
