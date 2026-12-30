// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import io.github.oneandonlybaka.kiolauncher.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How the launcher is allowed to control the tablet. */
/** Set when the launcher itself wants the display lit; its activity takes the wish when it comes to the front. */
internal object WakeWish {
    private val askedAt = java.util.concurrent.atomic.AtomicLong(NEVER)

    fun ask() = askedAt.set(SystemClock.elapsedRealtime())

    fun forget() = askedAt.set(NEVER)

    /**
     * Whether the display was asked for just now; asked once, it is used up. A wish that Android did not carry out
     * (it may refuse to bring an app to the front, silently) must not light the display at some later intent from another app.
     */
    fun take(): Boolean {
        val at = askedAt.getAndSet(NEVER)
        return at != NEVER && SystemClock.elapsedRealtime() - at <= VALID_MS
    }

    private const val NEVER = Long.MIN_VALUE
    private const val VALID_MS = 5_000L
}

enum class ControlTier {
    /** Set up once via ADB: clean display off, no system lock screen in the way. */
    DeviceOwner,

    /** The user switched on the launcher's accessibility service: display off works without ADB. */
    Accessibility,

    /** Neither: the display can be switched on and dimmed, but not off. */
    None,
}

data class DisplayState(val on: Boolean, val brightness: Int)

/**
 * Switches the display on and off and sets its brightness, using whichever [ControlTier] is available.
 * The real state (also after a touch or the power button) is published in [state].
 */
class DisplayControl(context: Context, private val scope: CoroutineScope) : Dimmable {
    private val context = context.applicationContext
    private val power = this.context.getSystemService(PowerManager::class.java)
    private val policy = this.context.getSystemService(DevicePolicyManager::class.java)
    private val admin = ComponentName(this.context, KioAdminReceiver::class.java)
    private var fade: Job? = null

    /** Called at the moment the launcher or Home Assistant switches the display off. */
    @Volatile var onSwitchingOff: (() -> Unit)? = null

    @Volatile private var askedOffAt = 0L

    /**
     * Whether the display that just went dark is the one switched off through [screenOff] a moment
     * ago, and not one that timed out or was switched off at the tablet. Answers yes only once.
     */
    fun takeAskedOff(): Boolean {
        val asked = askedOffAt
        askedOffAt = 0L
        return asked != 0L && SystemClock.elapsedRealtime() - asked < ASKED_OFF_MS
    }

    override val fading: Boolean get() = fade?.isActive == true

    private val _state = MutableStateFlow(DisplayState(power.isInteractive, readBrightness()))
    override val state: StateFlow<DisplayState> = _state

    val tier: ControlTier
        get() = when {
            policy.isDeviceOwnerApp(context.packageName) -> ControlTier.DeviceOwner
            KioAccessibilityService.connected.value -> ControlTier.Accessibility
            else -> ControlTier.None
        }

    /** Whether the user has allowed the launcher to change the brightness. */
    override val canSetBrightness: Boolean get() = Settings.System.canWrite(context)

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
            false,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) = refresh()
            },
        )
        if (tier == ControlTier.DeviceOwner) {
            // Without a system lock screen the tablet wakes straight into the launcher.
            runCatching { policy.setKeyguardDisabled(admin, true) }
        }
    }

    /**
     * Gives up device owner rights; the display can then only be switched off via the accessibility service. Android
     * keeps its lock screen switched off after that and shows no setting for it, so it is switched on again before.
     */
    fun giveUpDeviceOwner() {
        runCatching { policy.setKeyguardDisabled(admin, false) }
        @Suppress("DEPRECATION")
        runCatching { policy.clearDeviceOwnerApp(context.packageName) }
    }

    /** Applies a command from Home Assistant or the launcher. Returns false if nothing could be done. */
    fun apply(command: LightCommand): Boolean {
        var done = false
        when (command.on) {
            true -> {
                screenOn()
                done = true
            }
            false -> done = screenOff()
            null -> Unit
        }
        if (command.brightness != null && command.on != false) {
            done = setBrightness(command.brightness, command.transitionSeconds) || done
        }
        return done
    }

    /**
     * Switches the display on. If it is on already, a running app is not interrupted, but the time until the
     * display goes dark starts anew: what asked for the display may come a second before it would have.
     */
    fun screenOn() {
        if (power.isInteractive) light() else bringToFront()
    }

    /**
     * Lights the display. Letting go counts for Android like a touch, so its display timeout starts from there,
     * also when the display was on before.
     */
    private fun light() = wakeLock.acquire(WAKE_HOLD_MS)

    @Suppress("DEPRECATION")
    private val wakeLock by lazy {
        power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "kiolauncher:wake",
        ).apply { setReferenceCounted(false) }
    }

    /** Puts the launcher in front of whatever is showing, and switches the display on or keeps it on. */
    fun bringToFront() {
        light()
        // Brings the launcher to the front; the activity also asks the system to turn the screen on.
        // Told within the launcher, not in the intent: any app can send the activity an intent.
        WakeWish.ask()
        runCatching {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { WakeWish.forget() }
    }

    fun screenOff(): Boolean {
        // Android reports the dark screen only a moment later. Whoever locks with the display
        // hears of it now, and that later report is known to be this one. Noted before asking,
        // so the report cannot overtake the note.
        if (power.isInteractive) askedOffAt = SystemClock.elapsedRealtime()
        val done = when (tier) {
            ControlTier.DeviceOwner -> runCatching { policy.lockNow() }.isSuccess
            ControlTier.Accessibility -> KioAccessibilityService.lockScreen()
            ControlTier.None -> false
        }
        if (done) onSwitchingOff?.invoke() else askedOffAt = 0L
        return done
    }

    /** Sets the brightness in percent, optionally fading there over [transitionSeconds]. */
    override fun setBrightness(percent: Int, transitionSeconds: Double): Boolean {
        if (!canSetBrightness) return false
        fade?.cancel()
        val target = percent.coerceIn(0, 100)
        val start = readBrightness()
        if (transitionSeconds <= 0.0 || start == target) {
            writeBrightness(target)
            return true
        }
        fade = scope.launch {
            val steps = (transitionSeconds * 1000 / FADE_STEP_MS).roundToInt().coerceAtLeast(1)
            for (i in 1..steps) {
                delay(FADE_STEP_MS)
                writeBrightness(start + ((target - start) * i.toDouble() / steps).roundToInt())
            }
        }
        return true
    }

    private fun writeBrightness(percent: Int) {
        val resolver = context.contentResolver
        Settings.System.putInt(
            resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
        )
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, BrightnessScale.toSystem(percent))
    }

    private fun readBrightness(): Int = BrightnessScale.toPercent(
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, FALLBACK_SYSTEM_BRIGHTNESS),
    )

    private fun refresh() {
        _state.value = DisplayState(power.isInteractive, readBrightness())
    }

    private companion object {
        const val WAKE_HOLD_MS = 3_000L
        const val ASKED_OFF_MS = 5_000L
        const val FADE_STEP_MS = 100L

        /** Taken for the brightness, on Android's scale of 0..255, if Android does not tell it. */
        const val FALLBACK_SYSTEM_BRIGHTNESS = 128
    }
}
