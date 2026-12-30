// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.R
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.board.ClockBoard
import io.github.oneandonlybaka.kiolauncher.board.Reading
import io.github.oneandonlybaka.kiolauncher.board.Tone
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson
import kotlin.math.min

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

/** The usual height of the writing, as a part of the picture's height. */
private const val WRITING = 0.046f

/**
 * What stands beside the shield clock, as on a painted board: running timers, each with its time in an oval field like
 * the temperature on the shield, and below them the lines there are to read, a painted stroke between each two. Icons
 * stand below each other, words and bars begin at the same edge, and so do the figures. [height] is that of the whole
 * picture; all sizes follow it, as those on the shield do, and become smaller if there is more to say than [room] allows.
 */
@Composable
internal fun ForestBoard(
    color: Color,
    lines: List<BoardLine>,
    timers: List<KioTimer>,
    nowMillis: Long,
    height: Dp,
    room: Dp,
    modifier: Modifier = Modifier,
    still: Boolean = false,
) {
    // In a tiny window there may be no room at all.
    if (lines.isEmpty() && timers.isEmpty() || room <= 0.dp) return
    val sorted = timers.sortedBy { it.left(nowMillis) }
    val high = height * WRITING * min(1f, room / (height * WRITING * boardHeight(lines, timers.size)))
    // As wide as its longest line, so that the strokes and the figures end where the words do. Where lines take turns or count,
    // it is as wide as it can be, or it would jump with each of them.
    val steady = timers.isNotEmpty() || lines.any { it.turn != null || it.waiting > 0 || it.reading != null }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(if (steady) Modifier.fillMaxWidth() else Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(high * 0.3f)) {
            sorted.take(TIMERS_SHOWN).forEachIndexed { index, timer ->
                // The one that runs out first stands larger than the others.
                BoardTimer(color, timer, nowMillis, high, first = index == 0)
            }
            if (sorted.size > TIMERS_SHOWN) {
                Text("+${sorted.size - TIMERS_SHOWN}", Modifier.padding(start = high * (ICON_SIZE + GAP)), style = ForestType.written(color).copy(fontSize = letters(high * 0.9f)))
            }
            lines.forEachIndexed { index, line ->
                if (index > 0 || timers.isNotEmpty()) Canvas(Modifier.fillMaxWidth().height(high * 0.4f)) { divider(color) }
                BoardRow(color, line, high, still)
            }
        }
    }
}

/** How high the board becomes at most, in heights of its writing. */
internal fun boardHeight(lines: List<BoardLine>, timers: Int): Float {
    val named = min(timers, TIMERS_SHOWN) * 2f + if (timers > TIMERS_SHOWN) 1.5f else 0f
    return named + lines.sumOf { line ->
        val words = if (line.text.length > ONE_LINE) 2.5 else 1.4
        words + 1.0 + if (line.reading is Reading.Bar) 1.7 else 0.0
    }.toFloat()
}

/** So many letters surely find room on one line beside the clock. */
private const val ONE_LINE = 20

/** Between icon, words and figures, in heights of the writing. */
private const val GAP = 0.5f

/** The place of the figures, wide enough for minutes and seconds in their field. With hours the bar gives way. */
private const val FIGURES = 3.2f

/** Letters [high] tall, whatever Android's font size is. */
@Composable
private fun letters(high: Dp): TextUnit = with(LocalDensity.current) { high.toSp() }

/** One line: the icon in its column, beside it the words, and below them a bar as long as every other. */
@Composable
private fun BoardRow(color: Color, line: BoardLine, high: Dp, still: Boolean) {
    val skin = ItemSkin.of(ClockStyle.Forest)
    val tint = if (line.tone == Tone.Neutral) color else ToneColors.of(line.tone, color)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * GAP)) {
        Box(Modifier.size(high * ICON_SIZE)) { if (line.icon != null) ItemPicture(line.icon, skin, tint, high * ICON_SIZE) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(high * 0.25f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * GAP)) {
                Box(Modifier.weight(1f)) { Words(line.text, LocalTextStyle.current.merge(ForestType.written(tint)), high, 2, align = TextAlign.Start) }
                Remark(line, skin, tint, high)
                if (line.reading == Reading.Spinner) ItemSpinner(skin, tint, high, still)
            }
            val reading = line.reading as? Reading.Bar ?: return@Column
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * GAP)) {
                ItemBar(reading.part, skin, tint, high, Modifier.weight(1f).widthIn(min = high * 3))
                Box(Modifier.widthIn(min = high * FIGURES), contentAlignment = Alignment.CenterEnd) { skin.Figures(reading.figures, reading.countdown, tint, high * 0.9f) }
            }
        }
    }
}

/** One timer: its icon, its name, and its time in an oval field. The [first] to run out stands larger. */
@Composable
private fun BoardTimer(color: Color, timer: KioTimer, nowMillis: Long, high: Dp, first: Boolean) {
    val name = timer.name.ifBlank { stringResource(R.string.timer) }
    val label = if (timer.paused) stringResource(R.string.timer_paused_label, name, "").replace(WHITESPACE, " ").trim() else name
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * GAP)) {
        ItemPicture(ClockBoard.TIMER_ICON, ItemSkin.of(ClockStyle.Forest), color, high * ICON_SIZE)
        Box(Modifier.weight(1f)) {
            Words(label, LocalTextStyle.current.merge(ForestType.written(color)), high * (if (first) 1.13f else 0.92f), 1, align = TextAlign.Start)
        }
        Box(
            Modifier
                .drawBehind { field(color, this.size, (high * 0.087f).toPx()) }
                .padding(horizontal = high * (if (first) 0.87f else 0.65f), vertical = high * (if (first) 0.2f else 0.15f)),
        ) {
            Text(
                TimerJson.clock(timer.left(nowMillis)),
                style = ForestType.figures(color).copy(
                    fontSize = letters(high * (if (first) 1.3f else 0.96f)),
                    color = if (timer.paused) shade(color, 0.6f) else color,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** A painted stroke with a small diamond in its middle: it parts what has nothing to do with each other. */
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
