// SPDX-License-Identifier: GPL-3.0-or-later
// Translated from code that is Copyright 2003-2010 Mark Borgerding, BSD-3-Clause; see THIRD_PARTY_LICENSES.md.
package io.github.oneandonlybaka.kiolauncher.assist.wake

import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The spectrum of 512 real samples in 16 bit whole numbers. Gives the same values, rounding
 * included, as KISS FFT (BSD-3-Clause), on whose output the wake word models were trained.
 */
internal class FixedFft {
    private val inRe = IntArray(HALF)
    private val inIm = IntArray(HALF)
    private val re = IntArray(HALF)
    private val im = IntArray(HALF)
    private val energy = IntArray(HALF + 1)

    /** The squared strength of each line of the spectrum of [samples] times 2^[shift], filled up with silence. */
    fun energy(samples: IntArray, shift: Int): IntArray {
        for (i in 0 until HALF) {
            // The even samples as real, the odd ones as imaginary part: half the work.
            inRe[i] = sample(samples, 2 * i, shift)
            inIm[i] = sample(samples, 2 * i + 1, shift)
        }
        transform(0, 0, 1, HALF)

        val dcRe = scaled(re[0], 2)
        val dcIm = scaled(im[0], 2)
        energy[0] = squared(short(dcRe + dcIm), 0)
        energy[HALF] = squared(short(dcRe - dcIm), 0)
        for (k in 1..HALF / 2) separate(k)
        return energy
    }

    private fun sample(samples: IntArray, i: Int, shift: Int) = if (i < samples.size) short(samples[i] shl shift) else 0

    /** Tells the lines [k] and 256 - [k] of the even and the odd samples apart and joins them. */
    private fun separate(k: Int) {
        val aRe = scaled(re[k], 2)
        val aIm = scaled(im[k], 2)
        val bRe = scaled(re[HALF - k], 2)
        val bIm = scaled(short(-im[HALF - k]), 2)
        val sumRe = short(aRe + bRe)
        val sumIm = short(aIm + bIm)
        val difRe = short(aRe - bRe)
        val difIm = short(aIm - bIm)
        val turnedRe = rounded(difRe * SPLIT_RE[k - 1] - difIm * SPLIT_IM[k - 1])
        val turnedIm = rounded(difRe * SPLIT_IM[k - 1] + difIm * SPLIT_RE[k - 1])
        energy[k] = squared(short((sumRe + turnedRe) shr 1), short((sumIm + turnedIm) shr 1))
        energy[HALF - k] = squared(short((sumRe - turnedRe) shr 1), short((turnedIm - sumIm) shr 1))
    }

    /** Transforms [size] values, [stride] apart in the input from [from], into the output at [to]. */
    private fun transform(to: Int, from: Int, stride: Int, size: Int) {
        val quarter = size / 4
        for (i in 0 until 4) {
            if (quarter == 1) {
                re[to + i] = inRe[from + i * stride]
                im[to + i] = inIm[from + i * stride]
            } else {
                transform(to + i * quarter, from + i * stride, stride * 4, quarter)
            }
        }
        for (i in 0 until quarter) butterfly(to + i, quarter, i * stride)
    }

    private fun butterfly(at: Int, step: Int, turn: Int) {
        val b = at + step
        val c = b + step
        val d = c + step
        val aRe = scaled(re[at], 4)
        val aIm = scaled(im[at], 4)
        val bRe = turnedRe(b, turn)
        val bIm = turnedIm(b, turn)
        val cRe = turnedRe(c, 2 * turn)
        val cIm = turnedIm(c, 2 * turn)
        val dRe = turnedRe(d, 3 * turn)
        val dIm = turnedIm(d, 3 * turn)

        val difRe = short(aRe - cRe)
        val difIm = short(aIm - cIm)
        val sumRe = short(aRe + cRe)
        val sumIm = short(aIm + cIm)
        val oddRe = short(bRe + dRe)
        val oddIm = short(bIm + dIm)
        val crossRe = short(bRe - dRe)
        val crossIm = short(bIm - dIm)
        re[at] = short(sumRe + oddRe)
        im[at] = short(sumIm + oddIm)
        re[c] = short(sumRe - oddRe)
        im[c] = short(sumIm - oddIm)
        re[b] = short(difRe + crossIm)
        im[b] = short(difIm - crossRe)
        re[d] = short(difRe - crossIm)
        im[d] = short(difIm + crossRe)
    }

    private fun turnedRe(i: Int, turn: Int) = rounded(scaled(re[i], 4) * TURN_RE[turn] - scaled(im[i], 4) * TURN_IM[turn])
    private fun turnedIm(i: Int, turn: Int) = rounded(scaled(re[i], 4) * TURN_IM[turn] + scaled(im[i], 4) * TURN_RE[turn])

    private companion object {
        const val HALF = 256
        const val FRACTION_BITS = 15
        const val ONE = 32767

        fun short(value: Int) = value.toShort().toInt()
        fun rounded(value: Int) = short((value + (1 shl (FRACTION_BITS - 1))) shr FRACTION_BITS)
        fun scaled(value: Int, divisor: Int) = rounded(value * (ONE / divisor))
        fun squared(re: Int, im: Int) = re * re + im * im
        fun fixed(value: Double) = floor(0.5 + ONE * value).toInt()

        val TURN_RE = IntArray(HALF) { fixed(cos(-2 * Math.PI * it / HALF)) }
        val TURN_IM = IntArray(HALF) { fixed(sin(-2 * Math.PI * it / HALF)) }
        val SPLIT_RE = IntArray(HALF / 2) { fixed(cos(-Math.PI * ((it + 1.0) / HALF + 0.5))) }
        val SPLIT_IM = IntArray(HALF / 2) { fixed(sin(-Math.PI * ((it + 1.0) / HALF + 0.5))) }
    }
}
