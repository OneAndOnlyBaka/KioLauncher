// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One sign of the dial's lettering: how wide it is (in heights) and its strokes in a box one wide and one high. */
private class Glyph(val wide: Float, vararg val strokes: FloatArray, val dots: FloatArray = FloatArray(0))

private val RING = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 0f, 0f)
private val UMLAUT = floatArrayOf(0.25f, -0.24f, 0.75f, -0.24f)
private val SMALL_UMLAUT = floatArrayOf(0.22f, 0.1f, 0.78f, 0.1f)

/** Where the small letters begin, counted from the top of a capital. */
private const val X = 0.32f

/**
 * The lettering of the dial: wide, square signs with rounded corners, drawn as strokes. Figures,
 * capital and small letters and the marks a date, a temperature or a short line need.
 */
private val GLYPHS: Map<Char, Glyph> = mapOf(
    '0' to Glyph(0.82f, RING),
    '1' to Glyph(0.45f, floatArrayOf(0f, 0.22f, 0.8f, 0f, 0.8f, 1f)),
    '2' to Glyph(0.82f, floatArrayOf(0f, 0f, 1f, 0f, 1f, 0.5f, 0f, 0.5f, 0f, 1f, 1f, 1f)),
    '3' to Glyph(0.82f, floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), floatArrayOf(0.3f, 0.5f, 1f, 0.5f)),
    '4' to Glyph(0.82f, floatArrayOf(0.1f, 0f, 0f, 0.62f, 1f, 0.62f), floatArrayOf(0.72f, 0.1f, 0.72f, 1f)),
    '5' to Glyph(0.82f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 0.5f, 1f, 0.5f, 1f, 1f, 0f, 1f)),
    '6' to Glyph(0.82f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.5f, 0f, 0.5f)),
    '7' to Glyph(0.82f, floatArrayOf(0f, 0f, 1f, 0f, 0.4f, 1f)),
    '8' to Glyph(0.82f, RING, floatArrayOf(0f, 0.5f, 1f, 0.5f)),
    '9' to Glyph(0.82f, floatArrayOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f, 0f, 0.5f, 1f, 0.5f)),
    'A' to Glyph(0.82f, floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 1f, 1f), floatArrayOf(0f, 0.55f, 1f, 0.55f)),
    'B' to Glyph(0.82f, floatArrayOf(0f, 1f, 0f, 0f, 0.85f, 0f, 0.85f, 0.5f, 0f, 0.5f), floatArrayOf(0.85f, 0.5f, 1f, 0.5f, 1f, 1f, 0f, 1f)),
    'C' to Glyph(0.78f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f)),
    'D' to Glyph(0.82f, floatArrayOf(0f, 0f, 0.75f, 0f, 1f, 0.3f, 1f, 0.7f, 0.75f, 1f, 0f, 1f, 0f, 0f)),
    'E' to Glyph(0.74f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f), floatArrayOf(0f, 0.5f, 0.8f, 0.5f)),
    'F' to Glyph(0.72f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f), floatArrayOf(0f, 0.5f, 0.8f, 0.5f)),
    'G' to Glyph(0.82f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0.5f, 0.5f, 0.5f)),
    'H' to Glyph(0.82f, floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(1f, 0f, 1f, 1f), floatArrayOf(0f, 0.5f, 1f, 0.5f)),
    'I' to Glyph(0.08f, floatArrayOf(0.5f, 0f, 0.5f, 1f)),
    'J' to Glyph(0.7f, floatArrayOf(1f, 0f, 1f, 1f, 0f, 1f, 0f, 0.65f)),
    'K' to Glyph(0.78f, floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(1f, 0f, 0f, 0.5f, 1f, 1f)),
    'L' to Glyph(0.7f, floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)),
    'M' to Glyph(1f, floatArrayOf(0f, 1f, 0f, 0f, 0.5f, 0.6f, 1f, 0f, 1f, 1f)),
    'N' to Glyph(0.82f, floatArrayOf(0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)),
    'O' to Glyph(0.82f, RING),
    'P' to Glyph(0.8f, floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 1f, 0.55f, 0f, 0.55f)),
    'Q' to Glyph(0.82f, RING, floatArrayOf(0.6f, 0.7f, 1.05f, 1.12f)),
    'R' to Glyph(0.8f, floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 1f, 0.55f, 0f, 0.55f), floatArrayOf(0.5f, 0.55f, 1f, 1f)),
    'S' to Glyph(0.82f, floatArrayOf(1f, 0f, 0f, 0f, 0f, 0.5f, 1f, 0.5f, 1f, 1f, 0f, 1f)),
    'T' to Glyph(0.8f, floatArrayOf(0f, 0f, 1f, 0f), floatArrayOf(0.5f, 0f, 0.5f, 1f)),
    'U' to Glyph(0.82f, floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)),
    'V' to Glyph(0.82f, floatArrayOf(0f, 0f, 0.5f, 1f, 1f, 0f)),
    'W' to Glyph(1.1f, floatArrayOf(0f, 0f, 0.25f, 1f, 0.5f, 0.4f, 0.75f, 1f, 1f, 0f)),
    'X' to Glyph(0.8f, floatArrayOf(0f, 0f, 1f, 1f), floatArrayOf(1f, 0f, 0f, 1f)),
    'Y' to Glyph(0.8f, floatArrayOf(0f, 0f, 0.5f, 0.5f, 1f, 0f), floatArrayOf(0.5f, 0.5f, 0.5f, 1f)),
    'Z' to Glyph(0.8f, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)),
    'Ä' to Glyph(0.82f, floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 1f, 1f), floatArrayOf(0f, 0.55f, 1f, 0.55f), dots = UMLAUT),
    'Ö' to Glyph(0.82f, RING, dots = UMLAUT),
    'Ü' to Glyph(0.82f, floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f), dots = UMLAUT),
    // Small letters: as high as two thirds of a capital, with ascenders to the top and
    // descenders below the line.
    'a' to Glyph(0.66f, floatArrayOf(0f, X, 1f, X, 1f, 1f, 0f, 1f, 0f, 0.66f, 1f, 0.66f)),
    'b' to Glyph(0.66f, floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, X, 0f, X)),
    'c' to Glyph(0.6f, floatArrayOf(1f, X, 0f, X, 0f, 1f, 1f, 1f)),
    'd' to Glyph(0.66f, floatArrayOf(1f, 0f, 1f, 1f, 0f, 1f, 0f, X, 1f, X)),
    'e' to Glyph(0.66f, floatArrayOf(0f, 0.66f, 1f, 0.66f, 1f, X, 0f, X, 0f, 1f, 1f, 1f)),
    'f' to Glyph(0.46f, floatArrayOf(1f, 0f, 0.4f, 0f, 0.4f, 1f), floatArrayOf(0f, X, 1f, X)),
    'g' to Glyph(0.66f, floatArrayOf(1f, 1f, 0f, 1f, 0f, X, 1f, X, 1f, 1.3f, 0f, 1.3f)),
    'h' to Glyph(0.66f, floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(0f, X, 1f, X, 1f, 1f)),
    'i' to Glyph(0.08f, floatArrayOf(0.5f, X, 0.5f, 1f), dots = floatArrayOf(0.5f, 0.1f)),
    'j' to Glyph(0.3f, floatArrayOf(0.75f, X, 0.75f, 1.3f, 0f, 1.3f), dots = floatArrayOf(0.75f, 0.1f)),
    'k' to Glyph(0.62f, floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(1f, X, 0f, 0.66f, 1f, 1f)),
    'l' to Glyph(0.08f, floatArrayOf(0.5f, 0f, 0.5f, 1f)),
    'm' to Glyph(1f, floatArrayOf(0f, 1f, 0f, X, 1f, X, 1f, 1f), floatArrayOf(0.5f, X, 0.5f, 1f)),
    'n' to Glyph(0.66f, floatArrayOf(0f, 1f, 0f, X, 1f, X, 1f, 1f)),
    'o' to Glyph(0.66f, floatArrayOf(0f, X, 1f, X, 1f, 1f, 0f, 1f, 0f, X)),
    'p' to Glyph(0.66f, floatArrayOf(0f, 1.3f, 0f, X, 1f, X, 1f, 1f, 0f, 1f)),
    'q' to Glyph(0.66f, floatArrayOf(1f, 1.3f, 1f, X, 0f, X, 0f, 1f, 1f, 1f)),
    'r' to Glyph(0.46f, floatArrayOf(0f, 1f, 0f, X, 1f, X)),
    's' to Glyph(0.62f, floatArrayOf(1f, X, 0f, X, 0f, 0.66f, 1f, 0.66f, 1f, 1f, 0f, 1f)),
    't' to Glyph(0.48f, floatArrayOf(0.35f, 0.05f, 0.35f, 1f, 1f, 1f), floatArrayOf(0f, X, 1f, X)),
    'u' to Glyph(0.66f, floatArrayOf(0f, X, 0f, 1f, 1f, 1f, 1f, X)),
    'v' to Glyph(0.66f, floatArrayOf(0f, X, 0.5f, 1f, 1f, X)),
    'w' to Glyph(0.96f, floatArrayOf(0f, X, 0.25f, 1f, 0.5f, 0.55f, 0.75f, 1f, 1f, X)),
    'x' to Glyph(0.62f, floatArrayOf(0f, X, 1f, 1f), floatArrayOf(1f, X, 0f, 1f)),
    'y' to Glyph(0.66f, floatArrayOf(0f, X, 0f, 1f, 1f, 1f), floatArrayOf(1f, X, 1f, 1.3f, 0f, 1.3f)),
    'z' to Glyph(0.62f, floatArrayOf(0f, X, 1f, X, 0f, 1f, 1f, 1f)),
    'ä' to Glyph(0.66f, floatArrayOf(0f, X, 1f, X, 1f, 1f, 0f, 1f, 0f, 0.66f, 1f, 0.66f), dots = SMALL_UMLAUT),
    'ö' to Glyph(0.66f, floatArrayOf(0f, X, 1f, X, 1f, 1f, 0f, 1f, 0f, X), dots = SMALL_UMLAUT),
    'ü' to Glyph(0.66f, floatArrayOf(0f, X, 0f, 1f, 1f, 1f, 1f, X), dots = SMALL_UMLAUT),
    'ß' to Glyph(0.74f, floatArrayOf(0f, 1f, 0f, 0f, 0.88f, 0f, 0.88f, 0.45f, 0.4f, 0.45f), floatArrayOf(0.4f, 0.45f, 1f, 0.45f, 1f, 1f, 0.4f, 1f)),
    '(' to Glyph(0.26f, floatArrayOf(1f, -0.05f, 0.1f, 0.2f, 0.1f, 0.9f, 1f, 1.15f)),
    ')' to Glyph(0.26f, floatArrayOf(0f, -0.05f, 0.9f, 0.2f, 0.9f, 0.9f, 0f, 1.15f)),
    '+' to Glyph(0.55f, floatArrayOf(0f, 0.6f, 1f, 0.6f), floatArrayOf(0.5f, 0.32f, 0.5f, 0.88f)),
    '!' to Glyph(0.08f, floatArrayOf(0.5f, 0f, 0.5f, 0.68f), dots = floatArrayOf(0.5f, 0.92f)),
    '?' to Glyph(0.6f, floatArrayOf(0f, 0f, 1f, 0f, 1f, 0.45f, 0.5f, 0.45f, 0.5f, 0.68f), dots = floatArrayOf(0.5f, 0.92f)),
    '\'' to Glyph(0.08f, floatArrayOf(0.5f, 0f, 0.5f, 0.25f)),
    '%' to Glyph(0.86f, floatArrayOf(0.1f, 1f, 0.9f, 0f), floatArrayOf(0f, 0f, 0.3f, 0f, 0.3f, 0.3f, 0f, 0.3f, 0f, 0f), floatArrayOf(0.7f, 0.7f, 1f, 0.7f, 1f, 1f, 0.7f, 1f, 0.7f, 0.7f)),
    '.' to Glyph(0.08f, dots = floatArrayOf(0.5f, 0.92f)),
    ',' to Glyph(0.14f, floatArrayOf(0.8f, 0.9f, 0.2f, 1.22f)),
    ':' to Glyph(0.08f, dots = floatArrayOf(0.5f, 0.3f, 0.5f, 0.8f)),
    '-' to Glyph(0.5f, floatArrayOf(0f, 0.5f, 1f, 0.5f)),
    '–' to Glyph(0.7f, floatArrayOf(0f, 0.5f, 1f, 0.5f)),
    '/' to Glyph(0.55f, floatArrayOf(0f, 1f, 1f, 0f)),
    '°' to Glyph(0.36f, floatArrayOf(0f, 0f, 1f, 0f, 1f, 0.36f, 0f, 0.36f, 0f, 0f)),
    ' ' to Glyph(0.3f),
)

