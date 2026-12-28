// SPDX-License-Identifier: GPL-3.0-or-later
// Translated from code that is Copyright The TensorFlow Authors, Apache-2.0; see THIRD_PARTY_LICENSES.md.
package io.github.oneandonlybaka.kiolauncher.assist.wake

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln1p
import kotlin.math.pow

/**
 * Turns sound (16 kHz, mono, 16 bit) into what the wake word models look at: for every 10 ms, how
 * loud each of [CHANNELS] bands of the speech range was, with steady noise taken out.
 *
 * The models were trained on the output of TensorFlow Lite's "microfrontend" (Apache-2.0), which
 * calculates in whole numbers. This does the same steps with the same rounding, because features
 * that are only similar make the models miss words. [SpeechFeaturesTest] compares with the original.
 */
class SpeechFeatures {
    private val input = ShortArray(WINDOW)
    private var used = 0
    private val windowed = IntArray(WINDOW)
    private val fft = FixedFft()
    private val bank = MelBank()
    private val noise = LongArray(CHANNELS)
    private val gain = NoiseGain()
    private val bands = LongArray(CHANNELS)

    /**
     * Takes [count] samples from [samples] and calls [onFeatures] for every window that became
     * full, always with the same array.
     */
    inline fun process(samples: ShortArray, count: Int, onFeatures: (IntArray) -> Unit) {
        var at = 0
        while (at < count) {
            at += fill(samples, at, count)
            if (windowFull()) onFeatures(next())
        }
    }

    @PublishedApi
    internal fun fill(samples: ShortArray, from: Int, until: Int): Int {
        val taken = minOf(WINDOW - used, until - from)
        samples.copyInto(input, used, from, from + taken)
        used += taken
        return taken
    }

    @PublishedApi
    internal fun windowFull() = used == WINDOW

    private val result = IntArray(CHANNELS)

    /** The features of the full window, which then moves on by one step. */
    @PublishedApi
    internal fun next(): IntArray {
        var loudest = 0
        for (i in 0 until WINDOW) {
            val value = (input[i] * HANN[i]) shr WINDOW_BITS
            windowed[i] = value
            // Cut to 16 bits like the original, where the lowest value has no positive counterpart.
            loudest = maxOf(loudest, abs(value).toShort().toInt())
        }
        input.copyInto(input, 0, STEP, WINDOW)
        used -= STEP

        // Scaled up as far as it goes, so that the transform loses as little as possible.
        val shift = SAMPLE_BITS - bitLength(loudest)
        bank.accumulate(fft.energy(windowed, shift), bands)
        for (i in 0 until CHANNELS) {
            val loud = squareRoot(bands[i]) shr shift
            result[i] = logarithm(gain.apply(withoutNoise(i, loud), noise[i]))
        }
        return result
    }

