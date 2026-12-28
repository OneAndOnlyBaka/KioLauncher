// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.content.Context
import android.provider.Settings as AndroidSettings
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps Android's display timeout at what the launcher's settings say, so that it can be set from
 * the launcher and from Home Assistant. Android switches the display off itself; this only tells
 * it after how long. What was set before is remembered and put back when the launcher lets go.
 * Needs the permission to change system settings, as the brightness does.
 */
class ScreenTimeout(private val context: Context, private val settings: Settings, private val scope: CoroutineScope) {
    private val kept = context.getSharedPreferences("screen_timeout", Context.MODE_PRIVATE)

    fun start() {
        scope.launch {
            settings.config.map { it.screenTimeoutSeconds }.distinctUntilChanged()
                .collect { seconds -> runCatching { apply(seconds) } }
        }
    }

    private fun apply(seconds: Int?) {
        if (!AndroidSettings.System.canWrite(context)) return
        val resolver = context.contentResolver
        val name = AndroidSettings.System.SCREEN_OFF_TIMEOUT
        if (seconds == null) {
            if (kept.contains(ORIGINAL)) {
                AndroidSettings.System.putInt(resolver, name, kept.getInt(ORIGINAL, FALLBACK_MS))
                kept.edit().remove(ORIGINAL).apply()
            }
            return
        }
        if (!kept.contains(ORIGINAL)) kept.edit().putInt(ORIGINAL, AndroidSettings.System.getInt(resolver, name, FALLBACK_MS)).apply()
        // Android knows no "never": the longest time it takes, a little over three weeks, stands in for it.
        AndroidSettings.System.putInt(resolver, name, if (seconds == 0) Int.MAX_VALUE else seconds * 1000)
    }

    private companion object {
        const val ORIGINAL = "original"

        /** Taken for the timeout that was set before if Android does not tell it. */
        const val FALLBACK_MS = 60_000
    }
}
