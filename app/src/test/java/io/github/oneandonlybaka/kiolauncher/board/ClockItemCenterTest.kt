// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ClockItemCenterTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "clock_items.json") }

    private fun TestScope.center(from: Long = 1_000_000) = ClockItemCenter(backgroundScope, file, hasIcon = { it == "mdi:door" }, now = { from + set + currentTime }, steady = { currentTime })

    /** What somebody set the tablet's clock by. */
    private var set = 0L
    private fun ClockItemCenter.show(id: String, tone: Tone = Tone.Neutral, icon: String? = null, gauge: Gauge? = null, timeout: Int = 3600) =
        handle(ClockItemCommand.Show(ClockItem(id, id.uppercase(), tone = tone, icon = icon, gauge = gauge, timeoutSeconds = timeout)))
    private val ClockItemCenter.ids get() = items.value.map { it.item.id }

    @Test
    fun `one that is replaced keeps its place`() = runTest {
        val center = center()
        for (id in listOf("a", "b", "c")) assertNull(center.show(id))
        center.show("a", gauge = Gauge.Percent(5))
        assertEquals(listOf("a", "b", "c"), center.ids)
        assertEquals(Gauge.Percent(5), center.items.value.first().item.gauge)
        assertNull(center.handle(ClockItemCommand.Remove("b")))
        assertNull("one that is not there", center.handle(ClockItemCommand.Remove("nobody")))
        assertEquals(listOf("a", "c"), center.ids)
    }

    @Test
    fun `an icon nobody knows does not hide an alarm`() = runTest {
        val center = center()
        assertEquals("no icon 'mdi:dor', not used", center.show("a", Tone.Alarm, icon = "mdi:dor"))
        assertNull(center.items.value.single().item.icon)
        assertNull(center.show("a", Tone.Alarm, icon = "mdi:door"))
        assertEquals("mdi:door", center.items.value.single().item.icon)
    }

    @Test
    fun `items go when their time is over`() = runTest {
        val center = center()
        center.show("long", timeout = 600)
        center.show("short", timeout = 10)
        center.show("oven", gauge = Gauge.Countdown(30_000))
        advanceTimeBy(9_000)
        assertEquals(3, center.ids.size)
        advanceTimeBy(2_000)
        assertEquals(listOf("long", "oven"), center.ids)
        advanceTimeBy(70_000)
        assertEquals("still there within its minute at zero", listOf("long", "oven"), center.ids)
        advanceTimeBy(10_000)
        assertEquals(listOf("long"), center.ids)
        advanceTimeBy(600_000)
        assertEquals(emptyList<String>(), center.ids)
    }

    @Test
    fun `the oldest of the least important makes room`() = runTest {
        val center = center()
        center.show("alarm", Tone.Alarm)
        for (k in 1..11) center.show("n$k", if (k % 2 == 0) Tone.Info else Tone.Neutral)
        assertEquals(ClockItemCenter.MAX_ITEMS, center.ids.size)
        assertNull(center.show("warning", Tone.Warning))
        assertEquals(ClockItemCenter.MAX_ITEMS, center.ids.size)
        assertTrue("n1" !in center.ids && "alarm" in center.ids && "warning" in center.ids)
        for (k in 1..10) center.show("a$k", Tone.Alarm)
        assertEquals("no room: 12 more important items are there", center.show("info", Tone.Info))
        assertTrue("info" !in center.ids && "alarm" in center.ids)
    }

    @Test
    fun `a restart loses nothing and the time goes on`() = runTest {
        center().run {
            show("a", timeout = 60)
            show("oven", gauge = Gauge.Countdown(600_000))
        }
        assertTrue("not written at every message", !file.exists())
        advanceTimeBy(6_000)
        val center = center()
        assertEquals(listOf("a", "oven"), center.ids)
        assertEquals(1_000_000L, center.items.value.last().since)
        advanceTimeBy(55_000)
        assertEquals(listOf("oven"), center.ids)
        assertEquals("a clock that starts far behind drops nothing", listOf("a", "oven"), ClockItemJson.restore(file.readText()).ifEmpty { null }?.let { center(from = 0).ids + "" }?.dropLast(1))
    }

    @Test
    fun `what changes while it is being written is written as well`() = runTest {
        val center = center()
        center.show("a")
        advanceTimeBy(5_001)
        center.show("b")
        advanceTimeBy(5_001)
        assertEquals(2, ClockItemJson.restore(file.readText()).size)
    }

    @Test
    fun `an item does not mind the clock being set`() = runTest {
        val center = center()
        center.show("window", Tone.Alarm, timeout = 600)
        set = 5 * 86_400_000L
        advanceTimeBy(61_000)
        assertEquals("five days forward", listOf("window"), center.ids)
        set = -86_400_000L
        advanceTimeBy(100_000)
        assertEquals("back again", listOf("window"), center.ids)
        advanceTimeBy(460_000)
        assertTrue("its ten minutes are over all the same", center.ids.isEmpty())
    }

    @Test
    fun `one from before a restart ends when the file says`() = runTest {
        val before = center()
        before.show("window", timeout = 600)
        advanceTimeBy(6_000)
        // Started without network, the clock a day behind, and set right a little later.
        set = -86_400_000L
        val after = center()
        assertEquals(listOf("window"), after.ids)
        set = 0
        advanceTimeBy(500_000)
        assertEquals(listOf("window"), after.ids)
        advanceTimeBy(100_000)
        assertTrue(after.ids.isEmpty())
    }

    @Test
    fun `only what looks like a name is repeated`() = runTest {
        assertEquals("no such icon, not used", center().show("a", icon = "<b>\u202Ex</b>"))
    }
}
