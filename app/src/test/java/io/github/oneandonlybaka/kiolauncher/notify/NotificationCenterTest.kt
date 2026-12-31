// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import io.github.oneandonlybaka.kiolauncher.board.Gauge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationCenterTest {
    @get:Rule
    val folder = TemporaryFolder()

    // Nothing here waits for a timeout: what is armed is cancelled with the scope.
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val results = ArrayList<Triple<String, String, String?>>()
    private var wakes = 0
    private var time = 1_800_000_000_000L

    @After
    fun stop() = scope.cancel()

    private fun center(file: File? = null) = NotificationCenter(scope, { wakes++ }, { type, id, action -> results += Triple(type, id, action) }, file, now = { time })
    private fun message(id: String, text: String = "Text", timeout: Int = 0, wake: Boolean = false, actions: List<NotifyAction> = emptyList()) =
        NotifyMessage(id, "", text, actions, timeout, wake)
    private fun NotificationCenter.show(message: NotifyMessage) = handle(NotifyCommand.Show(message))
    private fun NotificationCenter.ids() = messages.value.map { it.id }

    @Test
    fun `messages wait in the order they came, and one with the same id takes the place of the old one at the end`() {
        val center = center()
        center.show(message("a", "first"))
        center.show(message("b"))
        center.show(message("a", "second"))
        assertEquals(listOf("b", "a"), center.ids())
        assertEquals("second", center.messages.value.last().message)
        assertEquals(emptyList<Any>(), results)
    }

    @Test
    fun `a message is taken away without an answer being reported`() {
        val center = center()
        center.show(message("a"))
        center.handle(NotifyCommand.Remove("a"))
        center.handle(NotifyCommand.Remove("never_there"))
        assertEquals(emptyList<String>(), center.ids())
        assertEquals(emptyList<Any>(), results)
    }

    @Test
    fun `an answer is reported once with its button, and the message is gone`() {
        val center = center()
        val open = NotifyAction("open", "Open")
        val door = message("door", actions = listOf(open, NotifyAction("no", "No")))
        center.show(door)
        center.answer(door, open)
        center.answer(door, open)
        center.dismiss(door)
        assertEquals(listOf(Triple("action", "door", "open")), results)
        assertEquals(emptyList<String>(), center.ids())
    }

    @Test
    fun `closing a message is reported as dismissed`() {
        val center = center()
        val note = message("note")
        center.show(note)
        center.dismiss(note)
        assertEquals(listOf(Triple<String, String, String?>("dismissed", "note", null)), results)
    }

    @Test
    fun `an answer to a message that was replaced meanwhile is not reported for the new one`() {
        val center = center()
        val old = message("door", "Somebody rang")
        center.show(old)
        center.show(message("door", "Somebody rang again"))
        center.dismiss(old)
        assertEquals(emptyList<Any>(), results)
        assertEquals(listOf("door"), center.ids())
        // Not even one that reads the same: it is another message.
        center.show(old.copy())
        center.dismiss(old)
        assertEquals(emptyList<Any>(), results)
    }

    @Test
    fun `only a message that asks for it switches the display on`() {
        val center = center()
        center.show(message("a"))
        assertEquals(0, wakes)
        center.show(message("b", wake = true))
        center.show(message("b", wake = true))
        assertEquals(2, wakes)
    }

    @Test
    fun `the oldest make room when too many wait`() {
        val center = center()
        for (number in 1..25) center.show(message("m$number", timeout = if (number % 2 == 0) 60 else 0))
        assertEquals((6..25).map { "m$it" }, center.ids())
        // Replacing one of those that wait pushes none out.
        center.show(message("m10", "again"))
        assertEquals(20, center.ids().size)
        assertEquals("m10", center.ids().last())
        assertTrue("m6" in center.ids())
    }

    @Test
    fun `a message that had to make room is reported as dropped, once and oldest first`() {
        val center = center()
        val first = message("m1", timeout = 60)
        center.show(first)
        for (number in 2..20) center.show(message("m$number"))
        assertEquals(emptyList<Any>(), results)
        center.show(message("m21"))
        center.show(message("m22"))
        val dropped = listOf(Triple<String, String, String?>("dropped", "m1", null), Triple<String, String, String?>("dropped", "m2", null))
        assertEquals(dropped, results)
        // Gone for good: neither its timeout nor a late tap reports it again, and taking it away is not an answer.
        center.dismiss(first)
        center.handle(NotifyCommand.Remove("m1"))
        center.show(message("m22", "again"))
        assertEquals(dropped, results)
        assertEquals((3..22).map { "m$it" }, center.ids())
    }

    @Test
    fun `a dropped message is not in the file after a restart`() {
        val file = folder.newFile("notify.json").also { it.delete() }
        val first = center(file)
        for (number in 1..21) first.show(message("m$number", timeout = 60))
        assertEquals((2..21).map { "m$it" }, NotifyJson.restore(file.readText()).map { it.message.id })
        assertEquals((2..21).map { "m$it" }, center(file).ids())
        assertEquals(listOf(Triple<String, String, String?>("dropped", "m1", null)), results)
    }

    @Test
    fun `what waits is still there after a restart, in its order and with its buttons`() {
        val file = folder.newFile("notify.json").also { it.delete() }
        val first = center(file)
        val door = message("door", "Somebody \"rang\" 🔔", timeout = 600, wake = true, actions = listOf(NotifyAction("open", "Öffnen")))
        first.show(message("note", "Take out the bins"))
        first.show(door)
        first.show(message("gone"))
        first.handle(NotifyCommand.Remove("gone"))

        val second = center(file)
        assertEquals(listOf(message("note", "Take out the bins"), door), second.messages.value)
        // It woke the display when it came, not again now.
        assertEquals(1, wakes)
        second.answer(second.messages.value.last(), NotifyAction("open", "Öffnen"))
        assertEquals(listOf(Triple("action", "door", "open")), results)
        assertEquals(listOf("note"), center(file).ids())
    }

    @Test
    fun `what ran out while the launcher was not running does not come back`() {
        val file = folder.newFile("notify.json").also { it.delete() }
        val first = center(file)
        first.show(message("short", timeout = 60))
        first.show(message("long", timeout = 3600))
        first.show(message("stays"))
        time += 61_000
        assertEquals(listOf("long", "stays"), center(file).ids())
        // And is no longer in the file, whatever the clock does next.
        time -= 61_000
        assertEquals(listOf("long", "stays"), center(file).ids())
    }

    @Test
    fun `a clock that is behind at the start does not keep a message longer than its timeout`() {
        val file = folder.newFile("notify.json").also { it.delete() }
        center(file).show(message("door", timeout = 60))
        val stored = time + 60_000
        assertEquals(stored, NotifyJson.restore(file.readText()).single().expiresAt)
        // The tablet starts without network, years behind.
        time -= 200_000_000_000
        assertEquals(listOf("door"), center(file).ids())
        assertEquals(time + 60_000, NotifyJson.restore(file.readText()).single().expiresAt)
    }

    @Test
    fun `a file that cannot be read is no reason not to start`() {
        val file = folder.newFile("notify.json")
        for (broken in listOf("", "{", "{}", "[5, null, {\"id\":\"no text\"}]")) {
            file.writeText(broken)
            assertEquals(broken, emptyList<String>(), center(file).ids())
        }
        val center = center(file)
        center.show(message("a"))
        assertEquals(listOf("a"), center(file).ids())
        assertFalse(File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test
    fun `new pictures leave place, buttons and end of a message as they are`() {
        val center = center()
        val garden = Media(Media.Kind.Camera, "camera.garden")
        val door = message("door", timeout = 60, actions = listOf(NotifyAction("open", "Open")))
        center.show(door)
        center.show(message("b"))
        val shown = center.messages.value.first()
        center.handle(NotifyCommand.Update("door", listOf(garden), wake = true))
        assertEquals(listOf(door.copy(media = listOf(garden)), message("b")), center.messages.value)
        assertEquals(1, wakes)
        // Touched in the moment the pictures changed.
        center.answer(shown, NotifyAction("open", "Open"))
        assertEquals(listOf(Triple("action", "door", "open")), results)
        assertEquals(listOf("b"), center.ids())
    }

    @Test
    fun `progress goes on in its place, and a touch meanwhile counts`() {
        val center = center()
        val stop = NotifyAction("stop", "Stop")
        center.show(message("wash", timeout = 60, actions = listOf(stop)).copy(gauge = Gauge.Percent(5)))
        center.show(message("b"))
        val shown = center.messages.value.first()
        center.handle(NotifyCommand.Update("wash", null, wake = false, Gauge.Percent(6)))
        assertEquals(listOf(shown.copy(gauge = Gauge.Percent(6)), message("b")), center.messages.value)
        center.answer(shown, stop)
        assertEquals(listOf(Triple("action", "wash", "stop")), results)
        center.handle(NotifyCommand.Update("wash", null, wake = false, Gauge.Percent(7)))
        assertEquals(listOf("b"), center.ids())
    }

    @Test
    fun `new pictures leave a countdown running, and a new countdown begins anew`() {
        val center = center()
        center.show(message("a").copy(gauge = Gauge.Countdown(60_000)))
        val began = time
        assertEquals(began, center.messages.value.single().since)
        time += 10_000
        center.handle(NotifyCommand.Update("a", listOf(Media(Media.Kind.Camera, "camera.a")), wake = false))
        assertEquals(began, center.messages.value.single().since)
        center.handle(NotifyCommand.Update("a", null, wake = false, Gauge.Countdown(30_000)))
        assertEquals(time, center.messages.value.single().since)
        assertEquals(1, center.messages.value.single().media.size)
        center.handle(NotifyCommand.Update("a", null, wake = false, Gauge.Spinner))
        assertEquals(0, center.messages.value.single().since)
    }

    @Test
    fun `a countdown goes on after a restart`() {
        val file = File(folder.root, "messages.json")
        center(file).show(message("a").copy(gauge = Gauge.Countdown(60_000)))
        val began = time
        time += 20_000
        assertEquals(began, center(file).messages.value.single().since)
    }

    @Test
    fun `new pictures do not bring back a message that is gone`() {
        val center = center()
        center.show(message("door"))
        center.dismiss(center.messages.value.single())
        center.handle(NotifyCommand.Update("door", listOf(Media(Media.Kind.Camera, "camera.a")), wake = true))
        assertEquals(emptyList<String>(), center.ids())
        assertEquals(0, wakes)
    }

    @Test
    fun `without its last picture a message without text is gone`() {
        val center = center()
        center.show(message("a", text = "").copy(media = listOf(Media(Media.Kind.Camera, "camera.a"))))
        center.handle(NotifyCommand.Update("a", emptyList(), wake = false))
        assertEquals(emptyList<String>(), center.ids())
        assertEquals(emptyList<Any>(), results)
    }

    @Test
    fun `what is meant for a call only goes with the call`() {
        val center = center()
        center.show(message("a").copy(call = CallUse.Also))
        center.show(message("b", timeout = 60).copy(call = CallUse.Only))
        center.callEnded()
        assertEquals(listOf("a"), center.ids())
        assertEquals(listOf(Triple("timeout", "b", null)), results)
    }

    @Test
    fun `what is meant for a call only runs out while waiting for one, not during it`() = runTest {
        var calling = true
        val center = NotificationCenter(this, {}, { type, id, action -> results += Triple(type, id, action) }, inCall = { calling })
        center.show(message("b", timeout = 60).copy(call = CallUse.Only))
        advanceTimeBy(61_000)
        assertEquals(listOf("b"), center.ids())
        calling = false
        center.show(message("b", timeout = 60).copy(call = CallUse.Only))
        advanceTimeBy(59_000)
        assertEquals(listOf("b"), center.ids())
        advanceTimeBy(2_000)
        assertEquals(emptyList<String>(), center.ids())
        assertEquals(listOf(Triple("timeout", "b", null)), results)
    }
}
