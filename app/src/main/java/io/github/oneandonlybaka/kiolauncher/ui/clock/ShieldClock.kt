// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.min

/** The tones the shield is painted in, as shares of the clock's colour. */
internal const val SHIELD_FIELD = 0.06f
private const val SHIELD_DIAL = 0.07f
internal const val SHIELD_WOOD = 0.13f
internal const val SHIELD_DEEP = 0.3f
internal const val SHIELD_PAINT = 0.5f
internal const val SHIELD_LINE = 0.75f

/** The radius of the arch and of the dial, in sides of the square board. */
private const val ARCH = 0.42f
private const val DIAL = 0.44f

private val ROMAN_NUMERALS = arrayOf("XII", "I", "II", "III", "IIII", "V", "VI", "VII", "VIII", "IX", "X", "XI")

/** The side of the square board in a [room]: the board with its arch fills most of the height. */
internal fun shieldSide(room: Size): Float = min(room.width, room.height * 0.6f)

/**
 * A shield clock as they were made in the Black Forest: a painted wooden board, square with an
 * arch on top, the dial with Roman numerals on the square, flowers in the corners and in the arch,
 * and below it the pendulum and two cylindrical weights. The arch carries the
 * temperature and the date on a painted ribbon under a bunch of roses. The board fills most of the
 * height; as on the real clock the pendulum and the chains are much longer than the board, so they
 * run out of the picture at the bottom. One weight sinks through the twelve hours, as if the clock
 * had been wound at twelve.
 */
@Composable
fun ShieldClock(now: LocalDateTime, color: Color, temperature: String?, date: String, modifier: Modifier = Modifier, still: Boolean = false) {
    // How far the clock has run down since twelve: 0 when just wound, 1 twelve hours later.
    val wound = ((now.hour % 12) * 60 + now.minute) / 720f
    ShieldWorks(color, wound, modifier, still)
    // The board itself changes with the day and the temperature; it is kept as a picture in between.
    // The same day has to be the same object from second to second, or the board would count
    // as changed and be drawn anew with every tick of the clock.
    val today = now.toLocalDate()
    val day = remember(today) { today }
    ShieldBoard(color, temperature, day, date, modifier)
    // The hands move on with every second.
    ShieldHands(now, color, modifier)
}

/** The painted board with its flowers, the temperature, the date and the dial. */
@Composable
private fun ShieldBoard(color: Color, temperature: String?, day: LocalDate, date: String, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val side = shieldSide(size)
        val left = (size.width - side) / 2
        val arch = side * ARCH
        val middle = left + side / 2
        val wood = shade(color, SHIELD_WOOD)
        val paint = shade(color, SHIELD_PAINT)
        val line = shade(color, SHIELD_LINE)
        val deep = shade(color, SHIELD_DEEP)
        val centre = Offset(middle, arch + side / 2)
        val heart = Offset(middle, arch - arch * 0.6f)

        board(wood, paint, line, left, side, arch)
        cornerSprays(line, paint, wood, deep, centre, side)
        archBunch(line, paint, wood, deep, middle, arch, heart, apart = temperature != null)
        if (temperature != null) {
            temperatureField(measurer, color, temperature, heart, arch, side)
        } else {
            rose(line, paint, deep, heart, arch * 0.15f)
        }
        dateRibbon(measurer, color, day, date, middle, arch, side)
        dialFace(measurer, color, centre, side)
    }
}

@Composable
private fun ShieldHands(now: LocalDateTime, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val side = shieldSide(size)
        val left = (size.width - side) / 2
        val arch = side * ARCH
        val middle = left + side / 2
        val dial = side * DIAL
        val centre = Offset(middle, arch + side / 2)
        val minute = now.minute + now.second / 60.0
        val hour = (now.hour % 12) + minute / 60.0
        // The hour hand ends in a ring and a point, the minute hand is plain and long.
        drawLine(color, onDial(centre, hour * 30.0 + 180, dial * 0.1f), onDial(centre, hour * 30.0, dial * 0.4f), dial * 0.05f, StrokeCap.Round)
        drawCircle(color, dial * 0.065f, onDial(centre, hour * 30.0, dial * 0.44f), style = Stroke(dial * 0.03f))
        drawLine(color, onDial(centre, hour * 30.0, dial * 0.5f), onDial(centre, hour * 30.0, dial * 0.58f), dial * 0.03f, StrokeCap.Round)
        drawLine(color, onDial(centre, minute * 6.0 + 180, dial * 0.12f), onDial(centre, minute * 6.0, dial * 0.84f), dial * 0.032f, StrokeCap.Round)
        drawCircle(color, dial * 0.055f, centre)
        drawCircle(shade(color, SHIELD_WOOD), dial * 0.02f, centre)
    }
}

/**
 * The board: a square of [side] beginning [arch] down, with an arch of that radius on top, a
 * strong outline, and a thin painted frame inside it.
 */
private fun DrawScope.board(wood: Color, paint: Color, line: Color, left: Float, side: Float, arch: Float) {
    val top = arch
    val bottom = top + side
    val middle = left + side / 2
    val board = Path().apply {
        moveTo(left, top)
        lineTo(middle - arch, top)
        arcTo(Rect(Offset(middle, top), arch), 180f, 180f, false)
        lineTo(left + side, top)
        lineTo(left + side, bottom)
        lineTo(left, bottom)
        close()
    }
    drawPath(board, wood)
    drawPath(board, line, style = Stroke(side * 0.012f))
    val inset = side * 0.035f
    drawRect(paint, Offset(left + inset, top + inset), Size(side - 2 * inset, side - 2 * inset), style = Stroke(side * 0.005f))
    drawArc(paint, 180f, 180f, false, Offset(middle - arch + inset, top - arch + inset), Size(2 * (arch - inset), 2 * (arch - inset)), style = Stroke(side * 0.005f))
}

