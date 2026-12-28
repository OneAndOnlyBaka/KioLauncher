// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.clock

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.max

/**
 * What is played in the wood of the Black Forest clock, and by whom: red deer, roe fawns, fox,
 * badger, lynx, hare, squirrel, eagle owl, wild boar with her young and capercaillie, and from the
 * tales the Glasmännlein and the Holländer-Michel (Hauff, "Das kalte Herz") and a maiden of the
 * Mummelsee.
 */
private val STAG = Figure(ForestShapes.STAG_BODY, 0.26f, ForestShapes.STAG_HEAD, ForestShapes.STAG_PIVOT, ForestShapes.STAG_HIPS, limb = 0.05f, stride = 0.3f, haunch = 0.07f)
private val HIND = Figure(ForestShapes.HIND_BODY, 0.2f, ForestShapes.HIND_HEAD, ForestShapes.HIND_PIVOT, ForestShapes.HIND_HIPS, limb = 0.055f, stride = 0.34f, haunch = 0.08f)
private val FAWN = Figure(ForestShapes.FAWN_BODY, 0.09f, ForestShapes.FAWN_HEAD, ForestShapes.FAWN_PIVOT, ForestShapes.FAWN_HIPS, limb = 0.04f, stride = 0.3f, haunch = 0.06f)
private val BADGER = Figure(ForestShapes.BADGER_BODY, 0.085f, ForestShapes.BADGER_HEAD, ForestShapes.BADGER_PIVOT, ForestShapes.BADGER_HIPS, limb = 0.13f, stride = 0.4f, haunch = 0.03f)
private val LYNX = Figure(ForestShapes.LYNX_BODY, 0.15f, ForestShapes.LYNX_HEAD, ForestShapes.LYNX_PIVOT, ForestShapes.LYNX_HIPS, limb = 0.075f, stride = 0.42f, haunch = 0.07f)
private val HARE = Figure(ForestShapes.HARE_BODY, 0.085f, stride = 1.1f, bound = true)
private val SQUIRREL = Figure(ForestShapes.SQUIRREL_BODY, 0.06f, stride = 1.0f, bound = true)
private val OWL = Figure(ForestShapes.OWL_BODY, 0.12f, flyer = true)
private val FOX = Figure(ForestShapes.FOX_BODY, 0.085f, ForestShapes.FOX_HEAD, ForestShapes.FOX_PIVOT, ForestShapes.FOX_HIPS, limb = 0.085f, stride = 0.55f, haunch = 0.07f)
private val BOAR = Figure(ForestShapes.BOAR_BODY, 0.125f, ForestShapes.BOAR_HEAD, ForestShapes.BOAR_PIVOT, ForestShapes.BOAR_HIPS, limb = 0.1f, stride = 0.4f, haunch = 0.03f)
private val CAPERCAILLIE = Figure(ForestShapes.CAPER_BODY, 0.12f, hips = ForestShapes.CAPER_HIPS, limb = 0.035f, stride = 0.22f)
private val GLASS_MAN = Figure(ForestShapes.GLASS_BODY, 0.11f, hips = ForestShapes.GLASS_HIPS, limb = 0.085f, stride = 0.22f, rock = 2.5f, human = true, stick = ForestShapes.GLASS_STICK)
private val DUTCH_MICHEL = Figure(ForestShapes.MICHEL_BODY, 0.42f, hips = ForestShapes.MICHEL_HIPS, limb = 0.1f, stride = 0.34f, rock = 1.5f, human = true)
private val LAKE_MAIDEN = Figure(ForestShapes.NIXE_BODY, 0.24f, gown = true)

