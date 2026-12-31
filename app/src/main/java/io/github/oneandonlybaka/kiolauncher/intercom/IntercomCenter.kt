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

data class IntercomCall(
    val id: String,
    val name: String,
    val phase: IntercomPhase,
    /** Called from this panel. */
    val outgoing: Boolean = false,
    /** Who was called from here, and what Home Assistant calls the panel there that answered. */
    val target: String? = null,
    val answeredBy: String? = null,
    /** Whether it rings there. */
    val reached: Boolean = false,
    /** The camera in Home Assistant through which a door is seen and spoken with. */
    val camera: String? = null,
    /** Whether the other side is a panel. */
    val panel: Boolean = false,
    val actions: List<NotifyAction> = emptyList(),
    /** What else there is to see during the call: more cameras, or pictures. */
    val media: List<Media> = emptyList(),
    /** When the conversation began, by the clock that is never set. */
    val since: Long = 0,
    val muted: Boolean = false,
    val sound: TalkSound = TalkSound.Connecting,
    val end: EndReason? = null,
) {
    val canTalk get() = panel || camera != null
}

/** Carries the sound of a conversation. The microphone is open only while [talk] runs. */
interface TalkLine {
    /**
     * Holds the conversation [call] until it is cancelled; throws [IOException] if it cannot be held or breaks off.
     * Between panels, [received] is what the other side says about itself and [send] takes there what this side says.
     */
    suspend fun talk(
        call: IntercomCall,
        muted: StateFlow<Boolean>,
        received: ReceiveChannel<TalkDescription>,
        send: (TalkDescription) -> Unit,
        onSound: (TalkSound) -> Unit,
    )
}

