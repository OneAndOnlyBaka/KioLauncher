// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.assist.MusicDuck
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import kotlinx.coroutines.flow.first

/**
 * Makes room for a call: other apps are asked to stop their sound (Android's audio focus), and the
 * tablet's own music player, which does not listen to that, is turned down through Home Assistant
 * as it is for the voice assistant. Afterwards both are given back.
 */
class CallQuiet(private val context: Context, private val settings: Settings, private val secrets: Secrets) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .build()
    private var socket: HaSocket? = null
    private var duck: MusicDuck? = null

    /** Call when a call begins to ring or to be dialled. */
    suspend fun begin() {
        audio.requestAudioFocus(focus)
        val config = settings.config.first()
        val entity = config.playerEntity.trim()
        val token = secrets.haToken.value
        if (entity.isEmpty() || token.isEmpty()) return
        // Without Home Assistant the call goes on all the same, only the music stays as loud as it was.
        val opened = runCatching { HaSocket.connect(HomeAccess.of(config, token)) }.getOrNull() ?: return
        socket = opened
        duck = MusicDuck(HaPlayer(opened, entity)).also { runCatching { it.lower() } }
    }

    /** Call when the call is over. */
    suspend fun end() {
        audio.abandonAudioFocusRequest(focus)
        runCatching { duck?.restore() }
        runCatching { socket?.close() }
        duck = null
        socket = null
    }
}
