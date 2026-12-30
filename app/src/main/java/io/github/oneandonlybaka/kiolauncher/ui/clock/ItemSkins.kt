// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import kotlin.math.abs
import kotlin.math.cos

/** A spinner goes round in this many steps instead of smoothly: weak tablets hardly notice it that way. */
internal const val SPINNER_STEPS = 12

/**
 * How one clock draws what Home Assistant puts on it, so that it looks like a part of that clock. All pictures fill
 * the canvas they are given. Bars are drawn from left to right; whoever calls turns them round where writing runs from the right.
 */
internal abstract class ItemSkin {
    /** The writing of the items. The size is set by the place they stand in. */
    open fun writing(color: Color): TextStyle = TextStyle(color = color)

    /** The writing of figures that count or measure. */
    open fun figures(color: Color): TextStyle = writing(color)

    open fun DrawScope.picture(outline: Path, color: Color) = icon(outline, color, Offset.Zero, size.minDimension)

    /** A bar that is full up to [part], 0 to 1. */
    abstract fun DrawScope.bar(part: Float, color: Color)

    /** [step] counts up to [SPINNER_STEPS] and begins again. */
    abstract fun DrawScope.spinner(step: Int, color: Color)

    /** Percent or the time that is left, [high] tall. */
    @Composable
    open fun Figures(text: String, countdown: Boolean, color: Color, high: Dp) {
        Text(text, style = figures(color).copy(fontSize = with(LocalDensity.current) { high.toSp() }), maxLines = 1, softWrap = false)
    }

    companion object {
        fun of(style: ClockStyle): ItemSkin = when (style) {
            ClockStyle.Forest -> ForestSkin
            ClockStyle.Seventies -> SeventiesSkin
            ClockStyle.Radio -> RadioSkin
            ClockStyle.Flip -> FlipSkin
            ClockStyle.Digital -> DigitalSkin
            ClockStyle.Analog -> AnalogSkin
            ClockStyle.Minimal -> MinimalSkin
            ClockStyle.Photos -> PrintedSkin
        }
    }
}

/** Painted like the shield: a medallion, a carved ledge, the oval field of the temperature, a wheel of the works. */
private object ForestSkin : ItemSkin() {
    private const val TEETH = 8

    override fun writing(color: Color) = ForestType.written(color)
    override fun figures(color: Color) = ForestType.figures(color)

    override fun DrawScope.picture(outline: Path, color: Color) {
        val line = size.minDimension * 0.04f
        val r = size.minDimension / 2 - line
        drawCircle(shade(color, 0.08f), r)
        drawCircle(shade(color, 0.75f), r, style = Stroke(line))
        drawCircle(shade(color, 0.45f), r - line * 1.9f, style = Stroke(line * 0.5f))
        val side = size.minDimension * 0.56f
        icon(outline, color, Offset((size.width - side) / 2, (size.height - side) / 2), side)
    }

    override fun DrawScope.bar(part: Float, color: Color) {
        val line = size.height * 0.1f
        val round = CornerRadius(size.height * 0.3f)
        val outer = Size(size.width - line, size.height - line)
        drawRoundRect(shade(color, 0.08f), Offset(line / 2, line / 2), outer, round)
        val inset = line * 2.4f
        val long = (size.width - 2 * inset) * part
        if (part > 0) drawRoundRect(shade(color, 0.85f), Offset(inset, inset), Size(long, size.height - 2 * inset), CornerRadius(size.height * 0.16f))
        // Notches of the carving knife across the ledge.
        clipRect(inset, inset, inset + long, size.height - inset) {
            var x = inset - size.height / 2
            while (x < inset + long) {
                drawLine(shade(color, 0.45f), Offset(x, size.height - inset), Offset(x + size.height / 2, inset), line * 0.6f)
                x += size.height * 0.5f
            }
        }
        drawRoundRect(shade(color, 0.75f), Offset(line / 2, line / 2), outer, round, style = Stroke(line))
        drawRoundRect(shade(color, 0.4f), Offset(line * 1.7f, line * 1.7f), Size(size.width - line * 3.4f, size.height - line * 3.4f), CornerRadius(size.height * 0.22f), style = Stroke(line * 0.5f))
    }

