// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import io.github.oneandonlybaka.kiolauncher.timer.TimerJson

/** What a gauge shows at one moment. */
sealed interface Reading {
    /** Filled to [part], 0 to 1, with [figures] beside it. */
    data class Bar(val part: Float, val figures: String, val countdown: Boolean) : Reading
    data object Spinner : Reading
}

/** One line on the clock, as it is at one moment. */
data class BoardLine(
    val text: String,
    val tone: Tone = Tone.Neutral,
    val icon: String? = null,
    val reading: Reading? = null,
    /** "2/3" if it takes turns with others of its category. */
    val turn: String? = null,
    /** So many urgent lines found no room. */
    val waiting: Int = 0,
) {
    /** Only words, as the free lines are. */
    val plain: Boolean get() = tone == Tone.Neutral && icon == null && reading == null && turn == null && waiting == 0
}

/** Decides what stands on the clock and in which order, so that no clock gets crowded. */
object ClockBoard {
    /** So many lines come from Home Assistant at most, and so many while several timers run. */
    const val MOST = 3
    private const val MOST_WITH_TIMERS = 2
    private const val MANY_TIMERS = 3

    /** The night clock shows no more than this. */
    private const val MOST_AT_NIGHT = 2

    /** The launcher's own alarms and timers have their icons on every clock, as what comes from Home Assistant has. */
    const val ALARM_ICON = "mdi:alarm"
    const val TIMER_ICON = "mdi:timer-outline"

    /** Items of one category take turns, each for this long. */
    const val TURN_MS = 8_000L

    /** All lines of a clock together. Beside the clock there is less room than below it. */
    private fun room(style: ClockStyle) = if (style == ClockStyle.Forest || style == ClockStyle.Seventies) 4 else 5

    /**
     * The lines in the order of their importance, which is also that on the clock: what is urgent, the next alarm, the
     * other items, the free lines, what is playing and how many notifications wait.
     */
    fun lines(
        items: List<PlacedItem>,
        freeLines: List<String>,
        nextAlarm: String?,
        playing: String?,
        news: String?,
        timers: Int,
        style: ClockStyle,
        now: Long,
    ): List<BoardLine> {
        val placed = items.filter { it.left(now) > 0 }
        val groups = groups(placed)
        val (urgent, others) = groups.partition { it.first().item.tone.urgent }
        val night = style == ClockStyle.Minimal
        val most = when {
            night -> MOST_AT_NIGHT
            timers >= MANY_TIMERS -> MOST_WITH_TIMERS
            else -> MOST
        }
        // Those without a place of their own share the last one, or an alarm that keeps being renewed would hide an older one.
        val sharing = if (urgent.size > most) urgent.drop(most - 1) else emptyList()
        val chosen = if (sharing.isEmpty()) urgent else urgent.take(most - 1) + listOf(sharing[(Math.floorDiv(now, TURN_MS) % sharing.size).toInt()])
        val seen = chosen.map { turn(it, now, slower = if (it in sharing) sharing.size else 1) }
        // Those of a category that something more urgent of the same category hides count as well.
        val shown = chosen.sumOf { it.size }
        val waiting = placed.count { it.item.tone.urgent } - shown
        val first = if (waiting == 0) seen else seen.dropLast(1) + seen.last().copy(waiting = waiting)
        // At night only what cannot wait; the free lines were always there, and whoever fills them knows that.
        val quiet = (if (night) emptyList() else others.map { turn(it, now) }) + freeLines.filter { it.isNotBlank() }.map { BoardLine(it) }
        val own = listOfNotNull(playing, news).map { BoardLine(it) }
        val rest = if (night) MOST else most
        return (first + listOfNotNull(nextAlarm).map { BoardLine(it, icon = ALARM_ICON) } + quiet.take(rest - first.size) + own).take(room(style))
    }

    /** One group for each line. While something in a category is urgent, only that is shown of it. */
    private fun groups(items: List<PlacedItem>): List<List<PlacedItem>> =
        items.groupBy { it.item.category?.let { name -> "c$name" } ?: "i${it.item.id}" }.values
            .map { group ->
                val level = group.minOf { it.item.tone.level }
                group.filter { it.item.tone.level == level }
            }
            // Of two alarms the newer one comes first: an old one that nobody took away must not hide it.
            .sortedWith(compareBy<List<PlacedItem>> { it.first().item.tone.level }.thenByDescending { group -> if (group.first().item.tone.urgent) group.maxOf { it.since } else 0L })

    /** A group that shares its place moves on only when all [slower] groups had their turn. */
    private fun turn(group: List<PlacedItem>, now: Long, slower: Int = 1): BoardLine {
        val index = (Math.floorDiv(now, TURN_MS * slower) % group.size).toInt()
        val (item, since) = group[index]
        return BoardLine(
            text = item.text,
            tone = item.tone,
            icon = item.icon ?: item.tone.icon,
            reading = reading(item.gauge, since, now),
            turn = if (group.size > 1) "${index + 1}/${group.size}" else null,
        )
    }

    private fun reading(gauge: Gauge?, since: Long, now: Long): Reading? = when (gauge) {
        null -> null
        Gauge.Spinner -> Reading.Spinner
        is Gauge.Percent -> Reading.Bar(gauge.value / 100f, "${gauge.value}\u00A0%", countdown = false)
        is Gauge.Countdown -> {
            val left = (since + gauge.duration - now).coerceIn(0, gauge.duration)
            Reading.Bar(1f - left.toFloat() / gauge.duration, TimerJson.clock(left), countdown = true)
        }
    }
}
