// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicDuckTest {
    @Test
    fun lowersToAThird() {
        assertEquals(0.18, MusicDuck.loweredLevel(0.6), 1e-9)
        assertEquals(0.3, MusicDuck.loweredLevel(1.0), 1e-9)
    }

    @Test
    fun neverBelowAudibleNorAboveWhatItWas() {
        assertEquals(0.05, MusicDuck.loweredLevel(0.1), 1e-9)
        assertEquals(0.03, MusicDuck.loweredLevel(0.03), 1e-9)
        assertEquals(0.0, MusicDuck.loweredLevel(0.0), 1e-9)
    }

    @Test
    fun parsesRenderedState() {
        assertEquals(HaPlayer.State("playing", 0.6), HaPlayer.parse("playing|0.6"))
        assertTrue(HaPlayer.parse("playing|0.6")!!.playing)
        assertEquals(HaPlayer.State("idle", 0.2), HaPlayer.parse(" idle|0.2 "))
        assertEquals(HaPlayer.State("unavailable", null), HaPlayer.parse("unavailable|None"))
        assertFalse(HaPlayer.parse("unavailable|None")!!.available)
        assertNull(HaPlayer.parse("unknown"))
    }

    @Test
    fun acceptsOnlyMediaPlayerEntities() {
        assertTrue(HaPlayer.isEntity("media_player.fire_hd_8"))
        assertFalse(HaPlayer.isEntity(""))
        assertFalse(HaPlayer.isEntity("light.kitchen"))
        assertFalse(HaPlayer.isEntity("media_player.x') }}{{ 1"))
    }
}
