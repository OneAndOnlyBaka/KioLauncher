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

    @Test
    fun `no sound and half a piece are listened to without a word`() {
        val model = Model()
        val detector = detector(model)
        val before = model.calls
        assertEquals(-1, detector.listen(ShortArray(0)))
        assertEquals(-1, detector.listen(loud, 0))
        assertEquals(-1, detector.listen(loud, -3))
        assertEquals(before, model.calls)
        // Only as much as is said to be there: the rest of the array is old sound.
        assertEquals(-1, detector.listen(loud, 480))
        assertEquals(before + 1, model.calls)
    }

    @Test
    fun `the end of the word lies within what was given`() {
        val detector = detector(Model())
        val end = detector.listen(loud, 9_000)
        assertTrue("$end", end in 1..9_000)
    }

    @Test
    fun `a model that is never sure hears nothing however loud it is`() {
        val model = Model(sure = 0)
        val detector = detector(model)
        repeat(5) { assertEquals(-1, detector.listen(loud)) }
        assertTrue(model.loud > 0)
    }

    @Test
    fun `closing it closes the model`() {
        var closed = 0
        val model = object : WakeWordModel {
            override val windows = 1
            override fun probability(features: IntArray) = 0f
            override fun close() { closed++ }
        }
        WakeWordDetector(model, 0.5f).close()
        assertEquals(1, closed)
    }

    @Test
    fun `every wake word has an id of its own and a sensible cutoff`() {
        assertEquals(WakeWord.entries.size, WakeWord.entries.map { it.id }.toSet().size)
        for (word in WakeWord.entries) {
            assertEquals(word.name, word.phrase != null, word.onDevice)
            assertTrue(word.name, word.cutoff > 0.5f && word.cutoff <= 1f)
            assertTrue(word.name, Regex("[a-z_]+").matches(word.id))
        }
    }
}
