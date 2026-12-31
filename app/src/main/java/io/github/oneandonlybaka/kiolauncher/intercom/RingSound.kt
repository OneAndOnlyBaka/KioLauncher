// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Rings with the tablet's own ringtone, as loud as that is set. */
class RingSound(private val context: Context, private val scope: CoroutineScope) {
    private var sound: Ringtone? = null
    private var knocking: Job? = null

    @Synchronized
    fun ring(on: Boolean) {
        if (on == (sound != null)) return
        sound?.stop()
        sound = if (on) open()?.also { it.play() } else null
    }

    /** Tells somebody who speaks already that there is another call: short, now and then, and as loud as the conversation. */
    @Synchronized
    fun knock(on: Boolean) {
        if (on == (knocking != null)) return
        knocking?.cancel()
        knocking = if (!on) null else scope.launch {
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, KNOCK_VOLUME) }.getOrNull() ?: return@launch
            try {
                while (true) {
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP2)
                    delay(KNOCK_EVERY_MS)
                }
            } finally {
                tone.release()
            }
        }
    }

    /** Somebody was brought into the conversation: whoever does not look at the panel is to notice as well. */
    fun joined() {
        scope.launch {
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, KNOCK_VOLUME) }.getOrNull() ?: return@launch
            tone.startTone(ToneGenerator.TONE_PROP_ACK)
            delay(JOINED_MS)
            tone.release()
        }
    }

    private fun open(): Ringtone? = sequenceOf(RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION, RingtoneManager.TYPE_ALARM)
        .mapNotNull { RingtoneManager.getDefaultUri(it) }
        .firstNotNullOfOrNull { uri -> runCatching { RingtoneManager.getRingtone(context, uri) }.getOrNull() }
        ?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            isLooping = true
        }

    private companion object {
        const val KNOCK_VOLUME = 60
        const val KNOCK_EVERY_MS = 4_000L
        const val JOINED_MS = 500L
    }
}
