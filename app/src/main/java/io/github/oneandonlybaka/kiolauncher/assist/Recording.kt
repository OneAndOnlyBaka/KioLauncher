// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * The microphone (16 kHz, mono, 16 bit) from now until [close]. What nobody has taken yet waits in
 * memory for a few seconds, so that a sentence begun right after the wake word is still complete
 * when the connection to Home Assistant stands.
 */
internal class Recording(context: Context, scope: CoroutineScope, private val echoCancel: Boolean) {
    private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val prepared = File(context.getExternalFilesDir(null), "assist-test.pcm").takeIf { debuggable && it.canRead() }
    private val waiting = Channel<ByteArray>(WAITING_CHUNKS, BufferOverflow.DROP_OLDEST)

    /** The sound in pieces of whole samples. Ends when the microphone fails or the recording is closed. */
    val chunks: ReceiveChannel<ByteArray> get() = waiting

    private val job = scope.launch(Dispatchers.IO) {
        try {
            if (prepared != null) replay(prepared) else record()
        } finally {
            waiting.close()
        }
    }

    /** Returns once the microphone is free again. */
    suspend fun close() = withContext(NonCancellable) {
        job.cancelAndJoin()
        waiting.cancel()
    }

    /** Debug builds only: a prepared recording instead of the microphone, at natural speed, then silence. */
    private suspend fun replay(file: File) = file.inputStream().use { input ->
        while (currentCoroutineContext().isActive) {
            val chunk = ByteArray(CHUNK_BYTES)
            input.read(chunk)
            waiting.send(chunk)
            delay(CHUNK_BYTES * 1000L / (SAMPLE_RATE * BYTES_PER_SAMPLE))
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun record() {
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = AudioRecord(
            // The communication source is the one devices run their echo canceller on.
            if (echoCancel) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, CHUNK_BYTES * 4),
        )
        val canceller = if (echoCancel && AcousticEchoCanceler.isAvailable()) {
            runCatching { AcousticEchoCanceler.create(recorder.audioSessionId)?.also { it.enabled = true } }.getOrNull()
        } else null
        Log.d(TAG, "microphone: echo cancelling wanted=$echoCancel active=${canceller?.enabled == true}")
        val level = if (debuggable) LevelMeter() else null
        try {
            // Throws or records nothing if another app holds the microphone; whoever listens sees the end.
            runCatching { recorder.startRecording() }.onFailure { return }
            while (currentCoroutineContext().isActive) {
                val chunk = ByteArray(CHUNK_BYTES)
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) break
                level?.add(chunk, read)
                waiting.send(if (read == chunk.size) chunk else chunk.copyOf(read))
            }
        } finally {
            runCatching { recorder.stop() }
            canceller?.release()
            recorder.release()
        }
    }

    /** Debug builds only: logs how loud the microphone signal is, every ten seconds. */
    private class LevelMeter {
        private var sum = 0.0
        private var samples = 0

        fun add(data: ByteArray, length: Int) {
            for (i in 0 until length / BYTES_PER_SAMPLE) {
                val sample = data.sample(i)
                sum += sample.toDouble() * sample
                samples++
            }
            if (samples >= SAMPLE_RATE * LEVEL_SECONDS) {
                val rms = sqrt(sum / samples)
                Log.d(TAG, "level %.1f dBFS".format(Locale.ROOT, 20 * log10(maxOf(rms, 1.0) / FULL_SCALE)))
                sum = 0.0
                samples = 0
            }
        }
    }

    companion object {
        private const val TAG = "KioAssist"
        const val SAMPLE_RATE = 16_000
        const val BYTES_PER_SAMPLE = 2
        private const val CHUNK_BYTES = 2048

        /** About ten seconds. */
        private const val WAITING_CHUNKS = 160

        /** The largest value of a 16 bit sample, which is 0 dBFS. */
        private const val FULL_SCALE = 32768
        private const val LEVEL_SECONDS = 10
    }
}

/** The 16 bit sample number [index], low byte first. */
internal fun ByteArray.sample(index: Int): Short =
    ((this[2 * index].toInt() and 0xff) or (this[2 * index + 1].toInt() shl 8)).toShort()
