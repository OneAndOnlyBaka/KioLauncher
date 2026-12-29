// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.lock

import android.content.SharedPreferences
import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import io.github.oneandonlybaka.kiolauncher.device.DisplayControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
    /** Where the wrong tries are kept across restarts. */
    private val tries: SharedPreferences,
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

    /** False until the launcher, after its start, has read whether it is to be locked. */
    private val _decided = MutableStateFlow(false)
    val decided: StateFlow<Boolean> = _decided

    /**
     * Locked, or not yet known whether. Whatever the lock forbids asks here, so that nothing is allowed in the
     * moment after a start. What the lock does (coming to the front, pinning) follows [locked]: a launcher that
     * starts anew behind another app must not push itself in front of it for that moment.
     */
    val closed: StateFlow<Boolean> =
        combine(_locked, _decided) { locked, decided -> locked || !decided }.stateIn(scope, SharingStarted.Eagerly, true)

    val hasPattern: Boolean get() = secrets.patternHash.value.isNotEmpty()

    /** Whether there is a pattern, and a password for it, as they change: the password removes both while the settings may be open. */
    val patternSet: Flow<Boolean> = secrets.patternHash.map { it.isNotEmpty() }
    val recoverySet: Flow<Boolean> = secrets.recoveryHash.map { it.isNotEmpty() }

    /** Whether there is a password for the day the pattern is forgotten. */
    val hasRecovery: Boolean get() = secrets.recoveryHash.value.isNotEmpty()

    @Volatile private var limit = TryLimit(
        failures = tries.getInt(FAILURES, 0),
        blocks = tries.getInt(BLOCKS, 0),
        blockedUntil = tries.getLong(BLOCKED_UNTIL, 0),
    )

    /**
     * The end of the pause counted in the time since the tablet started, which nobody can set: moving the clock
     * forward does not end a pause while the launcher runs, and one moved back does not hold it. The time of day is
     * read once, here, for a pause that began before a restart.
     */
    @Volatile private var blockedUntilRunning = SystemClock.elapsedRealtime() + limit.blockedFor(System.currentTimeMillis())

    init {
        // A clock that was set back since then: the pause is cut to the length it began with, and stored so, or every
        // restart would begin that pause anew.
        val now = System.currentTimeMillis()
        if (limit.blockedUntil > now + limit.blockedFor(now)) {
            limit = limit.copy(blockedUntil = now + limit.blockedFor(now))
            tries.edit().putLong(BLOCKED_UNTIL, limit.blockedUntil).apply()
        }
    }
    @Volatile private var lastTouch = SystemClock.elapsedRealtime()
    @Volatile private var lockEnabled = false
    @Volatile private var idleSeconds = 0

    fun start() {
        scope.launch {
            // A tablet that restarts comes back locked if the lock is in use.
            val first = settings.config.first()
            lockEnabled = first.lockEnabled
            idleSeconds = first.idleSeconds
            // Left over from a set-up that was cut short: a password that belongs to no pattern.
            if (!hasPattern && hasRecovery) secrets.setRecoveryHash("")
            lock(asked = { false })
            _decided.value = true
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
    fun blockedSeconds(): Int {
        val left = (blockedUntilRunning - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        return ((left + 999) / 1000).toInt()
    }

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
        counted(ok)
        return ok
    }

    /**
     * Wrong patterns and wrong passwords are counted together: the password is no second row of tries.
     * The pauses get longer and are kept across restarts, see [TryLimit].
     */
    @Synchronized
    private fun counted(ok: Boolean) {
        val now = System.currentTimeMillis()
        val next = limit.after(ok, now)
        limit = next
        blockedUntilRunning = SystemClock.elapsedRealtime() + next.blockedFor(now)
        // Written at once: a launcher stopped right after a wrong try must not come back with the try forgotten.
        tries.edit().putInt(FAILURES, next.failures).putInt(BLOCKS, next.blocks).putLong(BLOCKED_UNTIL, next.blockedUntil).commit()
    }

    /**
     * The pattern is forgotten: the right password removes it, and its own hash with it, and opens the launcher.
     * A new pattern, with a new password, is set in the settings afterwards.
     */
    suspend fun recover(password: String): Boolean {
        if (blockedSeconds() > 0) return false
        val ok = withContext(Dispatchers.Default) { RecoveryPassword.verify(password, secrets.recoveryHash.value) }
        counted(ok)
        if (ok) {
            setPattern(null)
            release()
        }
        return ok
    }

    /**
     * Stores a new pattern, a new password for the day it is forgotten, or both. The hashes are slow, so not on the
     * main thread; and whoever closes the dialog meanwhile does not cut it in half. The password comes first: there
     * is to be no pattern without one. False if there would be a password without a pattern.
     */
    suspend fun store(pattern: List<Int>?, password: String?): Boolean = withContext(NonCancellable + Dispatchers.Default) {
        if (pattern == null && !hasPattern) return@withContext false
        if (password != null) secrets.setRecoveryHash(RecoveryPassword.hash(password))
        if (pattern != null) secrets.setPatternHash(PatternHash.hash(pattern))
        true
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
        if (pattern == null) {
            // A password without a pattern would open nothing, and the next pattern gets its own.
            secrets.setRecoveryHash("")
            _locked.value = false
        }
    }

    @Synchronized
    private fun release() {
        touched()
        _locked.value = false
        _resting.value = false
    }

    private companion object {
        const val FAILURES = "failures"
        const val BLOCKS = "blocks"
        const val BLOCKED_UNTIL = "blocked_until"
    }
}
