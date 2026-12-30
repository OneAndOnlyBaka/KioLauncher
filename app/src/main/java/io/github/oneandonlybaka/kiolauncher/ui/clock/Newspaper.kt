// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import java.time.LocalDate

/** What can be read in the newspaper besides the date and the weather. */
data class FrontPage(
    val headline: String?,
    /** The rest of the message the headline is from. */
    val story: String?,
    /** Short reports on what is wrong with the tablet or the photos. */
    val reports: List<String>,
    /** Next alarm, timers and the like, first to go when room is short. */
    val ads: List<BoardLine>,
) {
    companion object {
        /**
         * The newest message makes the headline; without one the most important of the [troubles],
         * which come in that order. A message has a title, a text or both.
         */
        fun of(title: String?, text: String?, troubles: List<String>, ads: List<BoardLine>): FrontPage {
            val message = listOfNotNull(title, text).map { it.trim() }.filter { it.isNotEmpty() }
            return FrontPage(
                headline = message.firstOrNull() ?: troubles.firstOrNull(),
                story = message.getOrNull(1),
                reports = if (message.isEmpty()) troubles.drop(1) else troubles,
                ads = ads,
            )
        }
    }
}

private const val STORY = "story"

internal val INK = Color(0xFF2B2620)

/** Condition as Home Assistant names it, in words, and the temperature. */
data class NewsWeather(val condition: String, val words: String?, val temperature: String?)

/**
 * An open newspaper: its left page has the size it is given, the right one lies beside that. Only
 * the date, the weather and the news can be read, down to [readable]; everything else is grey lines.
 */
@Composable
fun Newspaper(date: LocalDate, weather: NewsWeather?, page: FrontPage, readable: Dp, modifier: Modifier = Modifier, still: Boolean = false) {
    BoxWithConstraints(modifier.drawWithCache {
        val sheets = Sheets(size)
        onDrawBehind { doublePage(sheets) }
    }) {
        val width = maxWidth
        Column(Modifier.fillMaxSize().padding(start = width * 0.07f, end = width * 0.12f, top = width * 0.045f)) {
            Column(Modifier.fillMaxWidth().height(readable - width * 0.045f)) {
                // Smaller print where the page is wide but little of it can be read.
                val unit = min(width, readable * 1.65f)
                Masthead(date, unit)
                if (weather != null) WeatherReport(weather, unit)
                News(page, unit, still)
            }
            Canvas(Modifier.fillMaxSize().padding(top = width * 0.02f)) { articles(Offset.Zero, size, columns = 3, seed = 3) }
        }
    }
}

@Composable
private fun Masthead(date: LocalDate, width: Dp) {
    val day = date.format(TimeFormat.date("EEEE", "EEEE")).replaceFirstChar { it.titlecase(TimeFormat.locale) }
    // The name of the paper, in the Fraktur such names are printed in.
    FittedLine(day, printed(FontWeight.Normal).copy(fontFamily = ForestType.family), width * 0.165f)
    Rule(width * 0.008f)
    Spacer(Modifier.height(width * 0.006f))
    Rule(width * 0.003f)
    FittedLine(date.format(TimeFormat.date("dMMMMyyyy", "d MMMM yyyy")), printed(FontWeight.Medium), width * 0.075f)
    Rule(width * 0.003f)
}

