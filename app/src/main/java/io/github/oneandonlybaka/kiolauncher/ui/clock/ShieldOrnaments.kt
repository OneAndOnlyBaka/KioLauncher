// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * The flowers of the shield clock, painted as the shield painters did: a spray of roses in each
 * corner, and in the arch a bunch of roses with buds and tendrils above a ribbon. Of the shield's
 * tones, [line] is the lightest, [paint] the middle one, [deep] the dark one and [wood] the board's.
 */

/** A spray in each corner of the square board around the dial at [centre]: three leaves, two buds and a rose. */
internal fun DrawScope.cornerSprays(line: Color, paint: Color, wood: Color, deep: Color, centre: Offset, side: Float) {
    for (dx in intArrayOf(-1, 1)) for (dy in intArrayOf(-1, 1)) {
        val at = Offset(centre.x + dx * side * 0.39f, centre.y + dy * side * 0.39f)
        for (turn in floatArrayOf(-58f, 0f, 58f)) leaf(paint, wood, at, corner(dx, dy) + turn, side * 0.085f)
        bud(paint, deep, at, corner(dx, dy) + 180f + 62f, side * 0.075f)
        bud(paint, deep, at, corner(dx, dy) + 180f - 62f, side * 0.075f)
        rose(line, paint, deep, at, side * 0.042f)
    }
}

/**
 * The bunch in the arch of radius [arch] over [middle], without what stands at its [heart]: on
 * either side a tendril, leaves, buds and a rose. They stand further [apart] where the heart needs
 * the room.
 */
internal fun DrawScope.archBunch(line: Color, paint: Color, wood: Color, deep: Color, middle: Float, arch: Float, heart: Offset, apart: Boolean) {
    val top = arch
    for (dx in intArrayOf(-1, 1)) {
        val flank = Offset(middle + dx * arch * (if (apart) 0.64f else 0.36f), top - arch * 0.47f)
        // Tendrils curling outwards, then leaves, buds and the flanking roses.
        val curl = Path().apply {
            moveTo(flank.x, flank.y)
            cubicTo(
                middle + dx * arch * 0.68f, top - arch * 0.7f,
                middle + dx * arch * 0.86f, top - arch * 0.5f,
                middle + dx * arch * 0.76f, top - arch * 0.38f,
            )
            cubicTo(
                middle + dx * arch * 0.7f, top - arch * 0.32f,
                middle + dx * arch * 0.64f, top - arch * 0.4f,
                middle + dx * arch * 0.7f, top - arch * 0.44f,
            )
        }
        drawPath(curl, paint, style = Stroke(arch * 0.014f, cap = StrokeCap.Round))
        leaf(paint, wood, flank, -90f + dx * 60f, arch * 0.2f)
        leaf(paint, wood, flank, -90f + dx * 118f, arch * 0.2f)
        leaf(paint, wood, heart, -90f + dx * 38f, arch * 0.3f)
        bud(paint, deep, flank, -90f + dx * 20f, arch * 0.24f)
        bud(paint, deep, heart, -90f + dx * 14f, arch * 0.32f)
        rose(line, paint, deep, flank, arch * 0.11f)
    }
}

/** The direction, in degrees, from a corner of the board away from the dial. */
private fun corner(dx: Int, dy: Int): Float = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

private fun along(at: Offset, degrees: Float, far: Float, aside: Float = 0f): Offset {
    val a = Math.toRadians(degrees.toDouble())
    return Offset(
        at.x + (cos(a) * far - sin(a) * aside).toFloat(),
        at.y + (sin(a) * far + cos(a) * aside).toFloat(),
    )
}

/** A painted rose seen from above: a wreath of outer petals, a smaller one inside, a dark heart. */
internal fun DrawScope.rose(light: Color, mid: Color, deep: Color, at: Offset, r: Float) {
    for (k in 0 until 6) {
        val petal = along(at, k * 60f, r * 0.62f)
        drawCircle(mid, r * 0.52f, petal)
        drawCircle(deep, r * 0.52f, petal, style = Stroke(r * 0.07f))
    }
    for (k in 0 until 5) {
        val petal = along(at, k * 72f + 30f, r * 0.3f)
        drawCircle(light, r * 0.36f, petal)
        drawCircle(deep, r * 0.36f, petal, style = Stroke(r * 0.06f))
    }
    drawCircle(deep, r * 0.2f, at)
    drawArc(light, 200f, 200f, false, Offset(at.x - r * 0.11f, at.y - r * 0.11f), Size(r * 0.22f, r * 0.22f), style = Stroke(r * 0.05f))
}

/** A pointed leaf growing from [at] in the direction [degrees], with its midrib. */
private fun DrawScope.leaf(color: Color, rib: Color, at: Offset, degrees: Float, long: Float) {
    val tip = along(at, degrees, long)
    val shape = Path().apply {
        moveTo(at.x, at.y)
        val a = along(at, degrees, long * 0.45f, long * 0.3f)
        val b = along(at, degrees, long * 0.45f, -long * 0.3f)
        quadraticTo(a.x, a.y, tip.x, tip.y)
        quadraticTo(b.x, b.y, at.x, at.y)
    }
    drawPath(shape, color)
    drawLine(rib, along(at, degrees, long * 0.2f), along(at, degrees, long * 0.85f), long * 0.035f, StrokeCap.Round)
}

/** A bud on its stalk, growing from [at] in the direction [degrees]. */
private fun DrawScope.bud(color: Color, deep: Color, at: Offset, degrees: Float, long: Float) {
    val neck = along(at, degrees, long * 0.7f, long * 0.08f)
    val stalk = Path().apply {
        moveTo(at.x, at.y)
        val bend = along(at, degrees, long * 0.35f, long * 0.16f)
        quadraticTo(bend.x, bend.y, neck.x, neck.y)
    }
    drawPath(stalk, color, style = Stroke(long * 0.05f, cap = StrokeCap.Round))
    val tip = along(at, degrees, long, long * 0.08f)
    val shape = Path().apply {
        moveTo(neck.x, neck.y)
        val a = along(at, degrees, long * 0.82f, long * 0.24f)
        val b = along(at, degrees, long * 0.82f, -long * 0.08f)
        quadraticTo(a.x, a.y, tip.x, tip.y)
        quadraticTo(b.x, b.y, neck.x, neck.y)
    }
    drawPath(shape, color)
    drawPath(shape, deep, style = Stroke(long * 0.03f))
}
