// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.sin

private const val FLOOR = 0.94f
private const val FLOOR_SWELL = 0.012f
private const val FLOOR_SEED = 37

/** Height of the ground at [x] (0..1 across), as a share of the picture's height from the top. */
private fun groundY(x: Float, base: Float, swell: Float, seed: Int): Float {
    val a = chance(seed, 1) * 6f
    val b = chance(seed, 2) * 6f
    return base - swell * (0.6f * sin(x * 4.2f + a) + 0.4f * sin(x * 9.7f + b))
}

/** Height of the forest floor at [x] (0..1 across), as a share of the picture's height from the top. */
internal fun floorY(x: Float): Float = groundY(x, FLOOR, FLOOR_SWELL, FLOOR_SEED)

/** The forest floor, slightly uneven. */
internal fun DrawScope.forestFloor(color: Color) {
    val w = size.width
    val h = size.height
    val ground = Path().apply {
        moveTo(0f, h)
        for (i in 0..60) lineTo(i / 60f * w, floorY(i / 60f) * h)
        lineTo(w, h)
        close()
    }
    drawPath(ground, color)
}

/** What lies on the forest floor behind whoever passes: boulders, a fallen trunk, a stump. */
internal fun DrawScope.litter(color: Color, snow: Boolean) {
    val w = size.width
    val h = size.height
    boulder(color, 0.19f * w, floorY(0.19f) * h, h * 0.13f, h * 0.055f, snow)
    boulder(color, 0.235f * w, floorY(0.235f) * h, h * 0.07f, h * 0.03f, snow)
    boulder(color, 0.83f * w, floorY(0.83f) * h, h * 0.10f, h * 0.045f, snow)
    fallenTrunk(color, 0.52f * w, floorY(0.52f) * h, snow)
    stump(color, 0.36f * w, floorY(0.36f) * h, h * 0.035f, snow)
}

/** A fallen trunk with the stubs of its branches, its thick end at [x0], [y0]. */
private fun DrawScope.fallenTrunk(color: Color, x0: Float, y0: Float, snow: Boolean) {
    val long = size.height * 0.42f
    val thick = size.height * 0.026f
    val trunk = Path().apply {
        moveTo(x0, y0 + thick * 0.3f)
        lineTo(x0, y0 - thick * 0.9f)
        lineTo(x0 + long, y0 - thick * 1.5f)
        lineTo(x0 + long, y0 + thick * 0.3f)
        close()
    }
    if (snow) translate(top = -thick * 0.35f) { drawPath(trunk, snowOn(color)) }
    drawPath(trunk, color)
    drawCircle(color, thick * 0.62f, Offset(x0, y0 - thick * 0.3f))
    for (i in 0 until 3) {
        val x = x0 + long * (0.3f + 0.25f * i)
        drawLine(color, Offset(x, y0 - thick), Offset(x + thick * 0.8f, y0 - thick * (2.6f - 0.4f * i)), thick * 0.28f, StrokeCap.Round)
    }
}

/** A stump, splintered where the tree broke. */
private fun DrawScope.stump(color: Color, sx: Float, sy: Float, s: Float, snow: Boolean) {
    val stump = Path().apply {
        moveTo(sx - s * 0.75f, sy + s * 0.2f)
        lineTo(sx - s * 0.5f, sy - s * 0.9f)
        lineTo(sx - s * 0.25f, sy - s * 1.5f)
        lineTo(sx - s * 0.05f, sy - s * 1.0f)
        lineTo(sx + s * 0.2f, sy - s * 1.25f)
        lineTo(sx + s * 0.5f, sy - s * 0.9f)
        lineTo(sx + s * 0.8f, sy + s * 0.2f)
        close()
    }
    if (snow) translate(top = -s * 0.3f) { drawPath(stump, snowOn(color)) }
    drawPath(stump, color)
}

/** Height of the moss in front at [x] (0..1 across), as a share of the picture's height from the top. */
internal fun mossY(x: Float) = 0.972f - 0.010f * sin(x * 23f + 1f) - 0.006f * sin(x * 57f + 2f)

/** The cushions of moss along the lower edge; [w] and [h] are the size of the whole picture. */
internal fun DrawScope.moss(color: Color, w: Float, h: Float) {
    val moss = Path().apply {
        moveTo(0f, h)
        for (i in 0..120) lineTo(i / 120f * w, mossY(i / 120f) * h)
        lineTo(w, h)
        close()
    }
    drawPath(moss, color)
}

