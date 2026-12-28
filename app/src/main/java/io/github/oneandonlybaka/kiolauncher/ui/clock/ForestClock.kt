// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlin.math.min

/** How often, in milliseconds, each kind of movement in the wood is worked out anew. */
private const val SWAY_BEAT = 100L
private const val TWINKLE_BEAT = 500L
private const val SUNLIGHT_BEAT = 2000L

// Rain, snow and hail fall faster than the wind sways: they get a quicker beat of their own.
private const val FALLING_BEAT = 50L

/** While somebody is in the wood the passers-by are drawn anew this often, in milliseconds. */
private const val STAGE_BEAT = 80L

/** The longest the stage clock sleeps in an empty wood before it looks at the time again, in milliseconds. */
private const val LONGEST_STAGE_WAIT = 30_000L

/**
 * The picture behind the Black Forest clock: a look into a thicket of firs, row behind row over the
 * whole picture, with the wind going through them. Now and then an animal of these woods or a
 * figure of its tales walks past between the trunks, and the weather in the wood is the weather
 * Home Assistant reports. All of it is drawn here from a few numbers; no pictures.
 *
 * A wall panel shows this all day, so it has to be cheap. The rows of firs behind are one picture
 * that stands still. What the wind moves – the crowns of the nearest firs, the young ones, ferns
 * and grass – is drawn once and kept; the wind only turns these kept pictures a little about
 * their feet. Worked out anew for every frame are only the weather and whoever passes.
 */
@Composable
fun ForestScene(color: Color, modifier: Modifier = Modifier, condition: String? = null, still: Boolean = false) {
    val sky = Sky.of(condition)
    val began = remember { System.currentTimeMillis() }
    val sway = runningSeconds(still, SWAY_BEAT)
    val twinkle = runningSeconds(still, TWINKLE_BEAT)
    val sunlight = runningSeconds(still, SUNLIGHT_BEAT)
    val falling = runningSeconds(still || !sky.falling, FALLING_BEAT)
    val stage = stageClock(still)
    val snow = sky.snow
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        // The ferns behind whoever passes, and in front the crowns of the nearest firs, the young
        // firs, moss, ferns, grass and mushrooms: each drawn once and kept.
        val behind = remember(w, h, color, snow) { grown(density, litterFerns(w, h, shade(color, 0.135f))) }
        val before = remember(w, h, color, snow) { grown(density, nearGrowth(w, h, color, snow)) }
        // The sheets are several megabytes of picture each. Given back at once when they are no
        // longer shown, instead of whenever the memory is next tidied up.
        DisposableEffect(behind, before) {
            onDispose {
                behind.sheet.asAndroidBitmap().recycle()
                before.sheet.asAndroidBitmap().recycle()
            }
        }

        if (sky.stars) Canvas(Modifier.fillMaxSize()) { stars(color, twinkle.floatValue) }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            standingWood(color, sky, sunlight)
        }
        Canvas(Modifier.fillMaxSize()) {
            val t = sway.floatValue
            growth(behind, t, sky.gale)
            // Whoever passes walks between the rows: behind the nearest trunks and the young growth.
            val clock = stage.longValue
            cast(shade(color, 0.42f), clock, (clock - began) / 1000f) { x -> floorY(x) * size.height }
            // The nearest firs: at eye level only their trunks, the boughs begin high up.
            trunks(shade(color, 0.15f), snow)
            growth(before, t, sky.gale)
            weather(color, sky, if (sky.falling) falling.floatValue else t)
            fadingEdges()
        }
    }
}

/**
 * Seen from among the trees: firs standing close, row behind row, each nearer row a little
 * stronger, all of it faint enough to read the time on. Solid shades, not see-through ones: a
 * nearer row hides what stands behind it. These rows stand still and are kept as one picture. Only
 * the [sunlight] between them changes, and that slowly; it is read only where the sun shines.
 */
private fun DrawScope.standingWood(color: Color, sky: Sky, sunlight: FloatState) {
    val snow = sky.snow
    thicket(shade(color, 0.045f), seed = 3, firs = 36, low = 0.50f, high = 0.80f, foot = 0.93f, snow = snow)
    // Between the trunks it does not stay black: the depth of the wood shows as a dim haze.
    drawRect(
        Brush.verticalGradient(0.45f to Color.Transparent, 0.8f to shade(color, 0.05f), 1f to shade(color, 0.05f)),
    )
    thicket(shade(color, 0.07f), seed = 5, firs = 26, low = 0.62f, high = 0.98f, foot = 0.94f, snow = snow)
    if (sky.shafts) shafts(color, sunlight.floatValue)
    forestFloor(shade(color, if (snow) 0.24f else 0.10f))
    thicket(shade(color, 0.10f), seed = 7, firs = 16, low = 0.80f, high = 1.15f, foot = 0.95f, snow = snow)
    // What lies on the floor behind whoever passes.
    litter(shade(color, 0.135f), snow)
}

/** The woods fade out towards both sides instead of ending at an edge. */
private fun DrawScope.fadingEdges() {
    val edge = size.width * 0.08f
    drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), 0f, edge), Offset.Zero, Size(edge, size.height))
    drawRect(
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), size.width - edge, size.width),
        Offset(size.width - edge, 0f),
        Size(edge, size.height),
    )
}

/**
 * The time by which the passers-by are drawn. It only runs while somebody is in the wood; in
 * between it waits for the next scene, so an empty wood costs nothing here.
 */
@Composable
private fun stageClock(still: Boolean): MutableLongState {
    val clock = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            clock.longValue = now
            val wait = untilNextScene(now)
            delay(if (wait == 0L) STAGE_BEAT else min(wait, LONGEST_STAGE_WAIT))
        }
    }
    return clock
}

/**
 * Seconds that run while the picture is shown, counted in steps of [every] milliseconds; they
 * stand while [still] is set and go on from where they were afterwards. Read the value only
 * while drawing: then a new second redraws the picture and nothing else.
 */
@Composable
internal fun runningSeconds(still: Boolean, every: Long): MutableFloatState {
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(still, every) {
        if (still) return@LaunchedEffect
        val start = System.nanoTime() - (seconds.floatValue * 1e9).toLong()
        while (true) {
            seconds.floatValue = (System.nanoTime() - start) / 1e9f
            delay(every)
        }
    }
    return seconds
}

/** [color] darkened towards the black it stands on. */
internal fun shade(color: Color, part: Float) = Color(color.red * part, color.green * part, color.blue * part)

/** A number between 0 and 1 that is always the same for the same [seed] and [index]. */
internal fun chance(seed: Int, index: Int): Float {
    var x = seed * 374761393 + index * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFF) / 65535f
}
