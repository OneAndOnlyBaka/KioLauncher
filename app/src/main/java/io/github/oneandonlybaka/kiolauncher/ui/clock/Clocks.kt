// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.board.Tone
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.timer.KioTimer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

/** The current time, updated every second. */
@Composable
fun rememberNow(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        val t = LocalDateTime.now()
        value = t
        delay(1000L - t.nano / 1_000_000L + 20L)
    }
}

/**
 * The big clock of the rest screen. [extras] are small lines below it (date, next alarm, timers…).
 * Everything is drawn by the launcher itself; the only thing from elsewhere is the Fraktur of the
 * shield clock (UnifrakturMaguntia, SIL Open Font License).
 */
@Composable
fun BigClock(
    style: ClockStyle,
    color: Color,
    now: LocalDateTime,
    extras: List<BoardLine>,
    modifier: Modifier = Modifier,
    /** Condition (as Home Assistant names it) and the words to show beside its picture. */
    weather: Pair<String, String>? = null,
    /** The temperature alone, for the style that writes it on its shield. */
    temperature: String? = null,
    /** When the next alarm rings, for the style that has a hand for it. */
    alarm: LocalDateTime? = null,
    /** Stop what moves by itself, while something in front needs the panel's full attention. */
    still: Boolean = false,
    /** The display is dark: what Home Assistant has going round stands still as well. */
    dark: Boolean = false,
    /** The colour of the woods, for the style that has them. */
    forest: Color = color,
    /** Running timers, for the style that writes them beside its clock itself. */
    timers: List<KioTimer> = emptyList(),
    nowMillis: Long = 0L,
    /** Room at the end of the line that message cards cover, for the style that fills the screen. */
    clearEnd: Dp = 0.dp,
    /** How far the clock is moved against burn-in, for the style that fills the screen. */
    shift: () -> IntOffset = { IntOffset.Zero },
    /** What the way to alarms and timers takes in the lower corner at the end; nothing may run into it. */
    corner: DpSize = DpSize.Zero,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        when (style) {
            ClockStyle.Forest -> ForestFace(color, forest, now, extras, weather, temperature, still, dark, timers, nowMillis, clearEnd, shift, corner)
            ClockStyle.Seventies -> SeventiesFace(color, now, extras, weather, temperature, alarm, still || dark)
            else -> PlainFace(style, color, now, extras, weather, still || dark, corner)
        }
    }
}

/**
 * The woods fill the whole picture, faintly, and show the weather themselves; in front of them
 * hangs a shield clock with the time, the temperature and the date.
 */
@Composable
private fun BoxWithConstraintsScope.ForestFace(
    color: Color,
    forest: Color,
    now: LocalDateTime,
    extras: List<BoardLine>,
    weather: Pair<String, String>?,
    temperature: String?,
    still: Boolean,
    dark: Boolean,
    timers: List<KioTimer>,
    nowMillis: Long,
    clearEnd: Dp,
    shift: () -> IntOffset,
    corner: DpSize,
) {
    val width = maxWidth
    val height = maxHeight
    ForestScene(forest, condition = weather?.first, still = still)
    val upright = width < height * 0.95f
    // Message cards lie at the end of the line: the clock and its lines keep to the rest.
    val room = width - clearEnd
    val quiet = extras.isEmpty() && timers.isEmpty()
    val shield = when {
        !upright -> min(height * 0.62f, room * 0.52f)
        quiet -> width * 0.92f
        // Half of the height is for what there is to say.
        else -> min(width * 0.92f, height * 0.35f)
    }
    // Two thirds across, so the wood has room to the left of it; beside a card as far over
    // as there is room. A panel standing on its short side hangs the clock in the middle.
    val centre = if (clearEnd > 0.dp) room - shield / 2 - 8.dp else width * 2 / 3
    // Only the clock and the lines wander against burn-in; the woods stay where they are.
    Box(Modifier.fillMaxSize().offset { shift() }) {
        ShieldClock(
            now,
            color,
            temperature,
            now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(TimeFormat.locale)),
            if (upright) {
                Modifier.align(Alignment.TopCenter).fillMaxHeight().width(shield)
            } else {
                Modifier.align(Alignment.TopStart).offset(x = centre - shield / 2).fillMaxHeight().width(shield)
            },
            still,
        )
        if (upright) {
            // Below the board of the clock, on a board of its own in front of pendulum and weights.
            val top = shield * SHIELD_HEIGHT + 16.dp
            val left = height - top - corner.height - 24.dp
            if (!quiet) {
                ForestBoard(
                    color, extras, timers, nowMillis, min(height, width * 1.2f), left - 40.dp,
                    Modifier.align(Alignment.TopCenter).padding(top = top).widthIn(max = width - 48.dp)
                        .drawBehind { plaque(color) }.padding(horizontal = 28.dp, vertical = 20.dp),
                    still = still || dark,
                )
            }
        } else {
            // Timers and what else there is to say stand to the left of the clock, in the lettering of the shield.
            // Where the room beside the clock is narrow, the lettering is smaller instead of cut off.
            val beside = centre - shield / 2 - height * 0.05f - 40.dp
            ForestBoard(
                color, extras, timers, nowMillis, height * (beside / (height * 0.5f)).coerceIn(0.5f, 1f), height * 0.92f,
                Modifier.align(Alignment.CenterStart).padding(start = 40.dp).width(beside),
                still = still || dark,
            )
        }
    }
}

