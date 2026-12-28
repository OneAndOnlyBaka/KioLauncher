// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One of those who live in the wood of the Black Forest clock, and how it moves: its outline from
 * [ForestShapes] and what its legs, head and body do while it walks, bounds, glides or flies.
 */
internal class Figure(
    val body: Array<FloatArray>,
    /** Share of the picture's height. */
    val tall: Float,
    /** Head and neck as a part of their own, turning about [pivot]; null where the figure has none. */
    val head: Array<FloatArray>? = null,
    val pivot: FloatArray? = null,
    /** Where the moving legs start, hind legs first; empty where the legs belong to the outline. */
    val hips: FloatArray = FloatArray(0),
    /** Thickness of a leg at the top, in the figure's own height. */
    val limb: Float = 0.05f,
    /** Length of a step, in the figure's own height. */
    val stride: Float = 0.3f,
    /** How far a figure without moving legs rocks from foot to foot, in degrees. */
    val rock: Float = 0f,
    /** A gown instead of legs: it trails and sways. */
    val gown: Boolean = false,
    /** How far behind the hip a hind foot stands, in the figure's own height: the haunch of an animal. */
    val haunch: Float = 0f,
    /** Walks upright in boots: the knees bend forwards. */
    val human: Boolean = false,
    /** A walking stick from the hand to the ground: x and y of both ends. */
    val stick: FloatArray? = null,
    /** Moves in bounds, the whole body leaving the ground: hare and squirrel. */
    val bound: Boolean = false,
    /** Flies: it rides the air up and down a little instead of standing on the ground. */
    val flyer: Boolean = false,
)

private const val RADIANS = PI.toFloat() / 180f

/** How far round its step each leg of a four-legged figure is, hind legs first: they go one after the other. */
private val FOUR_LEGGED_TURNS = floatArrayOf(0f, 3.14f, 1.57f, 4.71f)

/** A boot seen from the side, heel behind and toe in front: x in lengths of the foot, y in heights of the boot. */
private val BOOT = floatArrayOf(-0.3f, 0f, -0.3f, -1f, 0.25f, -1f, 0.75f, -0.45f, 0.78f, 0f)

/** Above this height (0 top .. 1 ground) a gown hangs still; over the length below it the gown trails and sways. */
private const val GOWN_WAIST = 0.35f
private const val GOWN_LENGTH = 0.65f

/**
 * Draws [figure] as [pose] has it: legs and stick first, the body over them and the head last.
 * [t] is the running second for the small movements; [ground] gives the floor's height at x 0..1.
 */
internal fun DrawScope.figure(color: Color, figure: Figure, scale: Float, pose: Pose, t: Float, ground: (Float) -> Float) {
    val unit = figure.tall * size.height * scale
    val moving = min(1f, pose.gait)
    // One step for every stride gone; the legs take turns.
    val phase = pose.way * size.width / (figure.stride * unit) * PI.toFloat()
    val bob = bob(figure, phase, moving, t)
    val foot = ground(pose.x) + unit * 0.02f
    val left = pose.x * size.width
    val lean = lean(figure, pose, phase, moving, t)
    val leanX = if (figure.hips.isNotEmpty()) (figure.hips[0] + figure.hips[figure.hips.size - 2]) / 2 else 0f
    val leanY = if (figure.hips.isNotEmpty()) figure.hips[1] else 1f
    val sway = sin(t * 1.3f)

    // Where a point of the figure's own drawing comes to lie in the picture.
    fun place(u: Float, v: Float): Offset {
        var a = u
        var b = v
        if (figure.gown && b > GOWN_WAIST) {
            val low = (b - GOWN_WAIST) / GOWN_LENGTH
            a += low * low * (0.035f * sway - 0.07f * moving)
        }
        val du = a - leanX
        val dv = b - leanY
        a = leanX + du * cos(lean) - dv * sin(lean)
        b = leanY + du * sin(lean) + dv * cos(lean)
        return Offset(left + pose.facing * a * unit, foot - (1f - b + pose.lift + bob) * unit)
    }

    for (i in 0 until figure.hips.size / 2) leg(color, figure, pose, i, phase, unit) { u, v -> place(u, v) }
    figure.stick?.let { s ->
        // The stick is set down ahead and swings back with every other step.
        drawLine(color, place(s[0], s[1]), place(s[2] + 0.06f * sin(phase) * moving, s[3]), 0.016f * unit, StrokeCap.Round)
    }
    drawPath(traced(figure.body) { u, v -> place(u, v) }, color)

    val head = figure.head ?: return
    val pivot = figure.pivot ?: return
    val nod = nod(pose, phase, moving, t)
    val turned = traced(head) { u, v ->
        val du = u - pivot[0]
        val dv = v - pivot[1]
        place(pivot[0] + du * cos(-nod) - dv * sin(-nod), pivot[1] + du * sin(-nod) + dv * cos(-nod))
    }
    drawPath(turned, color)
}

/** How far the whole figure is off the ground with its step, in its own height. */
private fun bob(figure: Figure, phase: Float, moving: Float, t: Float): Float = when {
    figure.bound -> 0.32f * abs(sin(phase)) * moving
    figure.flyer -> 0.12f * sin(t * 1.7f)
    figure.human -> 0.02f * abs(cos(phase)) * moving
    figure.hips.isNotEmpty() -> 0.012f * sin(2f * phase) * moving
    else -> 0f
}

