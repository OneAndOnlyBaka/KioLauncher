// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

/** What the buttons beside a title ask for. */
enum class PlaybackCommand { Play, Pause, Next, Previous }

/**
 * Something that plays or is paused on the tablet.
 *
 * @param id tells two of them apart, for as long as they last.
 * @param source the app, or the player as Home Assistant calls it.
 * @param commands what it says it takes at the moment.
 */
data class Playback(
    val id: String,
    val title: String,
    val artist: String,
    val source: String,
    val playing: Boolean,
    val commands: Set<PlaybackCommand>,
) {
    companion object {
        private const val MAX_TEXT = 120

        // Line breaks and other control characters, and those that turn the writing direction.
        private val DISTURBING = Regex("[\\p{Cc}\u2028\u2029\u202A-\u202E\u2066-\u2069]+")

        /** A text from another app or Home Assistant, fit for one line and of bounded length. */
        fun clean(text: CharSequence): String =
            text.take(MAX_TEXT).toString().dropLastWhile { it.isHighSurrogate() }.replace(DISTURBING, " ").trim()

        /**
         * The one to show: what plays comes before what is paused, and among equals the one that
         * was [shown] last stays, so that pausing it does not put another in its place.
         */
        fun choose(all: List<Playback>, shown: String?): Playback? {
            val candidates = all.filter { it.playing }.ifEmpty { all }
            return candidates.firstOrNull { it.id == shown } ?: candidates.firstOrNull()
        }
    }
}
