// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/** The volumes of the tablet that matter on a panel, each as 0..100 percent. */
class Volumes(context: Context, private val sink: (key: String, percent: Int) -> Unit) {
    enum class Kind(val key: String, val stream: Int) {
        /** Music, videos, the voice assistant's answers. */
        Media("volume_media", AudioManager.STREAM_MUSIC),

        /** Alarms and timers. */
        Alarm("volume_alarm", AudioManager.STREAM_ALARM),

        /** Notification sounds of other apps. */
        Notification("volume_notification", AudioManager.STREAM_NOTIFICATION),
    }

    private val context = context.applicationContext
    private val audio = this.context.getSystemService(AudioManager::class.java)

    fun start() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = publish()
        }
        // Android has no public constant for this broadcast, but sends it for every volume change.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(VOLUME_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        publish()
    }

    fun get(kind: Kind): Int =
        toPercent(audio.getStreamVolume(kind.stream), audio.getStreamMinVolume(kind.stream), audio.getStreamMaxVolume(kind.stream))

    /** Returns false if Android did not allow it, e.g. notification sounds while "do not disturb" is on. */
    fun set(kind: Kind, percent: Int): Boolean {
        val index = toIndex(percent, audio.getStreamMinVolume(kind.stream), audio.getStreamMaxVolume(kind.stream))
        val done = runCatching { audio.setStreamVolume(kind.stream, index, 0) }.isSuccess
        publish()
        return done
    }

    private fun publish() {
        for (kind in Kind.entries) sink(kind.key, get(kind))
    }

    companion object {
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"

        fun byKey(key: String?): Kind? = Kind.entries.firstOrNull { it.key == key }

        /** Android counts volume in a few steps, starting at [min] (alarms cannot be silent). */
        fun toIndex(percent: Int, min: Int, max: Int): Int {
            if (max <= min) return min
            return (min + (max - min) * percent.coerceIn(0, 100) / 100.0).roundToInt()
        }

        fun toPercent(index: Int, min: Int, max: Int): Int {
            if (max <= min) return 0
            return ((index - min) * 100.0 / (max - min)).roundToInt().coerceIn(0, 100)
        }

        /** A number as Home Assistant sends it, e.g. "40" or "40.0". */
        fun parse(payload: String): Int? = payload.trim().toDoubleOrNull()?.takeIf { it in 0.0..100.0 }?.roundToInt()
    }
}
