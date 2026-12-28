// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

/** What an alarm can be told to wake with: one of the tablet's tones, or music. */
sealed interface AlarmSound {
    data class OfTablet(val uri: String) : AlarmSound
    data class OfMusic(val music: AlarmMusic) : AlarmSound
}

/** The words of the tablet's language that the list of sounds needs. */
data class SoundWords(val defaultTone: String, val ownFile: String, val radio: String, val playlist: String)

/**
 * The sounds of the tablet and the stations and playlists of Music Assistant as one list of names,
 * as Home Assistant shows it for each alarm. A name stands for its sound, so no two are the same.
 */
class AlarmSounds(private val tones: List<Tone>, music: List<AlarmMusic>, private val words: SoundWords) {
    private val music = music.groupBy { it.type }.values.flatMap { it.take(MAX_PER_TYPE) }

    /** Every name with its sound. What [alarm] has now is among them, also if it is in no list. */
    fun options(alarm: Alarm): Map<String, AlarmSound> {
        val found = LinkedHashMap<String, AlarmSound>()
        fun add(name: String, sound: AlarmSound) {
            if (sound in found.values) return
            val short = name.trim().take(MAX_NAME)
            val numbered = generateSequence(2) { it + 1 }.map { "$short ($it)" }
            found[(sequenceOf(short) + numbered).first { it !in found }] = sound
        }
        add(words.defaultTone, AlarmSound.OfTablet(""))
        for (tone in tones) add(tone.title, AlarmSound.OfTablet(tone.uri))
        for (item in music) add(nameOf(item), AlarmSound.OfMusic(item))
        // Last, so that the names of the others do not depend on it.
        add(words.ownFile, AlarmSound.OfTablet(alarm.tone))
        (soundOf(alarm) as? AlarmSound.OfMusic)?.let { add(nameOf(it.music), it) }
        return found
    }

    /** The name of what [alarm] wakes with now. */
    fun current(alarm: Alarm): String = soundOf(alarm).let { now -> options(alarm).entries.first { it.value == now }.key }

    /** Music from the list if its address is there: Home Assistant may have given it another name, or none. */
    private fun soundOf(alarm: Alarm): AlarmSound {
        val chosen = alarm.music ?: return AlarmSound.OfTablet(alarm.tone)
        return AlarmSound.OfMusic(music.firstOrNull { it.uri == chosen.uri && it.type == chosen.type } ?: chosen)
    }

    private fun nameOf(item: AlarmMusic): String {
        val type = if (item.type == AlarmMusic.RADIO) words.radio else words.playlist
        return "$type: ${item.name.ifBlank { item.uri }}"
    }

    companion object {
        /** So many stations and so many playlists: the list goes to the broker once for every alarm. */
        const val MAX_PER_TYPE = 100

        /** Home Assistant takes no state longer than 255 characters. */
        private const val MAX_NAME = 200
    }
}
