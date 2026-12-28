// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Where a figure is at one moment, and what it is doing. */
internal class Pose(
    val x: Float,
    val facing: Int,
    /** Way gone so far, in widths of the picture: the legs step by it, so feet do not slide. */
    val way: Float,
    /** 0 standing .. 1 walking; more when running. */
    val gait: Float,
    /** Head raised (+) or lowered (-), in degrees. */
    val head: Float,
    /** Off the ground, in the figure's own height. */
    val lift: Float,
)

private class Key(val t: Float, val x: Float, val head: Float, val lift: Float, val facing: Int)

/** Just outside the picture on either side: where everyone comes in and leaves. */
internal const val LEFT = -0.18f
internal const val RIGHT = 1.18f

/**
 * The scenes are written for a stage in the middle of the picture, but the clock hangs two thirds
 * across. This moves a place on that stage to where it can be seen: what happens in the middle
 * happens to the left of the clock, at the same distances; the ways in from both edges are
 * stretched or shortened to match, so everyone still comes in and leaves at the edges.
 */
internal fun stage(x: Float): Float = when {
    x < 0.2f -> LEFT + (x - LEFT) * (0f - LEFT) / (0.2f - LEFT)
    x <= 0.75f -> x - 0.2f
    else -> 0.55f + (x - 0.75f) * (RIGHT - 0.55f) / (RIGHT - 0.75f)
}

/** The part one figure plays in a scene: where it goes and stops, written as a little script. */
internal class Part(val figure: Figure, start: Float, x: Float, val scale: Float = 1f, lift: Float = 0f) {
    private val keys = arrayListOf(Key(start, stage(x), 0f, lift, 0))
    private val last get() = keys.last()
    val end get() = last.t

    /** Walks or runs to [x] at [speed] widths a second. */
    fun go(x: Float, speed: Float, head: Float = 0f, lift: Float = 0f) = apply {
        val to = stage(x)
        keys += Key(last.t + abs(to - last.x) / speed, to, head, lift, 0)
    }

    /** Stays for [seconds], moving the head to [head] meanwhile; [facing] turns it round on the spot. */
    fun stay(seconds: Float, head: Float = last.head, facing: Int = 0) = apply {
        keys += Key(last.t + seconds, last.x, head, 0f, facing)
    }

    fun stayUntil(t: Float, head: Float = last.head, facing: Int = 0) = stay(max(0.1f, t - last.t), head, facing)

    /** Little jumps on the spot. */
    fun hop(times: Int, high: Float = 0.22f) = apply {
        repeat(times) {
            keys += Key(last.t + 0.22f, last.x, last.head, high, 0)
            keys += Key(last.t + 0.22f, last.x, last.head, 0f, 0)
        }
    }

    fun at(t: Float): Pose? {
        if (t < keys.first().t || t >= last.t) return null
        var i = 0
        var way = 0f
        while (keys[i + 1].t <= t) {
            way += abs(keys[i + 1].x - keys[i].x)
            i++
        }
        val a = keys[i]
        val b = keys[i + 1]
        val f = (t - a.t) / (b.t - a.t)
        val ease = f * f * (3f - 2f * f)
        val dx = b.x - a.x
        val speed = abs(dx) * 6f * f * (1f - f) / (b.t - a.t)
        return Pose(
            x = a.x + dx * ease,
            facing = facing(i),
            way = way + abs(dx) * ease,
            gait = min(1.6f, speed / 0.02f),
            head = a.head + (b.head - a.head) * ease,
            lift = a.lift + (b.lift - a.lift) * ease,
        )
    }

    /** Which way the figure looks on the stretch after key [i]: where it goes, else as told, else as before. */
    private fun facing(i: Int): Int {
        for (k in i downTo 0) {
            val dx = keys[k + 1].x - keys[k].x
            if (dx != 0f) return if (dx > 0) 1 else -1
            if (keys[k + 1].facing != 0) return keys[k + 1].facing
        }
        for (k in i + 1 until keys.size - 1) {
            val dx = keys[k + 1].x - keys[k].x
            if (dx != 0f) return if (dx > 0) 1 else -1
        }
        return 1
    }
}