@Composable
private fun WeatherReport(weather: NewsWeather, width: Dp) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = width * 0.012f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(width * 0.035f),
    ) {
        WeatherIcon(weather.condition, INK, width * 0.13f)
        if (weather.temperature != null) Text(weather.temperature, style = printed(FontWeight.Bold).sized(width * 0.085f), maxLines = 1, softWrap = false)
        if (weather.words != null) {
            Text(
                weather.words,
                style = printed(FontWeight.Normal).copy(fontStyle = FontStyle.Italic).sized(width * 0.052f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    Rule(width * 0.003f)
}

@Composable
private fun News(page: FrontPage, width: Dp, still: Boolean) {
    AsRoomAllows(width * 0.018f, Modifier.fillMaxSize().padding(top = width * 0.018f)) {
        if (page.headline != null) {
            Text(page.headline, style = printed(FontWeight.Black).sized(width * 0.07f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (page.story != null) {
            // It stands on the message's card as well, so it is the first to give way.
            Text(page.story, Modifier.layoutId(STORY), style = printed(FontWeight.Normal).sized(width * 0.052f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        for (report in page.reports) {
            Text("▪ $report", style = printed(FontWeight.Bold).sized(width * 0.05f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        for (pair in page.ads.chunked(2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(width * 0.02f)) {
                for (ad in pair) Ad(ad, width, still, Modifier.weight(1f).fillMaxHeight())
            }
        }
        // The room that is left is filled as the rest of the page is.
        Canvas(Modifier.fillMaxSize()) { articles(Offset.Zero, size, columns = 3, seed = 8) }
    }
}

/** Two lines in a frame, as in the classified ads; one from Home Assistant with its icon and how far it is. */
@Composable
private fun Ad(line: BoardLine, width: Dp, still: Boolean, modifier: Modifier) {
    Box(modifier.border(1.dp, INK.copy(alpha = 0.6f)).padding(horizontal = width * 0.015f, vertical = width * 0.006f), contentAlignment = Alignment.Center) {
        if (!line.plain) {
            val ink = ToneColors.ink(line.tone)?.let { Color(it) } ?: INK
            val skin = ItemSkin.of(ClockStyle.Photos)
            ItemLine(line, skin, ink, width * 0.044f, still, stacked = true) { words ->
                // A timer: its time changes every second and must not have its name fitted anew each time.
                val name = line.text.substringAfter('\n', "")
                if (name.isEmpty()) {
                    Words(line.text, skin.writing(ink), width * 0.044f, 2, words)
                } else {
                    Column(words, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(line.text.substringBefore('\n'), style = skin.writing(ink).sized(width * 0.044f), maxLines = 1, softWrap = false)
                        Words(name, skin.writing(ink), width * 0.044f, 1)
                    }
                }
            }
            return@Box
        }
        Words(line.text, LocalTextStyle.current.merge(printed(FontWeight.Normal)), width * 0.048f, 2)
    }
}

/**
 * One below the other. Who comes first is sure of a place, only the [STORY] waits for all others.
 * What does not fit any more is left out as a whole instead of cut through; the last one is the
 * filling and gets the room that remains.
 */
@Composable
private fun AsRoomAllows(gap: Dp, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        var room = constraints.maxHeight
        val filler = measurables.last()
        val fitting = HashMap<Measurable, Placeable>()
        for (measurable in (measurables - filler).sortedBy { it.layoutId == STORY }) {
            val placeable = measurable.measure(Constraints(maxWidth = constraints.maxWidth))
            if (placeable.height <= room) {
                fitting[measurable] = placeable
                room -= placeable.height + space
            }
        }
        fitting[filler] = filler.measure(Constraints(maxWidth = constraints.maxWidth, maxHeight = room.coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = 0
            for (measurable in measurables) fitting[measurable]?.let {
                it.placeRelative(0, y)
                y += it.height + space
            }
        }
    }
}

/** One line across the page, as large as it can be but no higher than [largest]. */
@Composable
private fun FittedLine(text: String, style: TextStyle, largest: Dp) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val full = style.sized(largest * 0.8f)
        val needed = measurer.measure(text, full, maxLines = 1, softWrap = false).size.width
        val part = (constraints.maxWidth * 0.99f / needed.coerceAtLeast(1)).coerceAtMost(1f)
        Box(Modifier.height(largest), contentAlignment = Alignment.Center) {
            Text(text, style = style.sized(largest * 0.8f * part), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun Rule(thickness: Dp) = Canvas(Modifier.fillMaxWidth().height(thickness)) { drawRect(INK) }

/** Its columns are narrow: words are hyphenated by the rules of the tablet's language, as in any newspaper. */
private fun printed(weight: FontWeight) = TextStyle(color = INK, fontFamily = FontFamily.Serif, fontWeight = weight, hyphens = Hyphens.Auto)

/** Sized with the page and not with Android's font size, as everything on the table is. */
@Composable
private fun TextStyle.sized(size: Dp): TextStyle = with(LocalDensity.current) { copy(fontSize = size.toSp(), lineHeight = (size * 1.12f).toSp()) }