/** The height of the shield clock's board with its arch, in widths. */
private const val SHIELD_HEIGHT = 1.42f

/** A painted board without a clock: dark wood with the double frame of the shield. */
private fun DrawScope.plaque(color: Color) {
    val line = 2.dp.toPx()
    drawRect(shade(color, SHIELD_WOOD))
    drawRect(shade(color, 0.75f), style = Stroke(line))
    val inset = line * 3
    drawRect(shade(color, SHIELD_PAINT), Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(line * 0.5f))
}

/**
 * The dial fills the picture. Left and right of it, above and below the stripe, stand the date,
 * the weather and what else there is to say.
 */
@Composable
private fun BoxWithConstraintsScope.SeventiesFace(
    color: Color,
    now: LocalDateTime,
    extras: List<BoardLine>,
    weather: Pair<String, String>?,
    temperature: String?,
    alarm: LocalDateTime?,
    still: Boolean,
) {
    // Timers and the keyboard may leave the clock nothing.
    if (maxHeight <= 0.dp) return
    val dimmed = color.copy(alpha = 0.75f)
    if (maxWidth < maxHeight) {
        // Upright there is no room beside the dial, but below it.
        val dial = min(maxWidth, maxHeight * 0.55f)
        val unit = maxWidth * 0.85f
        val room = maxWidth * 0.9f
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(unit * 0.05f)) {
            SeventiesClock(now, color, Modifier.fillMaxWidth().height(dial), alarm)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(unit * 0.1f)) {
                SeventiesDate(now, dimmed, unit, room * 0.5f)
                if (weather != null) SeventiesWeather(weather.first, temperature, dimmed, unit, room * 0.4f)
            }
            SeventiesLines(extras, color, unit, room, still)
        }
        return
    }
    val height = maxHeight
    // Beside a message card the dial gives way, or nothing could be read left and right of it.
    val narrow = maxWidth < height * 1.5f
    val dial = if (narrow) maxWidth * 0.5f else min(height, maxWidth * 0.57f)
    SeventiesClock(now, color, Modifier.fillMaxSize(), alarm, dial / height)
    val side = (maxWidth - dial) / 2 - height * 0.03f
    for (left in listOf(true, false)) {
        Column(
            Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).width(side),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(height * 0.06f),
        ) {
            Box(Modifier.height(height * 0.3f), contentAlignment = Alignment.BottomCenter) {
                if (left) {
                    SeventiesDate(now, dimmed, height, side)
                } else if (weather != null) {
                    SeventiesWeather(weather.first, temperature, dimmed, height, side)
                }
            }
            // Two items with long words need more than their half of the column; there is room below it.
            Box(Modifier.height(height * 0.3f).wrapContentHeight(Alignment.Top, unbounded = true), contentAlignment = Alignment.TopCenter) {
                SeventiesLines(extras.filterIndexed { index, _ -> (index % 2 == 0) == left }.take(2), color, height, side, still, if (narrow) 3 else 2)
            }
        }
    }
}

