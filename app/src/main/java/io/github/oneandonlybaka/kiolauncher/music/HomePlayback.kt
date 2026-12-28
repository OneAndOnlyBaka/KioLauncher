// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.music

import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaFailure
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.assist.HaTemplate
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/**
 * What the tablet's own player plays. Squeezelite tells Android neither title nor state, so Home
 * Assistant is asked, which also takes the commands.
 */
class HomePlayback(settings: Settings, secrets: Secrets, private val scope: CoroutineScope) {
    private data class Source(val entity: String, val home: HomeAccess)

    @Volatile
    private var player: HaPlayer? = null

    /** Connected to Home Assistant only while somebody collects this. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val current: Flow<Playback?> = combine(settings.config, secrets.haToken) { config, token ->
        val entity = config.playerEntity.trim()
        if (HaPlayer.isEntity(entity) && token.isNotBlank()) Source(entity, HomeAccess.of(config, token)) else null
    }
        .distinctUntilChanged()
        .flatMapLatest { source -> if (source == null) flowOf(null) else watch(source) }
        .flowOn(Dispatchers.IO)
        .onStart { emit(null) }

    private fun watch(source: Source): Flow<Playback?> = channelFlow {
        while (isActive) {
            try {
                val socket = HaSocket.connect(source.home)
                try {
                    player = HaPlayer(socket, source.entity)
                    HaTemplate.watch(socket, template(source.entity)) { trySend(parse(it)) }
                } finally {
                    player = null
                    socket.close()
                }
            } catch (e: HaException) {
                // Not reachable: there is nothing to show until it is. A refused token stays refused,
                // and Home Assistant may ban a tablet that keeps trying.
                if (e.failure == HaFailure.BadToken) {
                    send(null)
                    awaitCancellation()
                }
            }
            send(null)
            delay(RETRY_MS)
        }
    }

    fun send(command: PlaybackCommand) {
        val target = player ?: return
        val service = when (command) {
            PlaybackCommand.Play -> "media_play"
            PlaybackCommand.Pause -> "media_pause"
            PlaybackCommand.Next -> "media_next_track"
            PlaybackCommand.Previous -> "media_previous_track"
        }
        scope.launch(Dispatchers.IO) { runCatching { target.service("media_player", service) } }
    }

    companion object {
        const val ID = "home"
        private const val RETRY_MS = 5_000L
        private const val FIELDS = 5

        // Bits of a media player's supported_features in Home Assistant.
        private const val FEATURE_PAUSE = 1
        private const val FEATURE_PREVIOUS = 16
        private const val FEATURE_NEXT = 32
        private const val FEATURE_PLAY = 16384

        private fun template(entity: String) = listOf("media_title", "media_artist", "friendly_name", "supported_features")
            .joinToString(prefix = "{{ [states('$entity'), ", postfix = "] | to_json }}") { "state_attr('$entity', '$it')" }

        /** The player as rendered by [template]; null unless it plays or is paused. */
        fun parse(result: JsonElement): Playback? {
            val (state, title, artist, name, features) = HaTemplate.texts(result, FIELDS) ?: return null
            val playing = when (state) {
                "playing", "buffering" -> true
                "paused" -> false
                else -> return null
            }
            val bits = features.toIntOrNull() ?: 0
            return Playback(
                id = ID,
                title = Playback.clean(title).ifEmpty { Playback.clean(name) },
                artist = Playback.clean(NowPlaying.knownArtist(artist)),
                source = Playback.clean(name),
                playing = playing,
                commands = buildSet {
                    if (bits and FEATURE_PLAY != 0) add(PlaybackCommand.Play)
                    if (bits and FEATURE_PAUSE != 0) add(PlaybackCommand.Pause)
                    if (bits and FEATURE_NEXT != 0) add(PlaybackCommand.Next)
                    if (bits and FEATURE_PREVIOUS != 0) add(PlaybackCommand.Previous)
                },
            )
        }
    }
}
