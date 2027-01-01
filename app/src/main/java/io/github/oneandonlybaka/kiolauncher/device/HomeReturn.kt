// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Brings the launcher back after its process ended, above all for an update. Android then takes the home screen that
 * lies beneath, which is the one the tablet came with, always in the dark and often with the display on, and that stays
 * in front until somebody presses Home. What starts the process again after an update is `BootReceiver`.
 */
class HomeReturn(private val context: Context) {
    private val store = context.getSharedPreferences("home_return", Context.MODE_PRIVATE)

    /** Whether the launcher was in front when the process before this one ended; read before anything is noted anew. */
    private val wasInFront = store.getBoolean(IN_FRONT, false)

    /** The launcher has been in front since this process began: whatever is in front now was opened after that. */
    private var wasSeen = false

    /** Notes whether the launcher is what the tablet shows, or would show if the display were on. */
    fun note(inFront: Boolean) {
        if (inFront) wasSeen = true
        store.edit().putBoolean(IN_FRONT, inFront).apply()
    }

    /** Opens the launcher as the home screen if it was in front before and has not been since. */
    fun comeBack() {
        if (!returns(wasInFront, wasSeen, isHome())) return
        // From the background Android allows this only with the accessibility service or with "Display over other apps".
        // The display stays as it is.
        runCatching { context.startActivity(home().setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun isHome(): Boolean =
        context.packageManager.resolveActivity(home(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName

    private fun home() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    companion object {
        private const val IN_FRONT = "in_front"

        /** Another app that was in front stays there, and so does another home app if that is the one chosen. */
        internal fun returns(wasInFront: Boolean, wasSeen: Boolean, isHome: Boolean) = wasInFront && !wasSeen && isHome
    }
}
