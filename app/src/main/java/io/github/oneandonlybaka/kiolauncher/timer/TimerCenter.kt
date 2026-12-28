// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.timer

import io.github.oneandonlybaka.kiolauncher.data.replaceWith
import android.content.Context
import io.github.oneandonlybaka.kiolauncher.alarm.Wakeups
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Countdown timers, set from Home Assistant or on the tablet. Several can run at once. They are kept
 * in a file and scheduled with Android's alarm service, so they survive sleep and a restart.
 *
 * [onEvent] reports "started", "finished", "stopped" and "cancelled"; [onRing] is called when one runs out.
 */
class TimerCenter(
    context: Context,
    private val scope: CoroutineScope,
    private val wakeups: Wakeups,
    private val onEvent: (type: String, timer: KioTimer) -> Unit,
    private val onRing: (KioTimer) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(context.filesDir, "timers.json")
    private val _timers = MutableStateFlow<List<KioTimer>>(emptyList())
    val timers: StateFlow<List<KioTimer>> = _timers
    private var waiter: Job? = null

    // Loaded right away: Android may call check() through the receiver before anything else ran.
    init {
        _timers.value = runCatching { TimerJson.decodeStore(file.readText()) }.getOrDefault(emptyList())
    }

    fun start() = check()

    fun handle(command: TimerCommand) {
        when (command) {
            is TimerCommand.Set -> set(command.id, command.name, command.duration)
            is TimerCommand.Pause -> pause(command.id)
            is TimerCommand.Resume -> resume(command.id)
            is TimerCommand.Cancel -> cancel(command.id)
            is TimerCommand.Add -> add(command.id, command.duration)
            is TimerCommand.Stop -> stop(command.id)
            TimerCommand.CancelAll -> cancelAll()
        }
    }

    /** Starts a timer; an existing one with the same id starts over. Returns its id, or null if there are too many. */
    @Synchronized
    fun set(id: String?, name: String, duration: Long): String? {
        val list = _timers.value
        val key = id ?: generateSequence(1) { it + 1 }.map { "timer_$it" }.first { free -> list.none { it.id == free } }
        if (list.none { it.id == key } && list.size >= KioTimer.MAX_TIMERS) return null
        val timer = KioTimer(key, name, duration.coerceIn(KioTimer.MIN_DURATION, KioTimer.MAX_DURATION), clock() + duration)
        update(list.filterNot { it.id == key } + timer)
        onEvent("started", timer)
        return key
    }

    fun pause(id: String) = change(id) { if (it.paused || it.ringing) it else it.copy(pausedLeft = it.left(clock())) }

    fun resume(id: String) = change(id) { timer ->
        timer.pausedLeft?.let { timer.copy(endsAt = clock() + it, pausedLeft = null) } ?: timer
    }

    /** Extends a timer. One that is already ringing starts again with just the added time. */
    fun add(id: String, duration: Long) = change(id) { timer ->
        when {
            timer.ringing -> timer.copy(endsAt = clock() + duration, ringing = false)
            timer.paused -> timer.copy(pausedLeft = (timer.pausedLeft!! + duration).coerceAtMost(KioTimer.MAX_DURATION))
            else -> timer.copy(endsAt = timer.endsAt + duration)
        }
    }

    @Synchronized
    fun cancel(id: String) {
        val timer = _timers.value.firstOrNull { it.id == id } ?: return
        update(_timers.value - timer)
        onEvent(if (timer.ringing) "stopped" else "cancelled", timer)
    }

    /** Silences and removes a timer that has run out. */
    @Synchronized
    fun stop(id: String) {
        if (_timers.value.any { it.id == id && it.ringing }) cancel(id)
    }

    @Synchronized
    fun cancelAll() {
        val all = _timers.value
        update(emptyList())
        all.forEach { onEvent(if (it.ringing) "stopped" else "cancelled", it) }
    }

    /** Marks timers that have run out as ringing and silences those that rang long enough. */
    @Synchronized
    fun check() {
        val now = clock()
        val finished = _timers.value.filter { !it.paused && !it.ringing && it.endsAt <= now }
        val expired = _timers.value.filter { it.ringing && now - it.endsAt >= SILENCE_AFTER_MS }
        if (finished.isEmpty() && expired.isEmpty()) {
            schedule()
            return
        }
        // A timer that ran out long ago (tablet was off) is not rung any more.
        val (stale, fresh) = finished.partition { now - it.endsAt >= SILENCE_AFTER_MS }
        update(_timers.value.filterNot { it in expired || it in stale }.map { if (it in fresh) it.copy(ringing = true) else it })
        (expired + stale).forEach { onEvent("stopped", it) }
        fresh.forEach {
            onEvent("finished", it)
            onRing(it)
        }
    }

    @Synchronized
    private fun change(id: String, transform: (KioTimer) -> KioTimer) {
        val list = _timers.value
        val timer = list.firstOrNull { it.id == id } ?: return
        val changed = transform(timer)
        if (changed != timer) update(list.map { if (it.id == id) changed else it })
    }

    private fun update(list: List<KioTimer>) {
        _timers.value = list
        runCatching { file.replaceWith(TimerJson.encodeStore(list)) }
        schedule()
    }

    private fun schedule() {
        val now = clock()
        val next = _timers.value.mapNotNull { timer ->
            when {
                timer.ringing -> timer.endsAt + SILENCE_AFTER_MS
                timer.paused -> null
                else -> timer.endsAt
            }
        }.minOrNull()
        wakeups.set(Wakeups.SLOT_TIMER, next, asAlarmClock = false)
        // While the app is alive this is the more precise of the two triggers.
        waiter?.cancel()
        waiter = next?.let {
            scope.launch {
                delay((it - now).coerceAtLeast(0) + WAIT_MARGIN_MS)
                check()
            }
        }
    }

    private companion object {
        const val SILENCE_AFTER_MS = 5 * 60_000L

        /** Waited beyond the end of a timer, so that it has run out for certain when it is looked at. */
        const val WAIT_MARGIN_MS = 20L
    }
}
