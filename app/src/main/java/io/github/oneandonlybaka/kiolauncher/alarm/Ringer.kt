// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.alarm

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A selectable alarm sound of the system. */
data class Tone(val title: String, val uri: String)

/**
 * Plays an alarm sound on the alarm stream, looping and getting louder. Whatever happens, it makes
 * a noise: if the chosen sound cannot be played it tries the system's alarm sounds and finally beeps.
 */
class Ringer(context: Context, private val scope: CoroutineScope) {
    private val context = context.applicationContext
    private var player: MediaPlayer? = null
    private var beeper: ToneGenerator? = null
    private var job: Job? = null
    private var current: String? = null

    private val _playing = MutableStateFlow(false)

    /** Whether an alarm or a timer is sounding right now. */
    val playing: StateFlow<Boolean> = _playing

    /** Starts [tone] (empty: default alarm sound). Does nothing if exactly this is already playing. */
    @Synchronized
    fun start(tone: String, rampSeconds: Int = DEFAULT_RAMP_SECONDS) {
        if (current == tone) return
        stop()
        current = tone
        _playing.value = true
        player = candidates(tone).firstNotNullOfOrNull(::open)
        if (player == null) beeper = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull()
        job = scope.launch(Dispatchers.Default) { ramp(rampSeconds) }
    }

    /** The sounds to try, in this order: the chosen one, the system's alarm sounds, then any sound at all. */
    private fun candidates(tone: String): List<Uri> = buildList {
        if (tone.isNotEmpty()) add(Uri.parse(tone))
        RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)?.let(::add)
        tones(context).firstOrNull()?.let { add(Uri.parse(it.uri)) }
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let(::add)
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let(::add)
    }

    /** Raises the volume step by step to full within [rampSeconds], and keeps the beeper beeping. */
    private suspend fun ramp(rampSeconds: Int) {
        var step = 0
        while (currentCoroutineContext().isActive) {
            val volume = if (rampSeconds <= 0) 1f else {
                (START_VOLUME + RAMP_VOLUME * step / (rampSeconds * STEPS_PER_SECOND)).coerceAtMost(1f)
            }
            synchronized(this@Ringer) {
                runCatching { player?.setVolume(volume, volume) }
                if (step % 2 == 0) runCatching { beeper?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, BEEP_MS) }
            }
            step++
            delay(STEP_MS)
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        current = null
        _playing.value = false
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        beeper?.release()
        beeper = null
    }

    private fun open(uri: Uri): MediaPlayer? {
        val candidate = MediaPlayer()
        return runCatching {
            candidate.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            candidate.setDataSource(context, uri)
            candidate.isLooping = true
            candidate.setVolume(START_VOLUME, START_VOLUME)
            candidate.prepare()
            candidate.start()
            candidate
        }.onFailure { candidate.release() }.getOrNull()
    }

    companion object {
        private const val DEFAULT_RAMP_SECONDS = 20
        private const val START_VOLUME = 0.15f

        /** What the ramp adds to [START_VOLUME] to arrive at full volume. */
        private const val RAMP_VOLUME = 0.85f
        private const val STEP_MS = 500L
        private const val STEPS_PER_SECOND = 2f
        private const val BEEP_MS = 400

        /** The alarm sounds installed on the tablet. */
        fun tones(context: Context): List<Tone> = runCatching {
            val manager = RingtoneManager(context).apply { setType(RingtoneManager.TYPE_ALARM) }
            val cursor = manager.cursor
            buildList {
                while (cursor.moveToNext()) {
                    add(Tone(cursor.getString(RingtoneManager.TITLE_COLUMN_INDEX), manager.getRingtoneUri(cursor.position).toString()))
                }
            }
        }.getOrDefault(emptyList())
    }
}