    override fun DrawScope.spinner(step: Int, color: Color) = rotate(step * 360f / SPINNER_STEPS) {
        val r = size.minDimension / 2
        for (tooth in 0 until TEETH) rotate(tooth * 360f / TEETH) {
            drawRect(shade(color, 0.8f), Offset(center.x - r * 0.14f, center.y - r * 0.96f), Size(r * 0.28f, r * 0.3f))
        }
        drawCircle(shade(color, 0.8f), r * 0.62f, style = Stroke(r * 0.2f))
        // One spoke is brighter than the others, or a wheel with so many teeth would seem to stand still.
        for (spoke in 0..2) {
            rotate(spoke * 120f) { drawLine(shade(color, if (spoke == 0) 1f else 0.5f), center, Offset(center.x, center.y - r * 0.6f), r * 0.14f) }
        }
        drawCircle(color, r * 0.16f)
    }

    @Composable
    override fun Figures(text: String, countdown: Boolean, color: Color, high: Dp) {
        if (!countdown) return super.Figures(text, false, color, high)
        Text(
            text,
            style = figures(color).copy(fontSize = with(LocalDensity.current) { high.toSp() }),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.drawBehind { field(color, size, high.toPx() * 0.08f) }.padding(horizontal = high * 0.6f, vertical = high * 0.12f),
        )
    }
}

/** Thick strokes and the lettering of the dial. */
private object SeventiesSkin : ItemSkin() {
    override fun DrawScope.bar(part: Float, color: Color) {
        val thick = size.height * 0.5f
        val y = center.y
        drawLine(color.copy(alpha = color.alpha * 0.22f), Offset(0f, y), Offset(size.width, y), thick)
        if (part > 0) drawLine(color, Offset(0f, y), Offset(size.width * part, y), thick)
    }

    /** The strokes for the minutes, the brightest running round. */
    override fun DrawScope.spinner(step: Int, color: Color) {
        val r = size.minDimension / 2
        for (k in 0 until SPINNER_STEPS) {
            val behind = Math.floorMod(step - k, SPINNER_STEPS)
            val strength = (1f - behind * 0.12f).coerceAtLeast(0.15f)
            rotate(k * 360f / SPINNER_STEPS) {
                drawLine(color.copy(alpha = color.alpha * strength), Offset(center.x, center.y - r), Offset(center.x, center.y - r * 0.58f), r * 0.2f)
            }
        }
    }

    @Composable
    override fun Figures(text: String, countdown: Boolean, color: Color, high: Dp) {
        // The lettering knows an ordinary blank only.
        DialLabel(text.replace('\u00A0', ' '), color, high * 0.72f, room = high * 8)
    }
}

/** Lit segments, with the faint ones that are off beside them. */
private object RadioSkin : ItemSkin() {
    private const val SEGMENTS = 12
    private const val OFF = 0.1f

    /** The six segments round the edge of a figure, clockwise from the top. */
    private const val ROUND = "abcdef"

    override fun DrawScope.picture(outline: Path, color: Color) {
        val side = size.minDimension * 0.9f
        val at = Offset((size.width - side) / 2, (size.height - side) / 2)
        for (wide in listOf(3.2f, 1.6f)) icon(outline, color.copy(alpha = color.alpha * 0.13f), at, side, Stroke(wide, join = StrokeJoin.Round))
        icon(outline, color, at, side)
    }

