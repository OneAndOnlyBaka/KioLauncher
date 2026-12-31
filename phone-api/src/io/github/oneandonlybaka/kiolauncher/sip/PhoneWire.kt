// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.sip

import android.os.Bundle

/**
 * How the launcher and its telephone app talk: messages over a bound service. The launcher sends
 * the account and what to do; the telephone app answers every change with its whole state. Both
 * sides are in this one file, so that they cannot drift apart within a build; [VERSION] tells two
 * builds of different age apart.
 */
object PhoneWire {
    const val LAUNCHER = "io.github.oneandonlybaka.kiolauncher"
    const val PACKAGE = "io.github.oneandonlybaka.kiolauncher.phone"
    const val ACTION_BIND = "$PACKAGE.BIND"
    /** An activity of the telephone app that asks for the permissions it lacks. */
    const val ACTION_SETUP = "$PACKAGE.SETUP"
    const val VERSION = 2

    /** The first version of the telephone app that can hand a call on. */
    const val TRANSFERS = 2

    // To the telephone app.
    /** "Tell me from now on": carries the messenger to answer to. */
    const val HELLO = 1
    const val LINE = 2
    const val COMMAND = 3

    // From the telephone app.
    const val STATE = 10

    const val DO = "do"
    const val TEXT = "text"
    const val MORE = "more"
    const val FLAG = "flag"

    /** With a door button: the number of the call it was pressed in, null if there was none. Older launchers leave it out. */
    const val DURING = "during"

    /** The longest name or number of a caller that is taken from the telephone app. */
    private const val MAX_TEXT = 200

    fun line(line: PhoneLine) = Bundle().apply {
        putBoolean("enabled", line.enabled)
        putString("server", line.server)
        putString("user", line.user)
        putString("transport", line.transport)
        putString("password", line.password)
        putString("certificate", line.certificate)
    }

    fun line(bundle: Bundle) = PhoneLine(
        enabled = bundle.getBoolean("enabled"),
        server = bundle.getString("server").orEmpty(),
        user = bundle.getString("user").orEmpty(),
        transport = bundle.getString("transport").orEmpty(),
        password = bundle.getString("password").orEmpty(),
        certificate = bundle.getString("certificate").orEmpty(),
    )

    /**
     * [microphone] and [network]: whether the telephone app holds the permissions it needs. [certificate]: the one
     * over which signing in failed.
     */
    data class State(
        val status: PhoneStatus,
        val call: PhoneCall?,
        val microphone: Boolean,
        val network: Boolean,
        val version: Int = VERSION,
        val certificate: PhoneCertificate? = null,
    )

    fun state(state: State) = Bundle().apply {
        putString("status", state.status.id)
        putString("reason", (state.status as? PhoneStatus.Failed)?.reason.orEmpty())
        putBoolean("microphone", state.microphone)
        putBoolean("network", state.network)
        putInt("version", state.version)
        state.call?.let { putBundle("call", call(it)) }
        state.certificate?.let {
            putString("certificate", it.encoded)
            putString("certificate_fault", it.fault.id)
            putString("certificate_server", it.server)
        }
    }

    fun state(bundle: Bundle) = State(
        status = when (bundle.getString("status")) {
            "ready" -> PhoneStatus.Ready
            "connecting" -> PhoneStatus.Connecting
            "failed" -> PhoneStatus.Failed(bundle.getString("reason").orEmpty())
            else -> PhoneStatus.Off
        },
        call = bundle.getBundle("call")?.let(::call),
        microphone = bundle.getBoolean("microphone", true),
        network = bundle.getBoolean("network", true),
        version = bundle.getInt("version"),
        certificate = certificate(
            bundle.getString("certificate"), bundle.getString("certificate_fault"), bundle.getString("certificate_server"),
        ),
    )

    internal fun certificate(encoded: String?, fault: String?, server: String?): PhoneCertificate? {
        if (encoded.isNullOrEmpty() || encoded.length > PhoneCertificate.MAX_LENGTH) return null
        return CertificateFault.entries.firstOrNull { it.id == fault }?.let { PhoneCertificate(encoded, it, server.orEmpty()) }
    }

    private fun call(call: PhoneCall): Bundle = Bundle().apply {
        putString("phase", call.phase.id)
        putString("name", call.name)
        putString("number", call.number)
        putLong("since", call.since)
        putBoolean("muted", call.muted)
        putBoolean("held", call.held)
        putString("transfer", call.transfer.id)
        call.other?.let { putBundle("other", call(it)) }
    }

    private fun call(bundle: Bundle): PhoneCall? {
        val phase = CallPhase.entries.firstOrNull { it.id == bundle.getString("phase") } ?: return null
        return PhoneCall(
            phase = phase,
            name = bundle.getString("name").orEmpty().take(MAX_TEXT),
            number = bundle.getString("number").orEmpty().take(MAX_TEXT),
            since = bundle.getLong("since"),
            muted = bundle.getBoolean("muted"),
            held = bundle.getBoolean("held"),
            transfer = Transfer.entries.firstOrNull { it.id == bundle.getString("transfer") } ?: Transfer.None,
            other = bundle.getBundle("other")?.let(::call)?.copy(other = null),
        )
    }
}
