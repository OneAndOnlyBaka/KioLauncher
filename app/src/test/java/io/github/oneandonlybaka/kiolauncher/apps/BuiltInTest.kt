// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.apps

import io.github.oneandonlybaka.kiolauncher.data.Config
import io.github.oneandonlybaka.kiolauncher.data.ConfigJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BuiltInTest {
    @Test
    fun aKeyIsNoPackageName() {
        for (which in BuiltIn.entries) {
            assertEquals(which, BuiltIn.of(which.key))
            assertEquals('@', which.key.first())
        }
        assertNull(BuiltIn.of("call"))
        assertNull(BuiltIn.of("com.android.dialer"))
    }

    @Test
    fun theListOfTilesTakesThemAmongTheApps() {
        val result = ConfigJson.apply(Config(), """{"tiles":["a.b","@call","@dashboard","@alarm","@clock","@call"]}""")
        assertEquals(emptyList<String>(), result.errors)
        assertEquals(listOf("a.b", "@call", "@dashboard", "@alarm", "@clock"), result.config.tiles)
        assertEquals(result.config, ConfigJson.apply(Config(), ConfigJson.encode(result.config)).config)
    }

    @Test
    fun anUnknownOneIsRefused() {
        for (wrong in listOf("@settings", "@", "a@call", "@Call")) {
            val result = ConfigJson.apply(Config(), """{"tiles":["$wrong"]}""")
            assertEquals(wrong, listOf("invalid value for 'tiles'"), result.errors)
            assertEquals(wrong, emptyList<String>(), result.config.tiles)
        }
    }

    @Test
    fun aTileIsMovedPastOneThatIsNotShown() {
        val tiles = listOf("a.b", "@call", "@clock")
        assertEquals(listOf("@clock", "@call", "a.b"), TileOrder.move(tiles, setOf("a.b", "@clock"), "a.b", 1))
    }
}
