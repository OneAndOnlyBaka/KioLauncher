// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.oneandonlybaka.kiolauncher.board.BoardLine
import io.github.oneandonlybaka.kiolauncher.board.Reading
import kotlinx.coroutines.delay

/** Two seconds for one turn of a spinner. */
private const val STEP_MS = 2_000L / SPINNER_STEPS

/** Counts the steps of a spinner, and stands while nobody can see it. */
@Composable
private fun spinnerStep(still: Boolean): State<Int> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(0, still, lifecycle) {
        if (!still) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(STEP_MS)
                value = (value + 1) % SPINNER_STEPS
            }
        }
    }
}

/**
 * One line from Home Assistant in the manner of a clock: icon, words, and how far it is. The words give way where the
 * room is short, the figures never. [high] is the size of the writing.
 */
@Composable
internal fun ItemLine(
    line: BoardLine,
    skin: ItemSkin,
    color: Color,
    high: Dp,
    still: Boolean,
    modifier: Modifier = Modifier,
    /** How far it is stands below the words, where the room beside a clock is narrow. */
    stacked: Boolean = false,
    /** Writes the words where the clock has a lettering of its own. */
    words: @Composable (Modifier) -> Unit = { Words(line.text, skin.writing(color), high, if (stacked) 2 else 1, it) },
) {
    if (!stacked) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.5f)) {
            Named(line, skin, color, high, words)
            Measured(line, skin, color, high, still)
            Remark(line, skin, color, high)
        }
        return
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(high * 0.3f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.4f)) {
            Named(line, skin, color, high, words)
            if (line.reading == null) Remark(line, skin, color, high)
        }
        if (line.reading != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(high * 0.4f)) {
                // The bar gives way to the figures.
                Measured(line, skin, color, high, still, Modifier.weight(1f, fill = false))
                Remark(line, skin, color, high)
            }
        }
    }
}

@Composable
private fun RowScope.Named(line: BoardLine, skin: ItemSkin, color: Color, high: Dp, words: @Composable (Modifier) -> Unit) {
    if (line.icon != null) {
        val outline = iconOutline(line.icon)
        // The place is kept while the picture is being looked up, so that nothing jumps.
        Canvas(Modifier.size(high * 1.35f)) { if (outline != null) with(skin) { picture(outline, color) } }
    }
    words(Modifier.weight(1f, fill = false))
}

@Composable
private fun Measured(line: BoardLine, skin: ItemSkin, color: Color, high: Dp, still: Boolean, bar: Modifier = Modifier) {
    when (val reading = line.reading) {
        null -> Unit
        Reading.Spinner -> {
            val step = spinnerStep(still)
            // Read while drawing: only this picture is made anew at each step, not the whole line.
            Canvas(Modifier.size(high)) { with(skin) { spinner(step.value, color) } }
        }
        is Reading.Bar -> {
            Canvas(bar.width(high * BAR_LENGTH).height(high * 0.5f)) {
                // Where a crowded clock leaves no room the canvas has no height, and a pattern would never reach its end.
                if (size.height < 1f) return@Canvas
                val turned = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                scale(turned, 1f) { with(skin) { bar(reading.part, color) } }
            }
            skin.Figures(reading.figures, reading.countdown, color, high * 0.9f)
        }
    }
}

/** Whose turn it is in the category, and how many urgent ones wait. */
@Composable
private fun Remark(line: BoardLine, skin: ItemSkin, color: Color, high: Dp) {
    val text = listOfNotNull(line.turn, line.waiting.takeIf { it > 0 }?.let { "+$it" }).joinToString("  ").ifEmpty { return }
    Text(
        text,
        style = skin.writing(color.copy(alpha = color.alpha * 0.7f)).copy(fontSize = with(LocalDensity.current) { (high * 0.6f).toSp() }),
        maxLines = 1,
        softWrap = false,
    )
}

/**
 * Words in up to [lines] lines. A word too long for its line makes the writing smaller, within limits, rather than being
 * cut in two. The size is found while the place is measured, so that nothing jumps when the next item takes its turn.
 */
@Composable
internal fun Words(text: String, style: TextStyle, high: Dp, lines: Int, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    // Without the theme: its line height is fixed and would not follow the size of the writing.
    val written = style.copy(textAlign = TextAlign.Center)
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    Layout(
        modifier.semantics { this.text = AnnotatedString(text) }.clipToBounds().drawBehind { laid?.let { drawText(it) } },
    ) { _, room ->
        fun at(size: Float) = measurer.measure(
            text, written.copy(fontSize = (high * size).toSp()), TextOverflow.Ellipsis,
            maxLines = lines, constraints = Constraints(maxWidth = room.maxWidth, maxHeight = room.maxHeight), layoutDirection = layoutDirection, density = this,
        )
        var size = 1f
        var result = at(size)
        while (size > SMALLEST && (0 until result.lineCount - 1).any { cutsWord(text, result.getLineEnd(it)) }) {
            size -= 0.05f
            result = at(size)
        }
        layout(room.constrainWidth(result.size.width), room.constrainHeight(result.size.height)) { laid = result }
    }
}

/** Whether a line that ends before the sign at [end] ends in the middle of a word. */
internal fun cutsWord(text: String, end: Int): Boolean =
    end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit() &&
        !Character.isIdeographic(text[end].code)

private const val BAR_LENGTH = 5f

/** How small long words may become, as a part of their usual size. */
private const val SMALLEST = 0.58f
