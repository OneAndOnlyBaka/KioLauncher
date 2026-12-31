// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist.wake

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

/** The expected values come from TensorFlow's own microfrontend in C, fed with the same [sound]. */
class SpeechFeaturesTest {
    /** Four seconds: silence, soft and loud noise, a square wave at full level, bursts, a constant, clipping, a sawtooth. */
    private val sound = run {
        var seed = 1L
        fun noise(loudness: Int): Int {
            seed = (seed * 1_103_515_245 + 12_345) and 0x7FFF_FFFF
            return ((seed shr 8) % (2 * loudness + 1)).toInt() - loudness
        }
        ShortArray(64_000) { i ->
            when (i / 8000) {
                0 -> 0
                1 -> noise(20)
                2 -> noise(3000)
                3 -> if (i / 40 % 2 == 1) 32767 else -32768
                4 -> if (i / 2000 % 2 == 1) noise(300) else 0
                5 -> -32768
                6 -> noise(32767)
                else -> i % 97 * 150 - 7200 + noise(100)
            }.toShort()
        }
    }

    @Test
    fun `every value is the one the models were trained on`() {
        val windows = features(sound, sound.size)
        assertEquals(398, windows.size)
        assertArrayEquals(
            intArrayOf(
                463, 222, 302, 0, 236, 274, 404, 355, 368, 0, 397, 297, 444, 364, 461, 0, 397, 248, 457, 0,
                426, 394, 396, 0, 396, 314, 413, 222, 454, 314, 408, 311, 436, 133, 339, 0, 423, 248, 379, 0,
            ),
            windows[120],
        )
        val all: Int = windows.fold(1) { hash, window -> window.fold(hash) { h, value -> 31 * h + value } }
        assertEquals(-384853232, all)
    }

    @Test
    fun `pieces of any size give the same values`() {
        val whole = features(sound, sound.size)
        val pieces = features(sound, 333)
        assertEquals(whole.size, pieces.size)
        for (i in whole.indices) assertArrayEquals(whole[i], pieces[i])
    }

    @Test
    fun `square roots are rounded`() {
        for (value in listOf(0L, 1L, 2L, 3L, 6L, 7L, 99L, 1L shl 31, 123_456_789_012L, 1L shl 43)) {
            assertEquals(sqrt(value.toDouble()).let { Math.round(it) }, SpeechFeatures.squareRoot(value))
        }
    }

    private fun features(samples: ShortArray, piece: Int): List<IntArray> {
        val features = SpeechFeatures()
        val windows = ArrayList<IntArray>()
        for (at in samples.indices step piece) {
            val part = samples.copyOfRange(at, minOf(at + piece, samples.size))
            features.process(part, part.size) { windows += it.copyOf() }
        }
        return windows
    }

    @Test
    fun `silence is silence in every band`() {
        val windows = features(ShortArray(16_000), 16_000)
        assertEquals(98, windows.size)
        for (window in windows) assertArrayEquals(IntArray(SpeechFeatures.CHANNELS), window)
    }

    @Test
    fun `the loudest sound there is stays within the scale`() {
        for (level in listOf<Short>(Short.MAX_VALUE, Short.MIN_VALUE)) {
            val flat = features(ShortArray(8_000) { level }, 8_000)
            val square = features(ShortArray(8_000) { if (it / 8 % 2 == 0) level else (-(level + 1)).toShort() }, 8_000)
            for (window in flat + square) {
                assertEquals(SpeechFeatures.CHANNELS, window.size)
                assertEquals(true, window.all { it in 0..0xFFFF })
            }
            assertEquals(true, square.any { window -> window.any { it > 0 } })
        }
    }

    @Test
    fun `too little sound for a window gives nothing and is not lost`() {
        val features = SpeechFeatures()
        var windows = 0
        features.process(ShortArray(0), 0) { windows++ }
        features.process(sound, SpeechFeatures.WINDOW - 1) { windows++ }
        assertEquals(0, windows)
        features.process(sound, 1) { windows++ }
        assertEquals(1, windows)
        // From then on one for every step, however the sound is cut up.
        features.process(sound, SpeechFeatures.STEP - 1) { windows++ }
        assertEquals(1, windows)
        features.process(sound, 1 + 3 * SpeechFeatures.STEP) { windows++ }
        assertEquals(5, windows)
        features.process(sound, -5) { windows++ }
        assertEquals(5, windows)
    }

    @Test
    fun `square roots at the ends of the scale`() {
        assertEquals(0xFFFFL, SpeechFeatures.squareRoot(0xFFFF_FFFFL))
        assertEquals(0x1_0000L, SpeechFeatures.squareRoot(0x1_0000_0000L))
        assertEquals(46_341L, SpeechFeatures.squareRoot(Int.MAX_VALUE.toLong()))
        assertEquals(3_037_000_500L, SpeechFeatures.squareRoot(Long.MAX_VALUE))
        for (value in 0L..5_000L) assertEquals("$value", Math.round(sqrt(value.toDouble())), SpeechFeatures.squareRoot(value))
    }

    @Test
    fun `the length of a number in bits`() {
        assertEquals(0, SpeechFeatures.bitLength(0))
        assertEquals(1, SpeechFeatures.bitLength(1))
        assertEquals(15, SpeechFeatures.bitLength(32_767))
        assertEquals(16, SpeechFeatures.bitLength(32_768))
        assertEquals(32, SpeechFeatures.bitLength(-1))
    }
}
