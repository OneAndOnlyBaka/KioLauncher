// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist.wake

import java.util.Random

/** Says how likely it is that the wake word has just been spoken. Remembers what it was given before. */
interface WakeWordModel : AutoCloseable {
    /** How many windows of features it takes at once. */
    val windows: Int

    /** [features] holds [windows] times [SpeechFeatures.CHANNELS] values. The result is between 0 and 1. */
    fun probability(features: IntArray): Float
}

/**
 * Listens for one wake word in a continuous recording. Made for one use: once the word was heard,
 * a new detector with a fresh model has to be made, because the old one still remembers it.
 */
class WakeWordDetector(private val model: WakeWordModel, private val cutoff: Float) : AutoCloseable {
    private val features = SpeechFeatures()
    private val pending = IntArray(model.windows * SpeechFeatures.CHANNELS)
    private var filled = 0
    private val recent = FloatArray(AVERAGED)
    private var position = 0
    private val step = ShortArray(SpeechFeatures.STEP)

    init {
        // The model expects to have heard something before, and the noise measurement needs a start.
        // Without this both would take a few seconds, in which words are missed or imagined.
        val random = Random(1)
        repeat(WARM_UP_STEPS) {
            for (i in step.indices) step[i] = (random.nextGaussian() * WARM_UP_LOUDNESS).toInt().toShort()
            features.process(step, step.size, ::take)
        }
        recent.fill(0f)
    }

    /** Takes [count] of the [samples] and returns the index after which the wake word was complete, or -1. */
    fun listen(samples: ShortArray, count: Int = samples.size): Int {
        var at = 0
        while (at < count) {
            val length = minOf(step.size, count - at)
            samples.copyInto(step, 0, at, at + length)
            at += length
            features.process(step, length, ::take)
            if (recent.average() > cutoff) return at
        }
        return -1
    }

    private fun take(window: IntArray) {
        window.copyInto(pending, filled)
        filled += window.size
        if (filled < pending.size) return
        filled = 0
        recent[position] = model.probability(pending)
        position = (position + 1) % recent.size
    }

    override fun close() = model.close()

    private companion object {
        /** A single high value is often a mistake; the word keeps the model sure for a while. */
        const val AVERAGED = 5
        const val WARM_UP_STEPS = 400
        const val WARM_UP_LOUDNESS = 25
    }
}
