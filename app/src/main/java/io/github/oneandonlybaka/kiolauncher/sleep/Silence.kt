// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sleep

import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.KioNotificationListener
import io.github.oneandonlybaka.kiolauncher.music.AppPlayback
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import io.github.oneandonlybaka.kiolauncher.music.PlaybackCommand
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Stops everything that plays on the tablet, music and films alike. No single way reaches all
 * players, so it goes several: the audio focus is taken from whoever has it, which most apps answer
 * by pausing, apps with a media session are told to pause (needs notification access), and the
 * tablet's own player is stopped through Home Assistant.
 */
class Silence(context: Context, private val settings: Settings, private val secrets: Secrets) {
    private val context = context.applicationContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, KioNotificationListener::class.java)

    /** @param player whether the tablet's own player is to stop as well; not while it wakes somebody. */
    suspend fun fall(player: Boolean) = withContext(Dispatchers.Default) {
        coroutineScope {
            if (player) launch(Dispatchers.IO) { if (!stopThroughHome()) Squeezelite.stop(context) }
            takeFocus()
            playing().forEach { runCatching { AppPlayback.press(it, PlaybackCommand.Pause) } }
            // Some do not listen to the key, and a few not to a pause.
            delay(AGAIN_MS)
            playing().forEach { runCatching { it.transportControls.pause() } }
            delay(AGAIN_MS)
            playing().forEach { runCatching { it.transportControls.stop() } }
        }
    }

    /** Asked for as if something were to play for good: whoever loses the focus that way does not go on by itself. */
    private fun takeFocus() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes).build()
        runCatching {
            audio.requestAudioFocus(request)
            audio.abandonAudioFocusRequest(request)
        }
    }

    /** What plays on this tablet itself, not on a television an app only controls. */
    private fun playing(): List<MediaController> =
        // Without notification access this throws.
        runCatching { sessions.getActiveSessions(listener) }.getOrDefault(emptyList()).filter {
            it.packageName != Squeezelite.PACKAGE &&
                it.playbackState?.let { state -> AppPlayback.isPlaying(state.state) } == true &&
                it.playbackInfo?.playbackType != MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        }

    /** False if Home Assistant could not be asked; whether the player plays is then not known. */
    private suspend fun stopThroughHome(): Boolean {
        val config = settings.config.first()
        val entity = config.playerEntity.trim()
        if (!HaPlayer.isEntity(entity) || secrets.haToken.value.isEmpty()) return false
        val socket = try {
            HaSocket.connect(HomeAccess.of(config, secrets.haToken.value))
        } catch (_: HaException) {
            return false
        }
        return try {
            val player = HaPlayer(socket, entity)
            val state = player.read()
            when {
                state == null || !state.available -> false
                state.playing || state.state == BUFFERING -> player.service("media_player", "media_stop")
                else -> true
            }
        } finally {
            socket.close()
        }
    }

    private companion object {
        const val AGAIN_MS = 1_500L
        const val BUFFERING = "buffering"
    }
}
