// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson

/**
 * The lettering of the shield clock and of everything that stands beside it: one Fraktur for words
 * and figures alike. Only the Roman numerals of the dial keep their own cut, as on the old dials.
 */
internal object ForestType {
    /** UnifrakturMaguntia, a Fraktur as it was printed and painted when such clocks were made. */
    val family = FontFamily(Font(R.font.unifraktur_maguntia))

    /** Words: a little held back, like the date on its ribbon. */
    fun written(color: Color) = TextStyle(color = shade(color, 0.8f), fontFamily = family)

    /** Figures one looks for: in the full colour of the hands. */
    fun figures(color: Color) = TextStyle(color = color, fontFamily = family)
}

/** No more timers than this are written out; the rest are only counted. */
private const val TIMERS_SHOWN = 4

private val WHITESPACE = Regex("\\s+")

/**
 * What stands beside the shield clock: running timers, each with its time in an oval field like
 * the temperature on the shield, and below them the lines there are to read. [height] is that of
 * the whole picture; all sizes follow it, as those on the shield do.
 */
@Composable
internal fun ForestBoard(
    color: Color,
    lines: List<BoardLine>,
    timers: List<KioTimer>,
    nowMillis: Long,
    height: Dp,
    modifier: Modifier = Modifier,
    still: Boolean = false,
) {
    if (lines.isEmpty() && timers.isEmpty()) return
    val written = ForestType.written(color)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(height * 0.024f)) {
        val sorted = timers.sortedBy { it.left(nowMillis) }
        sorted.take(TIMERS_SHOWN).forEachIndexed { index, timer ->
            // The one that runs out first stands larger than the others.
            BoardTimer(color, timer, nowMillis, height, first = index == 0)
        }
        if (sorted.size > TIMERS_SHOWN) Text("+${sorted.size - TIMERS_SHOWN}", style = written.copy(fontSize = letters(height, 0.04f)))
        if (timers.isNotEmpty() && lines.isNotEmpty()) {
            Canvas(Modifier.width(height * 0.3f).height(height * 0.02f)) { divider(color) }
        }
        for (line in lines) {
            if (!line.plain) {
                ItemLine(line, ItemSkin.of(ClockStyle.Forest), ToneColors.of(line.tone, color), height * 0.046f, still, stacked = true)
                continue
            }
            Text(
                line.text,
                style = written.copy(fontSize = letters(height, 0.046f), textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Letters [part] of the picture's [height] high. */
@Composable
private fun letters(height: Dp, part: Float): TextUnit = with(LocalDensity.current) { (height * part).toSp() }

/** One timer: its name, and its time in an oval field. The [first] to run out stands larger. */
@Composable
private fun BoardTimer(color: Color, timer: KioTimer, nowMillis: Long, height: Dp, first: Boolean) {
    val name = timer.name.ifBlank { stringResource(R.string.timer) }
    val label = if (timer.paused) stringResource(R.string.timer_paused_label, name, "").replace(WHITESPACE, " ").trim() else name
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(height * 0.022f)) {
        Text(
            label,
            style = ForestType.written(color).copy(fontSize = letters(height, if (first) 0.052f else 0.042f)),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Box(
            Modifier
                .drawBehind { field(color, this.size, (height * 0.004f).toPx()) }
                .padding(horizontal = height * (if (first) 0.04f else 0.03f), vertical = height * (if (first) 0.014f else 0.009f)),
        ) {
            Text(
                TimerJson.clock(timer.left(nowMillis)),
                style = ForestType.figures(color).copy(
                    fontSize = letters(height, if (first) 0.064f else 0.044f),
                    color = if (timer.paused) shade(color, 0.6f) else color,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** A painted stroke with a small diamond in its middle: it parts the timers from the lines. */
private fun DrawScope.divider(color: Color) {
    val y = size.height / 2
    val gem = size.height * 0.45f
    val paint = shade(color, 0.45f)
    drawLine(paint, Offset(0f, y), Offset(size.width / 2 - gem * 2, y), size.height * 0.08f)
    drawLine(paint, Offset(size.width / 2 + gem * 2, y), Offset(size.width, y), size.height * 0.08f)
    val diamond = Path().apply {
        moveTo(size.width / 2 - gem, y)
        lineTo(size.width / 2, y - gem)
        lineTo(size.width / 2 + gem, y)
        lineTo(size.width / 2, y + gem)
        close()
    }
    drawPath(diamond, shade(color, 0.75f), style = Stroke(size.height * 0.08f))
}

/** An oval field with a double rim, as the shield has for the temperature. */
internal fun DrawScope.field(color: Color, size: Size, stroke: Float) {
    drawOval(shade(color, 0.06f), Offset.Zero, size)
    drawOval(shade(color, 0.75f), Offset.Zero, size, style = Stroke(stroke))
    val inset = stroke * 2.2f
    drawOval(shade(color, 0.45f), Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(stroke * 0.5f))
}
