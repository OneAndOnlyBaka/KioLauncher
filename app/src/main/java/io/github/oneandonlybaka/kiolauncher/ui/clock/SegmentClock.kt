// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import java.time.LocalDateTime

/** Which of the seven segments (a top, b top right, c bottom right, d bottom, e bottom left, f top left, g middle) are lit. */
private val SEGMENTS = arrayOf(
    "abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg",
)

/** The time in seven-segment digits as a radio clock shows it, the colon blinking with the seconds. */
@Composable
internal fun SegmentClock(now: LocalDateTime, color: Color, modifier: Modifier) {
    val text = hhmm(now)
    val blinkOn = now.second % 2 == 0
    Canvas(modifier.aspectRatio(2.9f)) {
        val digitW = size.width * 0.2f
        val gap = size.width * 0.035f
        val colonW = size.width * 0.06f
        var x = (size.width - (4 * digitW + 3 * gap + colonW + gap)) / 2f
        val off = color.copy(alpha = 0.06f)
        for (ch in text) {
            if (ch == ':') {
                val r = size.height * 0.045f
                val c = if (blinkOn) color else off
                drawCircle(c, r, Offset(x + colonW / 2, size.height * 0.33f))
                drawCircle(c, r, Offset(x + colonW / 2, size.height * 0.67f))
                x += colonW + gap
            } else {
                // An empty place (the tens of the hour with twelve hours) and anything unknown stay dark.
                drawDigit(SEGMENTS.getOrNull(ch - '0').orEmpty(), Offset(x, 0f), Size(digitW, size.height), color, off)
                x += digitW + gap
            }
        }
    }
}

/** Figures and colons in small segments, [high] tall, such as "12:45". */
@Composable
internal fun SegmentText(text: String, color: Color, high: Dp) {
    val digit = 0.56f
    val colon = 0.2f
    val gap = 0.14f
    val wide = text.sumOf { (if (it == ':') colon else digit).toDouble() }.toFloat() + gap * (text.length - 1)
    Canvas(Modifier.size(high * wide, high)) {
        val h = size.height
        val off = color.copy(alpha = color.alpha * 0.08f)
        var x = 0f
        for (sign in text) {
            if (sign == ':') {
                for (y in listOf(0.3f, 0.7f)) drawCircle(color, h * 0.06f, Offset(x + h * colon / 2, h * y))
                x += h * (colon + gap)
            } else {
                drawDigit(SEGMENTS.getOrNull(sign - '0').orEmpty(), Offset(x, 0f), Size(h * digit, h), color, off)
                x += h * (digit + gap)
            }
        }
    }
}

/** One digit in the [box] at [origin]: the segments named in [lit] in the colour [on], the others of [all] in [off]. */
internal fun DrawScope.drawDigit(lit: String, origin: Offset, box: Size, on: Color, off: Color, all: String = "abcdefg") {
    val thick = box.width * 0.17f
    val pad = thick * 0.28f
    val half = box.height / 2f
    val radius = CornerRadius(thick / 2, thick / 2)
    fun horizontal(name: Char, y: Float) = if (name !in all) Unit else drawRoundRect(
        if (name in lit) on else off,
        Offset(origin.x + thick + pad, origin.y + y),
        Size(box.width - 2 * (thick + pad), thick),
        radius,
    )
    fun vertical(name: Char, x: Float, y: Float) = if (name !in all) Unit else drawRoundRect(
        if (name in lit) on else off,
        Offset(origin.x + x, origin.y + y + thick / 2 + pad),
        Size(thick, half - thick - 2 * pad),
        radius,
    )
    horizontal('a', 0f)
    horizontal('g', half - thick / 2)
    horizontal('d', box.height - thick)
    vertical('f', 0f, 0f)
    vertical('b', box.width - thick, 0f)
    vertical('e', 0f, half)
    vertical('c', box.width - thick, half)
}
