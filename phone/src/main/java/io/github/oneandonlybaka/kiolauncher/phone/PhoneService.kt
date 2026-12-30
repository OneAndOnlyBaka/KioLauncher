// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.sip.PhoneWire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The telephone, as a service the launcher binds to. It lives as long as the launcher holds on to
 * it, keeps neither calls nor the password (the account comes with every connection) and listens to nobody
 * but the launcher signed with the same key.
 */
class PhoneService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var phone: Phone
    private var client: Messenger? = null
    private var told: PhoneWire.State? = null
    private val inbox = Messenger(
        Handler(Looper.getMainLooper()) { message ->
            take(message)
            true
        },
    )

    override fun onCreate() {
        super.onCreate()
        PhoneCore.forgetCalls(this)
        phone = Phone(applicationContext, scope)
        scope.launch { combine(phone.status, phone.call) { _, _ -> }.collect { tell() } }
        // The permissions are given in another window; nothing reports that, so it is looked up. So is whether the
        // call shown is still what it is said to be.
        scope.launch {
            var network = phone.hasNetwork
            while (true) {
                delay(POLL_MS)
                phone.check()
                // With the home network just opened, the telephone system can be reached now.
                if (!network && phone.hasNetwork) phone.retry()
                network = phone.hasNetwork
                tell()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = inbox.binder

    override fun onUnbind(intent: Intent?): Boolean {
        client = null
        told = null
        // The launcher is gone (closed, updated or crashed): no telephone without it.
        phone.close()
        return false
    }

    override fun onDestroy() {
        super.onDestroy()
        end()
    }

    /** Signs out and ends the process: the next start gets one of its own, see [PhoneCore.create]. */
    private fun end() {
        phone.close()
        scope.cancel()
        Process.killProcess(Process.myPid())
    }

    private fun trusted(uid: Int): Boolean = isLauncher(
        own = uid == Process.myUid(),
        sameKey = packageManager.checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH,
        packages = packageManager.getPackagesForUid(uid),
    )

    private fun take(message: Message) {
        if (!trusted(message.sendingUid)) return
        when (message.what) {
            PhoneWire.HELLO -> {
                val launcher = message.replyTo
                client = launcher
                told = null
                watch(launcher)
                tell()
            }
            PhoneWire.LINE -> phone.line(PhoneWire.line(message.data))
            PhoneWire.COMMAND -> carryOut(message.data)
        }
    }

    /**
     * Ends the telephone when the launcher's process ends. [onUnbind] alone does not say so: Android calls it
     * only once nobody is bound any more, and any app may bind. It would get nothing, but by holding on it
     * would keep a telephone signed in and ringing that has nobody left to show or end a call. For such an app
     * Android starts the service anew, without an account.
     */
    private fun watch(launcher: Messenger?) {
        val binder = launcher?.binder ?: return
        runCatching { binder.linkToDeath({ scope.launch { if (client?.binder === binder) end() } }, 0) }
            // It ended before its greeting was read, so nothing would report that any more.
            .onFailure { end() }
    }

    private fun carryOut(command: Bundle) {
        val text = command.getString(PhoneWire.TEXT).orEmpty()
        val flag = command.getBoolean(PhoneWire.FLAG)
        when (command.getString(PhoneWire.DO)) {
            "answer" -> phone.answer()
            "hangup" -> phone.hangUp()
            "decline" -> phone.decline()
            "hold" -> phone.hold(flag)
            "swap" -> phone.swap()
            "dial" -> phone.dial(text)
            "keys" -> phone.keys(text)
            "door" -> phone.door(text, command.getString(PhoneWire.MORE).orEmpty())
            "mute" -> phone.setMuted(flag)
        }
    }

    /** Sends the whole state to the launcher, if it differs from what it was told last. */
    private fun tell() {
        val to = client ?: return
        val state = PhoneWire.State(phone.status.value, phone.call.value, phone.hasMicrophone, phone.hasNetwork)
        if (state == told) return
        val sent = runCatching { to.send(Message.obtain(null, PhoneWire.STATE).apply { data = PhoneWire.state(state) }) }.isSuccess
        if (sent) {
            told = state
        } else {
            Log.w(TAG, "launcher not reached")
            client = null
        }
    }

    private companion object {
        const val POLL_MS = 3_000L
        const val TAG = "KioPhone"
    }
}

/**
 * Whether whoever sent a message is served: the telephone app itself ([own]), or the launcher signed with the
 * same key. The key alone is not enough, and neither is the name: another app of the same maker is not the
 * launcher, and anybody can give an app the launcher's name on a tablet that does not have it yet.
 */
internal fun isLauncher(own: Boolean, sameKey: Boolean, packages: Array<String>?): Boolean =
    own || (sameKey && packages?.contains(PhoneWire.LAUNCHER) == true)
