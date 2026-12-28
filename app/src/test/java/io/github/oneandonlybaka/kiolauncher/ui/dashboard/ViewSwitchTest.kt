// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.dashboard

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewSwitchTest {
    private val server = "http://ha.local:8123"

    @Test
    fun changesTheAddressOnTheSameServer() {
        val script = ViewSwitch.script("$server/home/flat?kiosk", "$server/home/news")!!
        assertTrue("history.pushState(null, '', \"/home/flat?kiosk\");" in script)
    }

    @Test
    fun quotesCannotEndTheText() {
        val script = ViewSwitch.script("$server/home/');alert('x", "$server/home/news")!!
        assertTrue("\"/home/');alert('x\"" in script)
        // No address with a double quote is one that Java takes for an address.
        assertNull(ViewSwitch.script("$server/home/\");alert(\"x", "$server/home/news"))
    }

    @Test
    fun loadsWhatIsElsewhereOrPartOfTheSignIn() {
        assertNull(ViewSwitch.script("http://other:8123/home/flat", "$server/home/news"))
        assertNull(ViewSwitch.script("https://ha.local:8123/home/flat", "$server/home/news"))
        assertNull(ViewSwitch.script("$server/home/flat", "$server/auth/authorize"))
        assertNull(ViewSwitch.script("$server/home/flat", ""))
        assertNull(ViewSwitch.script("$server//other/flat", "$server/home/news"))
        assertNull(ViewSwitch.script("", "$server/home/news"))
    }
}
