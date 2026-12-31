// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import io.github.oneandonlybaka.kiolauncher.board.Gauge
import io.github.oneandonlybaka.kiolauncher.data.replaceWith
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * The messages currently waiting for an answer. Answers, dismissals, timeouts and messages that had to make
 * room for newer ones are reported through [onResult] as (type, message id, action id).
 */
class NotificationCenter(
    private val scope: CoroutineScope,
    private val onWake: () -> Unit,
    private val onResult: (type: String, id: String, action: String?) -> Unit,
    /** Where the waiting messages are kept, so that a restart of the launcher does not lose them. */
    private val file: File? = null,
    /** A message that is meant for a call does not run out while there is one. */
    private val inCall: () -> Boolean = { false },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _messages = MutableStateFlow<List<NotifyMessage>>(emptyList())

    /** Newest last. */
    val messages: StateFlow<List<NotifyMessage>> = _messages

    private val timeouts = HashMap<String, Job>()

    /** When each message with a timeout ends, as a time of day: that is what still holds after a restart. */
    private val expires = HashMap<String, Long>()

    init {
        restore()
    }

    /** Brings back what was waiting before the restart. What ran out in the meantime is reported as timed out. */
    @Synchronized
    private fun restore() {
        val stored = runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull() ?: return
        val time = now()
        val (gone, waiting) = NotifyJson.restore(stored).partition { it.expiresAt in 1..time }
        _messages.value = waiting.map { it.message }
        for (entry in waiting) {
            if (entry.expiresAt > 0) {
                val left = entry.left(time)
                expires[entry.message.id] = time + left
                arm(entry.message, left)
            }
        }
        // Also for an end that was brought nearer, see [StoredMessage.left].
        if (gone.isNotEmpty() || waiting.any { it.expiresAt > 0 && it.expiresAt != expires[it.message.id] }) save()
        if (gone.isNotEmpty()) {
            // A little later: right after the start there is no connection to report through.
            scope.launch {
                delay(REPORT_AFTER_MS)
                for (entry in gone) onResult("timeout", entry.message.id, null)
            }
        }
    }

    private fun arm(message: NotifyMessage, after: Long) {
        val clock = scope.launch(start = CoroutineStart.LAZY) {
            delay(after)
            runOut(message.id, coroutineContext.job)
        }
        timeouts[message.id] = clock
        clock.start()
    }

    /** Looked up by its id: the pictures may have been changed since the clock was started. */
    @Synchronized
    private fun runOut(id: String, clock: Job) {
        // A newer message with the same id has a clock of its own.
        if (timeouts[id] !== clock) return
        val message = _messages.value.firstOrNull { it.id == id } ?: return
        if (message.call != CallUse.Only || !inCall()) finish(message, "timeout", null)
    }

    /** What was meant for the call only goes with it. */
    @Synchronized
    fun callEnded() {
        for (message in _messages.value.filter { it.call == CallUse.Only }) finish(message, "timeout", null)
    }

    private fun save() {
        val target = file ?: return
        val text = NotifyJson.store(_messages.value.map { StoredMessage(it, expires[it.id] ?: 0) })
        runCatching { if (!target.replaceWith(text)) target.writeText(text) }
    }

    @Synchronized
    fun handle(command: NotifyCommand) {
        when (command) {
            is NotifyCommand.Remove -> remove(command.id)
            is NotifyCommand.Update -> update(command)
            is NotifyCommand.Show -> {
                val message = begun(command.message)
                timeouts.remove(message.id)?.cancel()
                expires.remove(message.id)
                // The oldest make room: without a limit, messages that never end would pile up, on the panel and in the file.
                val dropped = (_messages.value.filter { it.id != message.id } + message).dropLast(MAX_WAITING)
                for (old in dropped) {
                    timeouts.remove(old.id)?.cancel()
                    expires.remove(old.id)
                }
                _messages.update { list -> (list.filter { it.id != message.id } + message).takeLast(MAX_WAITING) }
                // Whoever sent them may be waiting for the answer, which can no longer come.
                for (old in dropped) onResult("dropped", old.id, null)
                if (message.timeoutSeconds > 0) {
                    expires[message.id] = now() + message.timeoutSeconds * 1000L
                    arm(message, message.timeoutSeconds * 1000L)
                }
                save()
                if (message.wake) onWake()
            }
        }
    }

    /** A countdown runs from now. */
    private fun begun(message: NotifyMessage): NotifyMessage {
        val since = if (message.gauge is Gauge.Countdown) now() else 0
        return if (message.since == since) message else message.copy(since = since)
    }

    /** Keeps its place, its buttons and its end; one that is gone already does not come back. */
    private fun update(command: NotifyCommand.Update) {
        val before = _messages.value.firstOrNull { it.id == command.id } ?: return
        val gauge = command.gauge ?: before.gauge
        val changed = before.copy(media = command.media ?: before.media, gauge = gauge)
        val after = if (command.gauge != null) begun(changed) else changed
        if (after.isEmpty) return remove(command.id)
        _messages.update { list -> list.map { if (it.id == command.id) after else it } }
        // Not at each percent: that would wear the memory, and after a restart the next one comes soon.
        if (command.media != null || before.gauge !is Gauge.Percent || gauge !is Gauge.Percent) save()
        if (command.wake) onWake()
    }

    /** The user tapped an action button. */
    fun answer(message: NotifyMessage, action: NotifyAction) = finish(message, "action", action.id)

    /** The user closed the message without choosing an action. */
    fun dismiss(message: NotifyMessage) = finish(message, "dismissed", null)

    @Synchronized
    private fun finish(message: NotifyMessage, type: String, action: String?) {
        // Report only if this exact message is still showing (it may have been replaced or answered).
        if (_messages.value.none { it === message || isUpdateOf(it, message) }) return
        remove(message.id)
        onResult(type, message.id, action)
    }

    /** The pictures or the gauge changed in the moment somebody touched a button: it is still the same question. */
    private fun isUpdateOf(now: NotifyMessage, before: NotifyMessage) =
        now != before && now.copy(media = before.media, gauge = before.gauge, since = before.since) == before

    private fun remove(id: String) {
        timeouts.remove(id)?.cancel()
        expires.remove(id)
        _messages.update { list -> list.filter { it.id != id } }
        save()
    }

    private companion object {
        const val REPORT_AFTER_MS = 10_000L
        const val MAX_WAITING = 20
    }
}
