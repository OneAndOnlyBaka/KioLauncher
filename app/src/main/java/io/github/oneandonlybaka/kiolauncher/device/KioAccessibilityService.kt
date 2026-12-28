// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Alternative to device owner for tablets that should not be set up via ADB: once the user has
 * switched this service on, the launcher can turn the display off. It does not read screen content.
 */
class KioAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        _connected.value = true
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            _connected.value = false
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val app = event.packageName?.toString() ?: return
        // Only which app came to the front is used; window content is never read.
        onForeground?.invoke(app)
    }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile private var instance: KioAccessibilityService? = null
        private val _connected = MutableStateFlow(false)

        /** True while the user has the service switched on and it is running. */
        val connected: StateFlow<Boolean> = _connected

        /** Called with the package name whenever another window comes to the front. */
        @Volatile var onForeground: ((String) -> Unit)? = null

        /** The running service, needed as window context for overlays above other apps. */
        val current: KioAccessibilityService? get() = instance

        /** Switches the display off; false if the service is not running. */
        fun lockScreen(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) ?: false
    }
}
