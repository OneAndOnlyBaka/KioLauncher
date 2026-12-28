// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.photos

import java.io.IOException
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Tells what a place on earth is called, from a list that is part of the launcher: nobody has to be
 * asked, and so nobody learns where a photo was taken. scripts/place_names.py makes the list. It is
 * read anew each time, which takes a moment but keeps no memory.
 */
class PlaceNames(private val open: (String) -> InputStream) {
    /** The town or village at or near the given place, in [language] where it has a name of its own there; null far from any. */
    fun near(latitude: Double, longitude: Double, language: String): String? = try {
        nearest(latitude, longitude)?.let { line -> translated(line, language) ?: open("names.txt").bufferedReader().useLines { it.elementAtOrNull(line) } }
    } catch (e: IOException) {
        null
    }

    /** The line of the place whose edge is nearest: a photo from the outskirts of a city does not belong to the village next to it. */
    private fun nearest(latitude: Double, longitude: Double): Int? {
        val kmPerDegreeEast = KM_PER_DEGREE * cos(Math.toRadians(latitude))
        var best = -1
        var bestKm = MAX_KM
        val block = ByteArray(RECORD * BLOCK_RECORDS)
        open("places.bin").use { data ->
            var line = 0
            while (true) {
                val length = data.fill(block)
                for (at in 0..length - RECORD step RECORD) {
                    val up = (block.degrees(at, HALF_CIRCLE) - latitude) * KM_PER_DEGREE
                    val reach = (block[at + REACH].toInt() and 0xFF) / QUARTERS
                    // Most are ruled out by this alone.
                    if (abs(up) - reach < bestKm) {
                        var turn = abs(block.degrees(at + EAST, CIRCLE) - longitude)
                        if (turn > HALF_CIRCLE) turn = CIRCLE - turn
                        val across = turn * kmPerDegreeEast
                        val km = sqrt(up * up + across * across) - reach
                        if (km < bestKm) {
                            bestKm = km
                            best = line
                        }
                    }
                    line++
                }
                if (length < block.size) break
            }
        }
        return best.takeIf { it >= 0 }
    }

    private fun translated(line: Int, language: String): String? {
        val names = try { open("names-$language.txt") } catch (e: IOException) { return null }
        val start = "$line\t"
        return names.bufferedReader().useLines { lines -> lines.firstOrNull { it.startsWith(start) } }?.substring(start.length)
    }

    /** Reads on until [block] is full or there is no more. */
    private fun InputStream.fill(block: ByteArray): Int {
        var length = 0
        while (length < block.size) {
            val read = read(block, length, block.size - length)
            if (read < 0) break
            length += read
        }
        return length
    }

    private fun ByteArray.degrees(at: Int, whole: Double): Double {
        val steps = (this[at].toInt() and 0xFF shl 16) or (this[at + 1].toInt() and 0xFF shl 8) or (this[at + 2].toInt() and 0xFF)
        return steps * whole / STEPS - whole / 2
    }

    private companion object {
        const val KM_PER_DEGREE = 111.2
        const val CIRCLE = 360.0
        const val HALF_CIRCLE = 180.0
        const val STEPS = 1 shl 24
        const val QUARTERS = 4.0

        /** Latitude and longitude take three bytes each, the reach one. */
        const val RECORD = 7
        const val EAST = 3
        const val REACH = 6
        const val BLOCK_RECORDS = 8 * 1024

        /** Farther than this from the edge of any place its name would say little, on the open sea for example. */
        const val MAX_KM = 15.0
    }
}