    override fun DrawScope.bar(part: Float, color: Color) {
        val wide = size.width / SEGMENTS
        val lit = part * SEGMENTS
        for (k in 0 until SEGMENTS) {
            // The last one lit says by its brightness how far it is.
            val strength = (lit - k).coerceIn(0f, 1f)
            drawRoundRect(color.copy(alpha = color.alpha * (OFF + (1 - OFF) * strength)), Offset(k * wide, 0f), Size(wide * 0.76f, size.height), CornerRadius(size.height * 0.25f))
        }
    }

    override fun DrawScope.spinner(step: Int, color: Color) {
        val box = Size(size.height * 0.62f, size.height)
        drawDigit(ROUND[step / 2 % ROUND.length].toString(), Offset((size.width - box.width) / 2, 0f), box, color, color.copy(alpha = color.alpha * OFF), all = ROUND)
    }

    @Composable
    override fun Figures(text: String, countdown: Boolean, color: Color, high: Dp) {
        if (countdown) SegmentText(text, color, high) else super.Figures(text, false, color, high)
    }
}

/** Everything stands on small cards with the fold across them. */
private object FlipSkin : ItemSkin() {
    private const val CARDS = 10

    private fun DrawScope.card(at: Offset, box: Size, color: Color = FLIP_CARD) = drawRoundRect(color, at, box, CornerRadius(box.minDimension * 0.14f))

    private fun DrawScope.fold(at: Offset, box: Size) =
        drawRect(Color.Black.copy(alpha = 0.7f), Offset(at.x, at.y + box.height * 0.48f), Size(box.width, box.height * 0.04f))

    override fun DrawScope.picture(outline: Path, color: Color) {
        card(Offset.Zero, size)
        val side = size.minDimension * 0.7f
        icon(outline, color, Offset((size.width - side) / 2, (size.height - side) / 2), side)
        fold(Offset.Zero, size)
    }

    override fun DrawScope.bar(part: Float, color: Color) {
        val wide = size.width / CARDS
        val box = Size(wide * 0.84f, size.height)
        for (k in 0 until CARDS) {
            val at = Offset(k * wide, 0f)
            card(at, box)
            val full = (part * CARDS - k).coerceIn(0f, 1f)
            if (full > 0) clipRect(at.x, 0f, at.x + box.width * full, size.height) { card(at, box, color) }
            fold(at, box)
        }
    }

    /** A card that turns over, first its coloured side and then the dark one. */
    override fun DrawScope.spinner(step: Int, color: Color) {
        val box = Size(size.minDimension * 0.72f, size.minDimension)
        val at = Offset((size.width - box.width) / 2, 0f)
        card(at, box)
        val turned = cos(step * 2 * Math.PI / SPINNER_STEPS).toFloat()
        val high = (box.height * abs(turned)).coerceAtLeast(box.height * 0.06f)
        card(Offset(at.x, center.y - high / 2), Size(box.width, high), if (turned > 0) color else color.copy(alpha = color.alpha * 0.35f))
        fold(at, box)
    }

    @Composable
    override fun Figures(text: String, countdown: Boolean, color: Color, high: Dp) {
        if (!countdown) return super.Figures(text, false, color, high)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(horizontalArrangement = Arrangement.spacedBy(high * 0.07f), verticalAlignment = Alignment.CenterVertically) {
                for (sign in text) {
                    if (sign == ':') Text(":", style = TextStyle(color = color, fontSize = with(LocalDensity.current) { (high * 0.8f).toSp() }))
                    else FlipCard(sign.toString(), color, high * 1.25f)
                }
            }
        }
    }
}

/** Thin and round, like its figures. */
private object DigitalSkin : ItemSkin() {
    override fun figures(color: Color) = TextStyle(color = color, fontWeight = FontWeight.Light)

    override fun DrawScope.bar(part: Float, color: Color) = roundLine(part, color, size.height * 0.24f, 0.25f)

    override fun DrawScope.spinner(step: Int, color: Color) {
        val line = size.minDimension * 0.09f
        drawArc(
            color, step * 360f / SPINNER_STEPS, 250f, useCenter = false,
            topLeft = Offset(line, line), size = Size(size.width - 2 * line, size.height - 2 * line), style = Stroke(line, cap = StrokeCap.Round),
        )
    }
}

