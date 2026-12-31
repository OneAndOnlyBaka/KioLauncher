// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class IntercomCenterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val told = mutableListOf<IntercomEvent>()
    private val signals = mutableListOf<TalkDescription>()
    private var rings = 0
    private var mayAnswer = true
    private var mayCall = true
    private var phoneBusy = false

    /** Stands in for the microphone: it is open while [open] is above zero. */
    private inner class Line : TalkLine {
        var open = 0
        var most = 0
        var heard: (TalkSound) -> Unit = {}
        var quiet: StateFlow<Boolean>? = null
        val received = mutableListOf<TalkDescription>()
        var breaks = CompletableDeferred<Unit>()
        var closing: CompletableDeferred<Unit>? = null

        override suspend fun talk(
            call: IntercomCall, muted: StateFlow<Boolean>, received: ReceiveChannel<TalkDescription>, send: (TalkDescription) -> Unit, onSound: (TalkSound) -> Unit,
        ) {
            open++
            most = maxOf(most, open)
            heard = onSound
            quiet = muted
            try {
                if (call.panel && !call.outgoing) send(TalkDescription(TalkDescription.Kind.Offer, "from here"))
                if (call.panel) this.received += received.receive()
                breaks.await()
                throw IOException("gone")
            } finally {
                closing?.let { withContext(NonCancellable) { it.await() } }
                open--
            }
        }
    }

    private val line = Line()
    private val file by lazy { File(folder.root, "targets.json") }
    private fun TestScope.center(on: Boolean = true, settleMs: Long = 0) = IntercomCenter(
        backgroundScope, line, file, { mayAnswer }, { mayCall }, { phoneBusy }, { rings++ }, { told += it }, { _, it -> signals += it },
        uptime = { testScheduler.currentTime }, newId = { "own" }, settleMs = settleMs,
    ).also { it.configure(on) }

    /** Touches of somebody who sees what there is. */
    private fun IntercomCenter.answer() { call.value?.let(::answer) }
    private fun IntercomCenter.decline() { call.value?.let(::decline) }
    private fun IntercomCenter.hangUp() { call.value?.let(::hangUp) }
    private fun IntercomCenter.press(action: NotifyAction) { call.value?.let { press(it, action) } }

    private val open = NotifyAction("open", "Open")
    private val door = IntercomCommand.Ring("door", "Front door", "camera.door", false, 30, listOf(open))
    private val panel = IntercomCommand.Ring("k7", "Kitchen", null, true, 30, emptyList())
    private val kitchen = IntercomTarget("kitchen", "Kitchen")
    private fun signal(id: String, kind: TalkDescription.Kind, target: String? = "kitchen") =
        IntercomCommand.Signal(id, TalkDescription(kind, "sdp"), target = target)
    private val types get() = told.map { it.type }

    @Test
    fun `nothing is heard before somebody touches Answer`() = runTest {
        val center = center()
        assertNull(center.handle(door))
        runCurrent()
        assertEquals(IntercomPhase.Ringing, center.call.value?.phase)
        assertEquals(1, rings)
        advanceTimeBy(20_000)
        assertEquals(0, line.most)
        center.answer()
        runCurrent()
        assertEquals(1, line.open)
        assertEquals(listOf("answered"), types)
        line.heard(TalkSound.Both)
        assertEquals(TalkSound.Both, center.call.value?.sound)
        center.hangUp()
        runCurrent()
        assertEquals(0, line.open)
        assertNull(center.call.value)
        assertEquals(IntercomEvent("ended", "door", "reason" to "hung_up"), told.last())
    }

    @Test
    fun `no command opens the microphone`() = runTest {
        val center = center()
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        for (kind in TalkDescription.Kind.entries) assertEquals("no conversation that waits for this", center.handle(signal("k7", kind)))
        center.handle(panel)
        for (kind in TalkDescription.Kind.entries) assertEquals("no conversation that waits for this", center.handle(signal("k7", kind)))
        center.handle(panel)
        runCurrent()
        assertEquals(0, line.most)
        assertEquals(IntercomPhase.Ringing, center.call.value?.phase)
    }

    @Test
    fun `switched off it does nothing, and switching off ends a conversation`() = runTest {
        val center = center(on = false)
        center.handle(door)
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        assertNull(center.call.value)
        assertEquals(emptyList<IntercomTarget>(), center.targets.value)
        center.configure(true)
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        center.handle(door)
        center.answer()
        runCurrent()
        center.configure(false)
        runCurrent()
        assertEquals(0, line.open)
        assertEquals(listOf("answered", "ended"), types)
        center.call(kitchen)
        assertNull(center.call.value)
        center.configure(true)
        center.handle(door)
        center.configure(false)
        assertNull(center.call.value)
        assertEquals("declined", types.last())
    }

    @Test
    fun `ringing runs out`() = runTest {
        val center = center()
        center.handle(door)
        advanceTimeBy(29_999)
        assertEquals(IntercomPhase.Ringing, center.call.value?.phase)
        advanceTimeBy(2)
        assertNull(center.call.value)
        assertEquals(listOf("timeout"), types)
        center.answer()
        assertNull(center.call.value)
    }

    @Test
    fun `the same ring again brings other buttons and a new end, but not to whoever has answered`() = runTest {
        val center = center()
        center.handle(door)
        advanceTimeBy(20_000)
        center.handle(door.copy(actions = emptyList()))
        advanceTimeBy(20_000)
        assertEquals(emptyList<NotifyAction>(), center.call.value?.actions)
        center.answer()
        runCurrent()
        center.handle(door)
        assertEquals(IntercomPhase.Active, center.call.value?.phase)
        assertEquals(listOf("answered"), types)
        assertEquals(2, rings)
    }

    @Test
    fun `who comes second hears that it is busy`() = runTest {
        val center = center()
        center.handle(door)
        center.handle(panel)
        assertEquals("door", center.call.value?.id)
        assertEquals(listOf(IntercomEvent("busy", "k7")), told)
        center.decline()
        phoneBusy = true
        center.handle(panel)
        assertNull(center.call.value)
        assertEquals(IntercomEvent("busy", "k7"), told.last())
    }

    @Test
    fun `a locked panel can turn away but neither answer nor open unless that is allowed`() = runTest {
        val center = center()
        mayAnswer = false
        center.handle(door)
        center.answer()
        center.press(open)
        runCurrent()
        assertEquals(0, line.most)
        assertEquals(emptyList<String>(), types)
        center.decline()
        assertNull(center.call.value)
        assertEquals(listOf("declined"), types)
    }

    @Test
    fun `buttons work while it rings and while one speaks, and only those that came along`() = runTest {
        val center = center()
        center.press(open)
        center.handle(door)
        center.press(open)
        center.press(NotifyAction("garage", "Garage"))
        center.answer()
        center.press(open)
        center.hangUp()
        center.press(open)
        assertEquals(listOf("action", "answered", "action", "ended"), types)
        assertEquals(IntercomEvent("action", "door", "action" to "open"), told.first())
    }

    @Test
    fun `without camera and panel there are only the buttons`() = runTest {
        val center = center()
        center.handle(door.copy(camera = null))
        center.answer()
        runCurrent()
        assertEquals(0, line.most)
        assertEquals(IntercomPhase.Ringing, center.call.value?.phase)
    }

    @Test
    fun `one panel calls another`() = runTest {
        val center = center()
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        center.call(kitchen)
        assertEquals(listOf(IntercomEvent("call", "own", "target" to "kitchen")), told)
        assertEquals(IntercomPhase.Dialing, center.call.value?.phase)
        runCurrent()
        assertEquals("nobody listens while it rings over there", 0, line.most)
        assertEquals("no conversation that waits for this", center.handle(signal("other", TalkDescription.Kind.Offer)))
        assertEquals("no conversation that waits for this", center.handle(signal("own", TalkDescription.Kind.Answer)))
        assertNull(center.handle(signal("own", TalkDescription.Kind.Offer).copy(from = "p2")))
        runCurrent()
        assertEquals("p2", center.call.value?.answeredBy)
        assertEquals(IntercomPhase.Active, center.call.value?.phase)
        assertEquals(1, line.received.size)
        assertEquals("the first one counts", "no conversation that waits for this", center.handle(signal("own", TalkDescription.Kind.Offer)))
        center.handle(IntercomCommand.End("own", null, from = "p3"))
        assertEquals("somebody else hung up", IntercomPhase.Active, center.call.value?.phase)
        center.hangUp()
        assertEquals(IntercomEvent("ended", "own", "reason" to "hung_up", "target" to "kitchen"), told.last())
    }

    @Test
    fun `who rings too long or too late ends no conversation`() = runTest {
        val center = center()
        for (reason in EndReason.entries.filter { it.open }) {
            center.handle(panel.copy(id = "a-${reason.id}"))
            center.answer()
            center.handle(IntercomCommand.End("a-${reason.id}", reason))
            assertEquals(reason.id, IntercomPhase.Active, center.call.value?.phase)
            center.hangUp()
            center.handle(panel.copy(id = "b-${reason.id}"))
            center.handle(IntercomCommand.End("b-${reason.id}", reason))
            assertNull(center.call.value)
        }
    }

    @Test
    fun `the called panel makes the offer and takes one answer`() = runTest {
        val center = center()
        center.handle(panel)
        center.answer()
        runCurrent()
        assertEquals(listOf(TalkDescription(TalkDescription.Kind.Offer, "from here")), signals)
        assertNull(center.handle(signal("k7", TalkDescription.Kind.Answer)))
        runCurrent()
        assertEquals(1, line.received.size)
    }

    @Test
    fun `calling takes an open panel, a free line and somebody on the list`() = runTest {
        val center = center()
        center.call(kitchen)
        assertNull(center.call.value)
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        mayCall = false
        center.call(kitchen)
        assertNull(center.call.value)
        mayCall = true
        phoneBusy = true
        center.call(kitchen)
        assertNull(center.call.value)
        phoneBusy = false
        center.handle(door)
        center.call(kitchen)
        assertEquals("door", center.call.value?.id)
        assertEquals(emptyList<String>(), types)
    }

    @Test
    fun `whoever calls is told why nobody came`() = runTest {
        val center = center()
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        center.call(kitchen)
        center.handle(IntercomCommand.End("other", EndReason.Busy))
        assertEquals(IntercomPhase.Dialing, center.call.value?.phase)
        center.handle(IntercomCommand.End("own", EndReason.Busy))
        assertEquals(EndReason.Busy, center.call.value?.end)
        assertEquals("idle", center.call.value?.phase?.id)
        // The line is free although the card is still there.
        center.handle(door)
        assertEquals("door", center.call.value?.id)
        advanceTimeBy(IntercomCenter.OVER_MS + 1)
        assertEquals("door", center.call.value?.id)
        center.decline()
        center.call(kitchen)
        advanceTimeBy(IntercomCenter.REACH_LIMIT_MS + 1)
        assertEquals("nothing takes care of calls", EndReason.Failed, center.call.value?.end)
        center.call(kitchen)
        assertNull(center.handle(IntercomCommand.Reached("own", 45)))
        assertEquals("once", "no conversation that waits for this", center.handle(IntercomCommand.Reached("own", 300)))
        advanceTimeBy(46_999)
        assertEquals(IntercomPhase.Dialing, center.call.value?.phase)
        advanceTimeBy(2)
        assertEquals(EndReason.Unanswered, center.call.value?.end)
        assertEquals(IntercomEvent("ended", "own", "reason" to "unanswered", "target" to "kitchen"), told.last())
        advanceTimeBy(IntercomCenter.OVER_MS + 1)
        assertNull(center.call.value)
    }

    @Test
    fun `Home Assistant ends the ringing and the conversation without being told so again`() = runTest {
        val center = center()
        center.handle(door)
        center.handle(IntercomCommand.End("door", EndReason.Unanswered))
        assertNull(center.call.value)
        center.handle(door)
        center.answer()
        runCurrent()
        center.handle(IntercomCommand.End("door", null))
        runCurrent()
        assertEquals(0, line.open)
        assertNull(center.call.value)
        assertEquals(listOf("answered"), types)
    }

    @Test
    fun `a line that breaks ends the conversation and says so`() = runTest {
        val center = center()
        center.handle(door)
        center.answer()
        runCurrent()
        line.breaks.complete(Unit)
        runCurrent()
        assertEquals(EndReason.Failed, center.call.value?.end)
        assertEquals(IntercomEvent("ended", "door", "reason" to "failed"), told.last())
        assertEquals(0, line.open)
        assertEquals(2, told.size)
    }

    @Test
    fun `no connection in time and an hour of talking both end it`() = runTest {
        val center = center()
        center.handle(door)
        center.answer()
        advanceTimeBy(IntercomCenter.CONNECT_LIMIT_MS + 1)
        assertEquals(EndReason.Failed, center.call.value?.end)
        assertEquals(0, line.open)
        center.handle(door)
        center.answer()
        runCurrent()
        line.heard(TalkSound.Both)
        advanceTimeBy(IntercomCenter.TALK_LIMIT_MS - 1000)
        assertEquals(1, line.open)
        line.heard(TalkSound.ListenOnly)
        advanceTimeBy(2000)
        assertEquals(0, line.open)
        assertNull(center.call.value)
        assertEquals("limit", told.last().details["reason"])
    }

    @Test
    fun `the microphone is closed before the next conversation opens it`() = runTest {
        val center = center()
        center.handle(door)
        center.answer()
        runCurrent()
        val closing = CompletableDeferred<Unit>().also { line.closing = it }
        center.hangUp()
        center.handle(panel)
        center.answer()
        runCurrent()
        assertEquals(1, line.most)
        line.closing = null
        closing.complete(Unit)
        runCurrent()
        assertEquals(1, line.open)
        assertEquals(1, line.most)
    }

    @Test
    fun `muting reaches the line and does not outlast the conversation`() = runTest {
        val center = center()
        center.mute(true)
        center.handle(door)
        center.mute(true)
        assertFalse(center.call.value!!.muted)
        center.answer()
        runCurrent()
        center.mute(true)
        assertTrue(line.quiet!!.value && center.call.value!!.muted)
        center.hangUp()
        center.handle(door)
        center.answer()
        runCurrent()
        assertFalse(line.quiet!!.value || center.call.value!!.muted)
    }

    @Test
    fun `whom to call is still known after a restart`() = runTest {
        center().handle(IntercomCommand.Targets(listOf(kitchen)))
        assertEquals(listOf(kitchen), center().targets.value)
        file.writeText("rubbish")
        assertEquals(emptyList<IntercomTarget>(), center().targets.value)
    }

    @Test
    fun `only who was called can take the call`() = runTest {
        val center = center()
        center.handle(IntercomCommand.Targets(listOf(kitchen, IntercomTarget("p3", "Hall"), IntercomTarget("all", "Everybody"))))
        center.call(kitchen)
        for (claimed in listOf("all", "p3", null)) {
            assertEquals("no conversation that waits for this", center.handle(signal("own", TalkDescription.Kind.Offer, claimed).copy(from = "p3")))
        }
        runCurrent()
        assertEquals(IntercomPhase.Dialing, center.call.value?.phase)
        assertEquals(0, line.most)
        center.hangUp()
        center.call(IntercomTarget("all", "Everybody"))
        center.handle(signal("own", TalkDescription.Kind.Offer, "all").copy(from = "p3"))
        assertEquals("one sees who has answered", "Hall", center.call.value?.name)
        assertEquals("all", center.call.value?.target)
    }

    @Test
    fun `a touch counts for the call it was meant for`() = runTest {
        val center = center(settleMs = IntercomCenter.SETTLE_MS)
        center.handle(door)
        val front = center.call.value!!
        center.answer(front)
        center.press(front, open)
        assertEquals("it has only just appeared", emptyList<String>(), types)
        advanceTimeBy(IntercomCenter.SETTLE_MS)
        center.press(front, open)
        center.handle(IntercomCommand.End("door", null))
        center.handle(door.copy(id = "garage", name = "Garage"))
        advanceTimeBy(IntercomCenter.SETTLE_MS)
        center.press(front, open)
        center.answer(front)
        center.decline(front)
        assertEquals(listOf("action"), types)
        val garage = center.call.value!!
        center.handle(door.copy(id = "garage", name = "Garage", camera = "camera.other"))
        advanceTimeBy(IntercomCenter.SETTLE_MS)
        center.answer(garage)
        assertEquals("another camera than the one that was seen", IntercomPhase.Ringing, center.call.value?.phase)
        center.answer(center.call.value!!)
        center.hangUp(front)
        assertEquals(IntercomPhase.Active, center.call.value?.phase)
    }

    @Test
    fun `a panel's call that is over does not ring again`() = runTest {
        val center = center()
        center.handle(panel)
        center.decline()
        center.handle(panel)
        assertNull(center.call.value)
        assertEquals(1, rings)
        // An automation of one's own may use the same id for its door every time.
        center.handle(door)
        center.decline()
        center.handle(door)
        assertEquals("door", center.call.value?.id)
        center.decline()
        advanceTimeBy(IntercomCenter.FINISHED_MS)
        center.handle(panel)
        assertEquals("k7", center.call.value?.id)
    }
}
