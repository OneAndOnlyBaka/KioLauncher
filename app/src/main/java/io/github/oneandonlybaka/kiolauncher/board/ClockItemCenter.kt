// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.board

import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.data.replaceWith
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Keeps what Home Assistant wants to be seen on the clock, until it takes it away or its time is over. */
class ClockItemCenter(
    private val scope: CoroutineScope,
    /** Where the items are kept, so that a restart of the launcher does not lose them. */
    private val file: File,
    /** Whether there is a picture of this name. */
    private val hasIcon: (String) -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    /** A clock that nobody sets. */
    private val steady: () -> Long = SystemClock::elapsedRealtime,
) {
    private val _items = MutableStateFlow(restored())

    /** In the order in which they came; one that is replaced keeps its place. */
    val items: StateFlow<List<PlacedItem>> = _items

    /** What the tablet's clock is ahead of the steady one. */
    private var ahead = now() - steady()

    /** Those that came since the start. Of the others the time in the file is right, whatever the clock said since. */
    private val fresh = mutableSetOf<String>()
    private var ending: Job? = null
    private var saving: Job? = null

    init {
        synchronized(this) { waitForNextEnd() }
    }

    private fun restored(): List<PlacedItem> {
        val time = now()
        val stored = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return ClockItemJson.restore(stored).filter { it.left(time) > 0 }.take(MAX_ITEMS)
    }

    /** Returns what was wrong with the command, or null. An icon nobody knows does not keep an alarm from being seen. */
    @Synchronized
    fun handle(command: ClockItemCommand): String? {
        followClock()
        val time = now()
        val before = _items.value.filter { it.left(time) > 0 }
        return when (command) {
            is ClockItemCommand.Remove -> {
                change(before.filter { it.item.id != command.id })
                null
            }
            is ClockItemCommand.Show -> {
                val strange = command.item.icon?.takeIf { !hasIcon(it) }
                val placed = PlacedItem(if (strange == null) command.item else command.item.copy(icon = null), time)
                val known = before.any { it.item.id == placed.item.id }
                val after = if (known) before.map { if (it.item.id == placed.item.id) placed else it } else before + placed
                val kept = withoutLeast(after)
                fresh += placed.item.id
                change(kept)
                when {
                    placed !in kept -> "no room: $MAX_ITEMS more important items are there"
                    strange != null -> if (strange.matches(ICON_NAME)) "no icon '$strange', not used" else "no such icon, not used"
                    else -> null
                }
            }
        }
    }

    /**
     * When the tablet's clock is set, the items move along with it: one that came while the clock was days behind must
     * not end at once, nor one stay for days because it was ahead.
     */
    @Synchronized
    fun followClock() {
        val moved = now() - steady() - ahead
        if (abs(moved) < CLOCK_SET_MS) return
        ahead += moved
        if (_items.value.isNotEmpty()) change(_items.value.map { if (it.item.id in fresh) it.copy(since = it.since + moved) else it })
    }

    /** One too many: the oldest of the least important ones goes. */
    private fun withoutLeast(items: List<PlacedItem>): List<PlacedItem> {
        if (items.size <= MAX_ITEMS) return items
        val least = items.maxOf { it.item.tone.level }
        return items - items.first { it.item.tone.level == least }
    }

    private fun change(items: List<PlacedItem>) {
        fresh.retainAll(items.map { it.item.id }.toSet())
        _items.value = items
        waitForNextEnd()
        // Not at every message: a washing machine may tell each percent.
        if (saving?.isActive != true) saving = scope.launch {
            delay(SAVE_AFTER_MS)
            save()
        }
    }

    /** Released before it writes, so that a change during the writing is saved after it. */
    private fun save() {
        val text = synchronized(this) {
            saving = null
            ClockItemJson.store(_items.value)
        }
        runCatching { if (!file.replaceWith(text)) file.writeText(text) }
    }

    private fun waitForNextEnd() {
        ending?.cancel()
        val next = _items.value.minOfOrNull { it.left(now()) } ?: return
        ending = scope.launch {
            // Never long at a time: while the tablet sleeps this does not go on, and its clock may be set.
            delay(next.coerceIn(MIN_WAIT_MS, MAX_WAIT_MS))
            synchronized(this@ClockItemCenter) {
                followClock()
                val time = now()
                val waiting = _items.value.filter { it.left(time) > 0 }
                if (waiting.size != _items.value.size) change(waiting) else waitForNextEnd()
            }
        }
    }

    companion object {
        const val MAX_ITEMS = 12

        /** Only what looks like a name is repeated in the answer. */
        private val ICON_NAME = Regex("[a-z0-9:-]{1,80}")

        /** A difference smaller than this is the clock being trimmed, not set. */
        private const val CLOCK_SET_MS = 2_000L
        private const val SAVE_AFTER_MS = 5_000L
        private const val MIN_WAIT_MS = 100L
        private const val MAX_WAIT_MS = 60_000L
    }
}