/** The temperature in an oval field at the [heart] of the bunch in the arch, lettered like the dial. */
private fun DrawScope.temperatureField(measurer: TextMeasurer, color: Color, temperature: String, heart: Offset, arch: Float, side: Float) {
    val field = Size(arch * 0.8f, arch * 0.3f)
    val corner = Offset(heart.x - field.width / 2, heart.y - field.height / 2)
    drawOval(shade(color, SHIELD_FIELD), corner, field)
    drawOval(shade(color, SHIELD_LINE), corner, field, style = Stroke(side * 0.007f))
    drawOval(
        shade(color, SHIELD_PAINT),
        Offset(corner.x + side * 0.012f, corner.y + side * 0.012f),
        Size(field.width - side * 0.024f, field.height - side * 0.024f),
        style = Stroke(side * 0.003f),
    )
    // Small enough that "-12,5 °C" fits too, with air between the letters and the rim.
    fitted(measurer, temperature, ForestType.figures(color), arch * 0.17f, field.width * 0.66f, heart)
}

/**
 * The ribbon across the foot of the arch with the date, written out and standing in its middle.
 * [short] is the date for the case that the written one cannot be made to fit.
 */
private fun DrawScope.dateRibbon(measurer: TextMeasurer, color: Color, day: LocalDate, short: String, middle: Float, arch: Float, side: Float) {
    val top = arch
    val band = Path().apply {
        val y0 = top - arch * 0.29f
        val y1 = top - arch * 0.06f
        val half = arch * 0.84f
        moveTo(middle - half, y0)
        lineTo(middle + half, y0)
        lineTo(middle + half - arch * 0.06f, (y0 + y1) / 2)
        lineTo(middle + half, y1)
        lineTo(middle - half, y1)
        lineTo(middle - half + arch * 0.06f, (y0 + y1) / 2)
        close()
    }
    drawPath(band, shade(color, SHIELD_FIELD))
    drawPath(band, shade(color, SHIELD_PAINT), style = Stroke(side * 0.005f))
    val written = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(TimeFormat.locale))
    val hand = ForestType.written(color)
    val room = arch * 1.4f
    val letters = arch * 0.165f
    // Shortened only if the written date cannot be made to fit.
    val text = if (measurer.measure(written, hand.copy(fontSize = (letters * 0.75f).toSp()), maxLines = 1).size.width <= room) written else short
    fitted(measurer, text, hand, letters, room, Offset(middle, top - arch * 0.175f))
}

/** The dial about [centre]: its ground and rims, a stroke for every minute and the Roman numerals. */
private fun DrawScope.dialFace(measurer: TextMeasurer, color: Color, centre: Offset, side: Float) {
    val dial = side * DIAL
    val paint = shade(color, SHIELD_PAINT)
    drawCircle(shade(color, SHIELD_DIAL), dial, centre)
    drawCircle(shade(color, SHIELD_LINE), dial, centre, style = Stroke(side * 0.01f))
    drawCircle(paint, dial * 0.86f, centre, style = Stroke(side * 0.004f))
    for (i in 0 until 60) {
        val major = i % 5 == 0
        drawLine(if (major) color else paint, onDial(centre, i * 6.0, dial * 0.88f), onDial(centre, i * 6.0, dial * 0.97f), dial * (if (major) 0.022f else 0.009f))
    }
    val numeral = TextStyle(color = color, fontSize = (dial * 0.17f).toSp(), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
    for (i in 0 until 12) {
        // Each numeral stands with its foot towards the middle, as on the old dials.
        rotate(i * 30f, centre) { centred(measurer, ROMAN_NUMERALS[i], numeral, Offset(centre.x, centre.y - dial * 0.71f)) }
    }
}

/**
 * Writes [text] with its middle exactly on [at]: the middle of the ink across, and the middle
 * between base line and the top of the capitals upwards, so that it sits evenly in a field. The
 * letters shrink from [size] until the text is no wider than [room].
 */
private fun DrawScope.fitted(measurer: TextMeasurer, text: String, style: TextStyle, size: Float, room: Float, at: Offset) {
    var layout = measurer.measure(text, style.copy(fontSize = size.toSp()), maxLines = 1)
    var used = size
    while (layout.size.width > room && used > size * 0.6f) {
        used *= 0.93f
        layout = measurer.measure(text, style.copy(fontSize = used.toSp()), maxLines = 1)
    }
    val inkLeft = layout.getBoundingBox(0).left
    val inkRight = layout.getBoundingBox(text.length - 1).right
    // Capitals and figures are about seven tenths of the letter size high.
    val middle = layout.firstBaseline - used * 0.35f
    drawText(layout, topLeft = Offset(at.x - (inkLeft + inkRight) / 2f, at.y - middle))
}

private fun DrawScope.centred(measurer: TextMeasurer, text: String, style: TextStyle, at: Offset) {
    val layout = measurer.measure(text, style, maxLines = 1)
    drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
}