/** The gap between two signs, in heights of a sign. */
private const val SPACING = 0.24f

/** The text as the lettering can write it: the capital sharp s, which it has not, written out. */
private fun lettered(text: String): String = text.replace("ẞ", "SS")

/** Whether every sign of [text] can be written in the dial's lettering. */
internal fun letterable(text: String): Boolean = text.isNotBlank() && lettered(text).all { it in GLYPHS }

/** How wide [text] comes out, in heights of a sign. */
internal fun letteredWidth(text: String): Float {
    val signs = lettered(text)
    return signs.sumOf { (GLYPHS[it]?.wide ?: 0f).toDouble() }.toFloat() + SPACING * (signs.length - 1)
}

/** Writes [text] in the dial's lettering, [high] tall, its left upper corner at [at]. */
internal fun DrawScope.letter(color: Color, text: String, at: Offset, high: Float, weight: Float = 0.2f) {
    val pen = Stroke(high * weight, cap = StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = PathEffect.cornerPathEffect(high * 0.16f))
    var x = at.x
    for (sign in lettered(text)) {
        val glyph = GLYPHS[sign] ?: continue
        val wide = glyph.wide * high
        for (stroke in glyph.strokes) drawPath(penned(stroke, x, at.y, wide, high), color, style = pen)
        for (k in glyph.dots.indices step 2) {
            val side = high * weight
            drawRect(color, Offset(x + glyph.dots[k] * wide - side / 2, at.y + glyph.dots[k + 1] * high - side / 2), Size(side, side))
        }
        x += wide + SPACING * high
    }
}

