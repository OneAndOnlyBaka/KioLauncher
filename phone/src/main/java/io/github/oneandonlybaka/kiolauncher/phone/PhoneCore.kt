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
    private const val LOOK_EVERY_MS = 100

    /** What the library stored while it still kept a call list. */
    private val OLD_DATABASES = listOf("linphone.db", "call-history.db", "friends.db", "zrtp-secrets.db")

    /** Deletes the call list of earlier versions; call before [create]. */
    fun forgetCalls(context: Context) {
        for (name in OLD_DATABASES) for (part in listOf("", "-wal", "-shm", "-journal")) File(context.filesDir, name + part).delete()
    }

    /**
     * A started core that reports to [listener]; call on the main thread, and as rarely as can be. Each start leaves a
     * listener for the mobile network with Android that the library never takes back (Linphone 5.5.52), and Android
     * grants an app about fifty. Past that a core signs in and rings but reports nothing, or the app crashes.
     */
    fun create(context: Context, listener: CoreListener): Core {
        val config = Factory.instance().createConfigFromString("")
        // Otherwise the library writes every call with number, name and time into a database.
        // "null" is its own word for keeping none.
        for (database in listOf("uri", "call_logs_db_uri", "friends_db_uri", "zrtp_secrets_db_uri")) {
            config.setString("storage", database, "null")
        }
        val phone = Factory.instance().createCoreWithConfig(config, context)
        phone.setAutoIterateEnabled(true)
        // An app without a window counts as being in the background, where the library looks for news only every half
        // second: a call would ring late, and signing in takes several such steps.
        phone.setAutoIterateBackgroundSchedule(LOOK_EVERY_MS)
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
        // Left to itself the library follows a transfer without asking: the other side of a call could make the tablet
        // call anybody, at any server, with the microphone open. The library's settings have no function for this one.
        phone.config.setInt("sip", "auto_accept_refer", 0)
        // Nor may a new call take the place of the running one by itself ("Replaces"): that one may be on hold or muted,
        // and the new one would begin with the microphone open. It rings like any other instead.
        phone.config.setInt("sip", "auto_answer_replacing_calls", 0)
        phone.setUserAgent("KioLauncher", null)
        phone.addListener(listener)
        phone.start()
        return phone
    }
}