/** What the animals do among themselves. */
private val ANIMALS: List<List<Part>> = listOf(
    // A stag comes by, grazes, lifts its head to listen and moves on.
    listOf(
        Part(STAG, 0f, LEFT).go(0.42f, 0.035f).stay(1.5f, -60f).stay(5f).stay(1f, 14f).stay(2.5f).stay(1f, 0f).go(RIGHT, 0.035f),
    ),
    // A hare lopes in, sits up to listen, nibbles and is off again.
    listOf(
        Part(HARE, 0f, RIGHT).go(0.62f, 0.07f).stay(0.6f, 50f).stay(2.5f).stay(0.6f, -25f).stay(3f).stay(0.5f, 45f).stay(1.5f).go(LEFT, 0.13f),
    ),
    // A capercaillie pecks at the ground; a fox creeps up and pounces, but the bird gets away.
    listOf(
        Part(CAPERCAILLIE, 0f, RIGHT).go(0.68f, 0.022f).stay(1f, -50f).stay(3.5f).stayUntil(31f, 20f)
            .go(0.86f, 0.2f, lift = 0.5f).go(RIGHT + 0.1f, 0.22f, lift = 1.4f),
        Part(FOX, 13f, LEFT).go(0.32f, 0.045f).stay(1f, -18f).stayUntil(31f).go(0.64f, 0.24f).stay(0.8f, 30f).stay(2.5f).stay(1f, 0f)
            .go(RIGHT, 0.05f),
    ),
    // Two squirrels chase each other through the wood, stop to nibble, and race on.
    listOf(
        Part(SQUIRREL, 0f, LEFT).go(0.3f, 0.14f).stay(0.5f, 35f).stay(1.2f).go(0.55f, 0.16f).stay(0.5f, -30f).stay(2.5f).stay(0.3f, 30f)
            .go(RIGHT, 0.2f),
        Part(SQUIRREL, 1.2f, LEFT, 0.9f).go(0.2f, 0.14f).stay(1.4f, 30f).go(0.46f, 0.16f).stay(0.5f).stay(2f, -30f).stay(0.6f, 20f)
            .go(RIGHT + 0.1f, 0.2f),
    ),
    // A hind grazes; the stag comes to her, and they leave together.
    listOf(
        Part(HIND, 0f, RIGHT).go(0.6f, 0.035f).stay(1.5f, -60f).stayUntil(27f).stay(1f, 6f).stayUntil(34.5f).go(LEFT, 0.035f),
        Part(STAG, 10f, LEFT).go(0.41f, 0.035f).stay(1f, 10f).stay(2.5f).stay(1f, -18f).stay(2f).stay(0.8f, 0f).go(LEFT - 0.2f, 0.035f),
    ),
    // A badger trundles through, nose to the ground, and digs for a while.
    listOf(
        Part(BADGER, 0f, LEFT).go(0.3f, 0.028f, head = -20f).stay(1f, -35f).stay(1.5f, -20f).stay(1.5f, -38f).stay(1.5f, -20f)
            .stay(1.5f, -38f).stay(1f, 10f).stay(2f).go(RIGHT, 0.03f, head = -15f),
    ),
    // A wild boar with three young: she roots in the ground, one of the young runs ahead and back.
    listOf(
        Part(BOAR, 0f, RIGHT).go(0.52f, 0.035f).stay(1.2f, -28f).stay(5f).stay(1f, 0f).go(LEFT - 0.3f, 0.035f),
        Part(BOAR, 0f, RIGHT + 0.07f, 0.42f).go(0.59f, 0.035f).stay(1f).go(0.42f, 0.1f).stay(1.2f, -20f).go(0.6f, 0.1f).stayUntil(27f)
            .go(LEFT - 0.23f, 0.035f),
        Part(BOAR, 0f, RIGHT + 0.13f, 0.4f).go(0.65f, 0.035f).stay(2f, -25f).stayUntil(27.6f, 0f).go(LEFT - 0.17f, 0.035f),
        Part(BOAR, 0f, RIGHT + 0.19f, 0.38f).go(0.71f, 0.035f).stayUntil(28.2f).go(LEFT - 0.11f, 0.035f),
    ),
    // An eagle owl glides through between the trunks.
    listOf(
        Part(OWL, 0f, LEFT, lift = 3.4f).go(0.5f, 0.11f, lift = 2.2f).go(RIGHT, 0.11f, lift = 3.6f),
    ),
    // Two stags meet, lower their antlers and push; the weaker one gives way.
    listOf(
        Part(STAG, 0f, LEFT).go(0.43f, 0.035f).stay(1f, 12f).stayUntil(21f).stay(0.8f, -38f).go(0.455f, 0.04f, head = -38f)
            .go(0.44f, 0.03f, head = -38f).go(0.465f, 0.05f, head = -38f).go(0.445f, 0.03f, head = -38f).go(0.48f, 0.05f, head = -38f)
            .stay(1.2f, 16f).stay(3f).stay(1f, 0f).go(RIGHT, 0.035f),
        Part(STAG, 2f, RIGHT, 0.93f).go(0.57f, 0.035f).stay(1f, 12f).stayUntil(21f).stay(0.8f, -38f, facing = -1).go(0.545f, 0.04f, head = -38f)
            .stay(0.5f, -38f, facing = -1).go(0.54f, 0.02f, head = -38f).stay(0.6f, -38f, facing = -1).go(0.535f, 0.02f, head = -38f)
            .stay(0.9f, -20f, facing = -1).go(RIGHT, 0.09f),
    ),
    // A fox trots through, hears a mouse, pounces on it and trots on.
    listOf(
        Part(FOX, 0f, RIGHT).go(0.5f, 0.06f).stay(0.8f, 12f, facing = -1).stay(1.5f).stay(0.4f, -10f).go(0.44f, 0.12f, head = -45f, lift = 0.7f)
            .stay(0.25f, -55f).stay(1.5f).stay(0.6f, 15f).stay(1.2f).go(LEFT, 0.06f),
    ),
    // Two roe fawns at play: they chase each other, jump, nibble, take fright and bolt.
    listOf(
        Part(FAWN, 0f, LEFT).go(0.36f, 0.09f).stay(1f, 12f).stayUntil(9.4f).hop(2).go(0.62f, 0.13f).stay(1.2f, -55f).stayUntil(21f)
            .stay(0.4f, 18f).go(RIGHT, 0.17f),
        Part(FAWN, 2.5f, LEFT, 0.92f).go(0.26f, 0.09f).stay(1.2f).hop(1).stay(0.8f).go(0.52f, 0.13f).stay(0.6f).hop(2).stay(1f, -50f)
            .stayUntil(21.3f).stay(0.3f, 18f).go(RIGHT + 0.1f, 0.17f),
    ),
    // A lynx stalks a hare; the hare notices in time and is gone, the lynx looks after it.
    listOf(
        Part(HARE, 0f, RIGHT).go(0.66f, 0.07f).stay(0.6f, -25f).stayUntil(24f).stay(0.3f, 50f).stay(0.9f).go(RIGHT, 0.22f),
        Part(LYNX, 8f, LEFT).go(0.3f, 0.03f).stay(1.5f, -14f).go(0.42f, 0.014f, head = -14f).stayUntil(24.6f).go(0.6f, 0.2f).stay(0.8f, 14f)
            .stay(3f).stay(1f, 0f).go(RIGHT, 0.035f),
    ),
    // A capercaillie crosses; a stag coming the other way stops and lets it pass.
    listOf(
        Part(CAPERCAILLIE, 0f, LEFT).go(RIGHT, 0.03f),
        Part(STAG, 8f, RIGHT).go(0.6f, 0.035f).stay(1f, 10f).stayUntil(31f).stay(1f, 0f).go(LEFT, 0.035f),
    ),
    // A hind leads two fawns across; they dawdle and jump about, then hurry after her.
    listOf(
        Part(HIND, 0f, LEFT).go(0.5f, 0.035f).stay(1.5f, -60f).stay(5f).stay(1f, 8f, facing = -1).stay(2.5f).go(RIGHT + 0.25f, 0.035f),
        Part(FAWN, 3f, LEFT).go(0.34f, 0.04f).stay(0.8f).hop(2).stay(1.5f, -45f).stayUntil(31f).go(RIGHT + 0.12f, 0.06f),
        Part(FAWN, 5f, LEFT, 0.9f).go(0.24f, 0.04f).stay(1f, 15f).hop(1).stayUntil(24f).go(0.3f, 0.1f).hop(2).stayUntil(31.5f).go(RIGHT, 0.06f),
    ),
    // A fox and a badger meet on the same path; the fox thinks better of it and goes round.
    listOf(
        Part(BADGER, 0f, RIGHT).go(0.56f, 0.028f, head = -15f).stay(1f, 5f).stayUntil(27f).go(LEFT, 0.028f, head = -15f),
        Part(FOX, 6f, LEFT).go(0.4f, 0.06f).stay(0.8f, 10f).stayUntil(21f).stay(0.6f, -15f).go(0.3f, 0.08f).stay(1f, 0f, facing = 1).stayUntil(33f)
            .go(RIGHT, 0.06f),
    ),
    // Two capercaillies: the cock struts and jumps, the other one looks on and walks off.
    listOf(
        Part(CAPERCAILLIE, 0f, LEFT).go(0.4f, 0.025f).stay(1f, 25f).hop(2, 0.3f).go(0.46f, 0.02f, head = 25f).hop(2, 0.3f).stay(1f, 25f)
            .stayUntil(40f).go(RIGHT, 0.03f),
        Part(CAPERCAILLIE, 4f, RIGHT, 0.82f).go(0.6f, 0.025f).stay(1f, -40f).stay(4f).stay(1f, 10f).stayUntil(36f).go(RIGHT, 0.03f),
    ),
    // A wild boar wallows past a hare, which hops aside and comes back to its place.
    listOf(
        Part(HARE, 0f, LEFT).go(0.5f, 0.07f).stay(0.6f, -25f).stayUntil(20f).stay(0.3f, 45f).go(0.66f, 0.16f).stay(0.5f, 40f, facing = -1)
            .stayUntil(33f).go(0.5f, 0.07f).stay(0.6f, -25f).stay(4f).go(RIGHT, 0.08f),
        Part(BOAR, 4f, LEFT).go(RIGHT, 0.04f),
    ),
)

