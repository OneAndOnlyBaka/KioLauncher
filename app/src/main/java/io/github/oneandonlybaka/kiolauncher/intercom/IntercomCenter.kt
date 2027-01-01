// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.intercom

import io.github.oneandonlybaka.kiolauncher.data.replaceWith
import io.github.oneandonlybaka.kiolauncher.notify.Media
import io.github.oneandonlybaka.kiolauncher.notify.NotifyAction
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** [id] is what Home Assistant reads in the sensor. */
enum class IntercomPhase(val id: String) {
    Ringing("ringing"),
    Dialing("dialing"),
    Active("active"),

    /** Nothing goes on any more, the card only says for a moment why. */
    Over("idle"),
}

/** What can be heard and said. */
enum class TalkSound { Connecting, Both, ListenOnly, None }

/** One of those a panel speaks with. */
data class Partner(
    /** What Home Assistant calls the connection to them. */
    val id: String,
    val name: String,
    /** Whether it is a panel. */
    val panel: Boolean = false,
    /** The camera in Home Assistant through which a door is seen and spoken with. */
    val camera: String? = null,
    /** Called from this panel; then the other side makes the offer. */
    val outgoing: Boolean = false,
    /** Whom that call was for, and what Home Assistant calls the panel at the other end. */
    val target: String? = null,
    val peer: String? = null,
    /** The panel that brought this door in and speaks with it. A door listens to one at a time, so here it is only heard. */
    val speaker: String? = null,
    /** The buttons Home Assistant sent along. */
    val actions: List<NotifyAction> = emptyList(),
    val sound: TalkSound = TalkSound.Connecting,
    /** Put on hold over there. */
    val away: Boolean = false,
    /** What Home Assistant says about the door for a moment. */
    val note: String? = null,
) {
    val canTalk get() = panel || camera != null

    /** The connection itself: another one once this panel takes over from the [speaker]. */
    val connection get() = "$id/${speaker.orEmpty()}"
}

/** One call. Usually it has one partner, more once two calls were joined. */
data class IntercomCall(
    val partners: List<Partner>,
    val phase: IntercomPhase,
    /** Whether it rings there, for a call from here. */
    val reached: Boolean = false,
    /** What else there is to see during the call: more cameras, or pictures. */
    val media: List<Media> = emptyList(),
    /** When the conversation began, by the clock that is never set. */
    val since: Long = 0,
    val muted: Boolean = false,
    /** Neither heard nor listened to for now. */
    val held: Boolean = false,
    val end: EndReason? = null,
    /** The second call: one that knocks (phase Ringing), or one on hold. */
    val other: IntercomCall? = null,
) {
    val id get() = partners.first().id
    val name get() = partners.joinToString(" · ") { it.name }
    val canTalk get() = partners.any { it.canTalk }
    val actions get() = partners.flatMap { it.actions }

    /** The best there is with any of them. */
    val sound: TalkSound get() = listOf(TalkSound.Both, TalkSound.ListenOnly, TalkSound.None).firstOrNull { best -> partners.any { it.sound == best } } ?: TalkSound.Connecting
}

/** What of a conversation is open right now. */
data class Gate(val microphone: Boolean = true, val speaker: Boolean = true)

/** Carries the sound of conversations. The microphone is open only while [talk] runs. */
interface TalkLine {
    /**
     * Holds the connection to [partner] until it is cancelled; throws [IOException] if it cannot be held or breaks off.
     * Several may run at once: all of them hear the microphone, and all are heard together, as far as their [gate] is open.
     * Between panels, [received] is what the other side says about itself and [send] takes there what this side says.
     */
    suspend fun talk(
        partner: Partner,
        gate: StateFlow<Gate>,
        received: ReceiveChannel<TalkDescription>,
        send: (TalkDescription) -> Unit,
        onSound: (TalkSound) -> Unit,
    )
}

