// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.ceil

/** One way to write a text: its size as a part of the usual one, in how many lines, and whether words may be hyphenated. */
internal data class Setting(val size: Float, val lines: Int, val hyphens: Boolean)

/**
 * The ways to write a text that has room for [lines] lines of the usual size, the best one first: whole words, a little
 * smaller if need be, then hyphenated ones, then small ones. Smaller writing gets the lines that fit into the same height.
 */
internal fun settings(lines: Int): List<Setting> {
    fun of(sizes: List<Float>, hyphens: Boolean) = sizes.map { Setting(it, maxOf(lines, (lines / it + 0.3f).toInt()), hyphens) }
    val (large, small) = SIZES.partition { it >= STILL_LARGE }
    return of(large, hyphens = false) + of(large, hyphens = true) + small.flatMap { of(listOf(it), hyphens = false) + of(listOf(it), hyphens = true) }
}

/**
 * What was written last, so that a countdown beside the words does not have them measured anew every second. Two of them
 * are kept, for a place may ask for the size before it decides on the room.
 */
private class Written(val text: String, val style: TextStyle, val high: Float, val room: Constraints, val result: TextLayoutResult)

/**
 * Words with room for [lines] lines of the size [high]. The room decides how they are written (see [settings]), not the
 * number of letters. Words are divided only where the rules of the tablet's language allow it; Android knows these for
 * many languages, and in the others words stay whole. The size is found while the place is measured, so nothing jumps
 * when the next item takes its turn.
 */
@Composable
internal fun Words(text: String, style: TextStyle, high: Dp, lines: Int, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) {
    val measurer = rememberTextMeasurer()
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Nothing is to be drawn anew because of it.
    val last = remember { arrayOfNulls<Written>(2) }
    Layout(
        modifier.semantics { this.text = AnnotatedString(text) }.clipToBounds().drawBehind { laid?.let { drawText(it, topLeft = Offset(-it.start, 0f)) } },
    ) { _, room ->
        val size = high.toPx()
        val known = last.firstOrNull { it != null && it.text == text && it.style == style && it.high == size && it.room == room }
        val result = known?.result ?: run {
            // Without the theme's line height: it is fixed and would not follow the size of the writing.
            val written = style.copy(textAlign = align, lineHeight = TextUnit.Unspecified)
            fitted(text, settings(lines)) { words, setting, even ->
                measurer.measure(
                    words,
                    written.copy(fontSize = (high * setting.size).toSp(), hyphens = if (setting.hyphens) Hyphens.Auto else Hyphens.None, lineBreak = if (even) LineBreak.Heading else LineBreak.Simple),
                    TextOverflow.Ellipsis,
                    maxLines = setting.lines,
                    constraints = Constraints(maxWidth = room.maxWidth, maxHeight = room.maxHeight),
                    layoutDirection = layoutDirection,
                    density = this,
                )
            }.also {
                last[1] = last[0]
                last[0] = Written(text, style, size, room, it)
            }
        }
        // As wide as its longest line: what stands beside it follows closely.
        layout(room.constrainWidth(ceil(result.end - result.start).toInt()), room.constrainHeight(result.size.height)) { laid = result }
    }
}

private fun fitted(text: String, settings: List<Setting>, measure: (words: String, setting: Setting, even: Boolean) -> TextLayoutResult): TextLayoutResult {
    // Short remains of a word only where nothing else is left.
    for (remains in listOf(false, true)) for (setting in settings) {
        val result = measure(text, setting, false)
        if (result.shortened) continue
        val cuts = result.ends.filter { cutsWord(text, it) }
        if (cuts.isEmpty()) {
            // Lines of about the same length, instead of a single word left for the last one.
            val even = if (result.lineCount > 1) measure(text, setting.copy(hyphens = false), true) else result
            return if (even.shortened || even.ends.any { cutsWord(text, it) }) result else even
        }
        if (!remains && cuts.any { shortRemains(text, it) }) continue
        // Where no syllable fits, Android cuts a word anywhere and without a hyphen, at the same place as without hyphenation.
        if (setting.hyphens && measure(text, setting.copy(hyphens = false), false).ends.none { it in cuts }) return result
    }
    // Too much for the place: as many words as there is room for.
    val smallest = settings.last()
    var words = text
    while (true) {
        val result = measure(words, smallest, false)
        if (!result.shortened) return result
        words = withoutLastWord(words) ?: return measure(words, Setting(smallest.size, 1, hyphens = false), false)
    }
}

private val TextLayoutResult.shortened get() = hasVisualOverflow || isLineEllipsized(lineCount - 1)

private val TextLayoutResult.start get() = (0 until lineCount).minOf { getLineLeft(it) }
private val TextLayoutResult.end get() = (0 until lineCount).maxOf { getLineRight(it) }

/** Where the lines end, without the last one. */
private val TextLayoutResult.ends get() = (0 until lineCount - 1).map { getLineEnd(it) }

/** Whether a line that ends before the sign at [end] ends in the middle of a word. */
internal fun cutsWord(text: String, end: Int): Boolean =
    end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit() &&
        !Character.isIdeographic(text[end].code)

/** Whether a word divided at [end] has only a few letters on one of the two lines: allowed, but hard to read ("Sen-sor"). */
internal fun shortRemains(text: String, end: Int): Boolean =
    text.take(end).takeLastWhile { it.isLetterOrDigit() }.length < LEAST_PART || text.drop(end).takeWhile { it.isLetterOrDigit() }.length < LEAST_PART

/** The text with "…" in place of its last word, or null if nothing to read would be left. */
internal fun withoutLastWord(text: String): String? {
    val words = text.removeSuffix("…").trimEnd()
    val blank = words.lastIndexOf(' ')
    val left = if (blank <= 0) "" else words.take(blank).trimEnd(' ', ',', ';', ':', '-', '–')
    return if (left.none { it.isLetterOrDigit() }) null else "$left…"
}

/** From here on writing is small: words are rather hyphenated than written smaller than this. */
private const val STILL_LARGE = 0.76f

private const val LEAST_PART = 4

/** The last one can still be read from a step away. */
private val SIZES = listOf(1f, 0.92f, 0.84f, 0.76f, 0.7f, 0.64f, 0.58f)
