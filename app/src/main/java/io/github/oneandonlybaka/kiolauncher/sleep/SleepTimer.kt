// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sleep

import android.content.Context
import io.github.oneandonlybaka.kiolauncher.alarm.Wakeups
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.ceil

/**
 * Counts down to the moment when everything that plays is stopped, see [Silence]. There is one, and
 * it survives a restart of the launcher.
 */
class SleepTimer(
    context: Context,
    private val scope: CoroutineScope,
    private val wakeups: Wakeups,
    private val onEnd: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val store = context.getSharedPreferences("sleep_timer", Context.MODE_PRIVATE)
    private val _endsAt = MutableStateFlow(store.getLong(KEY_END, 0).takeIf { it > 0 })

    /** When it runs out (epoch ms); null while none runs. */
    val endsAt: StateFlow<Long?> = _endsAt
    private var waiter: Job? = null

    /** Runs out in [minutes] from now, whatever was set before; 0 switches it off. */
    @Synchronized
    fun set(minutes: Int) = change(if (minutes <= 0) null else clock() + minutes.coerceAtMost(MAX_MINUTES) * MINUTE_MS)

    @Synchronized
    fun extend(minutes: Int) {
        val end = _endsAt.value ?: return
        change((end + minutes * MINUTE_MS).coerceAtMost(clock() + MAX_MINUTES * MINUTE_MS))
    }

    /** Looks whether the time is up; called at the start, by the wait below and by Android's alarm service. */
    @Synchronized
    fun check() {
        val end = _endsAt.value ?: return
        val late = clock() - end
        if (late < 0) {
            change(end)
            return
        }
        change(null)
        // The tablet was off: whatever plays now was started since.
        if (late < STALE_MS) onEnd()
    }

    private fun change(end: Long?) {
        _endsAt.value = end
        store.edit().apply { if (end == null) remove(KEY_END) else putLong(KEY_END, end) }.apply()
        wakeups.set(Wakeups.SLOT_SLEEP, end, asAlarmClock = false)
        waiter?.cancel()
        waiter = end?.let {
            scope.launch {
                delay((it - clock()).coerceAtLeast(0) + WAIT_MARGIN_MS)
                check()
            }
        }
    }

    companion object {
        const val MAX_MINUTES = 240
        private const val MINUTE_MS = 60_000L
        private const val STALE_MS = 5 * MINUTE_MS
        private const val WAIT_MARGIN_MS = 20L
        private const val KEY_END = "ends_at"

        /** Minutes left, a begun one counted in full; 0 while no timer runs. */
        fun minutesLeft(endsAt: Long?, now: Long): Int =
            if (endsAt == null || endsAt <= now) 0 else ((endsAt - now + MINUTE_MS - 1) / MINUTE_MS).toInt()

        /**
         * The minutes Home Assistant sends, with or without a decimal point; null if they are out of range.
         * A begun minute counts in full, as in [minutesLeft]: half a minute is not 0, which would switch the timer off.
         */
        fun parse(value: String): Int? = value.trim().toDoubleOrNull()?.takeIf { it in 0.0..MAX_MINUTES.toDouble() }?.let { ceil(it).toInt() }
    }
}