/** One [stroke] of a sign as the pen goes, in a box [wide] by [high] with its left upper corner at [x], [y]. */
private fun penned(stroke: FloatArray, x: Float, y: Float, wide: Float, high: Float): Path {
    val path = Path()
    for (k in stroke.indices step 2) {
        val px = x + stroke[k] * wide
        val py = y + stroke[k + 1] * high
        // A stroke that comes back to where it began is a ring, closed without a seam.
        val back = k > 0 && stroke[k] == stroke[0] && stroke[k + 1] == stroke[1]
        if (k == 0) path.moveTo(px, py) else if (back) path.close() else path.lineTo(px, py)
    }
    return path
}

/** A line of the lettering is this many heights of a sign high, and its signs begin this far down. */
private const val LINE_HEIGHT = 1.7f
private const val ROOM_ABOVE = 0.3f

/**
 * A line in the dial's lettering, as high as [high] allows and never wider than [room]: it is
 * made smaller until it fits on one line. Use only for a text that is [letterable].
 */
@Composable
fun DialLabel(text: String, color: Color, high: Dp, room: Dp, modifier: Modifier = Modifier) {
    val units = letteredWidth(text)
    val tall = if (units * high.value > room.value) (room.value / units).dp else high
    // Room above for the dots of an umlaut and below for the tails of g, p and y. The strokes
    // are a little thinner than on the dial, so the small letters stay open.
    Canvas(modifier.size(tall * units, tall * LINE_HEIGHT)) {
        val sign = size.height / LINE_HEIGHT
        letter(color, text, Offset(0f, sign * ROOM_ABOVE), sign, weight = 0.16f)
    }
}
