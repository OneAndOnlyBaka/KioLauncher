// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * A part of the wood that is drawn once and kept. The wind does not have it drawn anew, it only
 * turns the kept picture about [pivot]: by the angle whose tangent is [lean] times the wind (a
 * tree whose top the wind moves by that share of its height), plus [nod] times the wind in
 * radians (a fern). With both at nothing it stands still.
 */
internal class Piece(
    val left: Int,
    val top: Int,
    val wide: Int,
    val high: Int,
    val pivot: Offset,
    val x: Float,
    val lean: Float,
    val nod: Float,
    val draw: DrawScope.() -> Unit,
) {
    /** Where it lies on the sheet. */
    var sheet = IntOffset.Zero
}

/** The part from [left], [top] to [right], [bottom] of the whole picture; [draw] draws it in the picture's pixels. */
private fun piece(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    pivot: Offset = Offset.Zero,
    x: Float = 0f,
    lean: Float = 0f,
    nod: Float = 0f,
    draw: DrawScope.() -> Unit,
): Piece {
    val x0 = floor(left).toInt()
    val y0 = floor(top).toInt()
    return Piece(x0, y0, max(1, ceil(right).toInt() - x0), max(1, ceil(bottom).toInt() - y0), pivot, x, lean, nod, draw)
}

/**
 * Pieces drawn next to each other on one sheet. One sheet instead of a picture for every piece,
 * because the graphics chip then draws all of them in one go instead of one after the other.
 */
internal class Growth(val sheet: ImageBitmap, val pieces: List<Piece>)

/** Draws the [pieces] once, side by side on a sheet of their own. */
internal fun grown(density: Density, pieces: List<Piece>): Growth {
    // Row by row, the tallest first, with a gap so that no piece shows at the edge of its neighbour.
    val gap = 2
    val across = max(2048, pieces.maxOf { it.wide })
    var x = 0
    var y = 0
    var row = 0
    for (piece in pieces.sortedByDescending { it.high }) {
        if (x + piece.wide > across) {
            x = 0
            y += row + gap
            row = 0
        }
        piece.sheet = IntOffset(x, y)
        x += piece.wide + gap
        row = max(row, piece.high)
    }
    val sheet = ImageBitmap(across, y + row)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(sheet), Size(across.toFloat(), (y + row).toFloat())) {
        for (piece in pieces) {
            val sx = piece.sheet.x.toFloat()
            val sy = piece.sheet.y.toFloat()
            clipRect(sx, sy, sx + piece.wide, sy + piece.high) {
                translate(sx - piece.left, sy - piece.top) { piece.draw(this) }
            }
        }
    }
    return Growth(sheet, pieces)
}

/** Draws the kept pieces of [growth] where they belong, each turned as the wind at running second [t] has it. */
internal fun DrawScope.growth(growth: Growth, t: Float, gale: Float) {
    for (piece in growth.pieces) {
        val size = IntSize(piece.wide, piece.high)
        val at = IntOffset(piece.left, piece.top)
        if (piece.lean == 0f && piece.nod == 0f) {
            drawImage(growth.sheet, piece.sheet, size, at, size)
        } else {
            val wind = wind(t, piece.x, gale)
            val turn = (atan(wind * piece.lean) + wind * piece.nod) * 180f / PI.toFloat()
            rotate(turn, piece.pivot) { drawImage(growth.sheet, piece.sheet, size, at, size) }
        }
    }
}

/** How far the wind bends things right now at [x]: gusts come and go and travel from left to right. */
private fun wind(t: Float, x: Float, gale: Float): Float {
    val gust = 0.55f + 0.45f * sin(t * 0.23f * gale - x * 2.0f)
    return gale * gust * (0.6f * sin(t * 1.1f - x * 5f) + 0.4f * sin(t * 2.3f - x * 9f))
}

/** A fern growing at [x] (0..1 across), its foot at [y], that nods in the wind. */
private fun fernPiece(color: Color, x: Float, w: Float, y: Float, tall: Float) =
    piece(x * w - tall * 1.45f, y - tall * 1.3f, x * w + tall * 1.45f, y + tall * 0.12f, Offset(x * w, y), x, nod = 0.12f) {
        fern(color, x * w, y, tall)
    }

