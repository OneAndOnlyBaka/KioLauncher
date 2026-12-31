// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager

/** Rings with the tablet's own ringtone, as loud as that is set. */
class RingSound(private val context: Context) {
    private var sound: Ringtone? = null

    @Synchronized
    fun ring(on: Boolean) {
        if (on == (sound != null)) return
        sound?.stop()
        sound = if (on) open()?.also { it.play() } else null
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
}
