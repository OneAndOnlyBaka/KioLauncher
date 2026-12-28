// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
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
import androidx.compose.ui.text.style.TextGeometricTransform
import java.time.LocalTime
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random

private val GOLD = Color(0xFFD9AE4A)
private val GOLD_LIGHT = Color(0xFFFFE9A8)
private val GOLD_DARK = Color(0xFF7A5416)
private val SILVER_LIGHT = Color(0xFFF0EFEA)
private val SILVER = Color(0xFFD9D8D1)
private val SILVER_DARK = Color(0xFFA9A79E)
private val BLACK_INK = Color(0xFF1C1A18)
private val SHADOW = Color(0x38000000)

/** Luminous paint, fresher on the hands than on the dots of the dial. */
private val LUME = Color(0xFFE3E6A6)
private val LUME_OLD = Color(0xFFE2BC62)
private val LUME_EDGE = Color(0x88A07828)

/** How far the watch lies turned to the side its chain goes to. */
private const val TILT = 15f

/**
 * Where the watch lies in the picture.
 *
 * @property radius of the case, without crown and bow.
 * @property chainToRight whether the chain leaves the picture at the right instead of the left.
 */
data class WatchPlace(val centre: Offset, val radius: Float, val chainToRight: Boolean) {
    val side get() = if (chainToRight) 1f else -1f
    val tilt get() = TILT * side

    /** The top of the bow, where the chain hangs. */
    val bow get() = onDial(centre, tilt.toDouble(), radius * 1.48f)
}

/**
 * A golden pocket watch with a chain that leaves the picture in a curve. Only the hands are drawn
 * anew every second; what lies still is a layer of its own.
 */
@Composable
fun PocketWatch(time: LocalTime, place: WatchPlace, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        WatchBody(place)
        Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
            rotate(place.tilt, place.centre) { hands(time, place.centre, place.radius) }
        }
    }
}

@Composable
private fun WatchBody(place: WatchPlace) {
    val measurer = rememberTextMeasurer()
    Box(
        Modifier.fillMaxSize().graphicsLayer {}.drawWithCache {
            val chain = links(place, size)
            onDrawBehind {
                chain(chain, place.radius)
                softShadow(place.centre - Offset(place.radius, place.radius), Size(place.radius * 2, place.radius * 2), place.radius * 0.16f, corner = place.radius)
                rotate(place.tilt, place.centre) {
                    bowAndCrown(place.centre, place.radius)
                    case(place.centre, place.radius)
                    dial(measurer, place.centre, place.radius)
                }
            }
        },
    )
}

private class Link(val at: Offset, val angle: Float, val flat: Boolean)

/** The links from the bow to beyond the edge of the picture, lying on their side and standing by turns. */
private fun links(place: WatchPlace, size: Size): List<Link> {
    val r = place.radius
    val from = place.bow
    val out = place.side
    val path = Path().apply {
        moveTo(from.x, from.y)
        // Away from the bow, down along the case, and out at the bottom in a second bend.
        val bend = Offset(from.x + out * r * 1.25f, from.y + r * 0.95f)
        cubicTo(from.x + out * r * 0.35f, from.y - r * 0.3f, from.x + out * r * 1.35f, from.y - r * 0.05f, bend.x, bend.y)
        cubicTo(bend.x - out * r * 0.08f, bend.y + r * 0.75f, bend.x + out * r * 0.35f, bend.y + r * 0.9f, bend.x + out * r * 0.8f, maxOf(size.height, bend.y + r * 1.4f) + r * 0.3f)
    }
    val measure = PathMeasure().apply { setPath(path, forceClosed = false) }
    val step = r * 0.105f
    return List((measure.length / step).toInt()) { i ->
        val distance = i * step
        val along = measure.getTangent(distance)
        Link(measure.getPosition(distance), Math.toDegrees(atan2(along.y, along.x).toDouble()).toFloat(), flat = i % 2 == 0)
    }
}

private fun DrawScope.chain(links: List<Link>, r: Float) {
    val thick = r * 0.034f
    val drop = Offset(r * 0.025f, r * 0.045f)
    for (link in links) link(link, r, thick * 1.5f, Color(0x40000000), drop)
    // Those that stand go through those that lie.
    for (link in links.sortedBy { !it.flat }) {
        link(link, r, thick * 1.45f, GOLD_DARK)
        link(link, r, thick, GOLD)
        link(link, r, thick * 0.35f, GOLD_LIGHT, Offset(-thick * 0.2f, -thick * 0.25f))
    }
}

