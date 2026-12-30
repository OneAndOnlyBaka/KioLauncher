// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.oneandonlybaka.kiolauncher.photos.Caption
import io.github.oneandonlybaka.kiolauncher.photos.PhotoFrame
import io.github.oneandonlybaka.kiolauncher.photos.Print
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val FALL_MS = 900

/** The height of the letters on a print, in parts of its longer side, and how much smaller they may get. */
private const val WRITING = 0.075f
private const val SMALLEST = 0.75f

/** So that the prints hide less of what is written on the others. */
private const val SMALLER_WITH_CAPTIONS = 0.9f
private val PRINT_WHITE = Color(0xFFFAF8F2)

/** Where the things lie, in parts of the picture's width and height. */
private class Arrangement(
    val paper: Offset,
    val paperSize: Offset,
    val paperTurn: Float,
    val watch: Offset,
    val places: List<Offset>,
)

private val LANDSCAPE = Arrangement(
    paper = Offset(0.012f, 0.02f),
    paperSize = Offset(0.395f, 1.15f),
    paperTurn = -2.5f,
    watch = Offset(0.285f, 0.805f),
    places = listOf(Offset(0.555f, 0.28f), Offset(0.85f, 0.27f), Offset(0.58f, 0.74f), Offset(0.87f, 0.73f)),
)

private val PORTRAIT = Arrangement(
    paper = Offset(0.05f, 0.015f),
    paperSize = Offset(0.86f, 0.55f),
    paperTurn = -1.8f,
    watch = Offset(0.68f, 0.475f),
    places = listOf(Offset(0.27f, 0.665f), Offset(0.74f, 0.69f), Offset(0.30f, 0.88f), Offset(0.76f, 0.885f)),
)

/**
 * A table with photos scattered over it. At the left, or on top where the picture is upright, lies
 * a newspaper with date, weather and news, and on it a pocket watch with the time.
 */
@Composable
fun PhotoTable(
    now: LocalDateTime,
    prints: List<Print>,
    /** Whether place and day are written on them. */
    captions: Boolean,
    weather: NewsWeather?,
    page: FrontPage,
    /** How far newspaper and watch are moved against burn-in. The photos change by themselves. */
    shift: DpOffset,
    still: Boolean = false,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = AbsoluteAlignment.TopLeft) {
        val width = maxWidth
        val height = maxHeight
        val upright = width < height * 0.95f
        val lie = if (upright) PORTRAIT else LANDSCAPE
        Wood(Modifier.fillMaxSize())
        val watch = with(LocalDensity.current) {
            WatchPlace(
                Offset((width * lie.watch.x + shift.x).toPx(), (height * lie.watch.y + shift.y).toPx()),
                (if (upright) minOf(width * 0.21f, height * 0.115f) else minOf(height * 0.18f, width * 0.115f)).toPx(),
                chainToRight = upright,
            )
        }
        Newspaper(
            now.toLocalDate(),
            weather,
            page,
            // The chain rises a little above the watch before it falls.
            readable = with(LocalDensity.current) { (watch.bow.y - watch.radius * 0.12f).toDp() } - height * lie.paper.y - shift.y,
            modifier = Modifier
                .absoluteOffset(width * lie.paper.x + shift.x, height * lie.paper.y + shift.y)
                // It may go beyond the picture: the newspaper does not end where the table does.
                .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                .size(width * lie.paperSize.x, height * lie.paperSize.y)
                .graphicsLayer { rotationZ = lie.paperTurn },
            still = still,
        )
        val longest = if (upright) minOf(width * 0.47f, height * 0.235f) else minOf(width * 0.33f, height * 0.53f)
        for (print in prints) key(print.serial) {
            val place = lie.places[print.place % lie.places.size]
            Photograph(
                print,
                caption = print.picture.caption.takeIf { captions },
                covered = prints.any { it.place == print.place && it.serial > print.serial },
                longest = with(LocalDensity.current) { longest.toPx() } * if (captions) SMALLER_WITH_CAPTIONS else 1f,
                room = with(LocalDensity.current) { (height * (1f - place.y)).toPx() },
                modifier = Modifier.absoluteOffset(width * place.x, height * place.y),
            )
        }
        PocketWatch(now.toLocalTime(), watch)
    }
}

