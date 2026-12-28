// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Runs once after each update. The service deletes the old call list too, but it is never started
 * where the telephone has been switched off since.
 */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) PhoneCore.forgetCalls(context)
    }
}