    /** Follows the steady part of band [i] and takes it off [signal], down to a small rest. */
    private fun withoutNoise(i: Int, signal: Long): Long {
        val smoothing = if (i and 1 == 0) EVEN_SMOOTHING else ODD_SMOOTHING
        val scaled = (signal shl NOISE_SMOOTHING_BITS) and UINT
        val estimate = ((scaled * smoothing + noise[i] * ((1L shl NOISE_BITS) - smoothing)) ushr NOISE_BITS) and UINT
        noise[i] = estimate
        val rest = (signal * MIN_SIGNAL_LEFT) ushr NOISE_BITS
        return maxOf((scaled - minOf(estimate, scaled)) ushr NOISE_SMOOTHING_BITS, rest)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHANNELS = 40
        const val WINDOW = 30 * SAMPLE_RATE / 1000
        const val STEP = 10 * SAMPLE_RATE / 1000

        internal const val UINT = 0xFFFF_FFFFL
        private const val SAMPLE_BITS = 15
        private const val WINDOW_BITS = 12
        private const val NOISE_BITS = 14
        internal const val NOISE_SMOOTHING_BITS = 10
        private const val EVEN_SMOOTHING = (0.025 * (1 shl NOISE_BITS)).toLong()
        private const val ODD_SMOOTHING = (0.06 * (1 shl NOISE_BITS)).toLong()
        private const val MIN_SIGNAL_LEFT = (0.05 * (1 shl NOISE_BITS)).toLong()

        private val HANN = IntArray(WINDOW) { i ->
            val turn = (Math.PI * 2.0 / WINDOW.toFloat()).toFloat()
            val value = (0.5 - 0.5 * kotlin.math.cos(turn * (i + 0.5))).toFloat()
            floor(value * (1 shl WINDOW_BITS) + 0.5).toInt()
        }

        internal fun bitLength(value: Int) = Int.SIZE_BITS - value.countLeadingZeroBits()

        /** The rounded square root, bit by bit; exact for whole numbers where a `Double` is not. */
        internal fun squareRoot(value: Long): Long {
            if (value == 0L) return 0
            var number = value
            var root = 0L
            var bit = 1L shl ((Long.SIZE_BITS - 1 - number.countLeadingZeroBits()) and 1.inv())
            while (bit != 0L) {
                if (number >= root + bit) {
                    number -= root + bit
                    root = (root shr 1) + bit
                } else {
                    root = root shr 1
                }
                bit = bit shr 2
            }
            val largest = if (value ushr Int.SIZE_BITS == 0L) 0xFFFFL else UINT
            return if (number > root && root != largest) root + 1 else root
        }

        private const val LOG_BITS = 16
        private const val LOG_SEGMENT_BITS = 7
        private const val LOG_OUTPUT_BITS = 6
        private const val LOG_ROUND = 1L shl (LOG_BITS - 1)

        /** The natural logarithm of 2 with 16 bits behind the point. */
        private const val LN_2 = 45_426L

        /** What the transform and the filter bank have scaled the signal down by. */
        internal const val CORRECTION_BITS = 3

        /** The natural logarithm of [signal] with six bits behind the point; 0 for silence. */
        private fun logarithm(signal: Long): Int {
            val value = (signal shl CORRECTION_BITS) and UINT
            if (value <= 1) return 0
            val whole = Long.SIZE_BITS - 1 - value.countLeadingZeroBits()
            val above = value - (1L shl whole)
            val part = (if (whole < LOG_BITS) above shl (LOG_BITS - whole) else above shr (whole - LOG_BITS)).toInt()
            val segment = part shr (LOG_BITS - LOG_SEGMENT_BITS)
            val low = LOG_CURVE[segment]
            val inside = part - (segment shl (LOG_BITS - LOG_SEGMENT_BITS))
            val fraction = part + low + (((LOG_CURVE[segment + 1] - low) * inside) shr LOG_BITS)
            val log2 = (whole.toLong() shl LOG_BITS) + fraction
            val natural = (LN_2 * log2 + LOG_ROUND) ushr LOG_BITS
            return minOf(((natural shl LOG_OUTPUT_BITS) + LOG_ROUND) ushr LOG_BITS, 0xFFFFL).toInt()
        }

        /** How far log2(1 + x) lies above x, for 128 steps of x from 0 to 1, with 16 bits behind the point. */
        private val LOG_CURVE = intArrayOf(
            0, 224, 442, 654, 861, 1063, 1259, 1450, 1636, 1817, 1992, 2163, 2329, 2490, 2646, 2797, 2944, 3087, 3224, 3358,
            3487, 3611, 3732, 3848, 3960, 4068, 4172, 4272, 4368, 4460, 4549, 4633, 4714, 4791, 4864, 4934, 5001, 5063, 5123,
            5178, 5231, 5280, 5326, 5368, 5408, 5444, 5477, 5507, 5533, 5557, 5578, 5595, 5610, 5622, 5631, 5637, 5640, 5641,
            5638, 5633, 5626, 5615, 5602, 5586, 5568, 5547, 5524, 5498, 5470, 5439, 5406, 5370, 5332, 5291, 5249, 5203, 5156,
            5106, 5054, 5000, 4944, 4885, 4825, 4762, 4697, 4630, 4561, 4490, 4416, 4341, 4264, 4184, 4103, 4020, 3935, 3848,
            3759, 3668, 3575, 3481, 3384, 3286, 3186, 3084, 2981, 2875, 2768, 2659, 2549, 2437, 2323, 2207, 2090, 1971, 1851,
            1729, 1605, 1480, 1353, 1224, 1094, 963, 830, 695, 559, 421, 282, 142, 0, 0,
        )
    }
}

/** Overlapping triangular filters, evenly spaced as the ear hears pitch, that sum up the spectrum in bands. */
private class MelBank {
    /** For each line of the spectrum: the band whose rising side it is on, and its weight there. */
    private val first: Int
    private val bandOf: IntArray
    private val rising: IntArray
    private val falling: IntArray

