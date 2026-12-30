// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import java.time.LocalDateTime

/** The inlay of the hands, which glows in the dark on the real thing. */
private val LUMINOUS = Color(0xFFE8E4C8)

/** The second hand and its disc. */
private val SIGNAL_RED = Color(0xFFE53B2C)

/** How wide the second hand and the alarm hand are, in radii of the dial. */
private const val THIN_HAND = 0.014f

/**
 * The face of a bedside alarm clock as they stood there in the seventies, filling the whole
 * picture: black, with a stripe in the clock's colour across it at nine and three; a round dial
 * with blocks for the minutes, wide numerals with rounded corners, white baton hands with a
 * luminous inlay, and a red second hand on a red disc. A thin hand in the clock's colour points to
 * the time of the next alarm, if one is set.
 */
@Composable
fun SeventiesClock(now: LocalDateTime, color: Color, modifier: Modifier = Modifier, alarm: LocalDateTime? = null, /** The dial, as a part of the height. */ dial: Float = 1f) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val centre = Offset(size.width / 2, size.height / 2)
        val r = size.height * 0.48f * dial
        stripe(color, centre, r)
        minuteMarks(centre, r)
        for (i in 1..12) numeral(color, i, onDial(centre, i * 30.0, r * 0.7f), r * 0.21f)
        inscriptions(measurer, centre, r)

        val second = now.second
        val minute = now.minute + second / 60.0
        val hour = (now.hour % 12) + minute / 60.0
        if (alarm != null) alarmHand(color, ((alarm.hour % 12) + alarm.minute / 60.0) * 30.0, centre, r)
        baton(LUMINOUS, hour * 30.0, centre, r * 0.47f, r * 0.2f, r * 0.085f)
        baton(LUMINOUS, minute * 6.0, centre, r * 0.8f, r * 0.2f, r * 0.07f)
        drawLine(SIGNAL_RED, onDial(centre, second * 6.0 + 180, r * 0.1f), onDial(centre, second * 6.0, r * 0.9f), r * THIN_HAND)
        drawCircle(SIGNAL_RED, r * 0.105f, centre)
    }
}

/** The stripe from the edges of the picture to the dial. */
private fun DrawScope.stripe(color: Color, centre: Offset, r: Float) {
    drawLine(color, Offset(0f, centre.y), Offset(centre.x - r * 1.03f, centre.y), size.height * 0.012f)
    drawLine(color, Offset(centre.x + r * 1.03f, centre.y), Offset(size.width, centre.y), size.height * 0.012f)
}

/** Minutes as short white strokes, every fifth a block. */
private fun DrawScope.minuteMarks(centre: Offset, r: Float) {
    for (i in 0 until 60) {
        val five = i % 5 == 0
        drawLine(Color.White, onDial(centre, i * 6.0, r * (if (five) 0.9f else 0.91f)), onDial(centre, i * 6.0, r * 0.985f), r * (if (five) 0.06f else 0.017f))
    }
}

/** The two small lines of writing on the dial, above and below the middle. */
private fun DrawScope.inscriptions(measurer: TextMeasurer, centre: Offset, r: Float) {
    val lettering = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = (r * 0.085f).toSp(), letterSpacing = (r * 0.012f).toSp())
    inscription(measurer, lettering, "KIO", centre, r, -0.34f)
    inscription(measurer, lettering, "electronic", centre, r, 0.36f)
}

/** Writes [text] with its middle [y] radii below the [centre]. */
private fun DrawScope.inscription(measurer: TextMeasurer, style: TextStyle, text: String, centre: Offset, r: Float, y: Float) {
    val layout = measurer.measure(text, style, maxLines = 1)
    drawText(layout, topLeft = Offset(centre.x - layout.size.width / 2f, centre.y + r * y - layout.size.height / 2f))
}

/** The alarm hand, pointing to [set] degrees: a plain stroke as thin as the second hand but shorter, under the others. */
private fun DrawScope.alarmHand(color: Color, set: Double, centre: Offset, r: Float) =
    drawLine(shade(color, 0.75f), centre, onDial(centre, set, r * 0.68f), r * THIN_HAND)

/** A white baton hand with a short tail and a luminous strip near its end. */
private fun DrawScope.baton(glow: Color, angle: Double, centre: Offset, long: Float, tail: Float, wide: Float) {
    rotate(angle.toFloat(), centre) {
        drawRoundRect(Color.White, Offset(centre.x - wide / 2, centre.y - long), Size(wide, long + tail), CornerRadius(wide / 2))
        drawRoundRect(
            glow,
            Offset(centre.x - wide * 0.25f, centre.y - long + wide * 0.35f),
            Size(wide * 0.5f, long * 0.3f),
            CornerRadius(wide * 0.25f),
        )
    }
}

/** Writes the hour [value] upright with its middle on [at]; [high] is the height of a figure. */
private fun DrawScope.numeral(color: Color, value: Int, at: Offset, high: Float) {
    val text = value.toString()
    letter(color, text, Offset(at.x - letteredWidth(text) * high / 2, at.y - high / 2), high)
}
