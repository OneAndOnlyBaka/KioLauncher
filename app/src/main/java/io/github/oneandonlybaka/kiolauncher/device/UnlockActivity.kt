// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.device

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Puts away Android's own lock screen when the display comes on while another app is in front.
 *
 * It is invisible and ends at once, so the app that was in front is there again. Only a lock
 * screen without PIN, pattern or password is put away; Android would ask for those anyway.
 */
class UnlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked || keyguard.isKeyguardSecure) return finish()
        // Android does not always answer, for instance if another activity did the same first. What nobody sees must not
        // stay in front and take the touches.
        Handler(Looper.getMainLooper()).postDelayed({ if (!isFinishing) finish() }, LONGEST_MS)
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = finish()
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val LONGEST_MS = 2_000L

        /** Whether there is a lock screen in the way that can be put away without asking anybody. */
        fun needed(context: Context): Boolean {
            val keyguard = context.getSystemService(KeyguardManager::class.java)
            return keyguard.isKeyguardLocked && !keyguard.isKeyguardSecure
        }

        /**
         * Android lets the launcher open this from the background because it may draw over other
         * apps or runs its accessibility service.
         */
        fun start(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, UnlockActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                )
            }
        }
    }
}