private fun DrawScope.link(link: Link, r: Float, thick: Float, color: Color, moved: Offset = Offset.Zero) {
    val at = link.at + moved
    rotate(link.angle, at) {
        if (link.flat) {
            val size = Size(r * 0.15f, r * 0.095f)
            drawRoundRect(color, at - Offset(size.width / 2, size.height / 2), size, CornerRadius(size.height / 2), Stroke(thick))
        } else {
            drawLine(color, at - Offset(r * 0.055f, 0f), at + Offset(r * 0.055f, 0f), thick * 1.3f, StrokeCap.Round)
        }
    }
}

/** Light from the upper left on something round and golden. */
private fun gold(centre: Offset) = Brush.sweepGradient(
    0f to GOLD, 0.12f to GOLD_DARK, 0.3f to GOLD, 0.42f to GOLD_LIGHT, 0.5f to GOLD, 0.62f to GOLD_LIGHT, 0.7f to GOLD, 0.88f to GOLD_DARK, 1f to GOLD,
    center = centre,
)

private fun DrawScope.bowAndCrown(centre: Offset, r: Float) {
    val ring = centre - Offset(0f, r * 1.29f)
    drawCircle(GOLD_DARK, r * 0.18f, ring, style = Stroke(r * 0.075f))
    drawCircle(gold(ring), r * 0.18f, ring, style = Stroke(r * 0.055f))
    val across = Brush.horizontalGradient(0f to GOLD_DARK, 0.3f to GOLD_LIGHT, 0.6f to GOLD, 1f to GOLD_DARK, startX = centre.x - r * 0.13f, endX = centre.x + r * 0.13f)
    drawRect(across, Offset(centre.x - r * 0.075f, centre.y - r * 1.1f), Size(r * 0.15f, r * 0.15f))
    drawRoundRect(across, Offset(centre.x - r * 0.13f, centre.y - r * 1.22f), Size(r * 0.26f, r * 0.14f), CornerRadius(r * 0.03f))
    for (i in -3..3) {
        val x = centre.x + i * r * 0.034f
        drawLine(GOLD_DARK.copy(alpha = 0.7f), Offset(x, centre.y - r * 1.21f), Offset(x, centre.y - r * 1.09f), r * 0.01f)
    }
}

private fun DrawScope.case(centre: Offset, r: Float) {
    drawCircle(gold(centre), r, centre)
    drawCircle(GOLD_DARK, r * 0.995f, centre, style = Stroke(r * 0.012f))
    drawCircle(GOLD_LIGHT.copy(alpha = 0.55f), r * 0.94f, centre, style = Stroke(r * 0.018f))
    drawCircle(GOLD_DARK.copy(alpha = 0.8f), r * 0.885f, centre, style = Stroke(r * 0.03f))
}

/**
 * A brushed silver dial with upright figures, a track for the minutes with a luminous dot at every
 * hour, and a small dial for the seconds where the six would be.
 */
private fun DrawScope.dial(measurer: TextMeasurer, centre: Offset, r: Float) {
    val edge = r * 0.87f
    drawCircle(Brush.radialGradient(0f to SILVER_LIGHT, 0.6f to SILVER, 1f to SILVER_DARK, center = centre - Offset(r * 0.2f, r * 0.25f), radius = r * 1.25f), edge, centre)
    brushed(centre, edge)
    track(centre, r * 0.735f, r * 0.775f, r * 0.008f, steps = 60)
    for (hour in 1..12) if (hour != 6) {
        val at = onDial(centre, hour * 30.0, r * 0.79f)
        drawCircle(LUME_OLD, r * 0.042f, at)
        drawCircle(LUME_EDGE, r * 0.042f, at, style = Stroke(r * 0.007f))
    }
    val figures = figures(r * 0.24f)
    for (hour in 1..12) if (hour != 6) figure(measurer, "$hour", figures, onDial(centre, hour * 30.0, r * if (hour == 5 || hour == 7) 0.61f else 0.57f))

    val small = secondsCentre(centre, r)
    drawCircle(SILVER_LIGHT.copy(alpha = 0.55f), r * 0.232f, small)
    track(small, r * 0.202f, r * 0.228f, r * 0.006f, steps = 60)
    val tiny = figures(r * 0.055f)
    for (i in 0 until 6) rotate(i * 60f, small) {
        figure(measurer, if (i == 0) "60" else "${i * 10}", tiny, small - Offset(0f, r * 0.16f))
    }
}