/** A text beside the seventies dial: in the dial's lettering where it has the signs, else in plain letters. */
@Composable
private fun SeventiesLabel(text: String, color: Color, height: Dp, room: Dp) {
    if (letterable(text)) {
        DialLabel(text, color, height * 0.05f, room)
    } else {
        Text(text, color = color, fontSize = with(LocalDensity.current) { (height * 0.06f).toSp() }, maxLines = 1, softWrap = false)
    }
}

/** Day, month and year in figures, on one line. */
@Composable
private fun SeventiesDate(now: LocalDateTime, color: Color, height: Dp, room: Dp) {
    // In the order the system's language is used to: 25.12.2026, 12/25/2026.
    SeventiesLabel(now.format(TimeFormat.date("ddMMyyyy", "dd.MM.yyyy")), color, height, room)
}

/** Only the picture and the temperature, side by side: the picture says the rest. */
@Composable
private fun SeventiesWeather(condition: String, temperature: String?, color: Color, height: Dp, room: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(height * 0.025f)) {
        WeatherIcon(condition, color, height * 0.09f)
        if (temperature != null) SeventiesLabel(temperature, color, height, room - height * 0.115f)
    }
}

@Composable
private fun SeventiesLines(lines: List<BoardLine>, color: Color, height: Dp, room: Dp, still: Boolean, most: Int = 2) {
    val dimmed = color.copy(alpha = 0.75f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(height * 0.015f)) {
        for (line in lines) {
            if (!line.plain) {
                SeventiesItem(line, if (line.tone == Tone.Neutral) dimmed else ToneColors.of(line.tone, color), height, room, still, most)
            } else {
                SeventiesWords(line.text, LocalTextStyle.current.copy(color = dimmed), height, room, most)
            }
        }
    }
}

/** Something from Home Assistant, its words in the dial's lettering where that has the signs. */
@Composable
private fun SeventiesItem(line: BoardLine, color: Color, height: Dp, room: Dp, still: Boolean, most: Int) {
    val skin = ItemSkin.of(ClockStyle.Seventies)
    val high = height * 0.042f
    val beside = room - if (line.icon != null) high * 1.75f else 0.dp
    ItemLine(line, skin, color, high, still, stacked = true) { SeventiesWords(line.text, skin.writing(color), height, beside, most, it) }
}

/** In the dial's lettering where it has the signs, or in [most] lines of plain writing. Long texts are written plain: squeezed into one line, the lettering could not be read. */
@Composable
private fun SeventiesWords(text: String, style: TextStyle, height: Dp, room: Dp, most: Int, modifier: Modifier = Modifier) {
    val high = height * 0.036f
    if (letterable(text) && high * letteredWidth(text) <= room * 1.4f) DialLabel(text, style.color, high, room, modifier)
    else Words(text, style, height * 0.042f, most, modifier)
}