/**
 * The intercom that Home Assistant runs: one call at a time, from the first ring to its end. The rules that matter are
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
    private val onSignal: (IntercomCall, TalkDescription) -> Unit,
    private val uptime: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    /** How long something new has to be on the screen before a touch can have meant it. */
    private val settleMs: Long = SETTLE_MS,
) {
    private val _call = MutableStateFlow<IntercomCall?>(null)
    val call: StateFlow<IntercomCall?> = _call

    private val _targets = MutableStateFlow(runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull()?.let(IntercomJson::restore).orEmpty())

    /** Whom the panel can call. */
    val targets: StateFlow<List<IntercomTarget>> = _targets

    private var on = false
    private var clock: Job? = null
    private var talk: Job? = null
    private var received = Channel<TalkDescription>(1)
    private var muted = MutableStateFlow(false)
    private var changedAt = 0L

    /** Calls from other panels that are over, and since when: what Home Assistant is made to repeat does not ring again. */
    private val finished = LinkedHashMap<String, Long>()

    /** Whether the intercom is switched on at the tablet. Off ends whatever goes on. */
    @Synchronized
    fun configure(enabled: Boolean) {
        on = enabled
        if (!enabled) {
            stop()
            clear()
        }
    }

    /** Ends whatever goes on, for instance because the telephone was answered. */
    @Synchronized
    fun stop() {
        val now = going() ?: return
        if (now.phase == IntercomPhase.Ringing) decline(now) else hangUp(now)
    }

    /** Returns what is wrong with [command], or null. */
    @Synchronized
    fun handle(command: IntercomCommand): String? {
        if (!on) return null
        return when (command) {
            is IntercomCommand.Ring -> ring(command)
            is IntercomCommand.End -> end(command)
            is IntercomCommand.Reached -> reached(command)
            is IntercomCommand.Signal -> signal(command)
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
        val now = going()
        // The same call again, for instance with another button: whoever has taken it is not rung a second time.
        if (now?.id == command.id && now.phase != IntercomPhase.Ringing) return null
        if (command.panel && finished[command.id]?.let { uptime() - it < FINISHED_MS } == true) return null
        if ((now != null && now.id != command.id) || phoneBusy()) {
            onEvent(IntercomEvent(IntercomEvent.BUSY, command.id))
            return null
        }
        val ringing = IntercomCall(
            command.id, command.name, IntercomPhase.Ringing, camera = command.camera, panel = command.panel, actions = command.actions,
            media = command.media,
        )
        if (ringing != now) changedAt = uptime()
        _call.value = ringing
        after(command.timeoutSeconds * SECOND_MS) {
            clear()
            onEvent(IntercomEvent(IntercomEvent.TIMEOUT, command.id))
        }
        onRing()
        return null
    }

    private fun end(command: IntercomCommand.End): String? {
        val now = going()?.takeIf { it.id == command.id } ?: return null
        // Said to whoever still rings or waits; it may have crossed somebody's touch on Answer.
        if (now.phase == IntercomPhase.Active && command.reason?.open == true) return null
        if (command.from != null && command.from != now.answeredBy) return null
        // Whoever called or spoke is told why it is over; for one that only rang it is enough that it stops.
        if (now.phase != IntercomPhase.Ringing && command.reason != null) over(now, command.reason) else clear()
        return null
    }

    /** Counts once, so that nobody can make a panel wait for ever. */
    private fun reached(command: IntercomCommand.Reached): String? {
        val now = going()?.takeIf { it.id == command.id && it.phase == IntercomPhase.Dialing && !it.reached } ?: return NOT_EXPECTED
        _call.value = now.copy(reached = true)
        after(command.timeoutSeconds * SECOND_MS + GRACE_MS) {
            onEvent(ended(now, EndReason.Unanswered.id))
            over(now, EndReason.Unanswered)
        }
        return null
    }

    private fun signal(command: IntercomCommand.Signal): String? {
        val now = going()?.takeIf { it.id == command.id && it.panel } ?: return NOT_EXPECTED
        when (command.description.kind) {
            // Who was called makes the offer once somebody there has answered. The first one counts.
            TalkDescription.Kind.Offer -> {
                if (!now.outgoing || now.phase != IntercomPhase.Dialing || command.target != now.target) return NOT_EXPECTED
                // Whoever has called everybody is to see who hears them now.
                val name = _targets.value.firstOrNull { it.id == command.from }?.name ?: now.name
                begin(now.copy(answeredBy = command.from, name = name))
            }
            TalkDescription.Kind.Answer -> if (now.outgoing || now.phase != IntercomPhase.Active) return NOT_EXPECTED
        }
        return if (received.trySend(command.description).isSuccess) null else NOT_EXPECTED
    }

    /** Somebody at the panel chose [target]. */
    @Synchronized
    fun call(target: IntercomTarget) {
        if (!on || going() != null || phoneBusy() || !mayCall() || target !in _targets.value) return
        val id = newId()
        _call.value = IntercomCall(id, target.name, IntercomPhase.Dialing, outgoing = true, target = target.id, panel = true)
        after(REACH_LIMIT_MS) {
            _call.value?.let {
                onEvent(ended(it, EndReason.Failed.id))
                over(it, EndReason.Failed)
            }
        }
        onEvent(IntercomEvent(IntercomEvent.CALL, id, "target" to target.id))
    }

    /** Somebody at the panel took the call, which is the one that was [shown]. */
    @Synchronized
    fun answer(shown: IntercomCall) {
        val now = _call.value?.takeIf { it == shown && settled() } ?: return
        if (now.phase != IntercomPhase.Ringing || !now.canTalk || !mayAnswer()) return
        begin(now)
        onEvent(IntercomEvent(IntercomEvent.ANSWERED, now.id))
    }

    /** Ends the ringing, whether the caller is turned away or there was nothing but buttons. Always possible. */
    @Synchronized
    fun decline(shown: IntercomCall) {
        val now = _call.value?.takeIf { it.id == shown.id && it.phase == IntercomPhase.Ringing } ?: return
        clear()
        onEvent(IntercomEvent(IntercomEvent.DECLINED, now.id))
    }

    @Synchronized
    fun hangUp(shown: IntercomCall) {
        val now = going()?.takeIf { it.id == shown.id && it.phase != IntercomPhase.Ringing } ?: return
        clear()
        onEvent(ended(now, HUNG_UP))
    }

    /** One of the buttons Home Assistant sent along; it knows what that is to do. */
    @Synchronized
    fun press(shown: IntercomCall, action: NotifyAction) {
        val now = going()?.takeIf { it.id == shown.id && it.actions == shown.actions && settled() } ?: return
        if (action in now.actions && mayAnswer()) onEvent(IntercomEvent(IntercomEvent.ACTION, now.id, "action" to action.id))
    }

    @Synchronized
    fun mute(on: Boolean) {
        val now = _call.value?.takeIf { it.phase == IntercomPhase.Active } ?: return
        muted.value = on
        _call.value = now.copy(muted = on)
    }

    private fun settled() = uptime() - changedAt >= settleMs

    private fun begin(call: IntercomCall) {
        received = Channel(1)
        muted = MutableStateFlow(false)
        val active = call.copy(phase = IntercomPhase.Active, since = uptime(), sound = TalkSound.Connecting)
        _call.value = active
        after(CONNECT_LIMIT_MS) { failed(active.id) }
        val before = talk
        val (said, quiet) = received to muted
        talk = scope.launch {
            // One microphone: the conversation before has to have let go of it.
            before?.join()
            try {
                line.talk(active, quiet, said, send = { onSignal(active, it) }, onSound = { heard(active.id, it) })
                failed(active.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Whatever went wrong with a call must not end the launcher.
                failed(active.id)
            }
        }
    }

    @Synchronized
    private fun heard(id: String, sound: TalkSound) {
        val now = active(id) ?: return
        if (now.sound == TalkSound.Connecting && sound != TalkSound.Connecting) {
            after(TALK_LIMIT_MS) {
                clear()
                onEvent(ended(now, "limit"))
            }
        }
        _call.value = now.copy(sound = sound)
    }

    @Synchronized
    private fun failed(id: String) {
        val now = active(id) ?: return
        over(now, EndReason.Failed)
        onEvent(ended(now, EndReason.Failed.id))
    }

    private fun active(id: String) = _call.value?.takeIf { it.id == id && it.phase == IntercomPhase.Active }

    /** The call there is; one that is over and still on show does not count. */
    private fun going() = _call.value?.takeIf { it.phase != IntercomPhase.Over }

    private fun over(call: IntercomCall, reason: EndReason) {
        clear()
        _call.value = call.copy(phase = IntercomPhase.Over, end = reason, actions = emptyList())
        after(OVER_MS) { clear() }
    }

    private fun clear() {
        clock?.cancel()
        clock = null
        talk?.cancel()
        _call.value?.takeIf { it.panel && !it.outgoing }?.let { rememberFinished(it.id) }
        _call.value = null
    }

    private fun rememberFinished(id: String) {
        val now = uptime()
        finished.remove(id)
        finished[id] = now
        val each = finished.entries.iterator()
        while (each.hasNext()) if (now - each.next().value >= FINISHED_MS || finished.size > MAX_FINISHED) each.remove() else break
    }

    /** Replaces the running time limit. What it does happens only if it is still the one that counts. */
    private fun after(ms: Long, action: () -> Unit) {
        clock?.cancel()
        lateinit var mine: Job
        mine = scope.launch(start = CoroutineStart.LAZY) {
            delay(ms)
            synchronized(this@IntercomCenter) { if (clock === mine) action() }
        }
        clock = mine
        mine.start()
    }

    /** With whom it was, for a call from here: Home Assistant remembers nothing about it. */
    private fun ended(call: IntercomCall, reason: String) =
        IntercomEvent(IntercomEvent.ENDED, call.id, mapOf("reason" to reason) + (call.target?.let { mapOf("target" to it) } ?: emptyMap()))

    companion object {
        private const val SECOND_MS = 1000L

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
    }
}
