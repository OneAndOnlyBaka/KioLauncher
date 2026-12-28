// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.assist.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordDetectorTest {
    /** Is sure while the sound is loud, and for as many calls as [sure] says. */
    private class Model(private val sure: Int = Int.MAX_VALUE) : WakeWordModel {
        override val windows = 3
        var calls = 0
        var loud = 0

        /** Off until the detector has warmed up. */
        var awake = false

        override fun probability(features: IntArray): Float {
            assertEquals(windows * SpeechFeatures.CHANNELS, features.size)
            calls++
            if (!awake || features.average() < LOUD) return 0f
            loud++
            return if (loud <= sure) 1f else 0f
        }

        override fun close() = Unit
    }

    private val quiet = ShortArray(16_000)
    private val loud = ShortArray(16_000) { if (it / 20 % 2 == 0) 8000 else -8000 }

    private fun detector(model: Model) = WakeWordDetector(model, 0.95f).also { model.awake = true }

    @Test
    fun `the word counts once the model stays sure`() {
        val model = Model()
        val detector = detector(model)
        assertEquals(-1, detector.listen(quiet))
        assertEquals(0, model.loud)
        val end = detector.listen(loud)
        assertEquals(5, model.loud)
        // Five steps of 30 ms, give or take the window that is still being filled.
        assertTrue("$end", end in 5 * 480 - 480..5 * 480 + 480)
    }

    @Test
    fun `a short moment of certainty is not enough`() {
        val detector = detector(Model(sure = 4))
        assertEquals(-1, detector.listen(loud))
    }

    @Test
    fun `pieces of any size give the same result`() {
        val whole = detector(Model()).listen(loud)
        val detector = detector(Model())
        var at = 0
        while (true) {
            val piece = loud.copyOfRange(at, at + 70)
            if (detector.listen(piece) >= 0) break
            at += piece.size
        }
        assertTrue("$whole $at", whole in at..at + 160)
    }

    @Test
    fun `it has already heard something before the first sound`() {
        val model = Model()
        WakeWordDetector(model, 0.95f)
        assertTrue(model.calls > 100)
    }

    private companion object {
        const val LOUD = 200
    }
}
