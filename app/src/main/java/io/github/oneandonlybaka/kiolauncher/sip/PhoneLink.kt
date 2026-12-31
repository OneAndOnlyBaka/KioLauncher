// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import io.github.oneandonlybaka.kiolauncher.data.Secrets
import io.github.oneandonlybaka.kiolauncher.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The launcher's end of the telephone. The telephone itself is an app of its own, installed only
 * by those who want it, because the SIP library in it is several times the size of the launcher.
 * This class holds on to that app while the telephone is switched on, hands it the account, passes
 * on what is to be done and tells the rest of the launcher what the line is doing.
 *
 * Only a telephone app signed with the launcher's own key is used: it is given the password.
 */
class PhoneLink(
    private val context: Context,
    private val settings: Settings,
    private val secrets: Secrets,
    private val scope: CoroutineScope,
    /** A call comes in: the display should come on. */
    private val onRing: () -> Unit,
) {
    val status = MutableStateFlow<PhoneStatus>(PhoneStatus.Off)
    val call = MutableStateFlow<PhoneCall?>(null)

    /** The telephone system's certificate, while signing in fails over it. */
    val certificate = MutableStateFlow<PhoneCertificate?>(null)

    /** Whether the telephone app is there to be used. */
    val installed = MutableStateFlow(false)

    /** True while the telephone app lacks a permission it has to ask for itself. */
    val needsSetup = MutableStateFlow(false)

    /** Whether calls can be handed on; a telephone app from before that would ignore it without a word. */
    val canTransfer = MutableStateFlow(false)

    private var remote: Messenger? = null
    private var bound = false
    private var line: PhoneLine? = null
    private val inbox = Messenger(
        Handler(Looper.getMainLooper()) { message ->
            if (message.what == PhoneWire.STATE) take(message.data)
            true
        },
    )

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            remote = Messenger(service)
            send(Message.obtain(null, PhoneWire.HELLO).apply { replyTo = inbox })
            line?.let { sendLine(it) }
        }

        // The telephone app stopped; Android starts it again and connects anew.
        override fun onServiceDisconnected(name: ComponentName) = lost(PhoneStatus.Connecting)

        // It was replaced by a new version: hold on to the new one.
        override fun onBindingDied(name: ComponentName) {
            release()
            look()
            connect()
        }

        override fun onNullBinding(name: ComponentName) = lost(PhoneStatus.Failed("no service"))
    }

    val hasMicrophone: Boolean
        get() = !needsSetup.value

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        context.registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.data?.schemeSpecificPart != PhoneWire.PACKAGE) return
                    look()
                    // While a new version is being installed the telephone app cannot be started,
                    // so the attempt made when the old one died has failed. Now it can.
                    if (!bound) connect()
                }
            },
            filter,
        )
        look()
        scope.launch(Dispatchers.Main) {
            val account = settings.config
                .map { PhoneLine(it.sipEnabled, it.sipServer.trim(), it.sipUser.trim(), it.sipTransport, "", it.sipCert) }
                .distinctUntilChanged()
            combine(account, secrets.sipPassword, installed) { line, password, _ -> line.copy(password = password) }
                .collect {
                    line = it
                    connect()
                }
        }
    }

    /** Looks whether the telephone app is installed and is the launcher's own. */
    fun look() {
        val packages = context.packageManager
        installed.value = runCatching { packages.getPackageInfo(PhoneWire.PACKAGE, 0) }.isSuccess &&
            packages.checkSignatures(context.packageName, PhoneWire.PACKAGE) == PackageManager.SIGNATURE_MATCH
    }

    private fun connect() {
        val wanted = line ?: return
        when {
            !wanted.enabled -> {
                sendLine(wanted)
                release()
                lost(PhoneStatus.Off)
            }
            !installed.value -> {
                release()
                lost(PhoneStatus.Missing)
            }
            bound -> sendLine(wanted)
            else -> {
                status.value = PhoneStatus.Connecting
                // The launcher's own right to the microphone behind other apps goes along with the
                // connection: the telephone app has no window and no notification of its own.
                val flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT or Context.BIND_INCLUDE_CAPABILITIES
                bound = runCatching {
                    context.bindService(Intent(PhoneWire.ACTION_BIND).setPackage(PhoneWire.PACKAGE), connection, flags)
                }.getOrDefault(false)
                if (!bound) {
                    runCatching { context.unbindService(connection) }
                    lost(PhoneStatus.Failed("no service"))
                }
            }
        }
    }

    private fun release() {
        if (bound) runCatching { context.unbindService(connection) }
        bound = false
        remote = null
    }

    private fun lost(now: PhoneStatus) {
        remote = null
        call.value = null
        certificate.value = null
        needsSetup.value = false
        status.value = now
    }

    private fun take(data: Bundle) {
        if (!bound) return
        val state = PhoneWire.state(data)
        val before = call.value
        val now = state.call
        status.value = state.status
        canTransfer.value = state.version >= PhoneWire.TRANSFERS
        certificate.value = state.certificate
        needsSetup.value = !state.microphone || !state.network
        call.value = now
        // Only the course of the call, never who it is with: the phone app logs its side, and the two can be compared.
        if (now?.phase != before?.phase) Log.i(TAG, "call: ${before?.phase} to ${now?.phase}")
        val rings = now?.phase == CallPhase.Ringing && before?.phase != CallPhase.Ringing
        val knocks = now?.other?.phase == CallPhase.Ringing && before?.other?.phase != CallPhase.Ringing
        if (rings || knocks) onRing()
    }

    private fun send(message: Message) {
        runCatching { remote?.send(message) }
    }

    private fun sendLine(line: PhoneLine) = send(Message.obtain(null, PhoneWire.LINE).apply { data = PhoneWire.line(line) })

    private fun tell(what: String, text: String = "", more: String = "", flag: Boolean = false, extra: Bundle.() -> Unit = {}) {
        send(
            Message.obtain(null, PhoneWire.COMMAND).apply {
                data = Bundle().apply {
                    putString(PhoneWire.DO, what)
                    putString(PhoneWire.TEXT, text)
                    putString(PhoneWire.MORE, more)
                    putBoolean(PhoneWire.FLAG, flag)
                    extra()
                }
            },
        )
    }

    /** Opens the telephone app's question for the permissions it lacks. */
    fun setup(from: Context) {
        runCatching {
            from.startActivity(Intent(PhoneWire.ACTION_SETUP).setPackage(PhoneWire.PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Takes the call that is ringing, or the one that knocks while another runs. */
    fun answer() = tell("answer")

    /** Ends the call in front, or turns it away while it rings. */
    fun hangUp() = tell("hangup")

    /** Turns away whoever rings: the caller who knocks if there is one, else the call in front. */
    fun decline() = tell("decline")

    fun hold(held: Boolean) = tell("hold", flag = held)

    /** Changes between the call spoken in and the one on hold. */
    fun swap() = tell("swap")

    /** Calls a number. During a call that is a second call, and the first waits on hold. */
    fun dial(number: String) = tell("dial", number)

    /** Hands the call in front on to [number], without asking there first. By a touch at the panel only: it is no [CallCommand]. */
    fun transfer(number: String) = tell("transfer", number)

    /** Joins the call in front with the one on hold and leaves both. By a touch at the panel only. */
    fun connectBoth() = tell("connect")

    /** Sends key tones into the running call. */
    fun keys(keys: String) = tell("keys", keys)

    /**
     * Presses a door button: the keys go into the call they are meant for, or into a short call made for them. If
     * somebody else is on the line by then, the telephone app sends nothing: they would learn the code.
     */
    fun door(press: DoorStation.Press) = tell("door", press.keys, press.number) { putString(PhoneWire.DURING, press.during) }

    fun setMuted(muted: Boolean) = tell("mute", flag = muted)

    private companion object {
        const val TAG = "KioPhone"
    }
}
