// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private val PAPER = Color(0xFFE4DCC6)
private val PAPER_BELOW = Color(0xFFCFC5AB)

/** The print nobody can read. */
private val GREY = INK.copy(alpha = 0.42f)
private val PALE = INK.copy(alpha = 0.3f)

/** The outline of both pages together, with the fine teeth the cutter of a printing press leaves. */
internal class Sheets(val page: Size) {
    val outline = Path().apply {
        val width = page.width * 2
        val tooth = page.width * 0.011f
        moveTo(0f, 0f)
        val teeth = (width / tooth).toInt()
        for (i in 1..teeth) lineTo(width * i / teeth, if (i % 2 == 1) -tooth * 0.45f else 0f)
        lineTo(width, page.height)
        lineTo(0f, page.height)
        close()
    }
}

/** Several sheets lying in each other, open in the middle, and all of the print on the right page. */
internal fun DrawScope.doublePage(sheets: Sheets) {
    val page = sheets.page
    val w = page.width
    softShadow(Offset.Zero, Size(w * 2, page.height), w * 0.035f)
    // The sheets below look out a little on every side.
    for ((turn, moved, tone) in listOf(
        Triple(0.9f, Offset(w * 0.012f, -w * 0.012f), 0.55f),
        Triple(-0.55f, Offset(-w * 0.006f, -w * 0.006f), 0.28f),
        Triple(0.35f, Offset(w * 0.01f, w * 0.002f), 0.12f),
    )) {
        rotate(turn, Offset(w, page.height / 2)) {
            translate(moved.x, moved.y) {
                drawPath(sheets.outline, lerp(PAPER, PAPER_BELOW, tone * 1.6f))
                drawPath(sheets.outline, INK.copy(alpha = 0.35f), style = Stroke(w * 0.0025f))
            }
        }
    }
    drawPath(sheets.outline, PAPER)
    rightPage(Offset(w * 1.07f, w * 0.05f), Size(w * 0.86f, page.height - w * 0.05f))
    creases(w, page.height)
}

/** The fold between the pages, the one across them, and the waves of paper that has been read. */
private fun DrawScope.creases(w: Float, h: Float) {
    fun across(x: Float, wide: Float, dark: Color, light: Color) = drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, 0.48f to dark, 0.52f to light, 1f to Color.Transparent, startX = x - wide, endX = x + wide),
        Offset(x - wide, 0f),
        Size(wide * 2, h),
    )
    across(w, w * 0.075f, Color(0x80382C18), Color(0x66FFFFFF))
    across(w * 0.36f, w * 0.12f, Color(0x12382C18), Color(0x22FFFFFF))
    across(w * 1.55f, w * 0.14f, Color(0x16382C18), Color(0x22FFFFFF))
    val fold = h * 0.52f
    val soft = w * 0.04f
    drawRect(
        Brush.verticalGradient(0f to Color.Transparent, 0.47f to Color(0x48382C18), 0.52f to Color(0x77FFFFFF), 1f to Color.Transparent, startY = fold - soft, endY = fold + soft),
        Offset(0f, fold - soft),
        Size(w * 2, soft * 2),
    )
}

/** Page heading, a headline, a picture and an advertisement, all of it unreadable. Photos lie on most of it. */
private fun DrawScope.rightPage(at: Offset, size: Size) {
    val w = size.width
    drawRect(INK, at, Size(w, w * 0.004f))
    words(Random(1), at + Offset(0f, w * 0.03f), w * 0.3f, w * 0.018f, PALE)
    words(Random(2), at + Offset(w * 0.8f, w * 0.03f), w * 0.2f, w * 0.018f, PALE)
    drawRect(INK, at + Offset(0f, w * 0.055f), Size(w, w * 0.002f))
    words(Random(5), at + Offset(0f, w * 0.115f), w, w * 0.062f, GREY)
    words(Random(6), at + Offset(0f, w * 0.2f), w * 0.72f, w * 0.062f, GREY)
    val top = w * 0.27f
    val picture = Size(w * 0.655f, w * 0.46f)
    halftone(Rect(at + Offset(0f, top), picture))
    articles(at + Offset(w * 0.69f, top), Size(w * 0.31f, picture.height), columns = 1, seed = 21)
    val below = top + picture.height + w * 0.05f
    articles(at + Offset(0f, below), Size(w, (size.height - below).coerceAtLeast(0f)), columns = 3, seed = 22)
}

