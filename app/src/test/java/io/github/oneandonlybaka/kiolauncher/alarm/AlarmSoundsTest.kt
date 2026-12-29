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

    @Test
    fun `no two sounds share a name, whatever the tablet and the library call them`() {
        val tones = listOf(Tone("Default", "content://1"), Tone("Own file", "content://2"), Tone("", "content://3"), Tone("  ", "content://4"),
            Tone("Default (2)", "content://5"), Tone("Radio station: Radio Eins", "content://6"))
        val music = listOf(radio, radio.copy(uri = "tunein://2"), AlarmMusic("u1", "", AlarmMusic.RADIO), AlarmMusic("u2", "  ", AlarmMusic.PLAYLIST))
        val alarm = plain.copy(tone = "content://media/own", music = AlarmMusic("gone", "Radio Eins", AlarmMusic.RADIO))
        val options = AlarmSounds(tones, music, words).options(alarm)
        assertEquals(1 + tones.size + music.size + 2, options.size)
        assertEquals(options.size, options.values.toSet().size)
        assertEquals(AlarmSound.OfTablet(""), options["Default"])
        assertEquals(AlarmSound.OfTablet("content://1"), options["Default (2)"])
        assertEquals(AlarmSound.OfTablet("content://5"), options["Default (2) (2)"])
        assertEquals(AlarmSound.OfTablet("content://media/own"), options["Own file (2)"])
        assertEquals("Radio station: u1", options.entries.first { it.value == AlarmSound.OfMusic(music[2]) }.key)
    }

    @Test
    fun `a tone of the tablet that is set is named as that tone and not as a file of one's own`() {
        val options = sounds.options(plain.copy(tone = "content://2"))
        assertEquals(listOf("Default", "Bells", "Birds", "Radio station: Radio Eins", "Playlist: Morning"), options.keys.toList())
        assertEquals("Birds", sounds.current(plain.copy(tone = "content://2")))
    }

    @Test
    fun `the same sound listed twice is offered once`() {
        val twice = AlarmSounds(tones + tones, listOf(radio, radio, playlist), words)
        assertEquals(sounds.options(plain), twice.options(plain))
    }

    @Test
    fun `what an alarm has is named for every alarm that can be thought of`() {
        val alarms = listOf(
            plain, plain.copy(tone = "content://1"), plain.copy(tone = "x".repeat(1000)), plain.copy(music = radio), plain.copy(music = playlist.copy(name = "")),
            plain.copy(music = AlarmMusic("", "", "album")), plain.copy(tone = "Default", music = AlarmMusic("Default", "Default", AlarmMusic.RADIO)),
        )
        for (alarm in alarms) {
            val name = sounds.current(alarm)
            assertTrue(name in sounds.options(alarm))
            assertTrue(name.length <= 255)
        }
        assertEquals("Default", AlarmSounds(emptyList(), emptyList(), words).current(plain))
    }
}