/**
 * The intercom that Home Assistant runs: from the first ring to the end of a call. As with the telephone, one call is
 * spoken in and a second may knock or wait on hold; the two can be joined. The rules that matter are
 * here and not in the interface: a conversation begins only in [answer] or [call], which only a touch reaches. A touch
 * counts for the call that was on the screen, not for one that has just taken its place.
 */
class IntercomCenter(
    private val scope: CoroutineScope,
    private val line: TalkLine,
    /** Where the list of whom to call is kept, so that it is there after a restart. */
    private val file: File?,
    /** Whether calls may be taken and buttons pressed now; not so while locked, unless that was allowed. */
    private val mayAnswer: () -> Boolean,
    /** Whether the panel is open, so that somebody may be called from it. */
    private val mayCall: () -> Boolean,
    private val phoneBusy: () -> Boolean,
    private val onRing: () -> Unit,
    private val onEvent: (IntercomEvent) -> Unit,
    private val onSignal: (Partner, TalkDescription) -> Unit,
    private val uptime: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    /** How long something new has to be on the screen before a touch can have meant it. */
    private val settleMs: Long = SETTLE_MS,
) {
    /** A time limit that can be replaced. What it does happens only if it is still the one that counts. */
    private inner class Limit {
        private var job: Job? = null

        fun set(ms: Long, action: () -> Unit) {
            job?.cancel()
            lateinit var mine: Job
            mine = scope.launch(start = CoroutineStart.LAZY) {
                delay(ms)
                synchronized(this@IntercomCenter) { if (job === mine) action() }
            }
            job = mine
            mine.start()
        }

        fun drop() {
            job?.cancel()
            job = null
        }
    }

    /** The connection to one partner. */
    private inner class Line {
        val received = Channel<TalkDescription>(1)
        val gate = MutableStateFlow(Gate(microphone = false, speaker = false))
        val limit = Limit()
        var job: Job? = null

        /** By the clock of the other side, when it last said whether it holds. */
        var heldAt = 0L

        /** Whether the other side has said how it can be reached. Once is enough. */
        var told = false

        fun close() {
            limit.drop()
            job?.cancel()
        }
    }

    private inner class Talk(var view: IntercomCall) {
        val limit = Limit()
        val noted = Limit()
        val lines = LinkedHashMap<String, Line>()
        var changedAt = uptime()

        /** When somebody was first heard in it. */
        var began: Long? = null

        /** Put on hold by its button, and so only taken back by it. */
        var parked = false

        fun change(id: String, how: (Partner) -> Partner) {
            view = view.copy(partners = view.partners.map { if (it.id == id) how(it) else it })
        }

        fun close() {
            limit.drop()
            noted.drop()
            lines.values.forEach { it.close() }
            lines.clear()
        }
    }

    private val _call = MutableStateFlow<IntercomCall?>(null)

    /** The call in front, with the one behind it as [IntercomCall.other]. */
    val call: StateFlow<IntercomCall?> = _call

    private val _targets = MutableStateFlow(runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull()?.let(IntercomJson::restore).orEmpty())

    /** Whom the panel can call. */
    val targets: StateFlow<List<IntercomTarget>> = _targets

    private var on = false
    private var front: Talk? = null
    private var back: Talk? = null

    /** Calls from other panels that are over, and since when: what Home Assistant is made to repeat does not ring again. */
    private val finished = LinkedHashMap<String, Long>()

    /** Whether the intercom is switched on at the tablet. Off ends whatever goes on. */
    @Synchronized
    fun configure(enabled: Boolean) {
        on = enabled
        if (!enabled) stop()
    }

    /** Ends whatever goes on, for instance because the telephone was answered. */
    @Synchronized
    fun stop() {
        for (talk in listOfNotNull(back, front)) {
            when (talk.view.phase) {
                IntercomPhase.Ringing -> decline(talk.view)
                IntercomPhase.Over -> drop(talk)
                else -> hangUp(talk.view)
            }
        }
    }

    /** Returns what is wrong with [command], or null. */
    @Synchronized
    fun handle(command: IntercomCommand): String? {
        if (!on) return null
        return when (command) {
            is IntercomCommand.Ring -> ring(command)
            is IntercomCommand.End -> end(command)
            is IntercomCommand.Reached -> reached(command)
            is IntercomCommand.Note -> note(command)
            is IntercomCommand.Signal -> signal(command)
            is IntercomCommand.Join -> join(command)
            is IntercomCommand.Hold -> {
                val talk = talk(command.id) ?: return null
                if (talk.view.partners.first { it.id == command.id }.peer != command.from) return NOT_EXPECTED
                // The broker may deliver an old one again.
                val line = talk.lines[command.id]?.takeIf { command.at > it.heldAt } ?: return null
                line.heldAt = command.at
                talk.change(command.id) { it.copy(away = command.on) }
                publish()
                null
            }
            is IntercomCommand.Targets -> {
                if (command.targets != _targets.value) {
                    _targets.value = command.targets
                    runCatching { file?.replaceWith(IntercomJson.store(command.targets)) }
                }
                null
            }
        }
    }

    private fun ring(command: IntercomCommand.Ring): String? {
        val same = talk(command.id)
        // The same call again, for instance with another button: whoever has taken it is not rung a second time.
        if (same != null && same.view.phase != IntercomPhase.Ringing) return null
        if (command.panel && finished[command.id]?.let { uptime() - it < FINISHED_MS } == true) return null
        front?.takeIf { it.view.phase == IntercomPhase.Over }?.let(::drop)
        if (same == null && (phoneBusy() || back != null || front?.view?.phase == IntercomPhase.Dialing)) {
            if (command.panel) rememberFinished(command.id)
            onEvent(IntercomEvent(IntercomEvent.BUSY, command.id))
            return null
        }
        val who = Partner(command.id, command.name, command.panel, command.camera, peer = command.from, actions = command.actions)
        val ringing = IntercomCall(listOf(who), IntercomPhase.Ringing, media = command.media)
        val talk = same ?: Talk(ringing).also { if (front == null) front = it else back = it }
        if (talk.view != ringing) talk.changedAt = uptime()
        talk.view = ringing
        talk.limit.set(command.timeoutSeconds * SECOND_MS) {
            drop(talk)
            onEvent(IntercomEvent(IntercomEvent.TIMEOUT, command.id))
        }
        publish()
        onRing()
        return null
    }

    private fun end(command: IntercomCommand.End): String? {
        val talk = talk(command.id)
        if (talk == null) {
            // It may have overtaken its ring.
            if (command.from == null) rememberFinished(command.id)
            return null
        }
        val phase = talk.view.phase
        val who = talk.view.partners.first { it.id == command.id }
        // Said to whoever still rings or waits; it may have crossed somebody's touch on Answer.
        if (phase == IntercomPhase.Active && command.reason?.open == true) return null
        if (command.from != null && command.from != who.peer && command.from != who.target) return null
        when {
            talk.view.partners.size > 1 -> leave(talk, who)
            // Whoever called or spoke is told why it is over; for one that only rang it is enough that it stops.
            phase != IntercomPhase.Ringing && command.reason != null -> over(talk, command.reason)
            else -> drop(talk)
        }
        return null
    }

    /** A call between panels has nothing to open, and nobody is to put words under the name of whoever speaks there. */
    private fun note(command: IntercomCommand.Note): String? {
        val talk = talk(command.id) ?: return null
        if (talk.view.partners.first { it.id == command.id }.panel) return NOT_EXPECTED
        talk.change(command.id) { it.copy(note = command.text) }
        publish()
        talk.noted.set(NOTE_MS) {
            talk.change(command.id) { it.copy(note = null) }
            publish()
        }
        return null
    }

    /** Counts once, so that nobody can make a panel wait for ever. Late, it is of no use any more, but not wrong. */
    private fun reached(command: IntercomCommand.Reached): String? {
        val talk = talk(command.id)?.takeIf { it.view.phase == IntercomPhase.Dialing && !it.view.reached } ?: return null
        talk.view = talk.view.copy(reached = true)
        publish()
        talk.limit.set(command.timeoutSeconds * SECOND_MS + GRACE_MS) { giveUp(talk, EndReason.Unanswered) }
        return null
    }

    private fun signal(command: IntercomCommand.Signal): String? {
        val talk = talk(command.id) ?: return NOT_EXPECTED
        val who = talk.view.partners.first { it.id == command.id }
        if (!who.panel) return NOT_EXPECTED
        val offer = command.description.kind == TalkDescription.Kind.Offer
        // Who was called makes the offer once somebody there has answered.
        if (offer != who.outgoing || (offer && command.target != who.target)) return NOT_EXPECTED
        if (offer && talk.view.phase == IntercomPhase.Dialing) {
            // The first one counts. Whoever has called everybody is to see who hears them now.
            val name = _targets.value.firstOrNull { it.id == command.from }?.name ?: who.name
            talk.change(who.id) { it.copy(peer = command.from, name = name) }
            begin(talk)
        } else if (offer && command.from != who.peer) {
            return NOT_EXPECTED
        }
        val line = talk.lines[who.id]?.takeIf { !it.told } ?: return NOT_EXPECTED
        line.told = true
        line.received.trySend(command.description)
        return null
    }

    /** Only whoever this panel speaks with already can bring somebody in: they could pass on what they hear anyway. */
    private fun join(command: IntercomCommand.Join): String? {
        val talk = talk(command.id)?.takeIf { it.view.phase == IntercomPhase.Active } ?: return NOT_EXPECTED
        if (talk.view.partners.none { it.id == command.id && it.panel && it.peer == command.from }) return NOT_EXPECTED
        // Again, or known here from another call: one connection is enough.
        if (talk(command.leg) != null || talk.view.partners.any { if (command.peer != null) it.peer == command.peer else it.camera == command.camera }) return null
        if (finished[command.leg]?.let { uptime() - it < FINISHED_MS } == true) return null
        if (talk.view.partners.size >= MAX_PARTNERS) return TOO_MANY
        rememberFinished(command.leg)
        val who = Partner(
            command.leg, command.name, panel = command.peer != null, camera = command.camera,
            outgoing = command.outgoing && command.peer != null, target = command.peer.takeIf { command.outgoing }, peer = command.peer,
            speaker = command.from.takeIf { command.camera != null },
        )
        talk.view = talk.view.copy(partners = talk.view.partners + who)
        connect(talk, who)
        publish()
        return null
    }

    /** Somebody at the panel chose [target]. A conversation that goes on waits meanwhile. */
    @Synchronized
    fun call(target: IntercomTarget) {
        if (!on || phoneBusy() || !mayCall() || target !in _targets.value) return
        front?.takeIf { it.view.phase == IntercomPhase.Over }?.let(::drop)
        val before = front
        if (before != null && (before.view.phase != IntercomPhase.Active || back != null)) return
        if (before != null) {
            hold(before, true)
            back = before
        }
        val who = Partner(newId(), target.name, panel = true, outgoing = true, target = target.id)
        val talk = Talk(IntercomCall(listOf(who), IntercomPhase.Dialing))
        front = talk
        talk.limit.set(REACH_LIMIT_MS) { giveUp(talk, EndReason.Failed) }
        publish()
        onEvent(IntercomEvent(IntercomEvent.CALL, who.id, "target" to target.id))
    }

    /** Somebody at the panel took the call, which is the one that was [shown]. One that goes on waits meanwhile. */
    @Synchronized
    fun answer(shown: IntercomCall) {
        val talk = touched(shown)?.takeIf { it.view == shown.copy(other = null) && settled(it) } ?: return
        if (talk.view.phase != IntercomPhase.Ringing || !talk.view.canTalk || !mayAnswer()) return
        if (talk === back) {
            val before = front
            if (before?.view?.phase == IntercomPhase.Active) hold(before, true)
            back = before
            front = talk
        }
        begin(talk)
        onEvent(IntercomEvent(IntercomEvent.ANSWERED, shown.id))
    }

    /** Ends the ringing, whether the caller is turned away or there was nothing but buttons. Always possible. */
    @Synchronized
    fun decline(shown: IntercomCall) {
        val talk = touched(shown)?.takeIf { it.view.phase == IntercomPhase.Ringing } ?: return
        drop(talk)
        onEvent(IntercomEvent(IntercomEvent.DECLINED, shown.id))
    }

    /** Ends the call for this panel. Those it had joined go on without it. */
    @Synchronized
    fun hangUp(shown: IntercomCall) {
        val talk = touched(shown)?.takeIf { it.view.phase == IntercomPhase.Dialing || it.view.phase == IntercomPhase.Active } ?: return
        val partners = talk.view.partners
        drop(talk)
        for (who in partners) onEvent(ended(who, HUNG_UP))
    }

    /** One of the buttons Home Assistant sent along with [from]; it knows what that is to do. */
    @Synchronized
    fun press(shown: IntercomCall, from: Partner, action: NotifyAction) {
        val talk = touched(shown)?.takeIf { it.view.phase != IntercomPhase.Over && it.view.actions == shown.actions && settled(it) } ?: return
        val who = talk.view.partners.firstOrNull { it.id == from.id } ?: return
        if (action in who.actions && mayAnswer()) onEvent(IntercomEvent(IntercomEvent.ACTION, who.id, "action" to action.id))
    }

    @Synchronized
    fun mute(shown: IntercomCall, on: Boolean) {
        val talk = touched(shown)?.takeIf { it === front && it.view.phase == IntercomPhase.Active } ?: return
        if (!on && !mayAnswer()) return
        talk.view = talk.view.copy(muted = on)
        publish()
    }

    /** Lets the call in front wait, or takes it back. With one that waits behind it, [swap] is the way. */
    @Synchronized
    fun hold(shown: IntercomCall, on: Boolean) {
        val talk = touched(shown)?.takeIf { it === front && it.view.phase == IntercomPhase.Active && back?.view?.phase != IntercomPhase.Active } ?: return
        if (!on && !mayAnswer()) return
        talk.parked = on
        hold(talk, on)
        publish()
    }

    /** The call that waits comes to the front, and the other one waits. */
    @Synchronized
    fun swap() {
        val (now, next) = both() ?: return
        if (!mayAnswer()) return
        next.parked = false
        hold(now, true)
        hold(next, false)
        front = next
        back = now
        next.changedAt = uptime()
        publish()
    }

    /** Whether the two calls can become one. */
    fun canMerge(call: IntercomCall): Boolean {
        val other = call.other ?: return false
        return call.phase == IntercomPhase.Active && other.phase == IntercomPhase.Active && call.partners.size + other.partners.size <= MAX_PARTNERS
    }

    /** The two calls become one: everybody in it gets a connection to everybody else. */
    @Synchronized
    fun merge() {
        val (one, two) = both() ?: return
        if (one.view.partners.size + two.view.partners.size > MAX_PARTNERS || !mayAnswer()) return
        for (a in one.view.partners) for (b in two.view.partners) introduce(a, b)
        hold(one, false)
        hold(two, false)
        one.view = one.view.copy(partners = one.view.partners + two.view.partners, media = one.view.media + two.view.media, muted = one.view.muted || two.view.muted)
        one.lines += two.lines
        two.lines.clear()
        two.close()
        one.parked = false
        listOfNotNull(one.began, two.began).minOrNull()?.let { last(one, it) }
        back = null
        one.changedAt = uptime()
        publish()
    }

    private fun both(): Pair<Talk, Talk>? {
        val one = front?.takeIf { it.view.phase == IntercomPhase.Active } ?: return null
        val two = back?.takeIf { it.view.phase == IntercomPhase.Active } ?: return null
        return one to two
    }

    /** Asks Home Assistant to connect [a] and [b], who so far each speak with this panel only. Two doors have nobody to do that. */
    private fun introduce(a: Partner, b: Partner) {
        val (first, second) = if (a.panel) a to b else b to a
        if (first.peer == null || (second.panel && second.peer == null)) return
        val details = buildMap {
            putAll(naming("a", first))
            if (second.panel) putAll(naming("b", second)) else put("camera", second.camera ?: return)
        }
        onEvent(IntercomEvent(IntercomEvent.JOIN, newId(), details))
    }

    private fun naming(which: String, who: Partner) = buildMap {
        put(which, who.id)
        who.peer?.let { put("${which}_peer", it) }
        who.target?.let { put("${which}_target", it) }
    }

    private fun touched(shown: IntercomCall) = listOfNotNull(front, back).firstOrNull { it.view.id == shown.id }

    private fun settled(talk: Talk) = uptime() - talk.changedAt >= settleMs

    private fun begin(talk: Talk) {
        talk.limit.drop()
        talk.view = talk.view.copy(phase = IntercomPhase.Active, since = uptime())
        for (who in talk.view.partners) connect(talk, who)
        publish()
    }

    private fun connect(talk: Talk, who: Partner) {
        val line = Line()
        talk.lines[who.id] = line
        line.limit.set(CONNECT_LIMIT_MS) { failed(who.id, line) }
        line.job = scope.launch {
            try {
                this@IntercomCenter.line.talk(
                    who, line.gate, line.received,
                    // As it is now: who has answered a call to everybody is known only since then.
                    send = { said -> partner(who.id)?.let { onSignal(it, said) } },
                    onSound = { heard(who.id, line, it) },
                )
                failed(who.id, line)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Whatever went wrong with a call must not end the launcher.
                failed(who.id, line)
            }
        }
    }

    @Synchronized
    private fun partner(id: String) = talk(id)?.view?.partners?.first { it.id == id }

    @Synchronized
    private fun heard(id: String, line: Line, sound: TalkSound) {
        val talk = talk(id)?.takeIf { it.lines[id] === line } ?: return
        if (sound != TalkSound.Connecting) line.limit.drop()
        if (sound != TalkSound.Connecting && talk.began == null) last(talk, uptime())
        talk.change(id) { it.copy(sound = sound) }
        publish()
    }

    @Synchronized
    private fun failed(id: String, line: Line) {
        val talk = talk(id)?.takeIf { it.lines[id] === line } ?: return
        val who = talk.view.partners.first { it.id == id }
        if (talk.view.partners.size > 1) leave(talk, who) else over(talk, EndReason.Failed)
        onEvent(ended(who, EndReason.Failed.id))
    }

    /** Somebody is heard: from now on the conversation has an end. */
    private fun last(talk: Talk, began: Long) {
        talk.began = began
        talk.limit.set(TALK_LIMIT_MS - (uptime() - began)) {
            val partners = talk.view.partners
            drop(talk)
            for (who in partners) onEvent(ended(who, "limit"))
        }
    }

    /** Nobody came to the phone over there. */
    private fun giveUp(talk: Talk, reason: EndReason) {
        onEvent(ended(talk.view.partners.first(), reason.id))
        over(talk, reason)
    }

    private fun hold(talk: Talk, on: Boolean) {
        if (talk.view.held == on) return
        talk.view = talk.view.copy(held = on)
        for (who in talk.view.partners) {
            if (!who.panel) continue
            val details = buildMap {
                who.target?.let { put("target", it) }
                who.peer?.let { put("peer", it) }
            }
            onEvent(IntercomEvent(if (on) IntercomEvent.HELD else IntercomEvent.RESUMED, who.id, details))
        }
    }

    private fun talk(id: String) = listOfNotNull(front, back).firstOrNull { talk -> talk.view.phase != IntercomPhase.Over && talk.view.partners.any { it.id == id } }

    /** [who] is out of the conversation, which goes on without them. */
    private fun leave(talk: Talk, who: Partner) {
        talk.lines.remove(who.id)?.close()
        rememberFinished(who)
        talk.view = talk.view.copy(partners = talk.view.partners - who)
        takeOver(talk, who)
        // The buttons may have moved.
        talk.changedAt = uptime()
        publish()
    }

    /**
     * Somebody has to speak with the doors [gone] spoke with. Everybody who stays decides by the same rule, so that it is
     * one of them: of two panels it is the one that waited for the other's offer when they were connected.
     */
    private fun takeOver(talk: Talk, gone: Partner) {
        if (gone.peer == null || talk.view.partners.any { it.panel && !it.outgoing }) return
        for (door in talk.view.partners.filter { it.speaker == gone.peer }) {
            talk.lines.remove(door.id)?.close()
            val mine = door.copy(speaker = null, sound = TalkSound.Connecting)
            talk.change(door.id) { mine }
            connect(talk, mine)
        }
    }

    /** Shows for a moment why the call is over. One that waited just goes. */
    private fun over(talk: Talk, reason: EndReason) {
        if (talk === back) return drop(talk)
        talk.close()
        talk.view = talk.view.copy(
            partners = talk.view.partners.map { it.copy(actions = emptyList(), note = null) }, phase = IntercomPhase.Over, end = reason, media = emptyList(),
        )
        talk.limit.set(OVER_MS) { drop(talk) }
        publish()
    }

    /**
     * The call is gone; one that waited behind it goes on, as with the telephone. Not by itself where that would open the
     * microphone of a locked panel, or after somebody has put it on hold on purpose.
     */
    private fun drop(talk: Talk) {
        talk.close()
        talk.view.partners.forEach(::rememberFinished)
        if (talk === front) {
            front = back
            back = null
            front?.let {
                it.changedAt = uptime()
                if (mayAnswer() && !it.parked) hold(it, false)
            }
        } else if (talk === back) {
            back = null
        }
        publish()
    }

    private fun publish() {
        for (talk in listOfNotNull(front, back)) {
            val open = !talk.view.held
            for (line in talk.lines.values) line.gate.value = Gate(microphone = open && !talk.view.muted, speaker = open)
        }
        _call.value = front?.view?.copy(other = back?.view)
    }

    private fun rememberFinished(who: Partner) {
        if (who.panel && !who.outgoing) rememberFinished(who.id)
    }

    private fun rememberFinished(id: String) {
        val now = uptime()
        finished.remove(id)
        finished[id] = now
        val each = finished.entries.iterator()
        while (each.hasNext()) if (now - each.next().value >= FINISHED_MS || finished.size > MAX_FINISHED) each.remove() else break
    }

    /** With whom it was, for a call from here: Home Assistant remembers nothing about it. */
    private fun ended(who: Partner, reason: String) =
        IntercomEvent(IntercomEvent.ENDED, who.id, mapOf("reason" to reason) + (who.target?.let { mapOf("target" to it) } ?: emptyMap()))

    companion object {
        private const val SECOND_MS = 1000L

        /** With this panel that makes four, each with a connection to each. */
        const val MAX_PARTNERS = 3

        private const val NOTE_MS = 6_000L

        /** By then Home Assistant has said that it rings; if not, nothing there takes care of calls. */
        const val REACH_LIMIT_MS = 10_000L

        /** After the time it rings, so that the reason comes from there if there is one. */
        const val GRACE_MS = 2_000L
        const val SETTLE_MS = 500L

        /** Longer than a signature counts. */
        const val FINISHED_MS = 150_000L
        private const val MAX_FINISHED = 100
        const val CONNECT_LIMIT_MS = 20_000L

        /** A conversation that somebody forgot must not go on listening to the room for days. */
        const val TALK_LIMIT_MS = 60 * 60_000L
        const val OVER_MS = 4_000L
        private const val HUNG_UP = "hung_up"
        private const val NOT_EXPECTED = "no conversation that waits for this"
        private const val TOO_MANY = "too many in this conversation"
    }
}