/**
 * How far the whole figure leans, in radians. A figure that walks on its own two drawn feet rocks
 * from one to the other; one without a neck of its own bends as a whole when it lowers its head.
 */
private fun lean(figure: Figure, pose: Pose, phase: Float, moving: Float, t: Float): Float = when {
    figure.rock > 0f -> figure.rock * sin(phase) * moving
    // In a bound the nose goes up on the way up and down on the way down.
    figure.bound -> -11f * sin(2f * phase) * moving - pose.head * 0.5f
    figure.flyer -> 4f * sin(t * 1.7f + 1f)
    figure.head == null && !figure.gown -> -pose.head * 0.5f
    else -> 0f
} * RADIANS

/** How far the head is turned about its pivot, in radians: as the scene wants it, nodding with the step, and never quite still. */
private fun nod(pose: Pose, phase: Float, moving: Float, t: Float): Float {
    val idle = 1f - moving
    return (pose.head + 2.5f * sin(2f * phase) * moving + 1.8f * sin(t * 0.9f + pose.x * 20f) * idle) * RADIANS
}

/*
 * The parts below take [place] as a function and are inline, so that the function is worked into
 * them where they are used: drawing a frame makes no object for it.
 */

/** The [outlines] as one shape, each of their corner points put where [place] says. */
private inline fun traced(outlines: Array<FloatArray>, place: (Float, Float) -> Offset): Path {
    val shape = Path().apply { fillType = PathFillType.EvenOdd }
    for (outline in outlines) {
        for (k in outline.indices step 2) {
            val at = place(outline[k], outline[k + 1])
            if (k == 0) shape.moveTo(at.x, at.y) else shape.lineTo(at.x, at.y)
        }
        shape.close()
    }
    return shape
}

/** The [i]th moving leg: thigh and shin with the joint between, and a boot on a figure that wears them. */
private inline fun DrawScope.leg(color: Color, figure: Figure, pose: Pose, i: Int, phase: Float, unit: Float, place: (Float, Float) -> Offset) {
    val legs = figure.hips.size / 2
    val moving = min(1f, pose.gait)
    val hu = figure.hips[2 * i]
    val hv = figure.hips[2 * i + 1]
    val long = 1f - hv
    val hind = legs == 4 && i < 2
    // Four legs go one after the other, two legs in turn; in the air they dangle.
    val turn = phase + if (legs == 4) FOUR_LEGGED_TURNS[i] else i * 3.14f
    val airborne = min(1f, pose.lift * 4f)
    val reach = figure.stride * 0.5f * min(1.3f, pose.gait) * (1f - 0.5f * airborne)
    val fu = hu + reach * cos(turn) - if (hind) figure.haunch else 0f
    val raise = if (figure.human) 0.22f else 0.14f
    val fv = 1f - max(0f, -sin(turn)) * raise * long * moving - 0.25f * long * airborne
    // Hind legs and birds' legs bend backwards, forelegs and men's knees forwards.
    val forwards = figure.human || (legs == 4 && !hind)
    val joint = joint(hu, hv, fu, fv, upper = long * if (hind) 0.48f else 0.52f, lower = long * if (hind) 0.6f else 0.54f, forwards)
    val hip = place(hu, hv - figure.limb * 0.3f)
    val knee = place(joint.x, joint.y)
    val thigh = figure.limb * if (hind) 1.7f else 1f
    val shin = figure.limb * if (figure.human) 0.85f else 0.5f
    drawLine(color, hip, knee, thigh * unit, StrokeCap.Round)
    drawLine(color, knee, place(fu, fv), shin * unit, StrokeCap.Round)
    if (hind) drawCircle(color, shin * 0.62f * unit, knee)
    if (figure.human) boot(color, fu, fv, long, place)
}

/**
 * The joint between the hip at ([hu], [hv]) and the foot at ([fu], [fv]), in the figure's own
 * drawing. The two bones, [upper] and [lower], are together a little longer than the leg, so it
 * always bends: [forwards] or backwards.
 */
private fun joint(hu: Float, hv: Float, fu: Float, fv: Float, upper: Float, lower: Float, forwards: Boolean): Offset {
    val du = fu - hu
    val dv = fv - hv
    val far = hypot(du, dv).coerceIn(abs(upper - lower) + 0.001f, upper + lower - 0.001f)
    val along = (upper * upper - lower * lower + far * far) / (2f * far)
    val out = sqrt(max(0f, upper * upper - along * along))
    val side = if (forwards) 1f else -1f
    return Offset(hu + du / far * along + side * dv / far * out, hv + dv / far * along - side * du / far * out)
}

/** A boot on the foot at ([fu], [fv]) of a leg [long]: heel behind, toe in front. */
private inline fun DrawScope.boot(color: Color, fu: Float, fv: Float, long: Float, place: (Float, Float) -> Offset) {
    val foot = long * 0.8f
    val high = long * 0.3f
    val boot = Path()
    for (k in BOOT.indices step 2) {
        val at = place(fu + BOOT[k] * foot, fv + BOOT[k + 1] * high)
        if (k == 0) boot.moveTo(at.x, at.y) else boot.lineTo(at.x, at.y)
    }
    boot.close()
    drawPath(boot, color)
}
