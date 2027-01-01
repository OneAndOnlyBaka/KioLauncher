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
    private val signalled = mutableListOf<Partner>()
    private var ids = 0
    private var manyIds = false
    private var rings = 0
    private var mayAnswer = true
    private var mayCall = true
    private var phoneBusy = false

    /** Stands in for the microphone: [open] connections are held, [listening] of them hear it. */
    private inner class Line : TalkLine {
        inner class Leg(val partner: Partner, val gate: StateFlow<Gate>, val heard: (TalkSound) -> Unit) {
            val breaks = CompletableDeferred<Unit>()
        }

        val legs = mutableMapOf<String, Leg>()
        var most = 0
        val open get() = legs.size
        val listening get() = legs.values.filter { it.gate.value.microphone }.map { it.partner.id }
        val loud get() = legs.values.filter { it.gate.value.speaker }.map { it.partner.id }
        val received = mutableListOf<TalkDescription>()
        fun heard(sound: TalkSound) = legs.values.toList().forEach { it.heard(sound) }

        override suspend fun talk(
            partner: Partner, gate: StateFlow<Gate>, received: ReceiveChannel<TalkDescription>, send: (TalkDescription) -> Unit, onSound: (TalkSound) -> Unit,
        ) {
            assertNull("one connection for each", legs[partner.id])
            val leg = Leg(partner, gate, onSound)
            legs[partner.id] = leg
            most = maxOf(most, open)
            try {
                if (partner.panel && !partner.outgoing) send(TalkDescription(TalkDescription.Kind.Offer, "from here"))
                if (partner.panel) this.received += received.receive()
                leg.breaks.await()
                throw IOException("gone")
            } finally {
                legs -= partner.id
            }
        }
    }

    private val line = Line()
    private val file by lazy { File(folder.root, "targets.json") }
    private fun TestScope.center(on: Boolean = true, settleMs: Long = 0) = IntercomCenter(
        backgroundScope, line, file, { mayAnswer }, { mayCall }, { phoneBusy }, { rings++ }, { told += it }, { who, it -> signalled += who; signals += it },
        uptime = { testScheduler.currentTime }, newId = { if (ids++ == 0 || !manyIds) "own" else "own$ids" }, settleMs = settleMs,
    ).also { it.configure(on) }

    /** Touches of somebody who sees what there is. */
    private fun IntercomCenter.answer() { call.value?.let(::answer) }
    private fun IntercomCenter.mute(on: Boolean) { call.value?.let { mute(it, on) } }
    private fun IntercomCenter.decline() { call.value?.let(::decline) }
    private fun IntercomCenter.hangUp() { call.value?.let(::hangUp) }
    private fun IntercomCenter.press(action: NotifyAction) { call.value?.let { press(it, it.partners.first(), action) } }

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
    fun `a word about the door stays for a moment, and only on the card of a door`() = runTest {
        val center = center()
        assertNull(center.handle(IntercomCommand.Note("door", "The door is open.")))
        assertNull(center.call.value)
        center.handle(door)
        assertNull(center.handle(IntercomCommand.Note("door", "The door is open.")))
        assertEquals("The door is open.", center.call.value?.partners?.first()?.note)
        assertEquals(IntercomPhase.Ringing, center.call.value?.phase)
        advanceTimeBy(7_000)
        assertNull(center.call.value?.partners?.first()?.note)
        // It does not take the place of why the call is over.
        center.answer()
        center.handle(IntercomCommand.Note("door", "The door is open."))
        center.handle(IntercomCommand.End("door", EndReason.entries.first { !it.open }))
        assertEquals(IntercomPhase.Over, center.call.value?.phase)
        assertNull(center.call.value?.partners?.first()?.note)
        advanceTimeBy(60_000)
        center.handle(panel)
        assertEquals("no conversation that waits for this", center.handle(IntercomCommand.Note("k7", "Say your code")))
        assertNull(center.call.value?.partners?.first()?.note)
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
    fun `who comes third, or while the telephone is in use, hears that it is busy`() = runTest {
        val center = center()
        center.handle(door)
        center.handle(panel)
        assertEquals("door", center.call.value?.id)
        assertEquals("k7", center.call.value?.other?.id)
        center.handle(panel.copy(id = "k8"))
        assertEquals(listOf(IntercomEvent("busy", "k8")), told)
        center.decline()
        assertEquals("the second one moves up", "k7", center.call.value?.id)
        center.decline()
        center.handle(panel.copy(id = "k8"))
        assertNull("it was told so, and does not ring later", center.call.value)
        phoneBusy = true
        center.handle(panel.copy(id = "k9"))
        assertNull(center.call.value)
        assertEquals(IntercomEvent("busy", "k9"), told.last())
        phoneBusy = false
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        center.call(kitchen)
        center.handle(door)
        assertEquals("nobody knocks while one is being called", IntercomEvent("busy", "door"), told.last())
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
        assertEquals("p2", center.call.value?.partners?.single()?.peer)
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
        center.handle(IntercomCommand.Reached("own", 300))
        // Counts once: nobody can make the panel wait on and on.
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
        line.legs.getValue("door").breaks.complete(Unit)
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
    fun `muting reaches the line and does not outlast the conversation`() = runTest {
        val center = center()
        center.mute(true)
        center.handle(door)
        center.mute(true)
        assertFalse(center.call.value!!.muted)
        center.answer()
        runCurrent()
        center.mute(true)
        assertTrue(line.listening.isEmpty() && line.loud == listOf("door") && center.call.value!!.muted)
        center.hangUp()
        center.handle(door)
        center.answer()
        runCurrent()
        assertEquals(listOf("door"), line.listening)
        assertFalse(center.call.value!!.muted)
    }

    @Test
    fun `muting while the sound is being connected holds once it is there`() = runTest {
        val center = center()
        center.handle(door)
        center.answer()
        runCurrent()
        assertEquals(TalkSound.Connecting, center.call.value!!.sound)
        center.mute(true)
        line.heard(TalkSound.Both)
        runCurrent()
        assertEquals(TalkSound.Both, center.call.value!!.sound)
        assertTrue(line.listening.isEmpty() && center.call.value!!.muted)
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
        assertEquals("all", center.call.value?.partners?.single()?.target)
    }

    @Test
    fun `a touch counts for the call it was meant for`() = runTest {
        val center = center(settleMs = IntercomCenter.SETTLE_MS)
        center.handle(door)
        val front = center.call.value!!
        center.answer(front)
        center.press(front, front.partners.first(), open)
        assertEquals("it has only just appeared", emptyList<String>(), types)
        advanceTimeBy(IntercomCenter.SETTLE_MS)
        center.press(front, front.partners.first(), open)
        center.handle(IntercomCommand.End("door", null))
        center.handle(door.copy(id = "garage", name = "Garage"))
        advanceTimeBy(IntercomCenter.SETTLE_MS)
        center.press(front, front.partners.first(), open)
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

    // Two calls, and more than two in one

    private val hall = IntercomTarget("hall", "Hall")

    /** Speaks with the door in front, and with the kitchen behind it. */
    private fun TestScope.two(center: IntercomCenter) {
        manyIds = true
        center.handle(IntercomCommand.Targets(listOf(kitchen, hall)))
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        center.handle(door)
        runCurrent()
        center.handle(signal("k7", TalkDescription.Kind.Answer))
        center.answer(center.call.value!!.other!!)
        runCurrent()
        line.heard(TalkSound.Both)
        told.clear()
    }

    @Test
    fun `a second call knocks, and answering it puts the first on hold`() = runTest {
        val center = center()
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        runCurrent()
        center.handle(door)
        assertEquals("k7", center.call.value?.id)
        assertEquals(IntercomPhase.Ringing, center.call.value?.other?.phase)
        assertEquals("knocking opens nothing", listOf("k7"), line.listening)
        center.answer(center.call.value!!.other!!)
        runCurrent()
        assertEquals("door", center.call.value?.id)
        assertEquals("k7", center.call.value?.other?.id)
        assertTrue(center.call.value!!.other!!.held)
        assertEquals(listOf("door"), line.listening)
        assertEquals(listOf("door"), line.loud)
        assertEquals(listOf("answered", "held", "answered"), types)
        assertEquals(IntercomEvent("held", "k7", "peer" to "kitchen"), told[1])
        center.swap()
        assertEquals("k7", center.call.value?.id)
        assertEquals(listOf("k7"), line.listening)
        assertEquals(listOf("k7"), line.loud)
        assertEquals("a door is not told", listOf("resumed"), types.drop(3))
        center.hangUp()
        runCurrent()
        assertEquals("the one that waited goes on", listOf("door"), line.listening)
        assertNull(center.call.value?.other)
        assertFalse(center.call.value!!.held)
    }

    @Test
    fun `whoever knocks can be turned away or give up without disturbing anybody`() = runTest {
        val center = center()
        center.handle(panel)
        center.answer()
        center.handle(door)
        center.decline(center.call.value!!.other!!)
        assertEquals(IntercomEvent("declined", "door"), told.last())
        center.handle(door)
        advanceTimeBy(15_000)
        line.heard(TalkSound.Both)
        advanceTimeBy(15_001)
        assertEquals(IntercomEvent("timeout", "door"), told.last())
        center.handle(door)
        mayAnswer = false
        center.answer(center.call.value!!.other!!)
        assertEquals("locked", IntercomPhase.Ringing, center.call.value?.other?.phase)
        center.handle(IntercomCommand.End("door", null))
        assertNull(center.call.value?.other)
        assertEquals(listOf("k7"), line.listening)
    }

    @Test
    fun `holding closes the microphone and the loudspeaker, and the other side can say that it holds`() = runTest {
        val center = center()
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        runCurrent()
        center.hold(center.call.value!!, true)
        assertEquals(emptyList<String>(), line.listening + line.loud)
        center.mute(true)
        center.hold(center.call.value!!, false)
        assertEquals("still muted", emptyList<String>(), line.listening)
        center.handle(door)
        center.hold(center.call.value!!, true)
        center.hold(center.call.value!!, false)
        assertEquals("knocking does not keep one from it", listOf("k7"), line.loud)
        center.handle(IntercomCommand.End("door", null))
        told.removeAt(3)
        told.removeAt(3)
        assertEquals(listOf("k7"), line.loud)
        assertEquals(listOf("answered", "held", "resumed"), types)
        assertEquals("no conversation that waits for this", center.handle(IntercomCommand.Hold("k7", true, "hall", 5)))
        assertFalse(center.call.value!!.partners.single().away)
        center.handle(IntercomCommand.Hold("k7", true, "kitchen", 5))
        assertTrue(center.call.value!!.partners.single().away)
        center.handle(IntercomCommand.Hold("other", false, "kitchen", 6))
        assertTrue(center.call.value!!.partners.single().away)
        center.handle(IntercomCommand.Hold("k7", false, "kitchen", 7))
        assertFalse(center.call.value!!.partners.single().away)
        center.handle(IntercomCommand.Hold("k7", true, "kitchen", 5))
        assertFalse("an old one again", center.call.value!!.partners.single().away)
        assertEquals("no command holds or takes back here", listOf("answered", "held", "resumed"), types)
    }

    @Test
    fun `asking somebody else puts the conversation on hold and comes back to it`() = runTest {
        val center = center()
        two(center)
        center.call(hall)
        assertEquals("only two at once", emptyList<String>(), types)
        center.hangUp()
        runCurrent()
        told.clear()
        center.call(hall)
        assertEquals(listOf("held", "call"), types)
        assertEquals(IntercomPhase.Dialing, center.call.value?.phase)
        assertEquals("nobody listens meanwhile", emptyList<String>(), line.listening + line.loud)
        center.swap()
        center.merge()
        assertEquals("only what is answered", IntercomPhase.Dialing, center.call.value?.phase)
        val own = center.call.value!!.id
        center.handle(IntercomCommand.End(own, EndReason.Declined))
        assertEquals(EndReason.Declined, center.call.value?.end)
        advanceTimeBy(IntercomCenter.OVER_MS + 1)
        assertEquals("k7", center.call.value?.id)
        assertEquals(listOf("k7"), line.listening)
        assertEquals("resumed", types.last())
    }

    @Test
    fun `joining lets everybody hear everybody and introduces them to each other`() = runTest {
        val center = center()
        two(center)
        assertTrue(center.canMerge(center.call.value!!))
        center.merge()
        val call = center.call.value!!
        assertEquals(listOf("door", "k7"), call.partners.map { it.id })
        assertNull(call.other)
        assertEquals(setOf("door", "k7"), line.listening.toSet())
        assertEquals(setOf("door", "k7"), line.loud.toSet())
        val join = told.single { it.type == "join" }
        assertEquals(mapOf("a" to "k7", "a_peer" to "kitchen", "camera" to "camera.door"), join.details)
        center.press(call, call.partners[1], open)
        assertEquals("the kitchen has no such button", "action" in types, false)
        center.press(call, call.partners[0], open)
        assertEquals(IntercomEvent("action", "door", "action" to "open"), told.last())
        line.legs.getValue("k7").breaks.complete(Unit)
        runCurrent()
        assertEquals("the others go on", listOf("door"), center.call.value?.partners?.map { it.id })
        assertEquals(IntercomPhase.Active, center.call.value?.phase)
        assertEquals(IntercomEvent("ended", "k7", "reason" to "failed"), told.last())
        advanceTimeBy(IntercomCenter.TALK_LIMIT_MS + 1)
        assertNull("joined or not, it ends some time", center.call.value)
        assertEquals(0, line.open)
    }

    @Test
    fun `an hour ends a joined conversation although the first one never connected`() = runTest {
        val center = center()
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        runCurrent()
        line.heard(TalkSound.Both)
        center.handle(door)
        center.answer(center.call.value!!.other!!)
        runCurrent()
        center.merge()
        line.legs.getValue("door").breaks.complete(Unit)
        runCurrent()
        assertEquals(listOf("k7"), line.listening)
        advanceTimeBy(IntercomCenter.TALK_LIMIT_MS + 1)
        assertEquals(0, line.open)
    }

    @Test
    fun `hanging up leaves everybody, and one who hangs up leaves alone`() = runTest {
        val center = center()
        two(center)
        center.merge()
        center.handle(IntercomCommand.End("k7", null, from = "hall"))
        assertEquals("said by somebody else", 2, center.call.value?.partners?.size)
        center.handle(IntercomCommand.End("k7", null, from = "kitchen"))
        runCurrent()
        assertEquals(listOf("door"), line.listening)
        center.handle(panel.copy(id = "k8", from = "hall"))
        center.answer(center.call.value!!.other!!)
        center.merge()
        runCurrent()
        told.clear()
        center.hangUp()
        runCurrent()
        assertEquals(0, line.open)
        assertNull(center.call.value)
        assertEquals(setOf("door", "k8"), told.map { it.id }.toSet())
        assertEquals(listOf("ended", "ended"), types)
    }

    @Test
    fun `somebody is brought in only by whom one speaks with`() = runTest {
        val center = center()
        val join = IntercomCommand.Join("k7", "kitchen", "leg", "Hall", "hall", null, outgoing = false)
        val refused = "no conversation that waits for this"
        assertEquals(refused, center.handle(join))
        center.handle(panel.copy(from = "kitchen"))
        assertEquals("it only rings", refused, center.handle(join))
        center.answer()
        runCurrent()
        assertEquals(refused, center.handle(join.copy(from = "hall")))
        assertEquals(refused, center.handle(join.copy(id = "k8")))
        assertEquals(listOf("k7"), line.listening)
        assertNull(center.handle(join))
        assertNull(center.handle(join))
        assertNull("the same panel under another name", center.handle(join.copy(leg = "leg2")))
        runCurrent()
        assertEquals(listOf("k7", "leg"), center.call.value?.partners?.map { it.id })
        assertEquals("Kitchen · Hall", center.call.value?.name)
        assertEquals("this side makes the offer", listOf("k7", "leg"), signalled.map { it.id })
        assertNull(center.handle(join.copy(leg = "door", name = "Door", peer = null, camera = "camera.door")))
        assertEquals("too many in this conversation", center.handle(join.copy(leg = "leg3", peer = "bath")))
        center.hangUp()
        runCurrent()
        assertEquals(0, line.open)
        assertEquals("a joined connection is over as well", refused, center.handle(join))
    }

    @Test
    fun `who is brought in and waits takes the offer of that one only`() = runTest {
        val center = center()
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        runCurrent()
        center.handle(IntercomCommand.Join("k7", "kitchen", "leg", "Hall", "hall", null, outgoing = true))
        runCurrent()
        val offer = signal("leg", TalkDescription.Kind.Offer, target = "hall")
        val refused = "no conversation that waits for this"
        assertEquals(refused, center.handle(offer.copy(from = "kitchen")))
        assertEquals(refused, center.handle(offer.copy(from = "hall", target = "kitchen")))
        assertNull(center.handle(offer.copy(from = "hall")))
        assertEquals(refused, center.handle(offer.copy(from = "hall")))
        runCurrent()
        assertEquals(1, line.received.size)
    }

    @Test
    fun `the telephone or switching off ends both calls`() = runTest {
        val center = center()
        two(center)
        center.stop()
        runCurrent()
        assertNull(center.call.value)
        assertEquals(0, line.open)
        assertEquals(setOf("door", "k7"), told.filter { it.type == "ended" }.map { it.id }.toSet())
        center.handle(door)
        center.handle(panel.copy(id = "k8"))
        center.configure(false)
        assertNull(center.call.value)
    }

    @Test
    fun `a door listens to one panel, and when that one leaves exactly one other takes over`() = runTest {
        val center = center()
        fun joined(outgoing: Boolean) {
            center.handle(panel.copy(id = "k-$outgoing", from = "kitchen"))
            center.answer()
            center.handle(IntercomCommand.Join("k-$outgoing", "kitchen", "leg-$outgoing", "Door", null, "camera.door", outgoing = false))
            center.handle(IntercomCommand.Join("k-$outgoing", "kitchen", "hall-$outgoing", "Hall", "hall", null, outgoing))
            runCurrent()
            assertEquals("kitchen", line.legs.getValue("leg-$outgoing").partner.speaker)
        }
        for (outgoing in listOf(true, false)) {
            joined(outgoing)
            val before = line.legs.getValue("leg-$outgoing")
            center.handle(IntercomCommand.End("k-$outgoing", null, from = "kitchen"))
            runCurrent()
            val door = line.legs.getValue("leg-$outgoing")
            assertEquals(if (outgoing) null else "kitchen", door.partner.speaker)
            assertEquals("a connection that listens only stays as it is", outgoing, door !== before)
            assertEquals(listOf("leg-$outgoing", "hall-$outgoing"), center.call.value?.partners?.map { it.id })
            before.heard(TalkSound.ListenOnly)
            assertEquals("what the old connection says does not count", !outgoing, center.call.value!!.partners[0].sound == TalkSound.ListenOnly)
            center.hangUp()
            runCurrent()
        }
    }

    @Test
    fun `no message opens the microphone to a call on hold at a locked panel`() = runTest {
        val center = center()
        two(center)
        mayAnswer = false
        center.swap()
        center.merge()
        assertEquals("nor does a touch", "door", center.call.value?.id)
        assertEquals(2, center.call.value!!.partners.size + center.call.value!!.other!!.partners.size)
        center.handle(IntercomCommand.End("door", null))
        runCurrent()
        assertEquals("k7", center.call.value?.id)
        assertTrue(center.call.value!!.held)
        assertEquals(emptyList<String>(), line.listening + line.loud)
        center.hold(center.call.value!!, false)
        assertEquals(emptyList<String>(), line.listening)
        mayAnswer = true
        center.hold(center.call.value!!, false)
        assertEquals(listOf("k7"), line.listening)
        center.mute(true)
        mayAnswer = false
        center.mute(false)
        assertEquals(emptyList<String>(), line.listening)
    }

    @Test
    fun `what was put on hold by hand stays so when the other call ends`() = runTest {
        val center = center()
        center.handle(panel)
        center.answer()
        runCurrent()
        center.hold(center.call.value!!, true)
        center.handle(door)
        center.answer(center.call.value!!.other!!)
        runCurrent()
        assertEquals(listOf("door"), line.listening)
        center.hangUp()
        runCurrent()
        assertEquals("k7", center.call.value?.id)
        assertEquals(emptyList<String>(), line.listening)
    }

    @Test
    fun `joining neither starts the hour anew nor lifts the mute`() = runTest {
        val center = center()
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        runCurrent()
        line.heard(TalkSound.Both)
        center.mute(true)
        advanceTimeBy(IntercomCenter.TALK_LIMIT_MS - 60_000)
        center.handle(door)
        center.answer(center.call.value!!.other!!)
        runCurrent()
        line.heard(TalkSound.Both)
        center.merge()
        assertEquals(2, line.open)
        assertEquals(emptyList<String>(), line.listening)
        advanceTimeBy(60_001)
        assertEquals(0, line.open)
    }

    @Test
    fun `a panel that was not called cannot end a call`() = runTest {
        val center = center()
        center.handle(IntercomCommand.Targets(listOf(kitchen)))
        center.call(kitchen)
        center.handle(IntercomCommand.End("own", EndReason.Declined, from = "hall"))
        assertEquals(IntercomPhase.Dialing, center.call.value?.phase)
        center.handle(IntercomCommand.End("own", EndReason.Declined, from = "kitchen"))
        assertEquals(EndReason.Declined, center.call.value?.end)
    }

    @Test
    fun `who was brought in and has left does not come back by an old message`() = runTest {
        val center = center()
        center.handle(panel.copy(from = "kitchen"))
        center.answer()
        runCurrent()
        val join = IntercomCommand.Join("k7", "kitchen", "leg", "Hall", "hall", null, outgoing = false)
        center.handle(join)
        center.handle(IntercomCommand.End("leg", null, from = "hall"))
        center.handle(join)
        assertEquals(listOf("k7"), center.call.value?.partners?.map { it.id })
    }
}
