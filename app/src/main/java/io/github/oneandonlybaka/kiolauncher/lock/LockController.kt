// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.DisplayControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The launcher's own lock and rest screen.
 *
 * "Resting" means the big clock (or the read-only dashboard) covers the launcher. "Locked" means
 * the pattern is needed to get past it. This keeps guests and children out; it is not a
 * replacement for device encryption.
 */
class LockController(
    private val settings: Settings,
    private val secrets: Secrets,
    private val display: DisplayControl,
    private val scope: CoroutineScope,
    /** Whether the launcher, and not another app, is what somebody is looking at. */
    private val inUse: () -> Boolean,
) {
    private val _resting = MutableStateFlow(false)
    val resting: StateFlow<Boolean> = _resting

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked

    private val _caughtInUse = MutableStateFlow(false)

    /**
     * The lock came while the launcher was being used, not over the rest screen or another app:
     * the page that was open may stay in sight.
     */
    val caughtInUse: StateFlow<Boolean> = _caughtInUse

    val hasPattern: Boolean get() = secrets.patternHash.value.isNotEmpty()

    private var failures = 0
    @Volatile private var blockedUntil = 0L
    @Volatile private var lastTouch = SystemClock.elapsedRealtime()
    @Volatile private var lockEnabled = false
    @Volatile private var idleSeconds = 0

    fun start() {
        scope.launch {
            // A tablet that restarts comes back locked if the lock is in use.
            val first = settings.config.first()
            lockEnabled = first.lockEnabled
            idleSeconds = first.idleSeconds
            lock(asked = { false })
            settings.config.collect {
                lockEnabled = it.lockEnabled
                idleSeconds = it.idleSeconds
            }
        }
        scope.launch {
            var wasOn = display.state.value.on
            // Switched off on purpose: locked at once, not when Android reports the dark screen a
            // moment later. That report would otherwise lock again after an unlock that came in between.
            display.onSwitchingOff = { lock() }
            display.state.collect { state ->
                if (wasOn && !state.on && !display.takeAskedOff()) lock()
                wasOn = state.on
            }
        }
        scope.launch {
            while (isActive) {
                delay(1_000)
                val idle = idleSeconds
                if (idle > 0 && !_resting.value && display.state.value.on &&
                    SystemClock.elapsedRealtime() - lastTouch >= idle * 1000L
                ) {
                    rest()
                }
            }
        }
    }

    /** Any touch on the launcher. */
    fun touched() {
        lastTouch = SystemClock.elapsedRealtime()
    }

    val lastTouchElapsed: Long get() = lastTouch

    /** Shows the rest screen; locks as well if the pattern lock is in use. */
    @Synchronized
    fun rest() {
        _caughtInUse.value = false
        _resting.value = true
        if (lockEnabled && hasPattern) _locked.value = true
    }

    /** Locks if a pattern is set and the lock is switched on. Returns whether it is locked now. */
    fun lock(): Boolean = lock(inUse)

    @Synchronized
    private fun lock(asked: () -> Boolean): Boolean {
        if (!lockEnabled || !hasPattern) return false
        // Asked before anything changes; locking what is locked already changes nothing.
        if (!_resting.value) _caughtInUse.value = asked()
        _resting.value = true
        _locked.value = true
        return true
    }

    /** Tap on the rest screen while not locked. */
    @Synchronized
    fun wake() {
        touched()
        if (!_locked.value) _resting.value = false
    }

    /** Seconds the pattern pad stays blocked after too many wrong attempts; 0 if it is usable. */
    fun blockedSeconds(): Int =
        ((blockedUntil - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0).toInt()

    /**
     * Checks a drawn pattern without changing the lock state (used to open the settings).
     * The hash is slow on purpose – seconds on a weak tablet –, so it is worked out off the
     * main thread and the display keeps running meanwhile.
     */
    suspend fun check(pattern: List<Int>): Boolean {
        if (blockedSeconds() > 0) return false
        val ok = withContext(Dispatchers.Default) {
            val stored = secrets.patternHash.value
            PatternHash.verify(pattern, stored).also { right ->
                // A hash of the older, much slower kind is replaced the first time the pattern is drawn.
                if (right && PatternHash.outdated(stored)) secrets.setPatternHash(PatternHash.hash(pattern))
            }
        }
        if (ok) {
            failures = 0
        } else if (++failures >= MAX_FAILURES) {
            failures = 0
            blockedUntil = SystemClock.elapsedRealtime() + BLOCK_MS
        }
        return ok
    }

    suspend fun tryUnlock(pattern: List<Int>): Boolean {
        if (!check(pattern)) return false
        release()
        return true
    }

    /** Unlock from Home Assistant. */
    fun unlockRemote() {
        if (_locked.value) _remoteUnlocks.value++
        release()
    }

    private val _remoteUnlocks = MutableStateFlow(0)

    /** Counts the times the lock was opened without the pattern; that does not open what the pattern guards besides. */
    val remoteUnlocks: StateFlow<Int> = _remoteUnlocks

    fun setPattern(pattern: List<Int>?) {
        secrets.setPatternHash(pattern?.let(PatternHash::hash).orEmpty())
        if (pattern == null) _locked.value = false
    }

    @Synchronized
    private fun release() {
        touched()
        _locked.value = false
        _resting.value = false
    }

    private companion object {
        const val MAX_FAILURES = 5
        const val BLOCK_MS = 30_000L
    }
}
