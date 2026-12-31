// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.phone

import android.util.Log
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import io.github.oneandonlybaka.kiolauncher.sip.CallPhase
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCall
import io.github.oneandonlybaka.kiolauncher.sip.PhoneCertificate
import io.github.oneandonlybaka.kiolauncher.sip.PhoneLine
import io.github.oneandonlybaka.kiolauncher.sip.PhoneRules
import io.github.oneandonlybaka.kiolauncher.sip.PhoneStatus
import io.github.oneandonlybaka.kiolauncher.sip.Transfer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.linphone.core.Account
import org.linphone.core.Address
import org.linphone.core.AudioDevice
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.CoreListenerStub
import org.linphone.core.Factory
import org.linphone.core.MediaEncryption
import org.linphone.core.Reason
import org.linphone.core.RegistrationState
import org.linphone.core.TransportType

/**
 * The telephone itself: one account at a SIP telephone system (Asterisk, a FRITZ!Box),
 * sound only. One call is spoken in; a second may knock or wait on hold behind it. The work is
 * done by the Linphone library; this class signs it in as the launcher says and tells what the
 * line is doing.
 *
 * The library wants to be used from one thread, and keeps itself going on the main thread: every
 * call into it happens there.
 */
class Phone(private val context: Context, private val scope: CoroutineScope) {
    val status = MutableStateFlow<PhoneStatus>(PhoneStatus.Off)
    val call = MutableStateFlow<PhoneCall?>(null)

    /** The telephone system's certificate, while signing in fails over it. */
    val certificate = MutableStateFlow<PhoneCertificate?>(null)

    private var core: Core? = null

    /** The account as the launcher gave it last, and what the library made of the one in use. */
    private var wanted: PhoneLine? = null
    private var account: Account? = null

    /** A change of the account that waits for more to come, and one that waits until the old account is signed out. */
    private var settling: Job? = null
    private var leaving: Job? = null

    /** Looks at the certificate after a failed attempt, see [lookAtCertificate]. */
    private var looking: Job? = null

    /** Whether the account in use has had its second attempt at once, see [tryAgain]. */
    private var triedAgain = false

    /** One call. [taken]: a call that came in was answered here, by touch or by a command that may do so. */
    private class Leg(
        val call: Call,
        var phase: CallPhase,
        var since: Long = 0L,
        var held: Boolean = false,
        var taken: Boolean = false,
        var transfer: Transfer = Transfer.None,
    )

    /** The call that is spoken in, rings or is being dialled. */
    private var front: Leg? = null

    /** A second call: one that knocks while the first runs (phase Ringing), or one put on hold. */
    private var back: Leg? = null

    /** The call begun here last, and whether one is being begun: see [outgoing]. */
    private var placed: Call? = null
    private var placing = false

    /** Keys waiting to be sent by a call that was made only to send them. */
    private var errand: String? = null

    /** True from dialling such a call until it has ended: nobody can knock meanwhile. */
    private var errandRunning = false

