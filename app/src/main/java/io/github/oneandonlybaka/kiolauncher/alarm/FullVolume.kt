// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import android.content.Context
import android.media.AudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Turns the alarm volume up step by step for an alarm nobody answers, and puts it back afterwards.
 * What it was before is written down, so that it comes back even if the launcher ends in between.
 */
class FullVolume(context: Context, private val scope: CoroutineScope) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val store = context.getSharedPreferences("full_volume", Context.MODE_PRIVATE)
    private var job: Job? = null

    @Synchronized
    fun begin() {
        if (job != null) return
        if (KEY_BEFORE !in store) store.edit().putInt(KEY_BEFORE, audio.getStreamVolume(STREAM)).apply()
        job = scope.launch {
            while (audio.getStreamVolume(STREAM) < audio.getStreamMaxVolume(STREAM)) {
                set(audio.getStreamVolume(STREAM) + 1)
                delay(STEP_MS)
            }
        }
    }

    /** Also called at the start, for a volume left behind. */
    @Synchronized
    fun end() {
        job?.cancel()
        job = null
        if (KEY_BEFORE !in store) return
        // Kept if it was refused; the next start tries again.
        if (set(store.getInt(KEY_BEFORE, 0)).isFailure) return
        store.edit().remove(KEY_BEFORE).apply()
    }

    // Android refuses this in some states of "do not disturb".
    private fun set(volume: Int) = runCatching { audio.setStreamVolume(STREAM, volume, 0) }

    private companion object {
        const val STREAM = AudioManager.STREAM_ALARM
        const val KEY_BEFORE = "before"
        const val STEP_MS = 4_000L
    }
}