/** The figures of the old tales: they come seldom. */
private val TALES: List<List<Part>> = listOf(
    // The Glasmännlein meets a stag, which bows its head to him; then they go on together.
    listOf(
        Part(GLASS_MAN, 0f, RIGHT).go(0.58f, 0.026f).stay(3f).hop(1).stayUntil(31f).go(RIGHT, 0.026f),
        Part(STAG, 4f, LEFT).go(0.43f, 0.035f).stayUntil(24f, 6f).stay(1.3f, -50f).stay(2.5f).stay(1f, 0f).stayUntil(33.5f).go(RIGHT, 0.026f),
    ),
    // A maiden of the Mummelsee glides by; a fox sits and watches her, then follows.
    listOf(
        Part(LAKE_MAIDEN, 0f, LEFT).go(0.45f, 0.035f).stayUntil(28f).go(RIGHT, 0.035f),
        Part(FOX, 12f, RIGHT).go(0.66f, 0.06f).stay(1f, 28f).stayUntil(37f).stay(0.5f, 0f).go(RIGHT, 0.035f),
    ),
    // The Holländer-Michel strides through; a rooting boar hears him and runs.
    listOf(
        Part(BOAR, 0f, RIGHT).go(0.62f, 0.035f).stay(1.2f, -28f).stayUntil(24f).stay(0.6f, 14f, facing = -1).stay(1f).go(RIGHT, 0.17f),
        Part(DUTCH_MICHEL, 12f, LEFT).go(RIGHT + 0.1f, 0.045f),
    ),
    // The Glasmännlein stands up to the Holländer-Michel, who turns and trudges back.
    listOf(
        Part(DUTCH_MICHEL, 8f, LEFT).go(0.36f, 0.045f).stayUntil(28f).go(LEFT - 0.1f, 0.04f),
        Part(GLASS_MAN, 0f, RIGHT).go(0.57f, 0.028f).stay(1.2f).hop(3).stay(0.8f).hop(2).stayUntil(31f).go(RIGHT, 0.028f),
    ),
)

