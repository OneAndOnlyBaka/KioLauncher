// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSoundsTest {
    private val words = SoundWords("Default", "Own file", "Radio station", "Playlist")
    private val tones = listOf(Tone("Bells", "content://1"), Tone("Birds", "content://2"))
    private val radio = AlarmMusic("library://radio/1", "Radio Eins", AlarmMusic.RADIO)
    private val playlist = AlarmMusic("library://playlist/1", "Morning", AlarmMusic.PLAYLIST)
    private val sounds = AlarmSounds(tones, listOf(radio, playlist), words)
    private val plain = Alarm(id = "a", hour = 6, minute = 30)

    @Test
    fun offersTonesAndMusic() {
        val options = sounds.options(plain)
        assertEquals(listOf("Default", "Bells", "Birds", "Radio station: Radio Eins", "Playlist: Morning"), options.keys.toList())
        assertEquals(AlarmSound.OfTablet("content://2"), options["Birds"])
        assertEquals(AlarmSound.OfMusic(playlist), options["Playlist: Morning"])
        assertNull(options["Other"])
    }

    @Test
    fun namesWhatIsSet() {
        assertEquals("Default", sounds.current(plain))
        assertEquals("Bells", sounds.current(plain.copy(tone = "content://1")))
        assertEquals("Radio station: Radio Eins", sounds.current(plain.copy(tone = "content://1", music = radio)))
        // The address counts, not the name a message gave it.
        assertEquals("Radio station: Radio Eins", sounds.current(plain.copy(music = radio.copy(name = "One"))))
    }

    @Test
    fun whatIsSetIsAlwaysOnOffer() {
        val own = plain.copy(tone = "content://media/9")
        assertEquals("Own file", sounds.current(own))
        val gone = own.copy(music = AlarmMusic("library://radio/7", "Old FM", AlarmMusic.RADIO))
        assertEquals("Radio station: Old FM", sounds.current(gone))
        assertEquals(AlarmSound.OfTablet("content://media/9"), sounds.options(gone)["Own file"])
    }

    @Test
    fun equalNamesAreToldApart() {
        val twice = AlarmSounds(listOf(Tone("Default", "content://1"), Tone("Default", "content://2")), listOf(radio, radio.copy(uri = "tunein://1")), words)
        assertEquals(
            listOf("Default", "Default (2)", "Default (3)", "Radio station: Radio Eins", "Radio station: Radio Eins (2)"),
            twice.options(plain).keys.toList(),
        )
    }

    @Test
    fun longListsAndNamesAreCut() {
        val many = List(150) { AlarmMusic("r$it", "R$it", AlarmMusic.RADIO) } + List(150) { AlarmMusic("p$it", "P$it", AlarmMusic.PLAYLIST) }
        val options = AlarmSounds(emptyList(), many, words).options(plain)
        assertEquals(1 + 2 * AlarmSounds.MAX_PER_TYPE, options.size)
        assertTrue("Playlist: P99" in options)
        val unnamed = plain.copy(music = AlarmMusic("x".repeat(500), "", AlarmMusic.RADIO))
        assertTrue(sounds.current(unnamed).length <= 255)
    }
}
