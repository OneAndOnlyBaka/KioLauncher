// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import io.github.oneandonlybaka.kiolauncher.data.ClockStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockBoardTest {
    private val now = ClockBoard.TURN_MS * 1_000_000
    private fun item(id: String, tone: Tone = Tone.Neutral, category: String? = null, gauge: Gauge? = null) =
        PlacedItem(ClockItem(id, id, category, tone, gauge = gauge), now - 1000)

    private fun lines(
        vararg items: PlacedItem, free: List<String> = emptyList(), alarm: String? = null, playing: String? = null, news: String? = null,
        timers: Int = 0, style: ClockStyle = ClockStyle.Digital, at: Long = now,
    ) = ClockBoard.lines(items.toList(), free, alarm, playing, news, timers, style, at)

    private val List<BoardLine>.texts get() = map { it.text }

    @Test
    fun `without items everything stands as it always did`() {
        val all = lines(free = listOf("one", "", "two"), alarm = "Alarm", playing = "Song", news = "3 new")
        assertEquals(listOf("Alarm", "one", "two", "Song", "3 new"), all.texts)
        assertEquals("only the alarm has an icon", listOf(ClockBoard.ALARM_ICON, null, null, null, null), all.map { it.icon })
        assertTrue(all.drop(1).all { it.plain })
    }

    @Test
    fun `what is urgent comes first, then the alarm of the launcher`() {
        assertEquals(
            listOf("fire", "window", "Alarm", "a", "Song"),
            lines(item("a"), item("window", Tone.Warning), item("b", Tone.Info), item("fire", Tone.Alarm), alarm = "Alarm", playing = "Song", news = "3 new").texts,
        )
    }

    @Test
    fun `never more than three from Home Assistant, the free lines among them`() {
        assertEquals(listOf("a", "b", "one"), lines(item("a"), item("b"), free = listOf("one", "two", "three")).texts)
        assertEquals("fewer beside several timers", listOf("a", "b"), lines(item("a"), item("b"), item("c"), timers = 3).texts)
        assertEquals(3, lines(item("a"), item("b"), item("c"), timers = 2).size)
    }

    @Test
    fun `the next alarm never gives way`() {
        for (style in ClockStyle.entries) for (timers in 0..4) {
            val urgent = (1..5).map { item("u$it", Tone.Alarm) }.toTypedArray()
            val all = lines(*urgent, free = listOf("one", "two", "three"), alarm = "Alarm", playing = "Song", news = "3 new", timers = timers, style = style)
            assertTrue("$style $timers", "Alarm" in all.texts && all.size <= 5)
        }
    }

    @Test
    fun `urgent ones without room are counted`() {
        val all = lines(*(1..5).map { item("u$it", Tone.Alarm) }.toTypedArray(), item("quiet"))
        assertEquals(listOf(0, 0, 2), all.map { it.waiting })
        assertEquals("others wait in silence", listOf(0, 0, 0), lines(item("a"), item("b"), item("c"), item("d")).map { it.waiting })
    }

    @Test
    fun `a category takes one line and its items take turns`() {
        val household = arrayOf(item("washer", category = "household"), item("other"), item("dryer", Tone.Info, "household"))
        assertEquals(listOf("washer" to "1/2", "other" to null), lines(*household).map { it.text to it.turn })
        assertEquals(listOf("dryer" to "2/2", "other" to null), lines(*household, at = now + ClockBoard.TURN_MS).map { it.text to it.turn })
        assertEquals("washer", lines(*household, at = now + 2 * ClockBoard.TURN_MS).first().text)
    }

    @Test
    fun `what is urgent in a category does not take turns with the rest`() {
        val items = arrayOf(item("washer", category = "household"), item("leak", Tone.Alarm, "household"), item("filter", Tone.Warning, "household"))
        for (turn in 0..3) assertEquals(listOf("leak" to null), lines(*items, at = now + turn * ClockBoard.TURN_MS).map { it.text to it.turn })
        assertEquals("but the second urgent one is counted", 1, lines(*items).single().waiting)
    }

    @Test
    fun `an old alarm does not hide a newer one`() {
        val old = (1..3).map { PlacedItem(ClockItem("old$it", "old$it", tone = Tone.Alarm), now) }
        val fresh = PlacedItem(ClockItem("new", "new", tone = Tone.Alarm), now + 1_000)
        assertEquals("new", lines(*old.toTypedArray(), fresh, at = now + 2_000).first().text)
    }

    @Test
    fun `urgent ones without a place of their own take turns on the last`() {
        val five = (1..5).map { item("u$it", Tone.Alarm) }.toTypedArray()
        val seen = (0..2).map { lines(*five, at = now + it * ClockBoard.TURN_MS).texts }
        assertEquals(setOf("u1", "u2", "u3", "u4", "u5"), seen.flatten().toSet())
        for (texts in seen) assertEquals(listOf("u1", "u2"), texts.take(2))
    }

    @Test
    fun `an item named like a category stays by itself`() {
        assertEquals(2, lines(item("household"), item("washer", category = "household")).size)
    }

    @Test
    fun `the night clock shows only what cannot wait`() {
        val all = lines(item("a"), item("fire", Tone.Alarm), item("window", Tone.Warning), item("leak", Tone.Alarm), free = listOf("one", "two"), style = ClockStyle.Minimal)
        assertEquals(listOf("fire", "leak", "one"), all.texts)
        assertEquals(1, all[1].waiting)
        assertEquals("the free lines were always there", listOf("one", "two", "three"), lines(free = listOf("one", "two", "three"), style = ClockStyle.Minimal).texts)
    }

    @Test
    fun `what the gauges show`() {
        fun reading(gauge: Gauge, after: Long = 0) = lines(PlacedItem(ClockItem("a", "A", gauge = gauge), now), at = now + after).single().reading
        assertEquals(Reading.Bar(0.68f, "68\u00A0%", countdown = false), reading(Gauge.Percent(68)))
        assertEquals(Reading.Spinner, reading(Gauge.Spinner))
        val oven = Gauge.Countdown(600_000)
        assertEquals(Reading.Bar(0f, "10:00", countdown = true), reading(oven))
        assertEquals(Reading.Bar(0.75f, "2:30", countdown = true), reading(oven, 450_000))
        assertEquals(Reading.Bar(1f, "0:00", countdown = true), reading(oven, 630_000))
    }

    @Test
    fun `an item that is over is gone at once`() = assertEquals(emptyList<BoardLine>(), lines(item("a"), at = now + 24 * 3600_000))

    @Test
    fun `what matters has an icon even if none is named`() {
        for (tone in Tone.entries) assertEquals(tone.icon, lines(item("a", tone)).single().icon)
        assertTrue(Tone.entries.filter { it.urgent }.all { it.icon != null })
    }
}