/** Every so many seconds a scene begins; the wood is empty for the rest of that time. */
private const val EVERY = 300f

/** After so many scenes of animals comes one from the tales: about every three hours. */
internal const val ANIMALS_PER_TALE = 34

/**
 * The order of play: the animals' scenes in turn, in an order that looks unplanned, and after
 * every [ANIMALS_PER_TALE] of them one scene from the tales. Each entry is a scene and the second
 * at which it begins; the last second is where it all starts over.
 */
internal fun <T> programme(animals: List<T>, tales: List<T>, every: Int, long: (T) -> Float): Pair<List<Pair<Float, T>>, Float> {
    val order = ArrayList<Pair<Float, T>>()
    var at = 0f
    var animal = 0
    val step = stepThroughAll(animals.size)
    for (tale in tales) {
        repeat(every) {
            val scene = animals[animal * step % animals.size]
            animal++
            order += at to scene
            at += long(scene)
        }
        order += at to tale
        at += long(tale)
    }
    return order to at
}

/** A step that shares no divisor with [count]: counting on by it visits every one of [count] before repeating. */
private fun stepThroughAll(count: Int): Int =
    generateSequence(count / 2 + 1) { it + 1 }.first { step -> (2..count).none { step % it == 0 && count % it == 0 } }

/** A scene lasts until its last figure has left, and the wood then stays empty for a while. */
private const val PAUSE_AFTER_SCENE = 20f

private val PROGRAMME = programme(ANIMALS, TALES, ANIMALS_PER_TALE) { scene -> max(EVERY, scene.maxOf { it.end } + PAUSE_AFTER_SCENE) }

/** How many seconds of the programme have passed at [clock], which counts milliseconds. */
private fun secondsInto(clock: Long): Float = (clock % (PROGRAMME.second * 1000).toLong()) / 1000f

/** The scene that is on at second [into] of the programme, with the second at which it began. */
private fun sceneAt(into: Float): Pair<Float, List<Part>> = PROGRAMME.first.last { it.first <= into }

/** Milliseconds from [clock] until the next scene begins; 0 while one is playing. */
internal fun untilNextScene(clock: Long): Long {
    val (order, whole) = PROGRAMME
    val into = secondsInto(clock)
    val (start, scene) = sceneAt(into)
    if (into - start <= scene.maxOf { it.end }) return 0
    val next = order.firstOrNull { it.first > into }?.first ?: whole
    return max(1L, ((next - into) * 1000).toLong())
}

/**
 * Draws whoever is in the wood. [clock] is the time of day in milliseconds: the programme runs by
 * the clock, so the wood does not begin with the same scene every time the screen comes on. [t]
 * is the running second for the small movements; [ground] gives the floor's height at x 0..1.
 */
internal fun DrawScope.cast(color: Color, clock: Long, t: Float, ground: (Float) -> Float) {
    val into = secondsInto(clock)
    val (start, scene) = sceneAt(into)
    for (part in scene) part.at(into - start)?.let { figure(color, part.figure, part.scale, it, t, ground) }
}
