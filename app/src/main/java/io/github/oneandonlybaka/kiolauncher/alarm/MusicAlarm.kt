// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import android.content.Context
import android.media.AudioManager
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.assist.HaException
import io.github.oneandonlybaka.kiolauncher.assist.HaSocket
import io.github.oneandonlybaka.kiolauncher.data.HomeAccess
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.music.HaPlayer
import io.github.oneandonlybaka.kiolauncher.player.Squeezelite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

/**
 * Wakes with music: starts the alarm's radio station or playlist on the tablet's own player through
 * Home Assistant and Music Assistant, quietly at first and then louder.
 *
 * It does not trust that chain. Music counts as playing only while the tablet itself has a music
 * stream running and Home Assistant reports the player as playing; not being able to ask counts as
 * not playing. If that is not so [GRACE_SECONDS] after the alarm went off, or stops being so later
 * for that long, [failed] becomes true and the caller rings the alarm tone instead.
 * (The local stream alone is not enough: Squeezelite keeps it open while it plays nothing.)
 */
class MusicAlarm(
    context: Context,
    private val settings: Settings,
    private val secrets: Secrets,
    private val scope: CoroutineScope,
) {
    private val context = context.applicationContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private var job: Job? = null
    private var current: Alarm? = null

    /** Counts the starts, so that an alarm that ends does not speak for the one that began after it. */
    private var run = 0

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed

    /** Music was asked for and not ended yet: the tablet's speaker may be playing it. */
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing

    /** Starts the music of [alarm]. Does nothing if that alarm is already being played. */
    @Synchronized
    fun start(alarm: Alarm) {
        val music = alarm.music ?: return
        if (current?.id == alarm.id && job?.isActive == true) return
        stop()
        current = alarm
        _failed.value = false
        _playing.value = true
        val mine = ++run
        job = scope.launch(Dispatchers.IO) { play(alarm, music) }.also {
            // Only when the player was told to stop, not when that was asked for: until then the music may still sound.
            it.invokeOnCompletion { synchronized(this) { if (run == mine) _playing.value = false } }
        }
    }

    /** Ends the music and puts the volume back to what it was before the alarm. */
    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        current = null
        _failed.value = false
    }

    private suspend fun play(alarm: Alarm, music: AlarmMusic) {
        val playback = Playback(alarm, music)
        // Everything that needs the network runs beside the watch below, which must not wait for it.
        val setup = scope.launch(Dispatchers.IO) { playback.startMusic() }
        try {
            playback.watch(setup)
            // The tone rings now. Stay here until the alarm is answered, so the cleanup below happens then.
            while (true) delay(IDLE_WAIT_MS)
        } finally {
            withContext(NonCancellable) {
                // First, or it would start the music after the player was told to stop.
                setup.cancelAndJoin()
                playback.cleanUp()
            }
        }
    }

    /** One alarm's music: what [startMusic] has reached so far is what [watch] and [cleanUp] go by. */
    private inner class Playback(private val alarm: Alarm, private val music: AlarmMusic) {
        private val started = System.nanoTime()
        @Volatile private var socket: HaSocket? = null
        @Volatile private var player: HaPlayer? = null
        @Volatile private var volumeBefore: Double? = null

        /** The player has been told to play. */
        @Volatile private var asked = false

        /** Home Assistant said at the last look that the player plays. */
        @Volatile private var reported = false

        private fun seconds() = (System.nanoTime() - started) / NANOS_PER_SECOND

        /** Connects, sets the first volume and starts the music, then keeps looking whether it plays. */
        suspend fun startMusic() {
            val target = connectPlayer() ?: return
            val state = awaitAvailable(target)
            if (state?.available != true) {
                Log.d(TAG, "player not available")
                return
            }
            volumeBefore = state.volume
            target.setVolume(level(alarm.musicVolume, 0.0))
            if (music.type == AlarmMusic.PLAYLIST) target.service("media_player", "shuffle_set") { put("shuffle", alarm.shuffle) }
            asked = true
            val ok = target.service("music_assistant", "play_media") {
                put("media_id", music.uri)
                put("media_type", music.type)
                put("enqueue", "replace")
            }
            Log.d(TAG, "play ${music.uri}: $ok")
            // From here on keep asking whether it still plays; no answer means no.
            while (currentCoroutineContext().isActive) {
                reported = target.read()?.playing == true
                delay(POLL_MS)
            }
        }

        /** The tablet's player in Home Assistant; null if none is set or Home Assistant cannot be reached. */
        private suspend fun connectPlayer(): HaPlayer? {
            val config = settings.config.first()
            val entity = config.playerEntity.trim()
            if (!HaPlayer.isEntity(entity)) return null
            Squeezelite.start(context)
            val connection = try {
                HaSocket.connect(HomeAccess.of(config, secrets.haToken.value))
            } catch (e: HaException) {
                Log.d(TAG, "no connection: ${e.failure}")
                return null
            }
            socket = connection
            return HaPlayer(connection, entity).also { player = it }
        }

        /** The player may only just have been started; give Music Assistant a moment to see it. */
        private suspend fun awaitAvailable(target: HaPlayer): HaPlayer.State? {
            var state = target.read()
            while (currentCoroutineContext().isActive && state?.available != true && seconds() < GRACE_SECONDS) {
                delay(SECOND_MS)
                state = target.read()
            }
            return state
        }

        /** Makes the music louder while it plays; returns once it has been silent for too long, with [failed] set. */
        suspend fun watch(setup: Job) {
            var quiet = 0
            var lastLevel = -1.0
            while (true) {
                delay(SECOND_MS)
                if (audio.isMusicActive && reported) quiet = 0 else quiet++
                if (quiet >= GRACE_SECONDS) {
                    Log.d(TAG, "no music after ${seconds().roundToInt()} s: alarm tone instead")
                    _failed.value = true
                    setup.cancel()
                    return
                }
                // Louder step by step, but only once it plays and never against what somebody set by hand.
                val target = player
                if (target != null && asked && quiet == 0) {
                    val wanted = level(alarm.musicVolume, seconds())
                    if (wanted != lastLevel) {
                        lastLevel = wanted
                        scope.launch(Dispatchers.IO) { target.setVolume(wanted) }
                    }
                }
            }
        }

        /** Stops the music, if it was started, and gives the player its volume back. */
        suspend fun cleanUp() {
            val target = player
            if (target != null && asked) {
                withTimeoutOrNull(CLEANUP_TIMEOUT_MS) {
                    target.service("media_player", "media_stop")
                    volumeBefore?.let { target.setVolume(it) }
                }
            }
            socket?.close()
        }
    }

    companion object {
        private const val TAG = "KioMusic"

        /** How long silence is tolerated before the alarm tone takes over. */
        const val GRACE_SECONDS = 15
        const val RAMP_SECONDS = 60
        private const val POLL_MS = 2_000L
        private const val RAMP_STEP_SECONDS = 5
        private const val CLEANUP_TIMEOUT_MS = 6_000L
        private const val SECOND_MS = 1_000L
        private const val IDLE_WAIT_MS = 60_000L
        private const val NANOS_PER_SECOND = 1_000_000_000.0

        /**
         * Volume (0..1) [elapsed] seconds after the alarm went off: from a quarter of the alarm's volume
         * up to all of it within [RAMP_SECONDS], in steps so the player is not flooded with commands.
         */
        fun level(percent: Int, elapsed: Double): Double {
            val full = percent.coerceIn(Alarm.MIN_MUSIC_VOLUME, 100) / 100.0
            val start = maxOf(0.03, full / 4)
            val step = (elapsed.coerceIn(0.0, RAMP_SECONDS.toDouble()) / RAMP_STEP_SECONDS).toInt() * RAMP_STEP_SECONDS
            val value = start + (full - start) * step / RAMP_SECONDS
            return (minOf(full, value) * 100).roundToInt() / 100.0
        }
    }
}