/** A print with a white border around the picture, its middle at the place it is put; [room] is how far it is from there to the lower edge. */
@Composable
private fun Photograph(print: Print, caption: Caption?, covered: Boolean, longest: Float, room: Float, modifier: Modifier) {
    // One that has been lying there does not fall again when the clock comes back into sight.
    val fall = remember { Animatable(if (SystemClock.elapsedRealtime() - print.fellAt > 2 * FALL_MS) 1f else 0f) }
    LaunchedEffect(Unit) { fall.animateTo(1f, tween(FALL_MS, easing = FastOutSlowInEasing)) }
    // The one below goes once the new one lies on it: it may be of another shape and would look out.
    val there by animateFloatAsState(if (covered) 0f else 1f, tween(600, delayMillis = if (covered) FALL_MS else 0), label = "covered")
    // Always the same for one print, but different from the one before it.
    val chance = remember { Random(print.serial * 7919 + 17) }
    val turn = remember { chance.nextDouble(2.0, 8.0).toFloat() * if ((print.serial / PhotoFrame.PLACES + print.place) % 2 == 0) 1f else -1f }
    val aside = remember { Offset(chance.nextDouble(-0.04, 0.04).toFloat(), chance.nextDouble(-0.03, 0.03).toFloat()) }

    val image = print.picture.image
    val written = caption?.let { written(it) }
    // An upright one may need two lines at its foot.
    val scale = longest / maxOf(image.width, image.height) * if (image.height <= image.width) 1f else if (written == null) 0.94f else 0.82f
    val photo = Size(image.width * scale, image.height * scale)
    val border = longest * 0.045f
    val writing = rememberTextMeasurer()
    val density = LocalDensity.current
    // The neighbours lie over the corners, so the writing keeps away from them.
    val line = remember(written, photo, density) { written?.let { writing.fitted(density, it, photo.width * if (photo.width > photo.height) 0.78f else 0.94f, longest * WRITING) } }
    val foot = maxOf(border * 2.2f, if (line == null) 0f else line.size.height + border * 0.7f)
    val paper = Size(photo.width + 2 * border, photo.height + border + foot)
    Box(modifier) {
        Canvas(
            Modifier.aroundPoint(paper).graphicsLayer {
                clip = false
                alpha = there * (fall.value * 2.5f).coerceAtMost(1f)
                val high = 1f - fall.value
                scaleX = 1f + high * 0.45f
                scaleY = scaleX
                rotationZ = turn + high * 14f
                translationX = aside.x * longest
                // What is written at the foot is not to hang over the edge of the table.
                val low = if (line == null) aside.y * longest else minOf(aside.y * longest, room - paper.height / 2 - photo.width * 0.05f)
                translationY = low - high * longest * 0.25f
            },
        ) {
            val corner = Offset.Zero
            softShadow(corner, paper, longest * 0.035f)
            drawRect(PRINT_WHITE, corner, paper)
            drawRect(Color(0x22000000), corner, paper, style = Stroke(1f))
            drawImage(
                image,
                dstOffset = IntOffset((corner.x + border).roundToInt(), (corner.y + border).roundToInt()),
                dstSize = IntSize(photo.width.roundToInt().coerceAtLeast(1), photo.height.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.Medium,
            )
            // A turned picture has jagged edges, a stroke has not.
            drawRect(PRINT_WHITE, Offset(corner.x + border, corner.y + border), photo, style = Stroke(3f))
            if (line != null) {
                val below = corner.y + border + photo.height
                drawText(line, topLeft = Offset((paper.width - line.size.width) / 2, below + (corner.y + paper.height - below - line.size.height) / 2))
            }
        }
    }
}

/** As large as [paper], but with its middle where it is put. Text would not be drawn at all outside its own canvas. */
private fun Modifier.aroundPoint(paper: Size) = layout { measurable, _ ->
    val size = Constraints.fixed(paper.width.roundToInt(), paper.height.roundToInt())
    val placed = measurable.measure(size)
    layout(0, 0) { placed.place(-placed.width / 2, -placed.height / 2) }
}

/** "Paris, 9 Jul 2024", or the half of it that is known. */
private fun written(caption: Caption): Pair<String?, String?>? {
    val date = caption.date?.format(TimeFormat.date("dMMMyyyy", "d MMM yyyy"))
    return if (caption.place == null && date == null) null else caption.place to date
}

/**
 * Place and date no wider than [width]: on one line, if need be a little smaller, else on two. Only
 * a name that is too long even then is cut short.
 */
private fun TextMeasurer.fitted(density: Density, text: Pair<String?, String?>, width: Float, high: Float): TextLayoutResult {
    val (place, date) = text
    fun set(place: String?, between: String, high: Float) = measure(
        listOfNotNull(place, date).joinToString(between),
        TextStyle(color = Color(0xFF3A3A44), fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, fontSize = with(density) { high.toSp() }),
        softWrap = false,
    )
    val whole = set(place, ", ", high)
    if (whole.size.width <= width) return whole
    val smaller = high * width / whole.size.width
    // Rounded up, the letters may come out a trifle wider than reckoned.
    if (smaller >= high * SMALLEST) return set(place, ", ", smaller * 0.98f)
    var letters = place?.length ?: 0
    var fitted = set(place, "\n", high * SMALLEST)
    while (fitted.size.width > width && letters > 1) {
        letters--
        fitted = set(place!!.take(letters).trimEnd() + "…", "\n", high * SMALLEST)
    }
    return fitted
}

/** The shadow of something flat lying on the table, with the light from the upper left. */
internal fun DrawScope.softShadow(topLeft: Offset, size: Size, soft: Float, corner: Float = 0f) = drawIntoCanvas { canvas ->
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        setShadowLayer(soft, soft * 0.35f, soft * 0.55f, 0x99000000.toInt())
    }
    canvas.nativeCanvas.drawRoundRect(topLeft.x, topLeft.y, topLeft.x + size.width, topLeft.y + size.height, corner, corner, paint)
}