/** A printed picture of hills below a sun: dots on a slanted grid, large where it is dark. */
private fun DrawScope.halftone(frame: Rect) {
    val grid = frame.width / 62
    var row = 0
    var y = frame.top + grid / 2
    while (y < frame.bottom) {
        var x = frame.left + grid / 2 + if (row % 2 == 0) 0f else grid / 2
        while (x < frame.right) {
            val u = (x - frame.left) / frame.width
            val v = (y - frame.top) / frame.height
            val near = 0.72f + 0.07f * sin(u * 7f + 1f)
            val far = 0.52f + 0.1f * sin(u * 5f + 3.6f)
            val sun = sqrt((u - 0.7f) * (u - 0.7f) * 2f + (v - 0.25f) * (v - 0.25f))
            val dark = when {
                v > near -> 0.92f
                v > far -> 0.62f
                sun < 0.11f -> 0f
                else -> 0.38f - v * 0.35f
            }
            if (dark > 0f) drawCircle(INK.copy(alpha = 0.5f), grid * 0.62f * sqrt(dark), Offset(x, y))
            x += grid
        }
        y += grid * 0.8f
        row++
    }
    drawRect(INK.copy(alpha = 0.6f), frame.topLeft, frame.size, style = Stroke(grid * 0.25f))
}

/** Articles in narrow columns with fine rules between them, each with a heading and paragraphs. */
internal fun DrawScope.articles(at: Offset, size: Size, columns: Int, seed: Int) {
    // Lines are as high on every page, however wide the columns are.
    val line = size.width / columns * 0.075f
    if (line <= 0f || size.height < line) return
    val random = Random(seed)
    val gap = line * 1.8f
    val width = (size.width - gap * (columns - 1)) / columns
    for (column in 0 until columns) {
        val left = at.x + column * (width + gap)
        if (column > 0) drawRect(PALE, Offset(left - gap / 2, at.y), Size(line * 0.07f, size.height))
        var y = at.y + line * 0.6f
        val bottom = at.y + size.height
        var lines = random.nextInt(3, 9)
        while (y + line * 0.4f < bottom) {
            if (lines == 0) {
                // A rule, then the next heading.
                y += line * 0.3f
                if (y + line * 2.2f > bottom) break
                drawRect(PALE, Offset(left + width * 0.3f, y), Size(width * 0.4f, line * 0.07f))
                y += line * 1.1f
                words(random, Offset(left, y), width * random.nextDouble(0.7, 1.0).toFloat(), line * 0.85f, GREY)
                y += line * 1.3f
                lines = random.nextInt(7, 15)
                continue
            }
            lines--
            // Paragraphs end early and begin a little further in.
            val ends = lines == 0 || lines % 5 == 4
            val begins = lines % 5 == 3
            val indent = if (begins) line * 0.8f else 0f
            words(random, Offset(left + indent, y), (width - indent) * if (ends) 0.55f else 1f, line * 0.4f, PALE)
            y += line * 0.78f
        }
    }
}

/** One line of words, [high] each and centred on [at]. */
private fun DrawScope.words(random: Random, at: Offset, width: Float, high: Float, color: Color) {
    var x = at.x
    val end = at.x + width
    while (x < end) {
        val word = (high * random.nextDouble(1.2, 6.0).toFloat()).coerceAtMost(end - x)
        if (word > high * 0.6f) drawRect(color, Offset(x, at.y - high / 2), Size(word, high))
        x += word + high * 0.75f
    }
}