    val hasMicrophone: Boolean
        get() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Android 17 and later: without this permission nothing in the home network can be reached. */
    val hasNetwork: Boolean
        get() = Build.VERSION.SDK_INT < LocalNetwork.SINCE_SDK ||
            context.checkSelfPermission(LocalNetwork.PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Signs in as [line] says, or signs out. A new password arrives as two changes, first without it and then with
     * it: only the last of several is used, or the tablet would sign in without a password in between.
     */
    fun line(line: PhoneLine) = onMain {
        settling?.cancel()
        settling = scope.launch(Dispatchers.Main) {
            delay(SETTLE_MS)
            attempt { apply(line) }
        }
    }

    private fun attempt(step: () -> Unit) {
        runCatching(step)
            .onFailure { error -> status.value = PhoneStatus.Failed(error.message ?: error.javaClass.simpleName) }
    }

    /**
     * Signs out and stops at once; call on the main thread. For the moment the service goes away:
     * anything handed to the scope then would be cancelled with it, and a telephone left running
     * would go on taking calls that nobody is told about any more.
     */
    fun close() {
        settling?.cancel()
        runCatching { signOut() }
    }

    /** Tries to sign in at once, where it would otherwise wait for its next attempt. */
    fun retry() = onMain { core?.refreshRegisters() }

    private fun apply(line: PhoneLine) {
        val next = line.takeIf { it.enabled && it.server.isNotEmpty() && it.user.isNotEmpty() }
        // The launcher may say the same again, for instance when it looks for this app anew: a running call goes on.
        if (core != null && next == wanted) return
        wanted = next
        forgetCertificate()
        status.value = if (next == null) PhoneStatus.Off else PhoneStatus.Connecting
        // Without an account the core that runs goes on without one, for the next: starting another has its price.
        if (core == null) core = if (next == null) return else PhoneCore.create(context, listener)
        endCalls()
        // Still waiting for an account before this one: what is wanted now follows it.
        if (leaving == null) leave()
    }

    /** Ends every call and forgets it at once, whatever the library still reports about it. */
    private fun endCalls() {
        front = null
        back = null
        errand = null
        errandRunning = false
        placed = null
        call.value = null
        runCatching { core?.terminateAllCalls() }
    }

    /**
     * Signs the old account out and waits for the answer before the new one signs in. Both use one connection, so the
     * telephone system takes them for the same device: signing out the old one afterwards would sign out the new one.
     * The core stays the same and goes on running, see [PhoneCore.create].
     */
    private fun leave() {
        val old = account
        if (old == null || !holdsOn(old.state)) return signIn()
        leaving = scope.launch(Dispatchers.Main) {
            delay(SIGN_OUT_MS)
            Log.w(TAG, "no answer to signing out")
            attempt { signIn() }
        }
        val params = old.params.clone()
        params.setRegisterEnabled(false)
        old.params = params
    }

    /**
     * One more attempt soon after the connection broke, where the library itself waits longer. A telephone system
     * closes a connection it holds to be unused, and a new account may just then try to use it.
     */
    private fun tryAgain(broken: Account) {
        if (triedAgain) return
        triedAgain = true
        scope.launch(Dispatchers.Main) {
            delay(TRY_AGAIN_MS)
            val inUse = account?.nativePointer == broken.nativePointer
            if (inUse && broken.state == RegistrationState.Failed) runCatching { broken.refreshRegister() }
        }
    }

    /**
     * Finds out whether the certificate is why signing in over TLS failed: the library reports only that the
     * connection failed.
     */
    private fun lookAtCertificate() {
        val line = wanted ?: return
        if (line.transport != "tls" || looking?.isActive == true) return
        looking = scope.launch(Dispatchers.Main) {
            certificate.value = TlsTrust.refused(line.server, line.certificate)
        }
    }

    private fun forgetCertificate() {
        looking?.cancel()
        looking = null
        certificate.value = null
    }

    private fun signOut() {
        endCalls()
        forgetCertificate()
        core?.let {
            // Signs out at the telephone system and waits about a second at most for the answer. The account must still
            // be there for that: taken away before, the tablet would stay in the system's list as reachable.
            runCatching { it.stop() }
        }
        core = null
        wanted = null
        account = null
        leaving?.cancel()
        leaving = null
        status.value = PhoneStatus.Off
    }

    /** Signs in with the account that is [wanted], in place of the one before; without one it only gives that up. */
    private fun signIn() {
        leaving?.cancel()
        leaving = null
        val phone = core ?: return
        account = null
        endCalls()
        phone.clearAccounts()
        phone.clearAllAuthInfo()
        val line = wanted ?: return listenOnlyWhereNeeded(phone, null)
        val factory = Factory.instance()
        val host = line.server.substringBefore(':')
        val transport = when (line.transport) {
            "tcp" -> TransportType.Tcp
            "tls" -> TransportType.Tls
            else -> TransportType.Udp
        }
        protect(phone, transport, line.certificate)
        listenOnlyWhereNeeded(phone, transport)
        val identity = factory.createAddress("sip:${line.user}@$host") ?: error("bad user or server")
        val server = factory.createAddress("sip:${line.server}") ?: error("bad server")
        server.setTransport(transport)
        val params = phone.createAccountParams()
        params.setIdentityAddress(identity)
        params.setServerAddress(server)
        params.setRegisterEnabled(true)
        // Signed in anew every few minutes, so a restarted telephone system finds the tablet again soon.
        params.setExpires(REGISTRATION_SECONDS)
        params.setPushNotificationAllowed(false)
        params.setRemotePushNotificationAllowed(false)
        phone.addAuthInfo(factory.createAuthInfo(line.user, null, line.password, null, null, host))
        val entered = phone.createAccount(params)
        account = entered
        triedAgain = false
        phone.addAccount(entered)
        phone.setDefaultAccount(entered)
    }

    /**
     * Over TLS: whom to believe, and calls with encrypted sound. A telephone system that cannot do that says so, and
     * the library then calls once more without. Nobody on the way to it can forge that: it comes over the encrypted
     * connection. With an [accepted] certificate only what has its key behind it will do, so the name does not matter:
     * one that a telephone system made itself seldom names the address it is reached at.
     */
    private fun protect(phone: Core, transport: TransportType, accepted: String) {
        val encrypted = transport == TransportType.Tls
        phone.setMediaEncryption(if (encrypted) MediaEncryption.SRTP else MediaEncryption.None)
        if (!encrypted) return
        // Closes the connection there is. It would be used on, and the certificate is looked at only when one begins:
        // a telephone system that is no longer believed would stay signed in at.
        listenOnlyWhereNeeded(phone, null)
        phone.setRootCaData(if (accepted.isEmpty()) TlsTrust.android() else TlsTrust.pem(accepted))
        phone.verifyServerCertificates(true)
        phone.verifyServerCn(accepted.isEmpty())
    }

    /**
     * Calls come from the telephone system the tablet is signed in at, and from nobody else. Left to itself the
     * library opens a port for each way of sending and takes a call from any device that finds it; that device
     * could name itself as it likes, the door intercom for one.
     *
     * Over TCP and TLS the tablet opens the connection and calls arrive on it, so no port is opened at all.
     * Over UDP that cannot be had: what the telephone system sends arrives at the port the tablet sent from,
     * and so does what anybody else sends there.
     *
     * Without an account ([transport] null) there is nothing to listen for.
     */
    private fun listenOnlyWhereNeeded(phone: Core, transport: TransportType?) {
        val transports = phone.transports
        transports.udpPort = if (transport == TransportType.Udp) PORT_RANDOM else PORT_NONE
        transports.tcpPort = if (transport == TransportType.Tcp) PORT_NOT_OPENED else PORT_NONE
        transports.tlsPort = if (transport == TransportType.Tls) PORT_NOT_OPENED else PORT_NONE
        transports.dtlsPort = PORT_NONE
        phone.setTransports(transports)
        val used = phone.transportsUsed
        Log.i(TAG, "listening: udp ${used.udpPort}, tcp ${used.tcpPort}, tls ${used.tlsPort}")
    }

    private val listener = object : CoreListenerStub() {
        override fun onAccountRegistrationStateChanged(core: Core, account: Account, state: RegistrationState, message: String) {
            // An account given up may still have something to say.
            if (account.nativePointer != this@Phone.account?.nativePointer) return
            if (leaving == null) {
                status.value = statusOf(state, message, status.value)
                if (state == RegistrationState.Failed && account.error == Reason.IOError) {
                    tryAgain(account)
                    lookAtCertificate()
                } else if (state == RegistrationState.Ok || state == RegistrationState.Failed) {
                    // An answer came, so the connection stood: the certificate is not what is wrong, if anything is.
                    forgetCertificate()
                }
            } else if (!holdsOn(state)) {
                // Not from within the report: the account it is about is taken away.
                onMain { if (leaving != null) attempt { signIn() } }
            }
        }

        override fun onCallStateChanged(core: Core, changed: Call, state: Call.State, message: String) {
            // Neither number nor name: only the course of the call, to find out where one got stuck.
            Log.i(TAG, "call: $state, was ${front?.phase} and ${back?.phase}, known ${isKnown(changed)}")
            if (callChanged(core, changed, state)) publish()
        }

        override fun onTransferStateChanged(core: Core, transferred: Call, state: Call.State) {
            Log.i(TAG, "transfer: $state")
            transferChanged(transferred, state)
        }
    }

    /**
     * Asks the library what the calls are really doing and catches up on what it did not report. It was seen once
     * that a call was answered, spoken in and ended while the launcher went on showing it as ringing. Reports come
     * on the main thread while the state changes, so nothing is half done when this looks. The cause is known and dealt
     * with, see [isOf]; this stays for whatever else may go missing.
     */
    fun check() = onMain {
        val phone = core ?: return@onMain
        val signedIn = account?.state == RegistrationState.Ok
        if (signedIn && leaving == null && status.value != PhoneStatus.Ready) {
            Log.w(TAG, "signing in was not reported, still ${status.value.id}")
            status.value = PhoneStatus.Ready
            forgetCertificate()
        }
        for (leg in listOfNotNull(front, back)) {
            val state = leg.call.state
            if (!missed(leg.phase, state)) continue
            Log.w(TAG, "call: $state was not reported, still ${leg.phase}")
            if (callChanged(phone, leg.call, state)) publish()
        }
    }

    /** Follows what a call does. Returns whether that changed what the launcher is to be told. */
    private fun callChanged(core: Core, changed: Call, state: Call.State): Boolean = when (state) {
        Call.State.IncomingReceived, Call.State.IncomingEarlyMedia -> incoming(changed)
        Call.State.OutgoingInit, Call.State.OutgoingProgress, Call.State.OutgoingRinging, Call.State.OutgoingEarlyMedia ->
            outgoing(changed)
        Call.State.Connected, Call.State.StreamsRunning -> connected(core, changed, state)
        Call.State.Pausing, Call.State.Paused -> paused(changed)
        Call.State.End, Call.State.Error, Call.State.Released -> ended(changed)
        else -> false
    }

    /**
     * Whether this is the leg of [other]. The library now and then reports a call with another object than before; what
     * stays the same is the call behind it. Its address cannot go to a new call as long as the leg holds on to it.
     */
    private fun Leg?.isOf(other: Call) = this != null && call.nativePointer == other.nativePointer

    private fun isKnown(call: Call) = front.isOf(call) || back.isOf(call)

    /** Whether calls can be made and taken: not between two accounts, where they would still go through the old one. */
    private val inService: Boolean
        get() = account != null && leaving == null

    private fun incoming(changed: Call): Boolean {
        if (isKnown(changed)) return false
        if (!inService) {
            changed.decline(Reason.Busy)
            return false
        }
        when (arrival(front?.phase, back != null, errandRunning)) {
            Arrival.Rings -> front = Leg(changed, CallPhase.Ringing)
            Arrival.Knocks -> back = Leg(changed, CallPhase.Ringing)
            Arrival.Busy -> {
                changed.decline(Reason.Busy)
                return false
            }
        }
        return true
    }

    private fun outgoing(changed: Call): Boolean {
        if (isKnown(changed)) return false
        // Begun by the library, for a transfer for instance: nobody at the tablet or in Home Assistant asked for it.
        if (!placing && placed?.nativePointer != changed.nativePointer) {
            Log.w(TAG, "call: not begun here, ended")
            // Not from within the report, while the library is still beginning it: the call it came from was lost then too.
            onMain { changed.terminate() }
            return false
        }
        // Dialled during a call: that call waits on hold meanwhile.
        front?.let { first ->
            first.held = true
            back = first
        }
        front = Leg(changed, CallPhase.Dialing)
        return true
    }

    private fun connected(core: Core, changed: Call, state: Call.State): Boolean {
        val leg = listOfNotNull(front, back).firstOrNull { it.isOf(changed) }
        // One that is not known here was turned away or forgotten: nobody would see that it runs.
        if (leg == null || takenByItself(leg.phase, leg.taken)) {
            Log.w(TAG, "call: not taken here, ended")
            changed.microphoneMuted = true
            onMain { changed.terminate() }
            return false
        }
        if (leg !== front) return false
        // A tablet has no earpiece: the call is heard over its loudspeaker.
        core.audioDevices
            .firstOrNull { it.type == AudioDevice.Type.Speaker && it.hasCapability(AudioDevice.Capabilities.CapabilityPlay) }
            ?.let { if (changed.outputAudioDevice?.type != AudioDevice.Type.Speaker) changed.outputAudioDevice = it }
        if (leg.phase != CallPhase.Active) {
            leg.phase = CallPhase.Active
            leg.since = SystemClock.elapsedRealtime()
            runErrand(changed)
        }
        if (state == Call.State.StreamsRunning) leg.held = false
        return true
    }

    private fun paused(changed: Call): Boolean {
        val leg = front?.takeIf { it.isOf(changed) } ?: return false
        leg.held = true
        return true
    }

    private fun ended(changed: Call): Boolean {
        val second = back
        when {
            front.isOf(changed) -> {
                errand = null
                errandRunning = false
                front = second
                back = null
                // The call that waited on hold comes back by itself; one that knocked goes on ringing.
                // Not one that is being handed on: it is about to end as well.
                if (second != null && second.phase == CallPhase.Active && second.transfer != Transfer.Running) runCatching { second.call.resume() }
            }
            second.isOf(changed) -> back = null
            else -> return false
        }
        return true
    }

    private fun publish() {
        val leg = front
        call.value = leg?.let { describe(it).copy(muted = it.call.microphoneMuted, other = back?.let(::describe)) }
    }

    private fun describe(leg: Leg): PhoneCall {
        val remote = leg.call.remoteAddress
        val (name, number) = caller(remote.username, remote.displayName)
        return PhoneCall(leg.phase, name, number, leg.since, held = leg.held, transfer = leg.transfer)
    }

    /**
     * Takes the call that is ringing, or the one that knocks: the call spoken in until then waits
     * on hold. Without the microphone there is nothing to take a call with.
     */
    fun answer() = onMain {
        val first = front ?: return@onMain
        if (!hasMicrophone) return@onMain
        val second = back
        if (first.phase == CallPhase.Ringing) {
            first.taken = true
            first.call.accept()
        } else if (second != null && second.phase == CallPhase.Ringing) {
            first.held = true
            back = first
            front = second
            second.taken = true
            // Taking a call puts the one that runs on hold; the library sees to that.
            second.call.accept()
            publish()
        }
    }

    /** Ends the call in front, or turns it away while it rings. */
    fun hangUp() = onMain {
        val first = front ?: return@onMain
        if (first.phase == CallPhase.Ringing) first.call.decline(Reason.Declined) else first.call.terminate()
    }

    /** Turns away whoever rings: the caller who knocks if there is one, else the call in front. */
    fun decline() = onMain {
        val second = back
        if (second != null && second.phase == CallPhase.Ringing) second.call.decline(Reason.Declined)
        else front?.let { if (it.phase == CallPhase.Ringing) it.call.decline(Reason.Declined) else it.call.terminate() }
    }

    /** Puts the call on hold or takes it back. With a second call behind it, [swap] is the way. */
    fun hold(held: Boolean) = onMain {
        val first = front?.takeIf { it.phase == CallPhase.Active } ?: return@onMain
        if (back != null) return@onMain
        if (held) first.call.pause() else first.call.resume()
    }

    /** Speaks with the call on hold, and puts the one spoken with on hold in its place. */
    fun swap() = onMain {
        val first = front?.takeIf { it.phase == CallPhase.Active } ?: return@onMain
        val second = back?.takeIf { it.phase == CallPhase.Active } ?: return@onMain
        first.held = true
        back = first
        front = second
        second.call.resume()
        publish()
    }

    /** The SIP address of a number at the own server; a country prefix set for the account is applied. */
    private fun addressOf(phone: Core, number: String): Address? = phone.interpretUrl(number, true)

    /** Begins a call. The library may report it before it hands it over, or only afterwards. */
    private fun place(phone: Core, address: Address): Call? {
        placing = true
        return try {
            phone.inviteAddress(address).also { placed = it }
        } finally {
            placing = false
        }
    }

    /** Calls a number. During a call that is a second call, and the first waits on hold. */
    fun dial(number: String) = onMain {
        val phone = core ?: return@onMain
        if (!inService) return@onMain
        val first = front
        if (first != null && (first.phase != CallPhase.Active || back != null || errandRunning)) return@onMain
        if (!hasMicrophone || !PhoneRules.dialable(number)) return@onMain
        addressOf(phone, number)?.let { place(phone, it) }
    }

    /**
     * Hands the call in front on to [number]. The telephone system calls there and connects the two; it says how that
     * went, see [transferChanged]. Asked for at the panel only: a transfer the other side wants is refused, see
     * [PhoneCore.create].
     */
    fun transfer(number: String) = onMain {
        val phone = core ?: return@onMain
        val first = front?.takeIf { it.phase == CallPhase.Active && it.transfer != Transfer.Running } ?: return@onMain
        if (back != null || errandRunning || !PhoneRules.dialable(number)) return@onMain
        val address = addressOf(phone, number) ?: return@onMain
        begin(listOf(first)) { first.call.transferTo(address) }
    }

    /** Joins the call in front with the one on hold; the tablet leaves both. */
    fun connectBoth() = onMain {
        val first = front?.takeIf { it.phase == CallPhase.Active && it.transfer != Transfer.Running } ?: return@onMain
        val second = back?.takeIf { it.phase == CallPhase.Active && it.transfer != Transfer.Running } ?: return@onMain
        begin(listOf(first, second)) { second.call.transferToAnother(first.call) }
    }

    private var transferWait: Job? = null

    private fun begin(legs: List<Leg>, transfer: () -> Int) {
        for (leg in legs) leg.transfer = Transfer.Running
        if (transfer() != 0) for (leg in legs) leg.transfer = Transfer.Failed
        publish()
        // The time of an attempt before must not end this one.
        transferWait?.cancel()
        transferWait = scope.launch(Dispatchers.Main) {
            delay(TRANSFER_MS)
            // No word from the telephone system: the call is still here, and nobody shall wait for ever.
            val waiting = listOfNotNull(front, back).filter { it in legs && it.transfer == Transfer.Running }
            for (leg in waiting) leg.transfer = Transfer.Failed
            if (waiting.isNotEmpty()) publish()
        }
    }

    /** What the telephone system reports of the call that [transferred] was to become. */
    private fun transferChanged(transferred: Call, state: Call.State) {
        val legs = listOfNotNull(front, back)
        if (legs.none { it.isOf(transferred) && it.transfer == Transfer.Running }) return
        when (state) {
            // They speak with each other. A telephone system that does not end the calls here itself is helped.
            Call.State.Connected, Call.State.StreamsRunning ->
                onMain { for (leg in legs) if (leg.transfer == Transfer.Running) leg.call.terminate() }
            Call.State.Error -> {
                for (leg in legs) leg.transfer = Transfer.Failed
                publish()
            }
            else -> Unit
        }
    }

    /** Sends key tones into the running call, e.g. the code that opens a door. */
    fun keys(keys: String) = onMain {
        val first = front?.takeIf { it.phase == CallPhase.Active } ?: return@onMain
        if (keys.isNotEmpty() && keys.all(PhoneRules::isKey)) first.call.sendDtmfs(keys)
    }

    /**
     * Presses a door button. During a call the keys go into that call. Without one the intercom
     * at [number] is called, the keys are sent once it has answered and had time for its tone, and
     * the call ends by itself; the microphone stays off for it.
     *
     * @param meant whether the keys are for the call with this number. The launcher may have been a moment behind, and
     * whoever is on the line now must not hear the code of a door that is not theirs.
     */
    fun door(keys: String, number: String, meant: (String) -> Boolean) = onMain {
        if (keys.isEmpty() || !keys.all(PhoneRules::isKey)) return@onMain
        val first = front
        if (first != null) {
            if (first.phase == CallPhase.Active && meant(describe(first).number)) first.call.sendDtmfs(keys)
            return@onMain
        }
        val phone = core ?: return@onMain
        if (!inService || !hasMicrophone || !PhoneRules.dialable(number)) return@onMain
        val address = addressOf(phone, number) ?: return@onMain
        errand = keys
        errandRunning = true
        val begun = place(phone, address)
        if (begun == null) {
            errand = null
            errandRunning = false
        } else {
            // Off from the first moment, not only once the intercom has answered.
            begun.microphoneMuted = true
        }
    }

    private fun runErrand(call: Call) {
        val keys = errand ?: return
        errand = null
        call.microphoneMuted = true
        scope.launch(Dispatchers.Main) {
            runCatching {
                // The intercom answers with a short tone and only then listens for keys.
                delay(ERRAND_WAIT_MS)
                if (front.isOf(call)) call.sendDtmfs(keys)
                delay(keys.length * KEY_TONE_MS + ERRAND_WAIT_MS)
                if (front.isOf(call)) call.terminate()
            }
        }
    }

    fun setMuted(muted: Boolean) = onMain {
        val first = front ?: return@onMain
        first.call.microphoneMuted = muted
        publish()
    }

    private fun onMain(block: () -> Unit) {
        scope.launch(Dispatchers.Main) { runCatching(block) }
    }

    private companion object {
        /** How long a change of the account waits for another one. */
        const val SETTLE_MS = 300L

        /** How long the new account waits for the old one to be signed out. */
        const val SIGN_OUT_MS = 2_000L
        const val TRY_AGAIN_MS = 1_000L

        /** How long the telephone system may take to say what became of a call that is handed on. */
        const val TRANSFER_MS = 40_000L
        const val ERRAND_WAIT_MS = 2_500L

        /** The time allowed for each key tone of an errand before the call is ended. */
        const val KEY_TONE_MS = 500L
        const val REGISTRATION_SECONDS = 300
        const val TAG = "KioPhone"

        /** The library's own numbers in place of a port: none, any free one, and "send only, open nothing". */
        const val PORT_NONE = 0
        const val PORT_RANDOM = -1
        const val PORT_NOT_OPENED = -2
    }
}

/** Whether an account in [state] is known to the telephone system, or about to be. */
internal fun holdsOn(state: RegistrationState): Boolean =
    state == RegistrationState.Ok || state == RegistrationState.Progress || state == RegistrationState.Refreshing

/** What the launcher is told when the account goes to [state], after it was told [before]. */
internal fun statusOf(state: RegistrationState, message: String, before: PhoneStatus): PhoneStatus = when (state) {
    RegistrationState.Ok -> PhoneStatus.Ready
    RegistrationState.Failed -> PhoneStatus.Failed(message)
    RegistrationState.Progress -> PhoneStatus.Connecting
    // Signing in again while signed in is no news.
    RegistrationState.Refreshing -> before
    else -> PhoneStatus.Off
}

/** What becomes of a call that comes in. */
internal enum class Arrival { Rings, Knocks, Busy }

/**
 * Where a new caller goes, given the call in [front] if there is one. Somebody may knock while a call runs, and
 * there is room for one such caller: not while a call still rings or is being dialled, not behind a second
 * call, and not during the short call that only sends a door code.
 */
internal fun arrival(front: CallPhase?, hasSecond: Boolean, errandRunning: Boolean): Arrival = when {
    front == null -> Arrival.Rings
    !hasSecond && front == CallPhase.Active && !errandRunning -> Arrival.Knocks
    else -> Arrival.Busy
}

/** Whether a call that came in, and is now connected, was answered by the library and not by anybody here. */
internal fun takenByItself(phase: CallPhase, taken: Boolean): Boolean = phase == CallPhase.Ringing && !taken

/** Whether a call that is held to be in [phase] has gone on without that being noticed, now that it is in [state]. */
internal fun missed(phase: CallPhase, state: Call.State): Boolean = when (state) {
    Call.State.End, Call.State.Error, Call.State.Released -> true
    Call.State.Connected, Call.State.StreamsRunning -> phase != CallPhase.Active
    else -> false
}

/**
 * Name and number of the other side, from what the telephone system sends as [username] and [displayName]. A
 * caller who withholds the number is shown as unknown, not under the word the system sends for that.
 */
internal fun caller(username: String?, displayName: String?): Pair<String, String> {
    val number = username.orEmpty().takeUnless { it.equals("anonymous", ignoreCase = true) }.orEmpty()
    val name = displayName?.takeIf { it.isNotBlank() && !it.equals("anonymous", ignoreCase = true) }
    return (name ?: number) to number
}

/** Whether keys pressed in the call with the number [during], null for none, are for the call with [front]. */
internal fun meant(front: String, during: String?): Boolean = front == during