/** Strokes as round the dial, and a small dial of its own. */
private object AnalogSkin : ItemSkin() {
    private const val MARKS = 10

    override fun DrawScope.bar(part: Float, color: Color) {
        val line = size.height * 0.12f
        for (k in 0..MARKS) {
            val x = line / 2 + (size.width - line) * k / MARKS
            val high = if (k % (MARKS / 2) == 0) 0.9f else 0.5f
            val passed = part * MARKS >= k
            drawLine(
                color.copy(alpha = color.alpha * if (passed) 0.9f else 0.35f),
                Offset(x, center.y - size.height * high / 2), Offset(x, center.y + size.height * high / 2), line, StrokeCap.Round,
            )
        }
        if (part > 0) drawLine(color, Offset(line, center.y), Offset(line + (size.width - 2 * line) * part, center.y), size.height * 0.26f, StrokeCap.Round)
    }

    override fun DrawScope.spinner(step: Int, color: Color) = smallDial(step, color, color.copy(alpha = color.alpha * 0.5f))
}

/** Hardly there: hairlines, and three dots of which one is brighter. */
private object MinimalSkin : ItemSkin() {
    private const val DOTS = 3

    override fun writing(color: Color) = TextStyle(color = color, fontWeight = FontWeight.Thin)

    override fun DrawScope.bar(part: Float, color: Color) = roundLine(part, color, size.height * 0.1f, 0.35f)

    override fun DrawScope.spinner(step: Int, color: Color) {
        val lit = step * DOTS / SPINNER_STEPS
        for (k in 0 until DOTS) {
            drawCircle(color.copy(alpha = color.alpha * if (k == lit) 1f else 0.4f), size.minDimension * 0.09f, Offset(size.width * (k + 0.5f) / DOTS, center.y))
        }
    }
}

/** As printed: hatching for what is done, and a small pocket watch. */
private object PrintedSkin : ItemSkin() {
    override fun writing(color: Color) = TextStyle(color = color, fontFamily = FontFamily.Serif)

    override fun DrawScope.bar(part: Float, color: Color) {
        val line = size.height * 0.1f
        val long = size.width * part
        clipRect(0f, 0f, long, size.height) {
            var x = -size.height
            while (x < long) {
                drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), line * 1.4f)
                x += size.height * 0.38f
            }
        }
        drawRect(color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), style = Stroke(line))
    }

    override fun DrawScope.spinner(step: Int, color: Color) {
        val bow = size.minDimension * 0.1f
        drawCircle(color, bow, Offset(center.x, bow * 1.2f), style = Stroke(bow * 0.5f))
        smallDial(step, color, color, Offset(center.x, center.y + bow), size.minDimension / 2 - bow * 1.2f)
    }
}

private fun DrawScope.roundLine(part: Float, color: Color, thick: Float, rest: Float) {
    val from = thick / 2
    val long = size.width - thick
    drawLine(color.copy(alpha = color.alpha * rest), Offset(from, center.y), Offset(from + long, center.y), thick, StrokeCap.Round)
    if (part > 0) drawLine(color, Offset(from, center.y), Offset(from + long * part, center.y), thick, StrokeCap.Round)
}

/** A little dial with a hand that goes round. */
private fun DrawScope.smallDial(step: Int, color: Color, rim: Color, at: Offset = center, r: Float = size.minDimension / 2) {
    drawCircle(rim, r * 0.92f, at, style = Stroke(r * 0.12f))
    for (k in 0..3) drawLine(rim, onDial(at, k * 90.0, r * 0.66f), onDial(at, k * 90.0, r * 0.84f), r * 0.1f)
    drawLine(color, at, onDial(at, step * 360.0 / SPINNER_STEPS, r * 0.6f), r * 0.16f, StrokeCap.Round)
}