/** Narrow and strong, as they were printed on dials. */
private fun DrawScope.figures(size: Float) = TextStyle(
    color = BLACK_INK,
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.Bold,
    fontSize = size.toSp(),
    textGeometricTransform = TextGeometricTransform(scaleX = 0.82f),
)

/** Writes [text] with its middle at [at]. */
private fun DrawScope.figure(measurer: TextMeasurer, text: String, style: TextStyle, at: Offset) {
    val layout = measurer.measure(text, style, maxLines = 1, softWrap = false)
    drawText(layout, topLeft = at - Offset(layout.size.width / 2f, layout.size.height / 2f))
}

/** Two circles with strokes between them, like a railway track. */
private fun DrawScope.track(centre: Offset, inner: Float, outer: Float, thick: Float, steps: Int) {
    drawCircle(BLACK_INK, inner, centre, style = Stroke(thick))
    drawCircle(BLACK_INK, outer, centre, style = Stroke(thick))
    for (i in 0 until steps) {
        drawLine(BLACK_INK, onDial(centre, i * 360.0 / steps, inner), onDial(centre, i * 360.0 / steps, outer), thick * if (i % 5 == 0) 2f else 0.9f)
    }
}

/** The fine upright strokes of brushed metal. */
private fun DrawScope.brushed(centre: Offset, r: Float) {
    val random = Random(5)
    repeat(90) {
        val x = r * random.nextDouble(-0.97, 0.97).toFloat()
        val half = sqrt(r * r - x * x)
        val tone = if (random.nextBoolean()) Color.White else Color.Black
        drawLine(tone.copy(alpha = random.nextDouble(0.02, 0.07).toFloat()), centre + Offset(x, -half), centre + Offset(x, half), r * 0.008f)
    }
}

private fun secondsCentre(centre: Offset, r: Float) = centre + Offset(0f, r * 0.45f)

private fun DrawScope.hands(time: LocalTime, centre: Offset, r: Float) {
    val minute = time.minute + time.second / 60.0
    val hour = (time.hour % 12) + minute / 60.0
    val small = secondsCentre(centre, r)
    val second = time.second * 6.0
    drawLine(BLACK_INK, onDial(small, second + 180, r * 0.09f), onDial(small, second, r * 0.19f), r * 0.014f, StrokeCap.Round)
    drawCircle(BLACK_INK, r * 0.022f, onDial(small, second + 180, r * 0.09f))
    drawCircle(BLACK_INK, r * 0.034f, small)
    val drop = Offset(r * 0.012f, r * 0.025f)
    hand(hour * 30.0, centre + drop, r * 0.5f, r * 0.062f, SHADOW, null)
    hand(minute * 6.0, centre + drop, r * 0.76f, r * 0.048f, SHADOW, null)
    hand(hour * 30.0, centre, r * 0.5f, r * 0.062f, BLACK_INK, LUME)
    hand(minute * 6.0, centre, r * 0.76f, r * 0.048f, BLACK_INK, LUME)
    drawCircle(BLACK_INK, r * 0.058f, centre)
    drawCircle(SILVER_DARK, r * 0.02f, centre)
    // The glass.
    drawCircle(
        Brush.linearGradient(0f to Color(0x4DFFFFFF), 0.42f to Color(0x0FFFFFFF), 0.43f to Color.Transparent, start = centre - Offset(r * 0.7f, r * 0.7f), end = centre + Offset(r * 0.7f, r * 0.7f)),
        r * 0.87f,
        centre,
    )
}

/** A dark hand, slim at the middle and pointed at its end, with a luminous filling between a quarter of its length and the tip. */
private fun DrawScope.hand(angle: Double, centre: Offset, long: Float, wide: Float, color: Color, filling: Color?) = rotate(angle.toFloat(), centre) {
    drawLine(color, centre + Offset(0f, long * 0.16f), centre - Offset(0f, long * 0.4f), wide * 0.55f)
    drawPath(blade(centre, from = long * 0.24f, widest = long * 0.42f, to = long, half = wide), color)
    if (filling != null) drawPath(blade(centre, from = long * 0.31f, widest = long * 0.44f, to = long * 0.86f, half = wide * 0.6f), filling)
}

private fun blade(centre: Offset, from: Float, widest: Float, to: Float, half: Float) = Path().apply {
    moveTo(centre.x, centre.y - from)
    lineTo(centre.x + half, centre.y - widest)
    lineTo(centre.x, centre.y - to)
    lineTo(centre.x - half, centre.y - widest)
    close()
}