    init {
        val centres = FloatArray(BANDS)
        val low = mel(LOWEST_HZ)
        val spacing = (mel(HIGHEST_HZ) - low) / BANDS.toFloat()
        for (i in 0 until BANDS) centres[i] = low + spacing * (i + 1)

        first = (1.5 + LOWEST_HZ / HZ_PER_LINE).toInt()
        val lines = ArrayList<Triple<Int, Int, Int>>()
        var line = first
        for (band in 0 until BANDS) {
            val before = if (band == 0) low else centres[band - 1]
            while (mel(line * HZ_PER_LINE) <= centres[band]) {
                val weight = (centres[band] - mel(line * HZ_PER_LINE)) / (centres[band] - before)
                lines += Triple(band, quantize(weight.toDouble()), quantize(1.0 - weight))
                line++
            }
        }
        bandOf = IntArray(lines.size) { lines[it].first }
        falling = IntArray(lines.size) { lines[it].second }
        rising = IntArray(lines.size) { lines[it].third }
    }

    /** Sums the [energy] of the spectrum's lines up into [out]. */
    fun accumulate(energy: IntArray, out: LongArray) {
        out.fill(0)
        for (i in bandOf.indices) {
            val value = energy[first + i].toLong()
            // The falling side of a band is the rising side of the next. The very first belongs to none.
            val band = bandOf[i]
            if (band > 0) out[band - 1] += value * falling[i]
            if (band < SpeechFeatures.CHANNELS) out[band] += value * rising[i]
        }
    }

    private fun mel(hz: Float): Float = (1127.0 * ln1p(hz / 700.0)).toFloat()

    private fun quantize(weight: Double) = floor(weight * (1 shl WEIGHT_BITS) + 0.5).toInt()

    private companion object {
        const val BANDS = SpeechFeatures.CHANNELS + 1
        const val WEIGHT_BITS = 12
        const val LOWEST_HZ = 125f
        const val HIGHEST_HZ = 7500f
        const val HZ_PER_LINE = SpeechFeatures.SAMPLE_RATE / 512f
    }
}

/** Turns bands with much steady noise down, so that a voice counts the same in a loud and in a quiet room. */
private class NoiseGain {
    /** The gain as a parabola for each power of two of the noise: its start and two coefficients. */
    private val start = IntArray(BITS + 1)
    private val linear = IntArray(BITS + 1)
    private val square = IntArray(BITS + 1)
    private val smallest = intArrayOf(gainAt(0), gainAt(1), 0)

    init {
        for (bits in 2..BITS) {
            val from = 1L shl (bits - 1)
            val y0 = gainAt(from)
            val middle = gainAt(from + (from shr 1)) - y0
            val end = gainAt(if (bits == BITS) from + (from - 1) else 2 * from) - y0
            start[bits] = y0
            linear[bits] = (4 * middle - end).toShort().toInt()
            square[bits] = (end - (4 * middle - end)).toShort().toInt()
        }
        smallest[2] = start[2]
    }

    fun apply(signal: Long, noise: Long): Long {
        val ratio = ((signal * (gain(noise).toLong() and SpeechFeatures.UINT)) ushr RATIO_SHIFT) and SpeechFeatures.UINT
        // A soft knee: small values are squared, larger ones only moved.
        return if (ratio < (2L shl RATIO_BITS)) {
            ((ratio * ratio) and SpeechFeatures.UINT) ushr (2 + 2 * RATIO_BITS - OUTPUT_BITS)
        } else {
            (ratio ushr (RATIO_BITS - OUTPUT_BITS)) - (1L shl OUTPUT_BITS)
        }
    }

    private fun gain(noise: Long): Int {
        if (noise <= 2) return smallest[noise.toInt()]
        val bits = Long.SIZE_BITS - noise.countLeadingZeroBits()
        val part = ((if (bits < 11) noise shl (11 - bits) else noise ushr (bits - 11)) and 0x3FF).toInt()
        val slope = ((square[bits] * part) shr 5) + (linear[bits] shl 5)
        return (((slope * part + (1 shl 14)) shr 15) + start[bits]).toShort().toInt()
    }

    private fun gainAt(noise: Long): Int {
        val level = noise.toFloat() / (1L shl (SpeechFeatures.NOISE_SMOOTHING_BITS - SpeechFeatures.CORRECTION_BITS)).toFloat()
        val gain = (1L shl GAIN_BITS).toFloat() * (level + OFFSET).toDouble().pow(-STRENGTH.toDouble()).toFloat()
        return if (gain > Short.MAX_VALUE) Short.MAX_VALUE.toInt() else (gain + 0.5f).toInt()
    }

    private companion object {
        const val BITS = 32
        const val STRENGTH = 0.95f
        const val OFFSET = 80f
        const val GAIN_BITS = 21
        const val RATIO_BITS = 12
        const val OUTPUT_BITS = 6
        const val RATIO_SHIFT = GAIN_BITS - SpeechFeatures.CORRECTION_BITS - RATIO_BITS
    }
}