/** The mushrooms in the moss in front; [w] and [h] are the size of the whole picture. */
internal fun DrawScope.mushrooms(color: Color, w: Float, h: Float) {
    fun ground(x: Float) = mossY(x) * h
    // Mushrooms, a shade lighter so they show among the ferns: fly agarics, a cep, chanterelles.
    val pale = Color(color.red * 1.5f, color.green * 1.5f, color.blue * 1.5f)
    for (i in 0 until 7) {
        val x = (i + 0.25f + 0.5f * chance(71, i)) / 7f
        val tall = h * (0.036f + 0.022f * chance(73, i))
        when (i % 3) {
            0 -> {
                flyAgaric(pale, x * w, ground(x), tall)
                flyAgaric(pale, x * w + tall * 0.9f, ground(x), tall * 0.6f)
            }
            1 -> cep(pale, x * w, ground(x), tall * 0.8f)
            else -> for (k in 0 until 3) chanterelle(pale, x * w + (k - 1) * tall * 0.55f, ground(x), tall * (0.5f - 0.08f * k))
        }
    }
}

/** A fern: fronds arching out from one point. */
internal fun DrawScope.fern(color: Color, x: Float, y: Float, tall: Float) {
    for (k in -3..3) {
        val reach = sin(k * 0.4f) * tall
        val path = Path().apply {
            moveTo(x, y)
            quadraticTo(x + reach * 0.45f, y - tall * 1.05f, x + reach * 1.25f, y - tall * (0.8f - 0.09f * k * k))
        }
        drawPath(path, color, style = Stroke(width = tall * 0.11f, cap = StrokeCap.Round))
    }
}

/** A boulder, rounded by the weather and a little lopsided. */
private fun DrawScope.boulder(color: Color, x: Float, y: Float, wide: Float, tall: Float, snow: Boolean) {
    val path = Path().apply {
        moveTo(x - wide * 0.5f, y + tall * 0.25f)
        cubicTo(x - wide * 0.52f, y - tall * 0.9f, x - wide * 0.15f, y - tall * 1.1f, x + wide * 0.12f, y - tall * 0.92f)
        cubicTo(x + wide * 0.42f, y - tall * 0.78f, x + wide * 0.56f, y - tall * 0.25f, x + wide * 0.5f, y + tall * 0.25f)
        close()
    }
    if (snow) translate(top = -tall * 0.16f) { drawPath(path, snowOn(color)) }
    drawPath(path, color)
}

/** A fly agaric: a slim stem with a ring under a wide, domed cap. */
private fun DrawScope.flyAgaric(color: Color, x: Float, y: Float, tall: Float) {
    drawLine(color, Offset(x, y + 1f), Offset(x, y - tall * 0.7f), tall * 0.16f)
    drawLine(color, Offset(x - tall * 0.16f, y - tall * 0.5f), Offset(x + tall * 0.16f, y - tall * 0.5f), tall * 0.07f, StrokeCap.Round)
    drawArc(color, 180f, 180f, true, Offset(x - tall * 0.55f, y - tall), Size(tall * 1.1f, tall * 0.8f))
}

/** A cep: a stout, bulging stem under a thick round cap. */
private fun DrawScope.cep(color: Color, x: Float, y: Float, tall: Float) {
    drawOval(color, Offset(x - tall * 0.28f, y - tall * 0.7f), Size(tall * 0.56f, tall * 0.9f))
    drawArc(color, 180f, 180f, true, Offset(x - tall * 0.6f, y - tall * 1.05f), Size(tall * 1.2f, tall * 0.85f))
}

/** A chanterelle: a funnel that widens upwards. */
private fun DrawScope.chanterelle(color: Color, x: Float, y: Float, tall: Float) {
    val path = Path().apply {
        moveTo(x - tall * 0.1f, y + 1f)
        lineTo(x - tall * 0.5f, y - tall * 0.95f)
        quadraticTo(x, y - tall * 0.75f, x + tall * 0.5f, y - tall)
        lineTo(x + tall * 0.1f, y + 1f)
        close()
    }
    drawPath(path, color)
}