/** The ferns on the floor behind whoever passes. */
internal fun litterFerns(w: Float, h: Float, color: Color): List<Piece> = List(6) { i ->
    val x = 0.06f + 0.88f * chance(41, i)
    fernPiece(color, x, w, (floorY(x) + 0.004f) * h, h * (0.035f + 0.02f * chance(43, i)))
}

/** What grows in front of whoever passes, from the back to the front. */
internal fun nearGrowth(w: Float, h: Float, color: Color, snow: Boolean): List<Piece> = buildList {
    boughs(w, h, shade(color, 0.15f), snow)
    youngFirs(w, h, shade(color, 0.19f), snow)
    // The growth nearest to the eye: moss cushions, ferns, grass and a few mushrooms.
    val growth = shade(color, if (snow) 0.34f else 0.19f)
    add(piece(0f, 0.94f * h, w, h) { moss(growth, w, h) })
    mossFerns(w, h, growth)
    grass(w, h, growth)
    // No mushrooms under the snow.
    if (!snow) add(piece(0f, 0.86f * h, w, h) { mushrooms(growth, w, h) })
}

/** The boughs of the nearest firs, hanging down from above. */
private fun MutableList<Piece>.boughs(w: Float, h: Float, color: Color, snow: Boolean) {
    for (i in 0 until TRUNKS) {
        val x = trunkX(i)
        val crown = h * (0.42f + 0.2f * chance(29, i))
        val half = crown * 1.6f * 0.2f + 8f
        add(
            piece(x * w - half, 0f, x * w + half, crown + 2f, Offset(x * w, crown), x, lean = h * 0.02f / (crown * 1.6f)) {
                fir(color, x * w, crown, crown * 1.6f, 9, 0.2f, snow)
            },
        )
    }
}

/** Young firs along the lower edge. */
private fun MutableList<Piece>.youngFirs(w: Float, h: Float, color: Color, snow: Boolean) {
    for (i in 0 until 22) {
        val x = (i + 0.1f + 0.8f * chance(13, 10 + i)) / 22
        val tall = (0.04f + 0.09f * chance(13, 200 + i)) * h
        val foot = 0.99f * h
        val spread = 0.26f + 0.05f * chance(13, 400 + i)
        val half = tall * spread + 6f
        add(
            piece(x * w - half, foot - tall - 6f, x * w + half, foot, Offset(x * w, foot), x, lean = 0.02f) {
                fir(color, x * w, foot, tall, 5, spread, snow)
            },
        )
    }
}

/** The ferns growing out of the moss in front. */
private fun MutableList<Piece>.mossFerns(w: Float, h: Float, color: Color) {
    for (i in 0 until 11) {
        val x = (i + 0.2f + 0.6f * chance(51, i)) / 11f
        add(fernPiece(color, x, w, (mossY(x) + 0.006f) * h, h * (0.05f + 0.035f * chance(53, i))))
    }
}

/** Tufts of grass in the moss in front. */
private fun MutableList<Piece>.grass(w: Float, h: Float, color: Color) {
    for (i in 0 until 26) {
        val x = (i + chance(61, i)) / 26f
        val tall = h * (0.018f + 0.022f * chance(63, i))
        val y = mossY(x) * h
        add(
            piece(x * w - tall * 0.8f, y - tall * 1.15f, x * w + tall * 0.8f, y + 2f, Offset(x * w, y), x, lean = 0.35f) {
                grassTuft(color, x * w, y, tall)
            },
        )
    }
}

/** Five blades of grass fanning out from [x], [y]. */
private fun DrawScope.grassTuft(color: Color, x: Float, y: Float, tall: Float) {
    for (blade in -2..2) {
        drawLine(
            color,
            Offset(x + blade * tall * 0.08f, y + 1f),
            Offset(x + blade * tall * 0.3f, y - tall * (1f - 0.12f * blade * blade)),
            tall * 0.07f,
            StrokeCap.Round,
        )
    }
}
