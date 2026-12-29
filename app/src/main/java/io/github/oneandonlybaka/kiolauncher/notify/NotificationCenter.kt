// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.notify

import io.github.oneandonlybaka.kiolauncher.data.replaceWith
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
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
        timeouts[message.id] = scope.launch {
            delay(after)
            finish(message, "timeout", null)
        }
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
            is NotifyCommand.Show -> {
                val message = command.message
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

    /** The user tapped an action button. */
    fun answer(message: NotifyMessage, action: NotifyAction) = finish(message, "action", action.id)

    /** The user closed the message without choosing an action. */
    fun dismiss(message: NotifyMessage) = finish(message, "dismissed", null)

    @Synchronized
    private fun finish(message: NotifyMessage, type: String, action: String?) {
        // Report only if this exact message is still showing (it may have been replaced or answered).
        if (_messages.value.none { it === message }) return
        remove(message.id)
        onResult(type, message.id, action)
    }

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
