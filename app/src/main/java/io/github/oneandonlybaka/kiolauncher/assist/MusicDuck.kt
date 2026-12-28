// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import android.util.Log
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * Turns the music of this tablet down while the assistant listens and answers, and back up
 * afterwards. Squeezelite does not react to Android's audio focus, so the volume is set where
 * the music comes from: at the tablet's media player in Home Assistant (Music Assistant).
 */
class MusicDuck(private val player: HaPlayer) {
    private val lock = Mutex()
    private var before: Double? = null
    private var lowered = 0.0

    suspend fun lower() = lock.withLock {
        if (before != null) return@withLock
        val state = player.read() ?: return@withLock
        val volume = state.volume ?: return@withLock
        val target = loweredLevel(volume)
        if (!state.playing || target >= volume) return@withLock
        if (player.setVolume(target)) {
            before = volume
            lowered = target
        }
        Log.d(TAG, "music $volume -> $target")
    }

    suspend fun restore() = lock.withLock {
        val was = before ?: return@withLock
        before = null
        // Leave it alone if somebody changed the volume in the meantime, e.g. by the spoken command itself.
        val now = player.read()?.volume
        if (now == null || abs(now - lowered) < 0.015) player.setVolume(was)
        Log.d(TAG, "music back: now $now, was $was")
    }

    companion object {
        private const val TAG = "KioAssist"

        /** A third of the volume, but still audible; never louder than it was. */
        fun loweredLevel(volume: Double): Double = minOf(volume, maxOf(0.05, Math.round(volume * 30.0) / 100.0))
    }
}
