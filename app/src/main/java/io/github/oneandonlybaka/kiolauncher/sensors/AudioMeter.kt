// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sensors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.Visualizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Whether the tablet is playing music right now.
 *
 * Android tells which apps hold a media stream open, but some players (Squeezelite among them)
 * keep theirs open while silent. So while a stream is open the level of what actually goes to the
 * speaker is measured as well. Android only allows that measurement to apps that may use the
 * microphone, although the microphone is not involved; without that permission the open stream
 * alone decides.
 */
class AudioMeter(
    context: Context,
    private val scope: CoroutineScope,
    private val sink: (Boolean) -> Unit,
) {
    private val context = context.applicationContext
    private val audio = this.context.getSystemService(AudioManager::class.java)

    fun start() {
        scope.launch {
            var meter: Visualizer? = null
            var lastSound = 0L
            val measurement = Visualizer.MeasurementPeakRms()
            try {
                while (isActive) {
                    val open = streamOpen(audio.activePlaybackConfigurations)
                    if (!open) {
                        meter?.release()
                        meter = null
                        sink(false)
                    } else {
                        if (meter == null && canMeasure) meter = openMeter()
                        val current = meter
                        if (current == null) {
                            sink(true)
                        } else {
                            val now = System.nanoTime() / NANOS_PER_MS
                            val heard = runCatching {
                                current.getMeasurementPeakRms(measurement) == Visualizer.SUCCESS && measurement.mPeak > SILENCE_MB
                            }.getOrDefault(false)
                            if (heard) lastSound = now
                            // Short pauses between tracks do not count as silence.
                            sink(heard || now - lastSound < QUIET_MS)
                        }
                    }
                    delay(POLL_MS)
                }
            } finally {
                meter?.release()
            }
        }
    }

    /** Measures the level of everything the tablet plays (output mix); null if Android does not let it. */
    private fun openMeter(): Visualizer? = runCatching {
        Visualizer(OUTPUT_MIX).apply {
            measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
            enabled = true
        }
    }.getOrNull()

    private val canMeasure: Boolean
        get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun streamOpen(configs: List<AudioPlaybackConfiguration>) = configs.any {
        it.audioAttributes.usage == AudioAttributes.USAGE_MEDIA || it.audioAttributes.usage == AudioAttributes.USAGE_UNKNOWN
    }

    private companion object {
        const val POLL_MS = 2_000L
        const val QUIET_MS = 6_000L
        const val NANOS_PER_MS = 1_000_000

        /** The audio session that stands for the sum of all that is played. */
        const val OUTPUT_MIX = 0

        /** Peak level below which the output counts as silent, in millibel (-9600 is digital silence). */
        const val SILENCE_MB = -7000
    }
}
