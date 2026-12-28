// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import android.content.Context
import android.util.Log
import java.io.File
import org.linphone.core.Core
import org.linphone.core.CoreListener
import org.linphone.core.Factory

/** The Linphone library set up as the tablet's telephone needs it. */
internal object PhoneCore {
    private const val TAG = "KioPhone"

    /** What the library stored while it still kept a call list. */
    private val OLD_DATABASES = listOf("linphone.db", "call-history.db", "friends.db", "zrtp-secrets.db")

    /** Deletes the call list of earlier versions; call before [create]. */
    fun forgetCalls(context: Context) {
        for (name in OLD_DATABASES) for (part in listOf("", "-wal", "-shm", "-journal")) File(context.filesDir, name + part).delete()
    }

    /** A started core that reports to [listener]; call on the main thread. */
    fun create(context: Context, listener: CoreListener): Core {
        val config = Factory.instance().createConfigFromString("")
        // Otherwise the library writes every call with number, name and time into a database.
        // "null" is its own word for keeping none.
        for (database in listOf("uri", "call_logs_db_uri", "friends_db_uri", "zrtp_secrets_db_uri")) {
            config.setString("storage", database, "null")
        }
        val phone = Factory.instance().createCoreWithConfig(config, context)
        phone.setAutoIterateEnabled(true)
        phone.setPushNotificationEnabled(false)
        phone.setKeepAliveEnabled(true)
        phone.setIpv6Enabled(false)
        // Sound only: no picture is sent or shown.
        phone.setVideoCaptureEnabled(false)
        phone.setVideoDisplayEnabled(false)
        phone.setNativeRingingEnabled(true)
        phone.setVibrationOnIncomingCallEnabled(false)
        phone.setEchoCancellationEnabled(true)
        // A tablet's loudspeaker sits beside its microphone, and not every tablet's own echo
        // canceller works (measured on one: the other side heard itself at nearly full level).
        // The limiter holds the microphone back while the other side's voice plays; the values
        // make it close early, firmly, and stay closed for the time the sound takes to come back.
        phone.setEchoLimiterEnabled(true)
        phone.config.setFloat("sound", "el_thres", 0.01f)
        phone.config.setFloat("sound", "el_force", 1000f)
        phone.config.setInt("sound", "el_sustain", 600)
        Log.i(
            TAG,
            "echo: built in ${phone.hasBuiltinEchoCanceller()}, filter ${phone.echoCancellerFilterName}, " +
                "calibration needed ${phone.isEchoCancellerCalibrationRequired}",
        )
        phone.setUseRfc2833ForDtmf(true)
        phone.setUserAgent("KioLauncher", null)
        phone.addListener(listener)
        phone.start()
        return phone
    }
}