/** The clocks that stand in the middle with their lines below them: figures, flip cards, segments or a plain dial. */
@Composable
private fun BoxWithConstraintsScope.PlainFace(style: ClockStyle, color: Color, now: LocalDateTime, extras: List<BoardLine>, weather: Pair<String, String>?, still: Boolean, corner: DpSize) {
    val width = maxWidth
    val height = maxHeight
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(height * 0.04f)) {
        val date = now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(TimeFormat.locale))
        val lines = if (style == ClockStyle.Minimal) extras else listOf(BoardLine(date)) + extras
        // Each line below the clock takes about a ninth of the height; the dial gives way.
        val dial = minOf(0.62f, 0.94f - 0.115f * (lines.size + if (weather != null) 1 else 0)).coerceAtLeast(0.3f)
        // Five lines, the date and the weather leave less room than the figures would take.
        val below = 0.11f * lines.size + if (weather != null) 0.15f else 0f
        fun fitted(high: Dp) = min(high, (height * (0.98f - below)).coerceAtLeast(height * 0.2f))
        // The width counts as well: beside a message card the clock has a narrow place.
        // The clocks that show figures say "AM" or "PM" beside them where the day has twice twelve hours.
        val half = if (style == ClockStyle.Analog) "" else TimeFormat.suffix(now.hour)
        val beside = if (half.isEmpty()) 0.dp else height * 0.16f
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(height * 0.03f)) {
            when (style) {
                ClockStyle.Digital -> TextClock(now, color, min(fitted(height * 0.4f) * 0.85f, (width - beside) / 2.9f), FontWeight.Light)
                ClockStyle.Minimal -> TextClock(now, color.copy(alpha = 0.35f), min(min(fitted(height * 0.31f) * 0.85f, height * 0.26f), (width - beside) / 2.9f), FontWeight.Thin)
                ClockStyle.Radio -> SegmentClock(now, color, Modifier.width(fitted(min((width - beside) * 0.8f, height * 1.9f) / 2.9f) * 2.9f))
                ClockStyle.Flip -> FlipClock(now, color, fitted(min(height * 0.42f, (width - beside) / 3.3f)))
                ClockStyle.Analog -> AnalogClock(now, color, Modifier.height(height * dial))
                // These have faces of their own; that of the photos is [PhotoTable].
                ClockStyle.Forest, ClockStyle.Seventies, ClockStyle.Photos -> Unit
            }
            if (half.isNotEmpty()) {
                Text(
                    half,
                    color = color.copy(alpha = if (style == ClockStyle.Minimal) 0.3f else 0.7f),
                    fontSize = with(LocalDensity.current) { (height * 0.07f).toSp() },
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        val dimmed = color.copy(alpha = if (style == ClockStyle.Minimal) 0.3f else 0.7f)
        // An upright picture is high but narrow.
        val high = min(height * 0.055f, width * 0.06f)
        val lineSize = with(LocalDensity.current) { high.toSp() }
        // Lying, the lowest line stands beside what is in the corner. All keep clear of it, so that they stay in the middle.
        val within = if (width < height) Modifier else Modifier.widthIn(max = width - corner.width * 2)
        for ((index, line) in lines.withIndex()) {
            if (line.plain) {
                Words(line.text, LocalTextStyle.current.copy(color = dimmed), high, if (width < height) 2 else 1, within)
            } else {
                val tint = ToneColors.of(line.tone, color)
                val held = when {
                    style == ClockStyle.Minimal -> tint.copy(alpha = 0.4f)
                    line.tone == Tone.Neutral -> dimmed
                    else -> tint
                }
                ItemLine(line, ItemSkin.of(style), held, high, still, within, stacked = width < height, shortBar = width < height * 1.5f)
            }
            // The weather comes right after the date (or first, where there is no date).
            if (weather != null && index == 0 && style != ClockStyle.Minimal) WeatherLine(weather, dimmed, height * 0.1f, lineSize)
        }
        if (weather != null && (style == ClockStyle.Minimal || lines.isEmpty())) WeatherLine(weather, dimmed, height * 0.1f, lineSize)
    }
}

@Composable
private fun WeatherLine(weather: Pair<String, String>, color: Color, iconSize: Dp, textSize: TextUnit) {
    Row(horizontalArrangement = Arrangement.spacedBy(iconSize * 0.3f), verticalAlignment = Alignment.CenterVertically) {
        WeatherIcon(weather.first, color, iconSize)
        if (weather.second.isNotEmpty()) Text(weather.second, color = color, fontSize = textSize)
    }
}

/** Five signs, as the clocks with four digit places want them: with twelve hours the first place may stay empty. */
internal fun hhmm(now: LocalDateTime) = TimeFormat.digits(now.hour, now.minute).padStart(5)

@Composable
private fun TextClock(now: LocalDateTime, color: Color, size: Dp, weight: FontWeight) {
    Text(TimeFormat.digits(now.hour, now.minute), color = color, fontWeight = weight, fontSize = with(LocalDensity.current) { size.toSp() })
}
