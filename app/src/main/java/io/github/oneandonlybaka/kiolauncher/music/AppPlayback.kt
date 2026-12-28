// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import io.github.oneandonlybaka.kiolauncher.device.KioNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

/**
 * What other apps on the tablet play, from Android's media sessions. Android shows them only to an
 * app that has notification access; without it there is simply nothing.
 */
class AppPlayback(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(this.context, KioNotificationListener::class.java)
    private val handler = Handler(Looper.getMainLooper())

    /** Touched on the main thread only, where Android also reports the changes. */
    private var controllers = emptyList<MediaController>()

    /** Follows the sessions only while somebody collects this. */
    val all: Flow<List<Playback>> = callbackFlow {
        var ended = false
        fun report() {
            trySend(controllers.mapNotNull { runCatching { describe(it) }.getOrNull() })
        }
        val changes = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) = report()
            override fun onMetadataChanged(metadata: MediaMetadata?) = report()
        }
        fun follow(sessions: List<MediaController>) {
            if (ended) return
            controllers.forEach { it.unregisterCallback(changes) }
            controllers = sessions
            controllers.forEach { it.registerCallback(changes, handler) }
            report()
        }
        val sessions = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
        try {
            manager.addOnActiveSessionsChangedListener(sessions, listener, handler)
            follow(manager.getActiveSessions(listener))
        } catch (e: SecurityException) {
            // No notification access.
            follow(emptyList())
        }
        awaitClose {
            ended = true
            manager.removeOnActiveSessionsChangedListener(sessions)
            controllers.forEach { it.unregisterCallback(changes) }
            controllers = emptyList()
        }
    }.flowOn(Dispatchers.Main.immediate)

    fun send(id: String, command: PlaybackCommand) {
        press(controllers.firstOrNull { idOf(it) == id } ?: return, command)
    }

    private fun idOf(controller: MediaController) = "app:${controller.packageName}:${controller.sessionToken.hashCode()}"

    private fun describe(controller: MediaController): Playback? {
        val state = controller.playbackState ?: return null
        val playing = isPlaying(state.state) ?: return null
        val metadata = controller.metadata
        val app = appName(controller.packageName)
        return Playback(
            id = idOf(controller),
            title = metadata.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE).ifEmpty { Playback.clean(app) },
            artist = metadata.text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            source = Playback.clean(app),
            playing = playing,
            commands = commands(state.actions),
        )
    }

    private fun MediaMetadata?.text(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key -> this?.getText(key)?.let(Playback::clean)?.takeIf { it.isNotEmpty() } }.orEmpty()

    private fun appName(packageName: String): String = runCatching {
        val packages = context.packageManager
        packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    companion object {
        /**
         * Sent as the button of a headset would be: some players take that from anyone, but ignore the
         * session's own controls unless they know the app that uses them.
         */
        fun press(controller: MediaController, command: PlaybackCommand) {
            val key = when (command) {
                PlaybackCommand.Play -> KeyEvent.KEYCODE_MEDIA_PLAY
                PlaybackCommand.Pause -> KeyEvent.KEYCODE_MEDIA_PAUSE
                PlaybackCommand.Next -> KeyEvent.KEYCODE_MEDIA_NEXT
                PlaybackCommand.Previous -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            }
            controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        }

        /** Whether a session in this state plays; null if it is neither playing nor paused. */
        fun isPlaying(state: Int): Boolean? = when (state) {
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
            PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            -> true
            PlaybackState.STATE_PAUSED -> false
            else -> null
        }

        /** What a session says it can do, from the bits of [PlaybackState.getActions]. */
        fun commands(actions: Long): Set<PlaybackCommand> = buildSet {
            fun can(action: Long) = actions and action != 0L
            if (can(PlaybackState.ACTION_PLAY) || can(PlaybackState.ACTION_PLAY_PAUSE)) add(PlaybackCommand.Play)
            if (can(PlaybackState.ACTION_PAUSE) || can(PlaybackState.ACTION_PLAY_PAUSE)) add(PlaybackCommand.Pause)
            if (can(PlaybackState.ACTION_SKIP_TO_NEXT)) add(PlaybackCommand.Next)
            if (can(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) add(PlaybackCommand.Previous)
        }
    }
}