/** The table: dark boards. Painted once into a picture, since it has thousands of strokes. */
@Composable
private fun Wood(modifier: Modifier) {
    Box(
        modifier.drawWithCache {
            val picture = ImageBitmap(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
            CanvasDrawScope().draw(this, layoutDirection, Canvas(picture), size) { boards() }
            onDrawBehind { drawImage(picture) }
        },
    )
}

private fun DrawScope.boards() {
    val random = Random(11)
    val count = 5
    val high = size.height / count
    val line = Stroke(maxOf(1f, size.height * 0.0016f))
    for (board in 0 until count) {
        val top = board * high
        val tone = lerp(Color(0xFF3A2416), Color(0xFF4A2F1D), random.nextFloat())
        drawRect(Brush.verticalGradient(listOf(lerp(tone, Color.White, 0.05f), tone, lerp(tone, Color.Black, 0.18f)), startY = top, endY = top + high), Offset(0f, top), Size(size.width, high))
        repeat(46) {
            val y = top + high * random.nextFloat()
            val swing = high * random.nextDouble(0.01, 0.06).toFloat()
            val pace = random.nextDouble(1.5, 4.0)
            val start = random.nextDouble(0.0, 6.0)
            val grain = Path().apply {
                moveTo(0f, y)
                for (i in 1..40) lineTo(size.width * i / 40f, (y + swing * sin(start + pace * i / 40.0 * 3).toFloat()).coerceIn(top, top + high))
            }
            drawPath(grain, (if (random.nextInt(4) == 0) Color(0xFF8A5E3C) else Color.Black).copy(alpha = random.nextDouble(0.05, 0.22).toFloat()), style = line)
        }
        drawRect(Color(0xB0100804), Offset(0f, top + high - size.height * 0.004f), Size(size.width, size.height * 0.004f))
    }
    drawRect(Brush.radialGradient(0.4f to Color.Transparent, 1f to Color(0x99000000), center = center, radius = maxOf(size.width, size.height) * 0.68f))
}
