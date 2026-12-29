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

    @Test
    fun aVolumeThatIsNoneIsNotLowered() {
        for (rendered in listOf("playing|NaN", "playing|Infinity", "playing|-Infinity", "playing|1.5", "playing|-0.1", "playing|1e9", "playing|loud", "playing|", "playing|0x1p3")) {
            assertNull(rendered, HaPlayer.parse(rendered)!!.volume)
        }
        assertEquals(0.0, HaPlayer.parse("playing|0")!!.volume!!, 0.0)
        assertEquals(1.0, HaPlayer.parse("playing|1.0")!!.volume!!, 0.0)
    }

    @Test
    fun whatIsNoStateAndVolumeIsNotRead() {
        for (rendered in listOf("", "|", "playing", "playing|0.5|more", "a|b|c|d")) {
            val state = HaPlayer.parse(rendered)
            assertTrue(rendered, state == null || (!state.playing && state.volume == null))
        }
        assertFalse(HaPlayer.parse("unknown|0.4")!!.available)
        assertFalse(HaPlayer.parse("Playing|0.4")!!.playing)
    }

    @Test
    fun theLoweredLevelIsAlwaysAVolume() {
        var before = 0.0
        for (step in 0..1000) {
            val volume = step / 1000.0
            val lowered = MusicDuck.loweredLevel(volume)
            assertTrue("$volume", lowered in 0.0..volume)
            assertTrue("$volume", lowered >= before - 1e-9)
            before = lowered
        }
    }

    @Test
    fun anEntityIsNothingATemplateCouldBeLeftWith() {
        for (entity in listOf(
            "media_player.", "media_player", "media_player.Kitchen", "media_player.küche", "media_player.a b", "media_player.a'b", "media_player.a.b",
            " media_player.a", "media_player.a\n", "media_player.a}}", "media_player.${"a".repeat(81)}", "MEDIA_PLAYER.a", "media_player.a\u0000",
        )) assertFalse(entity, HaPlayer.isEntity(entity))
        assertTrue(HaPlayer.isEntity("media_player.${"a".repeat(80)}"))
        assertTrue(HaPlayer.isEntity("media_player._0"))
    }
}
