// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.min

private const val THICKET_TIERS = 13
private const val THICKET_SPREAD = 0.13f

/** The share of a fir's height below its lowest branches, where the bare trunk shows. */
private const val BARE_TRUNK = 0.08f

/** A row of firs standing close and still, [low]..[high] of the picture's height tall, their feet at [foot]. */
internal fun DrawScope.thicket(color: Color, seed: Int, firs: Int, low: Float, high: Float, foot: Float, snow: Boolean) {
    val w = size.width
    val h = size.height
    for (i in 0 until firs) {
        val x = (i + 0.1f + 0.8f * chance(seed, 10 + i)) / firs
        val tall = (low + (high - low) * chance(seed, 200 + i)) * h
        val bare = tall * BARE_TRUNK
        if (bare > 0f) drawRect(color, Offset(x * w - tall * 0.012f, foot * h - bare - 1f), Size(tall * 0.024f, bare + 1f))
        fir(color, x * w, foot * h - bare, tall - bare, THICKET_TIERS, THICKET_SPREAD + 0.05f * chance(seed, 400 + i), snow)
    }
}

/**
 * A fir standing at [x] with its foot at [foot]: narrow, with [tiers] drooping tiers of branches
 * that reach [spread] of its height to either side.
 */
internal fun DrawScope.fir(color: Color, x: Float, foot: Float, tall: Float, tiers: Int, spread: Float, snow: Boolean) {
    val half = tall * spread
    val path = Path()
    path.moveTo(x, foot - tall)
    for (i in 1..tiers) {
        val f = i / tiers.toFloat()
        val y = foot - tall * (1f - f)
        path.lineTo(x + half * f, y)
        if (i < tiers) path.lineTo(x + half * f * 0.45f, y - tall * 0.2f / tiers)
    }
    // The lowest boughs hang down at their ends.
    path.lineTo(x, foot - tall * 0.5f / tiers)
    for (i in tiers downTo 1) {
        val f = i / tiers.toFloat()
        val y = foot - tall * (1f - f)
        if (i < tiers) path.lineTo(x - half * f * 0.45f, y - tall * 0.2f / tiers)
        path.lineTo(x - half * f, y)
    }
    path.close()
    drawPath(path, color)
    if (snow) snowOnFir(snowOn(color), x, foot, tall, tiers, half)
}

/** Snow lies on the ends of the boughs and on the top. */
private fun DrawScope.snowOnFir(white: Color, x: Float, foot: Float, tall: Float, tiers: Int, half: Float) {
    val thick = tall * 0.1f / tiers + 1f
    for (i in 1..tiers) {
        val f = i / tiers.toFloat()
        val y = foot - tall * (1f - f)
        for (side in intArrayOf(-1, 1)) {
            val tip = Offset(x + side * half * f, y - thick * 0.4f)
            drawLine(white, tip, Offset(tip.x - side * half * f * 0.3f, tip.y - tall * 0.3f / tiers), thick, StrokeCap.Round)
        }
    }
    drawCircle(white, thick * 0.7f, Offset(x, foot - tall + thick))
}

/** How many firs stand nearest, in front of whoever passes. */
internal const val TRUNKS = 5

/** Where the [i]th of the nearest firs stands, 0..1 across. */
internal fun trunkX(i: Int) = (i + 0.2f + 0.6f * chance(9, i)) / TRUNKS

/** The trunks of the nearest firs, with a dead branch or two low on each. */
internal fun DrawScope.trunks(color: Color, snow: Boolean) {
    val w = size.width
    val h = size.height
    for (i in 0 until TRUNKS) {
        val x = trunkX(i) * w
        val thick = h * (0.022f + 0.016f * chance(19, i))
        val trunk = Path().apply {
            moveTo(x - thick * 1.5f, h)
            lineTo(x - thick * 0.75f, h * 0.9f)
            lineTo(x - thick * 0.5f, 0f)
            lineTo(x + thick * 0.5f, 0f)
            lineTo(x + thick * 0.75f, h * 0.9f)
            lineTo(x + thick * 1.6f, h)
            close()
        }
        drawPath(trunk, color)
        for (k in 0 until 2) {
            val y = h * (0.55f + 0.14f * k + 0.08f * chance(39 + k, i))
            val side = if (chance(49 + k, i) > 0.5f) 1f else -1f
            val tip = Offset(x + side * thick * 2.6f, y - thick * 0.9f)
            if (snow) translate(top = -thick * 0.14f) { drawLine(snowOn(color), Offset(x, y), tip, thick * 0.16f, StrokeCap.Round) }
            drawLine(color, Offset(x, y), tip, thick * 0.16f, StrokeCap.Round)
        }
    }
}

/** The colour of snow lying on something of this [color]: clearly lighter, as snow is. */
internal fun snowOn(color: Color) = Color(min(1f, color.red * 2.4f), min(1f, color.green * 2.4f), min(1f, color.blue * 2.4f))
